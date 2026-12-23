package io.github.dp3510.core.execution.models;
// java
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
// own
import io.github.dp3510.core.execution.spi.LifecycleControllerInt;

// engine-internal audit record of one force-finalized (ABANDONED) workload
// run — plain internal type exposed through
// LxExecutionManagerInt.fetchAbandonedRuns for observability only; it is
// NOT a consumer contract and carries no control semantics ("audit, not
// control"). Created by ExecutionManagerModule.forceFinalizeRun and kept
// in a bounded registry (EXECUTION_MODULE_ABANDONED_RUNS_MAX, FIFO
// eviction by abandonedAtNanos on overflow).
//
// Residency bound: O(ABANDONED_RUNS_MAX x (1 + MAX_LATE_OUTCOMES_PER_RUN))
// records+entries — each record holds at most MAX_LATE_OUTCOMES_PER_RUN
// LateTaskOutcome entries; the UNCAPPED lateArrivalCount is a single
// counter, never a list (Critic-C C-12).
//
// Late-outcome accounting: a zombie worker that was still executing when
// the run was force-finalized loses its terminal-outcome claim and its
// observed outcome is appended here via recordLateOutcome — append-only
// audit, NEVER a re-fire of onTaskRunFinished/onWorkloadFinished.
// lateOutcomes keeps the FIRST MAX_LATE_OUTCOMES_PER_RUN observations
// (documented forensic sample — earliest arrivals are the most
// diagnostic); lateArrivalCount counts EVERY observed late completion
// uncapped, and workerObservedComplete is computed live as
// lateArrivalCount >= declaredOpenTaskSlots so a run with more open
// slots than the sample cap still reports truthful completion.
//
// Thread-safety: lateOutcomes appends are serialized on the list
// monitor; lateArrivalCount is atomic; declaredOpenTaskSlots is written
// single-threaded during force-finalize before any late outcome can be
// meaningfully compared (volatile for safe publication); all other
// fields are final.
public final class AbandonedRunRecord {

    // CONSTANTS
    // fixed forensic sample bound per run — same discipline as
    // ExecutionMetricsRegistryModule.MAX_TRACKED_SCOPES: a safety bound,
    // deliberately NOT an env knob (the uncapped lateArrivalCount
    // carries the truth; this list is only a bounded sample)
    public static final int MAX_LATE_OUTCOMES_PER_RUN = 16;

    // VARIABLES
    private final String workloadRunId;
    private final String workloadId;
    private final long runStartedAtNanos;
    private final long abandonedAtNanos;
    private final String abandonReason;
    private final long cancelRequestedAtNanos;
    private final long interruptEscalationAtNanos;
    // retained so fetchWorkloadStates can keep reporting the run's
    // ABANDONED lifecycle snapshot after the run left activeRuns
    private final LifecycleControllerInt lifecycleController;
    // slots that were still open (no terminal outcome) AND worker-bound
    // (dispatch ACCEPTED/SUBMISSION_IN_PROGRESS or worker-start
    // evidence) when force-finalize stamped them ABANDONED — the slots a
    // live worker could still complete late. Written once, single-
    // threaded, during the force-finalize claim loop
    private volatile int declaredOpenTaskSlots;
    private final List<LateTaskOutcome> lateOutcomes;
    private final AtomicInteger lateArrivalCount;

    // CONSTRUCTORS
    public AbandonedRunRecord(
        String workloadRunId,
        String workloadId,
        long runStartedAtNanos,
        long abandonedAtNanos,
        String abandonReason,
        long cancelRequestedAtNanos,
        long interruptEscalationAtNanos,
        LifecycleControllerInt lifecycleController
    ) {
        this.workloadRunId = workloadRunId;
        this.workloadId = workloadId;
        this.runStartedAtNanos = runStartedAtNanos;
        this.abandonedAtNanos = abandonedAtNanos;
        this.abandonReason = abandonReason;
        this.cancelRequestedAtNanos = cancelRequestedAtNanos;
        this.interruptEscalationAtNanos = interruptEscalationAtNanos;
        this.lifecycleController = lifecycleController;
        this.declaredOpenTaskSlots = 0;
        this.lateOutcomes = new ArrayList<>(MAX_LATE_OUTCOMES_PER_RUN);
        this.lateArrivalCount = new AtomicInteger(0);
    }

