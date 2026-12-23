package io.github.dp3510.core.execution;
// java
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
// own
import io.github.dp3510.core.execution.models.ExecutionStrategyType;
import io.github.dp3510.core.execution.models.ExecutionTask;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.execution.spi.BatchDistributorInt;
import io.github.dp3510.core.execution.spi.ExecutionStrategyInt;
import io.github.dp3510.core.execution.spi.WorkerPoolInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// BATCH_DISTRIBUTION execution strategy (sections/04 §4.6) — spreads the
// workload run's task runs over workers dynamically: every task run is
// submitted as its own ExecutionTask so whichever worker frees first takes
// the next queued unit (work-conserving). Suits heterogeneous/streaming
// workloads; batch size + isDynamicRebalanceEnabled come from the resolved
// BatchConfiguration on the task profiles. Also owns the built-in
// BatchDistributorInt implementation (createBatchDistributor) that the
// per-task batch pipeline (LxBatchGeneratorInt -> distributor -> workers)
// binds to when the data/batch engine steps land
public class BatchDistributionStrategyModule implements ExecutionStrategyInt {

    // VARIABLES
    // batch-distributor residency bound (audit H3): the hand-off queue is
    // capped so a fast LxBatchGeneratorInt producer can never grow the
    // backlog to O(dataset). The bounds are formalized on ExecutionModule
    // (EXECUTION_MODULE_BATCH_QUEUE_CAPACITY default 1024 queued batches,
    // EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS default 30000 ms; <= 0
    // blocks until space frees, still memory-bounded) and parsed once at
    // bootstrap by ExecutionModuleBuilder from the env names below —
    // the distributor resolves the latched module lazily per run with
    // absent-module defaults, never a live env read. Overflow policy:
    // block-with-timeout — a full queue makes the producer wait for a
    // worker instead of failing the run or dropping data; on timeout
    // offerBatch fails fast so the producer can abort/retry explicitly.
    // The env-name constants stay public for consumers that document or
    // preset the variables; the DEFAULT_* constants mirror the
    // ExecutionModule no-arg defaults.
    public static final String ENV_BATCH_QUEUE_CAPACITY = "EXECUTION_MODULE_BATCH_QUEUE_CAPACITY";
    public static final String ENV_BATCH_OFFER_TIMEOUT_MS = "EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS";
    public static final int DEFAULT_BATCH_QUEUE_CAPACITY = 1024;
    public static final long DEFAULT_BATCH_OFFER_TIMEOUT_MS = 30000L;

    private final WorkerPoolInt workerPool;

    // CONSTRUCTORS
    public BatchDistributionStrategyModule(
        WorkerPoolInt workerPool
    ) {
        this.workerPool = workerPool;
    }

    // GETTERS & SETTERS
    @Override
    public ExecutionStrategyType getType() {
        return ExecutionStrategyType.BATCH_DISTRIBUTION;
    }

    // OTHER
    // factory for the per-run work-conserving batch distributor; the
    // distributor is stateful per run so a fresh instance is created per
    // workload execution, never shared across runs
    public BatchDistributorInt createBatchDistributor() {
        try {
            ExecutionModule executionModule = resolveExecutionModule();

            return createBatchDistributor(
                executionModule.EXECUTION_MODULE_BATCH_QUEUE_CAPACITY,
                executionModule.EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS
            );
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while creating batch distributor.", e);
            return null;
        }
    }

    // explicit-bound seam for tests and embedded consumers; the public
    // no-arg path resolves the bounds from the registered ExecutionModule
    BatchDistributorInt createBatchDistributor(
        int queueCapacity,
        long offerTimeoutMillis
    ) {
        try {
            return new WorkloadBatchDistributor(queueCapacity, offerTimeoutMillis);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while creating batch distributor.", e);
            return null;
        }
    }

