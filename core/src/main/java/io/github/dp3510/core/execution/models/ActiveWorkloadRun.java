package io.github.dp3510.core.execution.models;
// java
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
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

    // OTHER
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
