package io.github.dp3510.core.execution;
// java
import java.util.concurrent.TimeUnit;
// mvn
// core
// sdk
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.TaskRunOutcome;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.execution.models.WorkloadRunResult;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.modules.perf.PerfMetricsFacade;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.debugging.TaskLogFinishStatus;
import io.github.dp3510.core.tools.debugging.TaskLogSessionControllerModule;
import io.github.dp3510.core.tools.debugging.TaskLogTaskContext;

// engine-side emission bridge for per-task observability (sections/11
// §3.2/§5, LOG-06): every TaskRun built by ExecutionManagerModule gets a
// taskStarted bracket at build time — the same point its nested progress
// bar is created — and exactly one taskFinished bracket on the single
// terminal-notification funnel (RunAggregationListener.onTaskRunFinished,
// which covers normal execution, pre-dispatch failures and cancelled
// slots alike). Shutdown stragglers that never reach a listener event are
// closed by ExecutionManagerModule.finalizeStragglerTaskProgressQuietly
// through the same emitTaskFinished entry point with a null outcome
// (INTERRUPTED), so no task file or perf scope is left open.
//
// Three quiet channels per event, all best-effort and exception-isolated:
//   1. TaskLogSessionControllerModule — <slug>.log start/finish markers,
//      one attribution record per terminal task, <slug>.perf.log
//      key=value consumption records; every call no-ops when file logging
//      or FILE_LOGGING_TASK_LOGS_ENABLED is off;
//   2. PerfMetricsFacade (PERF-10 frozen signature) — §2.4 task/workload
//      lifecycle + elements + scope-close hooks on run-scoped keys
//      (ExecutionMetricsRegistryModule.taskScopeKey/workloadScopeKey);
//      an absent perf plane degrades to NullPerfMetrics no-ops.
// Per-item/candle progress stays on LxProgressSessionInt (advanceStep) —
// this class never emits per-item records.
public final class ExecutionTaskLogSupport {

    // VARIABLES
    private static final PerfMetricsFacade PERF_METRICS_FACADE = new PerfMetricsFacade();

    // CONSTRUCTORS
    private ExecutionTaskLogSupport(

    ) {
    }

    // TASK LIFECYCLE — called once per built TaskRun (runWorkload build
    // loop) and once per terminal task outcome
    public static void emitTaskStarted(
        TaskRun taskRun
    ) {
        try {
            // ki-10/D4 shed guard: single volatile read, allocation- and
            // log-free — observability work is skipped once degraded
            if (ModuleManager.isOutOfMemoryDetected())
                return;

            if (taskRun == null)
                return;

            TaskLogTaskContext context = buildTaskLogContext(taskRun);
            String taskSlug = resolveTaskKey(taskRun);
            String perfScopeKey = taskScopeKey(taskRun);

            TaskLogSessionControllerModule taskLogController = fetchActiveTaskLogController();

            if (taskLogController != null) {
                if (context != null)
                    taskLogController.taskStarted(context);

                if (taskSlug != null)
                    recordTaskPerformanceQuietly(taskLogController, taskSlug, "event=task-started " + buildTaskPerfFields(taskRun));
            }

            if (perfScopeKey != null)
                PERF_METRICS_FACADE.recordTaskStarted(perfScopeKey);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while emitting task started observability.", e);
        }
    }