    @Override
    public ProcessingResult<Boolean> executeWorkload(
        WorkloadRun run,
        LxWorkloadContextInt workloadContext
    ) {
        try {
            if (run == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [run] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot execute workload, validations are not passed.");
            }

            if (workloadContext == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [workloadContext] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot execute workload, validations are not passed.");
            }

            if (this.workerPool == null) {
                ProcessingResult.error(LogStatus.ERROR, "Worker pool is not set.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot execute workload, validations are not passed.");
            }

            List<TaskRun> taskRuns = run.getTaskRuns();

            if (taskRuns.isEmpty()) {
                ProcessingResult.success(LogStatus.INFO, "Workload run [" + run.getRunId() + "] has no task runs to execute.", true);
                return ProcessingResult.success(true);
            }

            // shared run-level pending-slot counter (AUD-001, D-EXE-3):
            // replaces the old per-dispatcher remainingTaskRuns counter;
            // tryArm is the direct-use fallback — a no-op when the
            // execution manager already armed the counter to the built
            // task-run count
            final AtomicInteger pendingTaskCount = run.getPendingTaskCount();

            run.tryArmPendingTaskCount(taskRuns.size());

            boolean allAccepted = true;

            for (int i = 0; i < taskRuns.size(); i++) {
                final TaskRun taskRun = taskRuns.get(i);

                if (taskRun == null) {
                    ProcessingResult.error(LogStatus.ERROR, "Task run at index [" + i + "] is null.");
                    // null slot still consumes a counter slot so the
                    // workload-finished event cannot be lost
                    TaskRunExecutionSupport.completeTaskRunSlot(run, pendingTaskCount);
                    allAccepted = false;
                    continue;
                }

                ExecutionTask executionTask = new ExecutionTask(
                    run.getRunId(),
                    "batch-task-" + taskRun.getTaskRunId(),
                    new Runnable() {
                        @Override
                        public void run() {
                            TaskRunExecutionSupport.runTaskRunAndNotify(taskRun, pendingTaskCount);
                        }
                    }
                );

                // dispatch-state marks (AUD-001, D-EXE-1): submission start
                // before the submit call, ACCEPTED as the next
                // non-throwing statement after a successful submit (the
                // defined acceptance linearization point), REJECTED plus a
                // synthesized terminal FAILED on pool rejection
                taskRun.tryMarkSubmissionStarted();

                ProcessingResult<Boolean> submitResult = this.workerPool.submit(executionTask);

                if (!submitResult.getSuccess()) {
                    ProcessingResult.error(LogStatus.ERROR, "Worker pool rejected task run [" + taskRun.getTaskRunId() + "] during batch distribution.");
                    taskRun.tryMarkDispatchRejected();
                    // rejected dispatch — synthesize the terminal FAILED
                    // notification for this slot
                    TaskRunExecutionSupport.failTaskRunDispatch(taskRun, pendingTaskCount);
                    allAccepted = false;
                }
                else
                    taskRun.tryMarkDispatchAccepted();
            }

            if (!allAccepted)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot execute workload, worker pool rejected part of the dispatch.");

            return ProcessingResult.success(LogStatus.INFO, "Dispatched [" + taskRuns.size() + "] task runs for dynamic batch distribution on workload run [" + run.getRunId() + "].", true);
        }
        catch (Exception e) {
            // mid-dispatch exception escape (AUD-001, D-EXE-4): reconcile
            // every provably undispatched slot through the shared pending
            // counter — ACCEPTED slots are skipped, so live work is never
            // falsified by the dispatch-error path
            TaskRunExecutionSupport.reconcileUndispatchedTaskRuns(
                run,
                run == null ? null : run.getTaskRuns(),
                run == null ? null : run.getPendingTaskCount(),
                "Workload dispatch failed during batch distribution."
            );

            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while executing workload.", e);
        }
    }

    // work-conserving BatchDistributorInt implementation — bounded
    // LinkedBlockingQueue hand-off (capacity + offer timeout resolved
    // from the ExecutionModule batch bounds, see the class comment for
    // the declared overflow policy); finish() is idempotent, takeBatch
    // drains
    // remaining batches after finish and only then reports the terminal
    // drained error; a take that times out while the distributor is still
    // open reports a timeout error so the caller can re-check cancellation
    private static final class WorkloadBatchDistributor implements BatchDistributorInt {

