package io.github.dp3510.core.interfaces.configuration;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.BatchDistributionMode;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Batch generation &amp; distribution aspect of an
 * {@link LxExecutionConfigurationInt}. Part of the immutable configuration
 * snapshot hierarchy: task &gt; workload &gt; core defaults &gt; global
 * constraints.
 *
 * @since 2.0.0-beta
 */
public interface LxBatchConfigurationInt {

    /**
     * @return the requested batch size; {@code 0} means unbounded/adaptive
     */
    public int getBatchSize();

    /**
     * @return the maximum number of batches processed per cycle;
     *         {@code 0} means no per-cycle cap
     */
    public int getMaxBatchesPerCycle();

    /**
     * @return the {@link BatchDistributionMode} used to spread batches
     *         across workers
     */
    public BatchDistributionMode getBatchDistributionMode();

    /**
     * @return {@code true} when in-flight batches may be redistributed
     *         between workers during a cycle
     */
    public boolean isDynamicRebalanceEnabled();

    /**
     * Validates this aspect. Validators log their own concrete failure
     * through {@link ProcessingResult} and then return {@code false}.
     *
     * @return {@code true} when the aspect values are valid
     */
    public ProcessingResult<Boolean> validate();
}