    // outcome == null means the task never reached a terminal listener
    // event (shutdown straggler) — reported as INTERRUPTED
    public static void emitTaskFinished(
        TaskRun taskRun,
        TaskRunOutcome outcome,
        long durationNanos,
        long itemsProcessed,
        String errorMessage
    ) {
        try {
            if (ModuleManager.isOutOfMemoryDetected())
                return;

            if (taskRun == null)
                return;

            // exactly-once finish bracket — a shutdown straggler emitted
            // as INTERRUPTED by force-finalize must not be re-emitted
            // when its daemon thread drains later through the listener
            if (!taskRun.tryClaimObservabilityFinishedEmission())
                return;

            TaskLogFinishStatus finishStatus = toFinishStatus(outcome);
            String outcomeName = outcome == null ? TaskLogFinishStatus.INTERRUPTED.name() : outcome.name();
            TaskLogTaskContext context = buildTaskLogContext(taskRun);
            String taskSlug = resolveTaskKey(taskRun);
            String perfScopeKey = taskScopeKey(taskRun);

            TaskLogSessionControllerModule taskLogController = fetchActiveTaskLogController();

            if (taskLogController != null && context != null)
                taskLogController.taskFinished(context, finishStatus);

            if (taskLogController != null && taskSlug != null) {
                taskLogController.recordTaskLog(taskSlug, toRecordLevel(finishStatus), buildTaskFinishMessage(taskRun, outcomeName, durationNanos, itemsProcessed, errorMessage));
                taskLogController.recordTaskPerformance(taskSlug, "event=task-finished outcome=" + outcomeName + " durationNanos=" + durationNanos + " itemsProcessed=" + itemsProcessed + " " + buildTaskPerfFields(taskRun));
            }

            if (perfScopeKey != null) {
                PERF_METRICS_FACADE.recordTaskFinished(perfScopeKey, outcomeName);
                PERF_METRICS_FACADE.recordElements(perfScopeKey, itemsProcessed);
                PERF_METRICS_FACADE.closeScope(perfScopeKey);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while emitting task finished observability.", e);
        }
    }

    // WORKLOAD LIFECYCLE — facade-only scope events on the workload-run
    // scope key; started is emitted once the cancellation token exists so
    // every run that can reach a terminal notification is paired
    public static void emitWorkloadStarted(
        String workloadRunId
    ) {
        try {
            if (ModuleManager.isOutOfMemoryDetected())
                return;

            if (workloadRunId == null || workloadRunId.isEmpty())
                return;

            PERF_METRICS_FACADE.recordTaskStarted(ExecutionMetricsRegistryModule.workloadScopeKey(workloadRunId));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while emitting workload started observability.", e);
        }
    }

    public static void emitWorkloadFinished(
        WorkloadRunResult result
    ) {
        try {
            if (ModuleManager.isOutOfMemoryDetected())
                return;

            if (result == null || result.getWorkloadRunId() == null || result.getWorkloadRunId().isEmpty() || result.getOutcome() == null)
                return;

            String scopeKey = ExecutionMetricsRegistryModule.workloadScopeKey(result.getWorkloadRunId());

            PERF_METRICS_FACADE.recordTaskFinished(scopeKey, result.getOutcome().name());
            PERF_METRICS_FACADE.recordElements(scopeKey, result.getItemsProcessed());
            PERF_METRICS_FACADE.closeScope(scopeKey);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while emitting workload finished observability.", e);
        }
    }

    // TOOLS
    private static TaskLogSessionControllerModule fetchActiveTaskLogController() {
        try {
            FileLoggingControllerModule fileLoggingController = ModuleManager.getFileLoggingControllerModule();

            if (fileLoggingController == null)
                return null;

            TaskLogSessionControllerModule taskLogController = fileLoggingController.getTaskLogSessionController();

            return taskLogController != null && taskLogController.isActive() ? taskLogController : null;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the task log session controller.", e);
            return null;
        }
    }

    // the caller already resolved an ACTIVE controller — this helper only
    // isolates the perf-record call so a controller-side failure can never
    // break the task-log marker path
    private static void recordTaskPerformanceQuietly(
        TaskLogSessionControllerModule taskLogController,
        String taskSlug,
        String perfRecord
    ) {
        try {
            if (taskLogController == null || taskSlug == null)
                return;

            taskLogController.recordTaskPerformance(taskSlug, perfRecord);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording task performance.", e);
        }
    }

    private static TaskLogTaskContext buildTaskLogContext(
        TaskRun taskRun
    ) {
        try {
            WorkloadRun run = taskRun.getWorkloadRun();
            LxTaskInt task = taskRun.getTask();
            String taskKey = resolveTaskKey(taskRun);

            if (taskKey == null)
                return null;

            String workloadId = run != null && run.getWorkload() != null ? run.getWorkload().getWorkloadId() : null;
            if (workloadId == null || workloadId.isEmpty())
                workloadId = run == null ? null : run.getRunId();

            long startedAtNanos = taskRun.getStartedAtNanos() > 0L ? taskRun.getStartedAtNanos() : taskRun.getCreatedAtNanos();

            return new TaskLogTaskContext(
                taskKey,
                taskKey,
                workloadId,
                taskRun.getTaskIndex(),
                startedAtNanos,
                fetchTaskProgress(taskRun)
            );
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the task log context.", e);
            return null;
        }
    }

    private static LxProgressSessionInt fetchTaskProgress(
        TaskRun taskRun
    ) {
        try {
            if (!(taskRun.getContext() instanceof ExecutionTaskContext))
                return null;

            return ((ExecutionTaskContext) taskRun.getContext()).getTaskProgress();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the task progress session.", e);
            return null;
        }
    }

    private static String resolveTaskKey(
        TaskRun taskRun
    ) {
        try {
            LxTaskInt task = taskRun.getTask();

            if (task != null && task.getTaskId() != null && !task.getTaskId().isEmpty())
                return task.getTaskId();

            return taskRun.getTaskRunId();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the task key.", e);
            return null;
        }
    }

    private static String taskScopeKey(
        TaskRun taskRun
    ) {
        try {
            WorkloadRun run = taskRun.getWorkloadRun();

            if (run == null || run.getRunId() == null || taskRun.getTaskRunId() == null)
                return null;

            return ExecutionMetricsRegistryModule.taskScopeKey(run.getRunId(), taskRun.getTaskRunId());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the task metric scope key.", e);
            return null;
        }
    }

    private static String buildTaskPerfFields(
        TaskRun taskRun
    ) {
        try {
            WorkloadRun run = taskRun.getWorkloadRun();
            LxTaskInt task = taskRun.getTask();
            LxWorkloadInt workload = run == null ? null : run.getWorkload();

            StringBuilder fields = new StringBuilder("taskRunId=").append(taskRun.getTaskRunId());

            if (run != null)
                fields.append(" workloadRunId=").append(run.getRunId());

            if (workload != null && workload.getWorkloadId() != null)
                fields.append(" workloadId=").append(workload.getWorkloadId());

            if (task != null && task.getTaskId() != null)
                fields.append(" taskId=").append(task.getTaskId());

            return fields.toString();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the task perf fields.", e);
            return "taskRunId=" + taskRun.getTaskRunId();
        }
    }

    private static TaskLogFinishStatus toFinishStatus(
        TaskRunOutcome outcome
    ) {
        if (outcome == null)
            return TaskLogFinishStatus.INTERRUPTED;

        switch (outcome) {
            case COMPLETED:  return TaskLogFinishStatus.COMPLETED;
            case FAILED:     return TaskLogFinishStatus.FAILED;
            case CANCELLED:  return TaskLogFinishStatus.CANCELLED;
            default:         return TaskLogFinishStatus.INTERRUPTED;
        }
    }

    private static LogStatus toRecordLevel(
        TaskLogFinishStatus finishStatus
    ) {
        if (finishStatus == TaskLogFinishStatus.FAILED)
            return LogStatus.ERROR;

        if (finishStatus == TaskLogFinishStatus.CANCELLED || finishStatus == TaskLogFinishStatus.INTERRUPTED)
            return LogStatus.WARNING;

        return LogStatus.INFO;
    }

    private static String buildTaskFinishMessage(
        TaskRun taskRun,
        String outcomeName,
        long durationNanos,
        long itemsProcessed,
        String errorMessage
    ) {
        StringBuilder message = new StringBuilder("Task run [");
        message.append(taskRun.getTaskRunId()).append("] finished with outcome [").append(outcomeName).append("] after [");
        message.append(TimeUnit.NANOSECONDS.toMillis(durationNanos)).append("] ms; items processed [").append(itemsProcessed).append("]");

        if (errorMessage != null && !errorMessage.isEmpty())
            message.append("; error [").append(errorMessage).append("]");

        return message.append(".").toString();
    }
}