        // VARIABLES
        private final BlockingQueue<Object> batches;
        private final long offerTimeoutMillis;
        private final AtomicBoolean finished;
        private final AtomicInteger offeredCount;
        private final AtomicInteger takenCount;

        // CONSTRUCTORS
        private WorkloadBatchDistributor(
            int queueCapacity,
            long offerTimeoutMillis
        ) {
            this.batches = new LinkedBlockingQueue<>(Math.max(1, queueCapacity));
            this.offerTimeoutMillis = offerTimeoutMillis;
            this.finished = new AtomicBoolean(false);
            this.offeredCount = new AtomicInteger(0);
            this.takenCount = new AtomicInteger(0);
        }

        // WRITE
        @Override
        public ProcessingResult<Boolean> offerBatch(
            Object batch
        ) {
            try {
                if (batch == null) {
                    ProcessingResult.error(LogStatus.ERROR, "Variable [batch] is null.");
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot offer batch, validations are not passed.");
                }

                if (this.finished.get())
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot offer batch, the distributor is finished.");

                // declared overflow policy — block-with-timeout: the
                // producer waits for a worker to free queue space instead
                // of growing RAM without bound; offerTimeoutMillis <= 0
                // blocks until space frees (still queue-bounded), a
                // positive timeout fails fast on expiry, and an interrupt
                // restores the flag and reports an error
                boolean accepted;
                if (this.offerTimeoutMillis > 0)
                    accepted = this.batches.offer(batch, this.offerTimeoutMillis, TimeUnit.MILLISECONDS);
                else {
                    this.batches.put(batch);
                    accepted = true;
                }

                if (!accepted)
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot offer batch, the batch queue stayed full for [" + this.offerTimeoutMillis + "] ms; workers are not draining fast enough.");

                this.offeredCount.incrementAndGet();

                return ProcessingResult.success(true);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return ProcessingResult.error(LogStatus.WARNING, "Batch offer was interrupted while waiting for queue space.", e);
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while offering batch.", e);
            }
        }

        @Override
        public ProcessingResult<Object> takeBatch(
            long timeoutMillis
        ) {
            try {
                if (timeoutMillis < 0) {
                    ProcessingResult.error(LogStatus.ERROR, "Variable [timeoutMillis] is negative.");
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot take batch, validations are not passed.");
                }

                Object batch;

                if (timeoutMillis == 0)
                    batch = this.batches.poll();
                else {
                    try {
                        batch = this.batches.poll(timeoutMillis, TimeUnit.MILLISECONDS);
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return ProcessingResult.error(LogStatus.WARNING, "Batch take was interrupted.", e);
                    }
                }

                if (batch != null) {
                    this.takenCount.incrementAndGet();
                    return ProcessingResult.success(batch);
                }

                if (this.finished.get() && this.offeredCount.get() == this.takenCount.get())
                    return ProcessingResult.error(LogStatus.WARNING, "Batch distributor is finished and drained.");

                return ProcessingResult.error(LogStatus.WARNING, "Batch take timed out.");
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while taking batch.", e);
            }
        }

        @Override
        public ProcessingResult<Boolean> finish() {
            try {
                this.finished.set(true);
                return ProcessingResult.success(true);
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while finishing batch distributor.", e);
            }
        }
    }

    // TOOLS — lazy ExecutionModule resolution per distributor creation
    // (same absent-module-defaults pattern as ExecutionWorkerPoolModule):
    // the registered module wins, an absent registry entry or a failed
    // lookup falls back to a fresh default instance so distributor
    // creation can never fail on configuration alone
    private static ExecutionModule resolveExecutionModule() {
        try {
            ExecutionModule registered = ModuleManager.getExecutionModule();

            if (registered != null)
                return registered;

            return new ExecutionModule();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the execution module for batch distribution; using defaults.", e);
            return new ExecutionModule();
        }
    }
}
