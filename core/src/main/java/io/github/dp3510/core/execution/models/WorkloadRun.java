package io.github.dp3510.core.execution.models;
// java
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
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

    // OTHER
    public void addTaskRun(TaskRun taskRun) { this.taskRuns.add(taskRun); }
    public void addListener(LxExecutionListenerInt listener) { this.listeners.add(listener); }

    // exactly-once guard for the consumer-facing onWorkloadFinished
    // notification — claimed by whichever terminal path fires first
    // (scheduler remaining-counter, manager-synthesized result or
    // shutdown force-finalize); later paths must not re-notify
    // (EXE-11 review finding 1/2 hardening, EXE-13)
    public boolean tryClaimFinishedNotification() {
        return this.finishedNotificationSent.compareAndSet(false, true);
    }
}
