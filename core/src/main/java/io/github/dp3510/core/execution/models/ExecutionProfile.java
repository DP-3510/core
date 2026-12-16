package io.github.dp3510.core.execution.models;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.execution.LxCycleTerminationConditionInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionProfileInt;

/**
 * Immutable resolved execution profile for one {@code (workload, task)}
 * pair — produced once per task per run by the configuration resolver
 * ({@code ConfigurationResolverInt}); same inputs always produce an
 * equal profile (determinism requirement).
 *
 * <p>This is the engine-side implementation of the consumer-facing read
 * contract {@link LxExecutionProfileInt}; all values are post-clamp
 * resolutions of the task/workload/global configuration hierarchy.
 *
 * @since 2.0.0-beta
 */
public final class ExecutionProfile implements LxExecutionProfileInt {

    // VARIABLES
    private final int effectiveMaxConcurrency;
    private final int maxParallelTasks;
    private final int maxParallelSubtasks;
    private final int preferredWorkerCount;
    private final int resolvedWorkerCount;
    private final DataStrategyType effectiveDataStrategy;
    private final String dataSourceId;
    private final boolean reloadPerTask;
    private final boolean reloadPerCycle;
    private final boolean dataReusedAcrossTasks;
    private final long maxCycles;
    private final long cycleIntervalMillis;
    private final long maxDurationMillis;
    private final LxCycleTerminationConditionInt terminationCondition;
    private final int batchSize;
    private final int maxBatchesPerCycle;
    private final BatchDistributionMode batchDistributionMode;
    private final boolean dynamicRebalanceEnabled;
    private final TaskSchedulingMode effectiveSchedulingMode;
    private final ExecutionStrategyType executionStrategy;
    private final int maxHeapPercent;
    private final long maxDirectMemoryMb;
    private final double cpuShare;
    private final boolean gcPressureAdaptive;
    private final long checkpointIntervalMillis;
    private final boolean cancellationEnabled;
    private final long shutdownTimeoutMillis;

    // CONSTRUCTORS
    public ExecutionProfile(
        int effectiveMaxConcurrency,
        int maxParallelTasks,
        int maxParallelSubtasks,
        int preferredWorkerCount,
        int resolvedWorkerCount,
        DataStrategyType effectiveDataStrategy,
        String dataSourceId,
        boolean reloadPerTask,
        boolean reloadPerCycle,
        boolean dataReusedAcrossTasks,
        long maxCycles,
        long cycleIntervalMillis,
        long maxDurationMillis,
        LxCycleTerminationConditionInt terminationCondition,
        int batchSize,
        int maxBatchesPerCycle,
        BatchDistributionMode batchDistributionMode,
        boolean dynamicRebalanceEnabled,
        TaskSchedulingMode effectiveSchedulingMode,
        ExecutionStrategyType executionStrategy,
        int maxHeapPercent,
        long maxDirectMemoryMb,
        double cpuShare,
        boolean gcPressureAdaptive,
        long checkpointIntervalMillis,
        boolean cancellationEnabled,
        long shutdownTimeoutMillis
    ) {
        this.effectiveMaxConcurrency = effectiveMaxConcurrency;
        this.maxParallelTasks = maxParallelTasks;
        this.maxParallelSubtasks = maxParallelSubtasks;
        this.preferredWorkerCount = preferredWorkerCount;
        this.resolvedWorkerCount = resolvedWorkerCount;
        this.effectiveDataStrategy = effectiveDataStrategy;
        this.dataSourceId = dataSourceId;
        this.reloadPerTask = reloadPerTask;
        this.reloadPerCycle = reloadPerCycle;
        this.dataReusedAcrossTasks = dataReusedAcrossTasks;
        this.maxCycles = maxCycles;
        this.cycleIntervalMillis = cycleIntervalMillis;
        this.maxDurationMillis = maxDurationMillis;
        this.terminationCondition = terminationCondition;
        this.batchSize = batchSize;
        this.maxBatchesPerCycle = maxBatchesPerCycle;
        this.batchDistributionMode = batchDistributionMode;
        this.dynamicRebalanceEnabled = dynamicRebalanceEnabled;
        this.effectiveSchedulingMode = effectiveSchedulingMode;
        this.executionStrategy = executionStrategy;
        this.maxHeapPercent = maxHeapPercent;
        this.maxDirectMemoryMb = maxDirectMemoryMb;
        this.cpuShare = cpuShare;
        this.gcPressureAdaptive = gcPressureAdaptive;
        this.checkpointIntervalMillis = checkpointIntervalMillis;
        this.cancellationEnabled = cancellationEnabled;
        this.shutdownTimeoutMillis = shutdownTimeoutMillis;
    }