    // GETTERS & SETTERS
    public String getWorkloadRunId() { return this.workloadRunId; }
    public String getWorkloadId() { return this.workloadId; }
    public long getRunStartedAtNanos() { return this.runStartedAtNanos; }
    public long getAbandonedAtNanos() { return this.abandonedAtNanos; }
    public String getAbandonReason() { return this.abandonReason; }
    // 0 when the run was never cooperatively cancelled before abandon
    public long getCancelRequestedAtNanos() { return this.cancelRequestedAtNanos; }
    // 0 when the abandon watchdog never escalated to interrupt
    public long getInterruptEscalationAtNanos() { return this.interruptEscalationAtNanos; }
    public LifecycleControllerInt getLifecycleController() { return this.lifecycleController; }
    public int getDeclaredOpenTaskSlots() { return this.declaredOpenTaskSlots; }

    // UNCAPPED count of observed late task completions — the truthful
    // arrival counter; never bounded by MAX_LATE_OUTCOMES_PER_RUN
    public int getLateArrivalCount() { return this.lateArrivalCount.get(); }

    // bounded forensic sample — an unmodifiable snapshot copy; at most
    // MAX_LATE_OUTCOMES_PER_RUN entries, earliest arrivals kept
    public List<LateTaskOutcome> getLateOutcomes() {
        synchronized (this.lateOutcomes) {
            return Collections.unmodifiableList(new ArrayList<>(this.lateOutcomes));
        }
    }

    // computed live, never cached: declaredOpenTaskSlots is still being
    // populated while force-finalize runs its claim loop, and a zombie
    // can observe "finalized" inside that window (Critic-C C-8) — a
    // stored flag written at arrival time could compare against a
    // partial slot count. lateArrivalCount >= declaredOpenTaskSlots is
    // the only honest completion test and is cheap to evaluate on read
    public boolean isWorkerObservedComplete() {
        int declared = this.declaredOpenTaskSlots;

        return declared > 0 && this.lateArrivalCount.get() >= declared;
    }

    // OTHER — engine-internal mutations (public because the manager
    // lives in the parent execution package; never called by consumers)

    // called once per still-open worker-bound slot as force-finalize
    // stamps it ABANDONED — single-threaded within the claim loop
    public void declareOpenTaskSlot() {
        this.declaredOpenTaskSlots++;
    }

    // append-only audit of one zombie-observed late task outcome;
    // increments the UNCAPPED arrival counter on every call and keeps
    // at most MAX_LATE_OUTCOMES_PER_RUN forensic entries
    public void recordLateOutcome(
        LateTaskOutcome outcome
    ) {
        if (outcome == null)
            return;

        synchronized (this.lateOutcomes) {
            if (this.lateOutcomes.size() < MAX_LATE_OUTCOMES_PER_RUN)
                this.lateOutcomes.add(outcome);
        }

        this.lateArrivalCount.incrementAndGet();
    }

    // INNER — one observed late task outcome: what force-finalize
    // stamped (recordedOutcome, normally ABANDONED) vs what the zombie
    // worker actually produced (observedOutcome), plus the forensic
    // itemsProcessed snapshot at observation time
    public static final class LateTaskOutcome {

        // VARIABLES
        private final String taskRunId;
        private final String taskId;
        private final TaskRunOutcome recordedOutcome;
        private final TaskRunOutcome observedOutcome;
        private final long observedAtNanos;
        private final long itemsProcessed;

        // CONSTRUCTORS
        public LateTaskOutcome(
            String taskRunId,
            String taskId,
            TaskRunOutcome recordedOutcome,
            TaskRunOutcome observedOutcome,
            long observedAtNanos,
            long itemsProcessed
        ) {
            this.taskRunId = taskRunId;
            this.taskId = taskId;
            this.recordedOutcome = recordedOutcome;
            this.observedOutcome = observedOutcome;
            this.observedAtNanos = observedAtNanos;
            this.itemsProcessed = itemsProcessed;
        }

        // GETTERS & SETTERS
        public String getTaskRunId() { return this.taskRunId; }
        public String getTaskId() { return this.taskId; }
        public TaskRunOutcome getRecordedOutcome() { return this.recordedOutcome; }
        public TaskRunOutcome getObservedOutcome() { return this.observedOutcome; }
        public long getObservedAtNanos() { return this.observedAtNanos; }
        public long getItemsProcessed() { return this.itemsProcessed; }
    }
}
