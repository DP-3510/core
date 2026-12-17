package io.github.dp3510.core.execution;
// java
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
// own
import io.github.dp3510.core.execution.models.ExecutionStrategyType;
import io.github.dp3510.core.execution.models.ExecutionTask;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.execution.spi.DatasetPartitionerInt;
import io.github.dp3510.core.execution.spi.ExecutionStrategyInt;
import io.github.dp3510.core.execution.spi.WorkerPoolInt;
import io.github.dp3510.core.interfaces.configuration.LxConcurrencyConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionProfileInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// PARTITIONING execution strategy (sections/04 §4.6) — chosen explicitly
// via profile, never auto-selected (see ExecutionStrategySelector). The
// workload run's task runs are split upfront into N contiguous groups
// (N = resolved worker count) and each group is pinned to one worker for
// the whole run: deterministic and cache-friendly, but susceptible to
// straggler imbalance. The module also IS the built-in DatasetPartitionerInt
// used to slice opaque datasets (List / array) for the per-task data
// pipeline; partitioning is deterministic for a given (dataset,
// maxPartitions) pair
public class PartitioningStrategyModule implements ExecutionStrategyInt, DatasetPartitionerInt {

    // VARIABLES
    private final WorkerPoolInt workerPool;

    // CONSTRUCTORS
    public PartitioningStrategyModule(
        WorkerPoolInt workerPool
    ) {
        this.workerPool = workerPool;
    }

    // GETTERS & SETTERS
    @Override
    public ExecutionStrategyType getType() {
        return ExecutionStrategyType.PARTITIONING;
    }

    // VALIDATORS
    private boolean validateExecuteArgs(
        WorkloadRun run,
        LxWorkloadContextInt workloadContext
    ) {
        try {
            if (run == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [run] is null.");
                return false;
            }

            if (workloadContext == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [workloadContext] is null.");
                return false;
            }

            if (this.workerPool == null) {
                ProcessingResult.error(LogStatus.ERROR, "Worker pool is not set.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating execute args.", e);
            return false;
        }
    }

    // OTHER
    @Override
    public ProcessingResult<Boolean> executeWorkload(
        WorkloadRun run,
        LxWorkloadContextInt workloadContext
    ) {
        try {
            if (!validateExecuteArgs(run, workloadContext))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot execute workload, validations are not passed.");

            List<TaskRun> taskRuns = run.getTaskRuns();

            if (taskRuns.isEmpty()) {
                ProcessingResult.success(LogStatus.INFO, "Workload run [" + run.getRunId() + "] has no task runs to execute.", true);
                return ProcessingResult.success(true);
            }

            int partitionCount = resolveWorkerCount(taskRuns, workloadContext);

            if (partitionCount < 1)
                partitionCount = 1;

            if (partitionCount > taskRuns.size())
                partitionCount = taskRuns.size();

            // shared run-level pending-slot counter (AUD-001, D-EXE-3):
            // replaces the old per-dispatcher remainingTaskRuns counter;
            // tryArm is the direct-use fallback — a no-op when the
            // execution manager already armed the counter to the built
            // task-run count
            final AtomicInteger pendingTaskCount = run.getPendingTaskCount();

            run.tryArmPendingTaskCount(taskRuns.size());

            boolean allAccepted = true;

            // contiguous declared-order groups; each non-empty group is
            // pinned to one worker for the whole run
            for (int partitionIndex = 0; partitionIndex < partitionCount; partitionIndex++) {
                int groupStart = partitionIndex * taskRuns.size() / partitionCount;
                int groupEnd = (partitionIndex + 1) * taskRuns.size() / partitionCount;

                if (groupStart >= groupEnd)
                    continue;

                final int start = groupStart;
                final int end = groupEnd;

                ExecutionTask executionTask = new ExecutionTask(
                    run.getRunId(),
                    "partition-" + partitionIndex + "-" + run.getRunId(),
                    new Runnable() {
                        @Override
                        public void run() {
                            for (int i = start; i < end; i++) {
                                TaskRun taskRun = taskRuns.get(i);

                                if (taskRun != null)
                                    TaskRunExecutionSupport.runTaskRunAndNotify(taskRun, pendingTaskCount);
                                else
                                    TaskRunExecutionSupport.completeTaskRunSlot(run, pendingTaskCount);
                            }
                        }
                    }
                );

                // dispatch-state marks (AUD-001, D-EXE-1): the whole
                // partition group is marked SUBMISSION_IN_PROGRESS before
                // the submit call, ACCEPTED on success, REJECTED plus a
                // synthesized terminal FAILED per slot on pool rejection
                for (int j = groupStart; j < groupEnd; j++) {
                    TaskRun groupTaskRun = taskRuns.get(j);

                    if (groupTaskRun != null)
                        groupTaskRun.tryMarkSubmissionStarted();
                }

                ProcessingResult<Boolean> submitResult = this.workerPool.submit(executionTask);

                if (!submitResult.getSuccess()) {
                    ProcessingResult.error(LogStatus.ERROR, "Worker pool rejected partition [" + partitionIndex + "] during partitioning execution.");

                    // rejected dispatch — every slot in the group must still
                    // reach a terminal notification exactly once
                    for (int j = groupStart; j < groupEnd; j++) {
                        TaskRun rejectedRun = taskRuns.get(j);

                        if (rejectedRun != null) {
                            rejectedRun.tryMarkDispatchRejected();
                            TaskRunExecutionSupport.failTaskRunDispatch(rejectedRun, pendingTaskCount);
                        }
                        else
                            TaskRunExecutionSupport.completeTaskRunSlot(run, pendingTaskCount);
                    }

                    allAccepted = false;
                }
                else {
                    for (int j = groupStart; j < groupEnd; j++) {
                        TaskRun groupTaskRun = taskRuns.get(j);

                        if (groupTaskRun != null)
                            groupTaskRun.tryMarkDispatchAccepted();
                    }
                }
            }

            if (!allAccepted)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot execute workload, worker pool rejected part of the dispatch.");

            return ProcessingResult.success(LogStatus.INFO, "Dispatched [" + partitionCount + "] pinned partitions for workload run [" + run.getRunId() + "].", true);
        }
        catch (Exception e) {
            // mid-dispatch exception escape (AUD-001, D-EXE-4): reconcile
            // every provably undispatched slot across ALL task runs
            // through the shared pending counter — ACCEPTED slots are
            // skipped, so live work is never falsified by the
            // dispatch-error path
            TaskRunExecutionSupport.reconcileUndispatchedTaskRuns(
                run,
                run == null ? null : run.getTaskRuns(),
                run == null ? null : run.getPendingTaskCount(),
                "Workload dispatch failed during partitioning execution."
            );

            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while executing workload.", e);
        }
    }

    // READ — DatasetPartitionerInt
    @Override
    public ProcessingResult<Integer> resolvePartitionCount(
        Object dataset,
        int maxPartitions
    ) {
        try {
            if (dataset == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [dataset] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot resolve partition count, validations are not passed.");
            }

            if (maxPartitions < 1) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [maxPartitions] must be positive.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot resolve partition count, validations are not passed.");
            }

            int size = datasetSize(dataset);

            if (size < 0)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot resolve partition count, dataset type [" + dataset.getClass().getName() + "] is not partitionable.");

            int partitionCount = Math.min(size, maxPartitions);

            if (partitionCount < 1)
                partitionCount = 1;

            return ProcessingResult.success(partitionCount);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving partition count.", e);
        }
    }

