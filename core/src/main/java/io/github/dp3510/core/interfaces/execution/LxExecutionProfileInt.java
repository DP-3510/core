package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.BatchDistributionMode;
import io.github.dp3510.core.execution.models.DataStrategyType;
import io.github.dp3510.core.execution.models.ExecutionStrategyType;
import io.github.dp3510.core.execution.models.TaskSchedulingMode;

// consumer-facing READ contract for the resolved per-task execution profile;
// the engine constructs the immutable ExecutionProfile implementation
// (execution/models) which implements this interface. Getters only — every
// value is the deterministic post-clamp resolution of the task/workload/global
// configuration hierarchy, produced once per task per run.
public interface LxExecutionProfileInt {

// concurrency (resolved)
    public int getEffectiveMaxConcurrency();
    public int getMaxParallelTasks();
    public int getMaxParallelSubtasks();
    public int getPreferredWorkerCount();
    public int getResolvedWorkerCount();

// data (resolved)
    public DataStrategyType getEffectiveDataStrategy();
    public String getDataSourceId();
    public boolean isReloadPerTask();
    public boolean isReloadPerCycle();
    public boolean isDataReusedAcrossTasks();

// cycle (resolved)
    public long getMaxCycles();
    public long getCycleIntervalMillis();
    public long getMaxDurationMillis();
    public LxCycleTerminationConditionInt getTerminationCondition();

// batch (resolved)
    public int getBatchSize();
    public int getMaxBatchesPerCycle();
    public BatchDistributionMode getBatchDistributionMode();
    public boolean isDynamicRebalanceEnabled();

// scheduling (resolved)
    public TaskSchedulingMode getEffectiveSchedulingMode();
    public ExecutionStrategyType getExecutionStrategy();

// resource (resolved, advisory to the perf module)
    public int getMaxHeapPercent();
    public long getMaxDirectMemoryMb();
    public double getCpuShare();
    public boolean isGcPressureAdaptive();

// cancellation (resolved)
    public long getCheckpointIntervalMillis();
    public boolean isCancellationEnabled();
    public long getShutdownTimeoutMillis();
}
