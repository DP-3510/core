package io.github.dp3510.core.execution.models;
// java
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
// mvn
// own
import io.github.dp3510.core.execution.spi.LifecycleControllerInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;

// engine-internal live-run state record owned by ExecutionManagerModule —
// plain internal type, NOT a consumer contract. Groups everything the
// orchestrator needs per active workload run: the WorkloadRun descriptor,
// the run lifecycle controller, the workload cancellation token, the shared
// workload context, the terminal-notification latch, per-task lifecycle
// controllers/progress sessions and the exactly-once finalization flag.
public final class ActiveWorkloadRun {

    // VARIABLES
    private final String workloadId;
    private final WorkloadRun run;
    private final LifecycleControllerInt lifecycle;
    private final LxCancellationTokenInt workloadToken;
    private final LxWorkloadContextInt context;
    private final CountDownLatch completionLatch;
    private final Map<String, TaskRun> taskRunsById;
    private final Map<String, LifecycleControllerInt> taskLifecycles;
    private final Map<String, LxProgressSessionInt> taskProgressSessions;
    private final AtomicInteger terminalTaskCount;
    private final AtomicBoolean finalized;
    private final AtomicLong cancelRequestedAtNanos;
    // b-06 — cancellation acknowledgement: cancelAcknowledgedAtNanos is
    // the first-write-wins nanoTime at which an ENGINE checkpoint/poll
    // observed the cancel (stamped via the workload token's once-only
    // observation callback); 0 = requested but never observed — the
    // honest distinction for foreign LxCancellationTokenInt runs whose
    // workers may still be cancelling cooperatively. cancelAckRecorded
    // is the once-only guard so the STOP_REQUESTED -> STOPPING hop and
    // the controller observation record are attempted exactly once even
    // when cancel and first checkpoint race
    private final AtomicLong cancelAcknowledgedAtNanos;
    private final AtomicBoolean cancelAckRecorded;
    // b-06 — once-only guard for the foreign-token escalation-degraded
    // WARNING + metric: emitted at most once per run no matter how many
    // watchdog polls observe the same untrackable task tokens
    private final AtomicBoolean foreignTokenWarned;
    private volatile long abandonInterruptAtNanos;
    private volatile WorkloadRunResult workloadResult;

    // CONSTRUCTORS
    public ActiveWorkloadRun(
        String workloadId,
        WorkloadRun run,
        LifecycleControllerInt lifecycle,
        LxCancellationTokenInt workloadToken,
        LxWorkloadContextInt context
    ) {
        this.workloadId = workloadId;
        this.run = run;
        this.lifecycle = lifecycle;
        this.workloadToken = workloadToken;
        this.context = context;
        this.completionLatch = new CountDownLatch(1);
        this.taskRunsById = new ConcurrentHashMap<>();
        this.taskLifecycles = new ConcurrentHashMap<>();
        this.taskProgressSessions = new ConcurrentHashMap<>();
        this.terminalTaskCount = new AtomicInteger(0);
        this.finalized = new AtomicBoolean(false);
        this.cancelRequestedAtNanos = new AtomicLong(0L);
        this.cancelAcknowledgedAtNanos = new AtomicLong(0L);
        this.cancelAckRecorded = new AtomicBoolean(false);
        this.foreignTokenWarned = new AtomicBoolean(false);
        this.abandonInterruptAtNanos = 0L;
    }

    // GETTERS & SETTERS
    public String getWorkloadId() { return this.workloadId; }
    public WorkloadRun getRun() { return this.run; }
    public LifecycleControllerInt getLifecycle() { return this.lifecycle; }
    public LxCancellationTokenInt getWorkloadToken() { return this.workloadToken; }
    public LxWorkloadContextInt getContext() { return this.context; }
    public CountDownLatch getCompletionLatch() { return this.completionLatch; }
    public AtomicInteger getTerminalTaskCount() { return this.terminalTaskCount; }
    public AtomicBoolean getFinalized() { return this.finalized; }
    public WorkloadRunResult getWorkloadResult() { return this.workloadResult; }
    public void setWorkloadResult(WorkloadRunResult workloadResult) { this.workloadResult = workloadResult; }
    public long getCancelRequestedAtNanos() { return this.cancelRequestedAtNanos.get(); }
    public long getCancelAcknowledgedAtNanos() { return this.cancelAcknowledgedAtNanos.get(); }
    public long getAbandonInterruptAtNanos() { return this.abandonInterruptAtNanos; }

    // OTHER
    // first-write-wins stamp of the first cooperative cancellation request
    // on this run — the abandon watchdog measures the unresponsiveness
    // window from it; later cancel requests never move the deadline
    public void markCancellationRequested() {
        long nowNanos = System.nanoTime();

        while (true) {
            if (this.cancelRequestedAtNanos.get() != 0L)
                return;

            if (this.cancelRequestedAtNanos.compareAndSet(0L, nowNanos))
                return;
        }
    }

    // b-06 — first-write-wins stamp of the first ENGINE-observed
    // cancellation on this run (driven by the workload token's
    // once-only observation callback); a value <= 0 is ignored so a
    // malformed callback can never stamp a bogus acknowledgement
    public void markCancellationAcknowledged(
        long acknowledgedAtNanos
    ) {
        if (acknowledgedAtNanos <= 0L)
            return;

        while (true) {
            if (this.cancelAcknowledgedAtNanos.get() != 0L)
                return;

            if (this.cancelAcknowledgedAtNanos.compareAndSet(0L, acknowledgedAtNanos))
                return;
        }
    }

    // b-06 — once-only guard for the acknowledgement side effects
    // (STOP_REQUESTED -> STOPPING transition + controller observation
    // record): returns true for exactly one caller so a cancel racing
    // the first checkpoint can never double-drive the lifecycle hop
    public boolean tryRecordCancelAcknowledgement() {
        return this.cancelAckRecorded.compareAndSet(false, true);
    }

    // b-06 — once-only guard for the foreign-token escalation-degraded
    // WARNING + metric emission at abandon-escalation time
    public boolean tryMarkForeignTokenWarned() {
        return this.foreignTokenWarned.compareAndSet(false, true);
    }

    // first-write-wins stamp of the watchdog's interrupt escalation — a
    // second poll must never restart the post-escalation grace window
    public void markAbandonInterruptSent() {
        if (this.abandonInterruptAtNanos == 0L)
            this.abandonInterruptAtNanos = System.nanoTime();
    }

    public void registerTaskRun(
        TaskRun taskRun,
        LifecycleControllerInt taskLifecycle,
        LxProgressSessionInt taskProgress
    ) {
        if (taskRun == null)
            return;

        this.taskRunsById.put(taskRun.getTaskRunId(), taskRun);

        if (taskLifecycle != null)
            this.taskLifecycles.put(taskRun.getTaskRunId(), taskLifecycle);

        if (taskProgress != null)
            this.taskProgressSessions.put(taskRun.getTaskRunId(), taskProgress);
    }

    public TaskRun fetchTaskRun(
        String taskRunId
    ) {
        return this.taskRunsById.get(taskRunId);
    }

    public LifecycleControllerInt fetchTaskLifecycle(
        String taskRunId
    ) {
        return this.taskLifecycles.get(taskRunId);
    }

    public LxProgressSessionInt fetchTaskProgress(
        String taskRunId
    ) {
        return this.taskProgressSessions.get(taskRunId);
    }
}
