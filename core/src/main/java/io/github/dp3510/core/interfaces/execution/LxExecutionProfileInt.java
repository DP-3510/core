package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.BatchDistributionMode;
import io.github.dp3510.core.execution.models.DataStrategyType;
import io.github.dp3510.core.execution.models.ExecutionStrategyType;
import io.github.dp3510.core.execution.models.TaskSchedulingMode;

/**
 * Consumer-facing READ contract for the resolved per-task execution
 * profile. The engine constructs the immutable
 * {@code execution/models.ExecutionProfile} implementation which
 * implements this interface.
 *
 * <p>Getters only — every value is the deterministic post-clamp resolution
 * of the task/workload/global configuration hierarchy, produced once per
 * task per run.
 *
 * @since 2.0.0-beta
 */
public interface LxExecutionProfileInt {

    // concurrency (resolved)
    /**
     * @return the effective maximum concurrency for the task run
     */
    public int getEffectiveMaxConcurrency();

    /**
     * @return the resolved maximum number of parallel tasks
     */
    public int getMaxParallelTasks();

    /**
     * @return the resolved maximum number of parallel subtasks
     */
    public int getMaxParallelSubtasks();

    /**
     * @return the preferred worker count hint carried into resolution
     */
    public int getPreferredWorkerCount();

    /**
     * @return the resolved worker count actually used
     */
    public int getResolvedWorkerCount();

    // data (resolved)
    /**
     * @return the effective {@link DataStrategyType} after resolution
     */
    public DataStrategyType getEffectiveDataStrategy();

    /**
     * @return the resolved data source id
     */
    public String getDataSourceId();

    /**
     * @return {@code true} when data is reloaded per task
     */
    public boolean isReloadPerTask();

    /**
     * @return {@code true} when data is reloaded per cycle
     */
    public boolean isReloadPerCycle();

    /**
     * @return {@code true} when loaded data may be reused across tasks
     */
    public boolean isDataReusedAcrossTasks();

    // cycle (resolved)
    /**
     * @return the resolved maximum number of cycles;
     *         {@code -1} means unbounded
     */
    public long getMaxCycles();

    /**
     * @return the resolved interval between cycles in milliseconds
     */
    public long getCycleIntervalMillis();

    /**
     * @return the resolved maximum total duration in milliseconds;
     *         {@code 0} means unlimited
     */
    public long getMaxDurationMillis();

    /**
     * @return the resolved {@link LxCycleTerminationConditionInt}, or
     *         {@code null} when none is configured
     */
    public LxCycleTerminationConditionInt getTerminationCondition();

    // batch (resolved)
    /**
     * @return the resolved batch size; {@code 0} means unbounded/adaptive
     */
    public int getBatchSize();

    /**
     * @return the resolved maximum batches per cycle; {@code 0} means no
     *         per-cycle cap
     */
    public int getMaxBatchesPerCycle();

    /**
     * @return the resolved {@link BatchDistributionMode}
     */
    public BatchDistributionMode getBatchDistributionMode();

    /**
     * @return {@code true} when dynamic batch rebalance is enabled
     */
    public boolean isDynamicRebalanceEnabled();

    // scheduling (resolved)
    /**
     * @return the effective {@link TaskSchedulingMode}
     */
    public TaskSchedulingMode getEffectiveSchedulingMode();

    /**
     * @return the selected {@link ExecutionStrategyType}
     */
    public ExecutionStrategyType getExecutionStrategy();

    // resource (resolved, advisory to the perf module)
    /**
     * @return the resolved maximum heap share in percent
     */
    public int getMaxHeapPercent();

    /**
     * @return the resolved direct-memory budget in megabytes;
     *         {@code 0} means no explicit budget
     */
    public long getMaxDirectMemoryMb();

    /**
     * @return the resolved CPU share advisory hint ({@code 0..1});
     *         {@code 0} means no preference
     */
    public double getCpuShare();

    /**
     * @return {@code true} when GC-pressure-adaptive throttling is enabled
     */
    public boolean isGcPressureAdaptive();

    // cancellation (resolved)
    /**
     * @return the resolved checkpoint interval in milliseconds;
     *         {@code 0} restricts checkpoints to engine-mandated locations
     */
    public long getCheckpointIntervalMillis();

    /**
     * @return {@code true} when cooperative cancellation is enabled
     */
    public boolean isCancellationEnabled();

    /**
     * @return the resolved per-workload drain budget in milliseconds
     */
    public long getShutdownTimeoutMillis();
}
