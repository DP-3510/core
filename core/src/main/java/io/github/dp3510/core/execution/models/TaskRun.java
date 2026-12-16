package io.github.dp3510.core.execution.models;
// java
import java.util.concurrent.atomic.AtomicBoolean;
// mvn
// own
import io.github.dp3510.core.execution.spi.LifecycleControllerInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionProfileInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;

// engine-internal task run descriptor — plain internal type, NOT a consumer
// contract; crosses the consumer boundary only inside TaskRunResult snapshots.
// Mutable live run state owned by the execution manager/scheduler.
public final class TaskRun {

    // VARIABLES
    private final String taskRunId;
    private final int taskIndex;
    private final LxTaskInt task;
    private final WorkloadRun workloadRun;
    private final long createdAtNanos;
    private volatile LifecycleControllerInt lifecycle;
    private volatile LxExecutionProfileInt profile;
    private volatile LxExecutionContextInt context;
    private volatile LxCancellationTokenInt cancellationToken;
    private volatile TaskRunOutcome outcome;
    private volatile long startedAtNanos;
    private volatile long finishedAtNanos;
    private volatile long itemsProcessed;
    private volatile String errorMessage;
    private final AtomicBoolean terminalNotificationSent;
    private final AtomicBoolean observabilityFinishedEmitted;

    // CONSTRUCTORS
    public TaskRun(
        String taskRunId,
        int taskIndex,
        LxTaskInt task,
        WorkloadRun workloadRun
    ) {
        this.taskRunId = taskRunId;
        this.taskIndex = taskIndex;
        this.task = task;
        this.workloadRun = workloadRun;
        this.createdAtNanos = System.nanoTime();
        this.terminalNotificationSent = new AtomicBoolean(false);
        this.observabilityFinishedEmitted = new AtomicBoolean(false);
    }

    // GETTERS & SETTERS
    public String getTaskRunId() { return this.taskRunId; }
    public int getTaskIndex() { return this.taskIndex; }
    public LxTaskInt getTask() { return this.task; }
    public WorkloadRun getWorkloadRun() { return this.workloadRun; }
    public long getCreatedAtNanos() { return this.createdAtNanos; }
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

        if (this.outcome == TaskRunOutcome.COMPLETED)
            return ExecutionLifecycleState.COMPLETED;

        if (this.outcome == TaskRunOutcome.FAILED)
            return ExecutionLifecycleState.FAILED;

        if (this.outcome == null)
            return ExecutionLifecycleState.REGISTERED;

        return ExecutionLifecycleState.STOPPED;
    }

    public LifecycleControllerInt getLifecycle() { return this.lifecycle; }
    public void bindLifecycle(LifecycleControllerInt lifecycle) { this.lifecycle = lifecycle; }
    public LxExecutionProfileInt getProfile() { return this.profile; }
    public void setProfile(LxExecutionProfileInt profile) { this.profile = profile; }
    public LxExecutionContextInt getContext() { return this.context; }
    public void setContext(LxExecutionContextInt context) { this.context = context; }
    public LxCancellationTokenInt getCancellationToken() { return this.cancellationToken; }
    public void setCancellationToken(LxCancellationTokenInt cancellationToken) { this.cancellationToken = cancellationToken; }
    public TaskRunOutcome getOutcome() { return this.outcome; }
    public void setOutcome(TaskRunOutcome outcome) { this.outcome = outcome; }
    public long getStartedAtNanos() { return this.startedAtNanos; }
    public void setStartedAtNanos(long startedAtNanos) { this.startedAtNanos = startedAtNanos; }
    public long getFinishedAtNanos() { return this.finishedAtNanos; }
    public void setFinishedAtNanos(long finishedAtNanos) { this.finishedAtNanos = finishedAtNanos; }
    public long getItemsProcessed() { return this.itemsProcessed; }
    public void setItemsProcessed(long itemsProcessed) { this.itemsProcessed = itemsProcessed; }
    public String getErrorMessage() { return this.errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }

    // OTHER
    // exactly-once guard for the consumer-facing onTaskRunFinished
    // notification — claimed by whichever terminal path reports first
    // (worker execution vs manager-side failTaskRunDispatch); a slot
    // failed while its task was already in flight must not notify twice
    // (EXE-11 review finding 1 hardening, EXE-13)
    public boolean tryClaimTerminalNotification() {
        return this.terminalNotificationSent.compareAndSet(false, true);
    }

    // first-wins atomic claim of the terminal outcome — the first
    // terminal writer (worker completion, manager-side dispatch failure
    // or shutdown force-finalize) records outcome+finished
    // timestamp+error message as one unit; a second attempt is rejected
    // so a racing path can never overwrite the recorded terminal state
    // (D1 last-writer-wins fix). The lifecycle state is NOT written
    // here — it belongs to the bound LifecycleControllerInt, driven to
    // terminal by the listener/manager paths (D6). Returns true when
    // this call claimed the slot; on false the caller must read back
    // the recorded outcome instead of its locally computed one.
    // synchronized on the TaskRun monitor — every terminal writer
    // funnels through this method, so the check-and-set is atomic
    // without a lock-free CAS field
    public synchronized boolean trySetTerminalOutcome(
        TaskRunOutcome outcome,
        long finishedAtNanos,
        String errorMessage
    ) {
        if (this.outcome != null)
            return false;

        this.outcome = outcome;
        this.finishedAtNanos = finishedAtNanos;
        this.errorMessage = errorMessage;

        return true;
    }

    // exactly-once guard for the LOG-06 observability finish emission —
    // separate from terminalNotificationSent because force-finalized
    // shutdown stragglers emit INTERRUPTED without claiming the consumer
    // notification, and a late straggler completion must not write a
    // second finish marker or close an already-closed perf scope
    public boolean tryClaimObservabilityFinishedEmission() {
        return this.observabilityFinishedEmitted.compareAndSet(false, true);
    }
}
