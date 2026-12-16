package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.DataStrategyType;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.interfaces.configuration.LxDataConfigurationInt;

/**
 * Role interface for dataset preparation strategies. Consumers select a
 * strategy via {@link DataStrategyType} (resolved into
 * {@link LxExecutionProfileInt}) and the engine invokes the scope-correct
 * prepare method.
 *
 * <p><b>Scope rule:</b> {@code SHARED_*} strategies implement
 * {@link #prepareSharedData} (workload scope, once per workload run);
 * {@code COPY_PER_TASK} / {@code RELOAD_PER_TASK} implement
 * {@link #prepareTaskData} (task scope, per task or per cycle when
 * {@code isReloadPerCycle}). A strategy invoked on the wrong scope must
 * return {@link ProcessingResult#error} — never silently share mutable
 * state across the scope boundary.
 *
 * @since 2.0.0-beta
 */
public interface LxDataStrategyInt {

    /**
     * @return the {@link DataStrategyType} this strategy implements
     */
    public DataStrategyType getType();

    /**
     * Shared-scope preparation, invoked once per workload run.
     *
     * @param config the resolved data configuration aspect
     * @param context the workload-scoped execution context
     * @return the prepared {@link LxDataHandleInt}; an error
     *         {@link ProcessingResult} on failure or when invoked on the
     *         wrong scope
     */
    public ProcessingResult<LxDataHandleInt> prepareSharedData(
        LxDataConfigurationInt config,
        LxWorkloadContextInt context
    );

    /**
     * Task-scope preparation, invoked per task (or per cycle when
     * {@code isReloadPerCycle}).
     *
     * @param config the resolved data configuration aspect
     * @param context the task-scoped execution context
     * @return the prepared {@link LxDataHandleInt}; an error
     *         {@link ProcessingResult} on failure or when invoked on the
     *         wrong scope
     */
    public ProcessingResult<LxDataHandleInt> prepareTaskData(
        LxDataConfigurationInt config,
        LxExecutionContextInt context
    );

    /**
     * Cleanup hook, workload scope — always runs during workload
     * finalization, on success AND failure paths.
     *
     * @param data the data handle being released
     * @param context the workload-scoped execution context
     * @return {@code true} when cleanup completed; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<Boolean> releaseData(
        LxDataHandleInt data,
        LxWorkloadContextInt context
    );
}
