package io.github.dp3510.core.interfaces.configuration;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Memory/CPU/resource budgets aspect of an
 * {@link LxExecutionConfigurationInt}. Budgets are advisory to the perf
 * module; core enforces only the hard safety ceilings from the global
 * execution module.
 *
 * @since 2.0.0-beta
 */
public interface LxResourceConfigurationInt {

    /**
     * @return the maximum heap share in percent
     */
    public int getMaxHeapPercent();

    /**
     * @return the maximum direct-memory budget in megabytes;
     *         {@code 0} means no explicit direct-memory budget
     */
    public long getMaxDirectMemoryMb();

    /**
     * @return the desired CPU share as an advisory {@code 0..1} hint;
     *         {@code 0} means no preference
     */
    public double getCpuShare();

    /**
     * @return {@code true} when GC pressure may trigger adaptive
     *         throttling of the workload
     */
    public boolean isGcPressureAdaptive();

    /**
     * Validates this aspect. Validators log their own concrete failure
     * through {@link ProcessingResult} and then return {@code false}.
     *
     * @return {@code true} when the aspect values are valid
     */
    public ProcessingResult<Boolean> validate();
}
