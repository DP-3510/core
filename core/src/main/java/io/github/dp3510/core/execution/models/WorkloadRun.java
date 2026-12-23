package io.github.dp3510.core.execution.models;
// java
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
// own
import io.github.dp3510.core.execution.spi.LifecycleControllerInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionListenerInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;

// engine-internal workload run descriptor — plain internal type, NOT a
// consumer contract (no Int suffix, never exposed through interfaces/
// signatures except inside result snapshots). Mutable live run state.
public final class WorkloadRun {

    // VARIABLES
    private final String runId;
    private final LxWorkloadInt workload;
    private final long startedAtNanos;
    private final List<TaskRun> taskRuns;
    private final List<LxExecutionListenerInt> listeners;
    private volatile LifecycleControllerInt lifecycle;
    private volatile LxWorkloadContextInt context;
    private volatile LxCancellationTokenInt cancellationToken;
    private volatile WorkloadOutcome outcome;
    private volatile long finishedAtNanos;
    private final AtomicBoolean finishedNotificationSent;
    private final AtomicInteger pendingTaskCount;
    // b-05 — late-outcome audit sink installed by forceFinalizeRun when
    // the run is declared ABANDONED; a zombie worker whose terminal
    // outcome claim loses delivers its observed outcome through it.
    // Null for every non-abandoned run (audit, not control)
    private volatile AbandonedRunAuditInt abandonedRunAudit;

    // CONSTRUCTORS
    public WorkloadRun(
        String runId,
        LxWorkloadInt workload
    ) {
        this.runId = runId;
        this.workload = workload;
        this.startedAtNanos = System.nanoTime();
        this.taskRuns = new CopyOnWriteArrayList<>();
        this.listeners = new CopyOnWriteArrayList<>();
        this.finishedNotificationSent = new AtomicBoolean(false);
        this.pendingTaskCount = new AtomicInteger(-1);
    }

    // GETTERS & SETTERS
    public String getRunId() { return this.runId; }
    public LxWorkloadInt getWorkload() { return this.workload; }
    public long getStartedAtNanos() { return this.startedAtNanos; }
    public List<TaskRun> getTaskRuns() { return this.taskRuns; }
    public List<LxExecutionListenerInt> getListeners() { return this.listeners; }
    // state is derived, never stored — a bound run reports its
    // LifecycleControllerInt state (the single authoritative track, D6);
    // an unbound instance (tests, hand-built descriptors) falls back to
    // the recorded terminal outcome or REGISTERED. Designed transient
    // window: between the terminal outcome claim and the listener-driven
    // lifecycle transition getState() can still report RUNNING — there
    // are no production readers; lifecycle truth is fetchWorkloadStates()
    public ExecutionLifecycleState getState() {
        if (this.lifecycle != null)
            return this.lifecycle.getState();

        if (this.outcome == WorkloadOutcome.COMPLETED)
            return ExecutionLifecycleState.COMPLETED;

        if (this.outcome == WorkloadOutcome.FAILED)
            return ExecutionLifecycleState.FAILED;

        if (this.outcome == WorkloadOutcome.ABANDONED)
            return ExecutionLifecycleState.ABANDONED;

        if (this.outcome == null)
            return ExecutionLifecycleState.REGISTERED;

        return ExecutionLifecycleState.STOPPED;
    }

    public LifecycleControllerInt getLifecycle() { return this.lifecycle; }
    public void bindLifecycle(LifecycleControllerInt lifecycle) { this.lifecycle = lifecycle; }
    public LxWorkloadContextInt getContext() { return this.context; }
    public void setContext(LxWorkloadContextInt context) { this.context = context; }
    public LxCancellationTokenInt getCancellationToken() { return this.cancellationToken; }
    public void setCancellationToken(LxCancellationTokenInt cancellationToken) { this.cancellationToken = cancellationToken; }
    public WorkloadOutcome getOutcome() { return this.outcome; }
    public void setOutcome(WorkloadOutcome outcome) { this.outcome = outcome; }
    public long getFinishedAtNanos() { return this.finishedAtNanos; }
    public void setFinishedAtNanos(long finishedAtNanos) { this.finishedAtNanos = finishedAtNanos; }
    public AbandonedRunAuditInt getAbandonedRunAudit() { return this.abandonedRunAudit; }
    public void setAbandonedRunAudit(AbandonedRunAuditInt abandonedRunAudit) { this.abandonedRunAudit = abandonedRunAudit; }

    // OTHER
    public void addTaskRun(TaskRun taskRun) { this.taskRuns.add(taskRun); }
    public void addListener(LxExecutionListenerInt listener) { this.listeners.add(listener); }

    // shared run-level pending-slot counter (AUD-001, D-EXE-3): replaces
    // the per-dispatcher remainingTaskRuns counters with ONE counter owned
    // by the run; armed once to the built task-run count before dispatch
    // (-1 = unarmed sentinel, empty workloads never arm). Every terminal
    // accounting path — accepted slot completion, rejected/undispatched
    // slot synthesis, null slot — decrements it exactly once through
    // TaskRunExecutionSupport.completeTaskRunSlot, so the
    // workload-finished notification can only fire after every built slot
    // reached exactly one terminal accounting. Arming is idempotent: the
    // CAS only sets the counter while it is still -1, so a manager arm
    // followed by a dispatcher fallback arm with the same size is a no-op
    public boolean tryArmPendingTaskCount(
        int taskRunCount
    ) {
        return this.pendingTaskCount.compareAndSet(-1, taskRunCount);
    }

    public AtomicInteger getPendingTaskCount() { return this.pendingTaskCount; }
    public boolean isPendingTaskCountArmed() { return this.pendingTaskCount.get() >= 0; }

    // exactly-once guard for the consumer-facing onWorkloadFinished
    // notification — claimed by whichever terminal path fires first
    // (scheduler remaining-counter, manager-synthesized result or
    // shutdown force-finalize); later paths must not re-notify
    // (EXE-11 review finding 1/2 hardening, EXE-13)
    public boolean tryClaimFinishedNotification() {
        return this.finishedNotificationSent.compareAndSet(false, true);
    }
}