    // GETTERS & SETTERS
    public int getEffectiveMaxConcurrency() { return this.effectiveMaxConcurrency; }
    public int getMaxParallelTasks() { return this.maxParallelTasks; }
    public int getMaxParallelSubtasks() { return this.maxParallelSubtasks; }
    public int getPreferredWorkerCount() { return this.preferredWorkerCount; }
    public int getResolvedWorkerCount() { return this.resolvedWorkerCount; }
    public DataStrategyType getEffectiveDataStrategy() { return this.effectiveDataStrategy; }
    public String getDataSourceId() { return this.dataSourceId; }
    public boolean isReloadPerTask() { return this.reloadPerTask; }
    public boolean isReloadPerCycle() { return this.reloadPerCycle; }
    public boolean isDataReusedAcrossTasks() { return this.dataReusedAcrossTasks; }
    public long getMaxCycles() { return this.maxCycles; }
    public long getCycleIntervalMillis() { return this.cycleIntervalMillis; }
    public long getMaxDurationMillis() { return this.maxDurationMillis; }
    public LxCycleTerminationConditionInt getTerminationCondition() { return this.terminationCondition; }
    public int getBatchSize() { return this.batchSize; }
    public int getMaxBatchesPerCycle() { return this.maxBatchesPerCycle; }
    public BatchDistributionMode getBatchDistributionMode() { return this.batchDistributionMode; }
    public boolean isDynamicRebalanceEnabled() { return this.dynamicRebalanceEnabled; }
    public TaskSchedulingMode getEffectiveSchedulingMode() { return this.effectiveSchedulingMode; }
    public ExecutionStrategyType getExecutionStrategy() { return this.executionStrategy; }
    public int getMaxHeapPercent() { return this.maxHeapPercent; }
    public long getMaxDirectMemoryMb() { return this.maxDirectMemoryMb; }
    public double getCpuShare() { return this.cpuShare; }
    public boolean isGcPressureAdaptive() { return this.gcPressureAdaptive; }
    public long getCheckpointIntervalMillis() { return this.checkpointIntervalMillis; }
    public boolean isCancellationEnabled() { return this.cancellationEnabled; }
    public long getShutdownTimeoutMillis() { return this.shutdownTimeoutMillis; }

    // OTHER
    // value equality over every resolved field — the §4.8 determinism
    // contract: same resolution inputs must produce equal profiles
    public boolean equals(
        Object other
    ) {
        if (this == other)
            return true;

        if (!(other instanceof ExecutionProfile))
            return false;

        ExecutionProfile that = (ExecutionProfile) other;

        return this.effectiveMaxConcurrency == that.effectiveMaxConcurrency &&
            this.maxParallelTasks == that.maxParallelTasks &&
            this.maxParallelSubtasks == that.maxParallelSubtasks &&
            this.preferredWorkerCount == that.preferredWorkerCount &&
            this.resolvedWorkerCount == that.resolvedWorkerCount &&
            this.effectiveDataStrategy == that.effectiveDataStrategy &&
            (this.dataSourceId == null ? that.dataSourceId == null : this.dataSourceId.equals(that.dataSourceId)) &&
            this.reloadPerTask == that.reloadPerTask &&
            this.reloadPerCycle == that.reloadPerCycle &&
            this.dataReusedAcrossTasks == that.dataReusedAcrossTasks &&
            this.maxCycles == that.maxCycles &&
            this.cycleIntervalMillis == that.cycleIntervalMillis &&
            this.maxDurationMillis == that.maxDurationMillis &&
            (this.terminationCondition == null ? that.terminationCondition == null : this.terminationCondition.equals(that.terminationCondition)) &&
            this.batchSize == that.batchSize &&
            this.maxBatchesPerCycle == that.maxBatchesPerCycle &&
            this.batchDistributionMode == that.batchDistributionMode &&
            this.dynamicRebalanceEnabled == that.dynamicRebalanceEnabled &&
            this.effectiveSchedulingMode == that.effectiveSchedulingMode &&
            this.executionStrategy == that.executionStrategy &&
            this.maxHeapPercent == that.maxHeapPercent &&
            this.maxDirectMemoryMb == that.maxDirectMemoryMb &&
            Double.compare(this.cpuShare, that.cpuShare) == 0 &&
            this.gcPressureAdaptive == that.gcPressureAdaptive &&
            this.checkpointIntervalMillis == that.checkpointIntervalMillis &&
            this.cancellationEnabled == that.cancellationEnabled &&
            this.shutdownTimeoutMillis == that.shutdownTimeoutMillis;
    }