    @Override
    public ProcessingResult<Object> fetchPartition(
        Object dataset,
        int partitionIndex,
        int partitionCount
    ) {
        try {
            if (dataset == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [dataset] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot fetch partition, validations are not passed.");
            }

            if (partitionCount < 1) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [partitionCount] must be positive.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot fetch partition, validations are not passed.");
            }

            if (partitionIndex < 0 || partitionIndex >= partitionCount) {
                ProcessingResult.error(LogStatus.ERROR, "Partition index [" + partitionIndex + "] is out of range [0, " + partitionCount + ").");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot fetch partition, validations are not passed.");
            }

            int size = datasetSize(dataset);

            if (size < 0)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot fetch partition, dataset type [" + dataset.getClass().getName() + "] is not partitionable.");

            // contiguous deterministic split — partition i covers
            // [i*size/count, (i+1)*size/count)
            int start = partitionIndex * size / partitionCount;
            int end = (partitionIndex + 1) * size / partitionCount;

            List<Object> elements = toElementList(dataset);

            if (elements == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot fetch partition, dataset type [" + dataset.getClass().getName() + "] is not partitionable.");

            return ProcessingResult.success(new ArrayList<>(elements.subList(start, end)));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching partition [" + partitionIndex + "].", e);
        }
    }

    // TOOLS
    // N = resolved worker count: max getResolvedWorkerCount() across task
    // profiles, falling back to the workload concurrency preferredWorkerCount;
    // 0 means "no profile/config signal" — caller clamps to [1, taskRuns]
    private int resolveWorkerCount(
        List<TaskRun> taskRuns,
        LxWorkloadContextInt workloadContext
    ) {
        try {
            int workers = 0;

            for (int i = 0; i < taskRuns.size(); i++) {
                TaskRun taskRun = taskRuns.get(i);

                if (taskRun == null)
                    continue;

                LxExecutionProfileInt profile = taskRun.getProfile();

                if (profile != null && profile.getResolvedWorkerCount() > workers)
                    workers = profile.getResolvedWorkerCount();
            }

            if (workers > 0)
                return workers;

            LxWorkloadConfigurationInt configuration = workloadContext.getConfiguration();

            if (configuration != null) {
                LxConcurrencyConfigurationInt concurrency = configuration.getConcurrency();

                if (concurrency != null && concurrency.getPreferredWorkerCount() > 0)
                    return concurrency.getPreferredWorkerCount();
            }

            return 0;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving worker count.", e);
            return 0;
        }
    }

    private int datasetSize(
        Object dataset
    ) {
        try {
            if (dataset instanceof List)
                return ((List<?>) dataset).size();

            if (dataset instanceof Object[])
                return ((Object[]) dataset).length;

            return -1;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while sizing dataset.", e);
            return -1;
        }
    }

    private List<Object> toElementList(
        Object dataset
    ) {
        try {
            if (dataset instanceof List) {
                List<?> source = (List<?>) dataset;
                List<Object> elements = new ArrayList<>(source.size());

                for (int i = 0; i < source.size(); i++)
                    elements.add(source.get(i));

                return elements;
            }

            if (dataset instanceof Object[]) {
                Object[] array = (Object[]) dataset;
                return new ArrayList<>(Arrays.asList(array));
            }

            return null;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while converting dataset to element list.", e);
            return null;
        }
    }
}
