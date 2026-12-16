package io.github.dp3510.core.interfaces.configuration;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.interfaces.execution.LxCycleTerminationConditionInt;

/**
 * Cycle control aspect of an {@link LxExecutionConfigurationInt}: bounds
 * and pacing of execution cycles.
 *
 * @since 2.0.0-beta
 */
public interface LxCycleConfigurationInt {

    /**
     * @return the maximum number of execution cycles;
     *         {@code -1} means unbounded (still capped by the global
     *         {@code EXECUTION_MODULE_MAX_CYCLES} when set)
     */
    public long getMaxCycles();

    /**
     * @return the pause between cycles in milliseconds
     */
    public long getCycleIntervalMillis();

    /**
     * @return the maximum total execution duration in milliseconds;
     *         {@code 0} means unlimited
     */
    public long getMaxDurationMillis();

    /**
     * Consumer/global termination condition role.
     *
     * @return the {@link LxCycleTerminationConditionInt} that ends cycles
     *         early, or {@code null} when none is configured
     */
    public LxCycleTerminationConditionInt getTerminationCondition();

    /**
     * Validates this aspect. Validators log their own concrete failure
     * through {@link ProcessingResult} and then return {@code false}.
     *
     * @return {@code true} when the aspect values are valid
     */
    public ProcessingResult<Boolean> validate();
}