    public int hashCode() {
        int result = 1;

        result = 31 * result + this.effectiveMaxConcurrency;
        result = 31 * result + this.maxParallelTasks;
        result = 31 * result + this.maxParallelSubtasks;
        result = 31 * result + this.preferredWorkerCount;
        result = 31 * result + this.resolvedWorkerCount;
        result = 31 * result + (this.effectiveDataStrategy == null ? 0 : this.effectiveDataStrategy.hashCode());
        result = 31 * result + (this.dataSourceId == null ? 0 : this.dataSourceId.hashCode());
        result = 31 * result + (this.reloadPerTask ? 1 : 0);
        result = 31 * result + (this.reloadPerCycle ? 1 : 0);
        result = 31 * result + (this.dataReusedAcrossTasks ? 1 : 0);
        result = 31 * result + (int) (this.maxCycles ^ (this.maxCycles >>> 32));
        result = 31 * result + (int) (this.cycleIntervalMillis ^ (this.cycleIntervalMillis >>> 32));
        result = 31 * result + (int) (this.maxDurationMillis ^ (this.maxDurationMillis >>> 32));
        result = 31 * result + (this.terminationCondition == null ? 0 : this.terminationCondition.hashCode());
        result = 31 * result + this.batchSize;
        result = 31 * result + this.maxBatchesPerCycle;
        result = 31 * result + (this.batchDistributionMode == null ? 0 : this.batchDistributionMode.hashCode());
        result = 31 * result + (this.dynamicRebalanceEnabled ? 1 : 0);
        result = 31 * result + (this.effectiveSchedulingMode == null ? 0 : this.effectiveSchedulingMode.hashCode());
        result = 31 * result + (this.executionStrategy == null ? 0 : this.executionStrategy.hashCode());
        result = 31 * result + this.maxHeapPercent;
        result = 31 * result + (int) (this.maxDirectMemoryMb ^ (this.maxDirectMemoryMb >>> 32));
        result = 31 * result + Double.hashCode(this.cpuShare);
        result = 31 * result + (this.gcPressureAdaptive ? 1 : 0);
        result = 31 * result + (int) (this.checkpointIntervalMillis ^ (this.checkpointIntervalMillis >>> 32));
        result = 31 * result + (this.cancellationEnabled ? 1 : 0);
        result = 31 * result + (int) (this.shutdownTimeoutMillis ^ (this.shutdownTimeoutMillis >>> 32));

        return result;
    }

    public String toString() {
        StringBuilder sb = new StringBuilder("ExecutionProfile [");

        sb.append("effectiveMaxConcurrency=").append(this.effectiveMaxConcurrency);
        sb.append(", maxParallelTasks=").append(this.maxParallelTasks);
        sb.append(", maxParallelSubtasks=").append(this.maxParallelSubtasks);
        sb.append(", preferredWorkerCount=").append(this.preferredWorkerCount);
        sb.append(", resolvedWorkerCount=").append(this.resolvedWorkerCount);
        sb.append(", effectiveDataStrategy=").append(this.effectiveDataStrategy);
        sb.append(", dataSourceId=").append(this.dataSourceId);
        sb.append(", reloadPerTask=").append(this.reloadPerTask);
        sb.append(", reloadPerCycle=").append(this.reloadPerCycle);
        sb.append(", dataReusedAcrossTasks=").append(this.dataReusedAcrossTasks);
        sb.append(", maxCycles=").append(this.maxCycles);
        sb.append(", cycleIntervalMillis=").append(this.cycleIntervalMillis);
        sb.append(", maxDurationMillis=").append(this.maxDurationMillis);
        sb.append(", terminationCondition=").append(this.terminationCondition);
        sb.append(", batchSize=").append(this.batchSize);
        sb.append(", maxBatchesPerCycle=").append(this.maxBatchesPerCycle);
        sb.append(", batchDistributionMode=").append(this.batchDistributionMode);
        sb.append(", dynamicRebalanceEnabled=").append(this.dynamicRebalanceEnabled);
        sb.append(", effectiveSchedulingMode=").append(this.effectiveSchedulingMode);
        sb.append(", executionStrategy=").append(this.executionStrategy);
        sb.append(", maxHeapPercent=").append(this.maxHeapPercent);
        sb.append(", maxDirectMemoryMb=").append(this.maxDirectMemoryMb);
        sb.append(", cpuShare=").append(this.cpuShare);
        sb.append(", gcPressureAdaptive=").append(this.gcPressureAdaptive);
        sb.append(", checkpointIntervalMillis=").append(this.checkpointIntervalMillis);
        sb.append(", cancellationEnabled=").append(this.cancellationEnabled);
        sb.append(", shutdownTimeoutMillis=").append(this.shutdownTimeoutMillis);
        sb.append(']');

        return sb.toString();
    }
}
