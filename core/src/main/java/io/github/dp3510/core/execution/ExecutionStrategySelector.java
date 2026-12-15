package io.github.dp3510.core.execution;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.DataStrategyType;
import io.github.dp3510.core.execution.models.ExecutionStrategyType;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// deterministic execution-strategy selection rule (sections/04 §4.6),
// consumed by the profile resolver (EXE-05): PARTITIONING only when the
// task config explicitly requests it AND the effective data strategy
// supports partitioning (SHARED_READ_ONLY, COPY_PER_TASK); an unsupported
// explicit request is downgraded with a WARNING (never silent) — otherwise
// BATCH_DISTRIBUTION when maxParallelTasks > 1, else the implicit
// SEQUENTIAL_SINGLE fallback. Pure function of its inputs — no
// ModuleManager reads, no mutable state
public final class ExecutionStrategySelector {

    // CONSTRUCTORS
    private ExecutionStrategySelector(

    ) {
    }

    // OTHER
    public static boolean supportsPartitioning(
        DataStrategyType dataStrategy
    ) {
        try {
            return dataStrategy == DataStrategyType.SHARED_READ_ONLY
                || dataStrategy == DataStrategyType.COPY_PER_TASK;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking partitioning support.", e);
            return false;
        }
    }

    public static ExecutionStrategyType selectStrategy(
        ExecutionStrategyType requested,
        DataStrategyType dataStrategy,
        int maxParallelTasks
    ) {
        try {
            if (requested == ExecutionStrategyType.PARTITIONING) {
                if (supportsPartitioning(dataStrategy))
                    return ExecutionStrategyType.PARTITIONING;

                ProcessingResult.error(LogStatus.WARNING, "Execution strategy [PARTITIONING] was requested but data strategy [" + dataStrategy + "] does not support partitioning; falling back.");
            }

            if (maxParallelTasks > 1)
                return ExecutionStrategyType.BATCH_DISTRIBUTION;

            return ExecutionStrategyType.SEQUENTIAL_SINGLE;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while selecting execution strategy.", e);
            return ExecutionStrategyType.SEQUENTIAL_SINGLE;
        }
    }
}
