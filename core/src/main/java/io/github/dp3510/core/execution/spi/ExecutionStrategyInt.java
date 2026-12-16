package io.github.dp3510.core.execution.spi;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.ExecutionStrategyType;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Engine SPI — orchestrates how a workload run's work is spread over
 * workers (batch distribution vs upfront partitioning, sections/04
 * §4.6); implemented only by built-in strategy modules in
 * {@code execution/}, consumed by the execution scheduler/manager. NOT a
 * consumer contract.
 *
 * <p><b>Async contract:</b> {@link #executeWorkload} returns once work is
 * ACCEPTED for execution, not when it finishes — completion is reported
 * through the {@code LxExecutionListenerInt} callbacks registered on the
 * {@link WorkloadRun}.
 *
 * @since 2.0.0-beta
 */
public interface ExecutionStrategyInt {

    /**
     * @return the {@link ExecutionStrategyType} this strategy implements
     */
    public ExecutionStrategyType getType();

    /**
     * Executes (dispatches) the workload run's work across workers.
     *
     * @param run the workload run to execute
     * @param workloadContext the workload-scoped execution context
     * @return {@code true} when work was accepted; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<Boolean> executeWorkload(
        WorkloadRun run,
        LxWorkloadContextInt workloadContext
    );
}
