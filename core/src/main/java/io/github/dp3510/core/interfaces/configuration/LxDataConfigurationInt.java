package io.github.dp3510.core.interfaces.configuration;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.DataStrategyType;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.interfaces.execution.LxDataSourceInt;

/**
 * Dataset + strategy + reload aspect of an
 * {@link LxExecutionConfigurationInt}.
 *
 * @since 2.0.0-beta
 */
public interface LxDataConfigurationInt {

    /**
     * @return the {@link DataStrategyType} controlling how the dataset is
     *         produced and consumed
     */
    public DataStrategyType getDataStrategy();

    /**
     * @return the identifier of the data source; used to resolve the
     *         consumer-implemented {@link LxDataSourceInt}
     */
    public String getSourceId();

    /**
     * @return the {@link LxDataSourceInt} instance, or {@code null} when
     *         only the source id is set
     */
    public LxDataSourceInt getSource();

    /**
     * @return {@code true} when the dataset is reloaded for every task
     */
    public boolean isReloadPerTask();

    /**
     * @return {@code true} when the dataset is reloaded for every cycle
     */
    public boolean isReloadPerCycle();

    /**
     * @return {@code true} when loaded data may be reused across tasks
     */
    public boolean isDataReusedAcrossTasks();

    /**
     * Validates this aspect. Validators log their own concrete failure
     * through {@link ProcessingResult} and then return {@code false}.
     *
     * @return {@code true} when the aspect values are valid
     */
    public ProcessingResult<Boolean> validate();
}
