package io.github.dp3510.core.interfaces.configuration;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Composite convenience contract returning all configuration aspects at
 * once. {@link LxWorkloadConfigurationInt} and
 * {@link LxTaskConfigurationInt} extend it.
 *
 * <p>Each aspect getter may return {@code null}; a {@code null} aspect
 * falls through to the next configuration level in the resolution
 * hierarchy (task &gt; workload &gt; core defaults &gt; global
 * constraints). Implementations are immutable snapshots: typed getters
 * only, no setters.
 *
 * @since 2.0.0-beta
 */
public interface LxExecutionConfigurationInt {

    /**
     * @return the batch aspect, or {@code null} to fall through
     */
    public LxBatchConfigurationInt getBatch();

    /**
     * @return the concurrency aspect, or {@code null} to fall through
     */
    public LxConcurrencyConfigurationInt getConcurrency();

    /**
     * @return the data aspect, or {@code null} to fall through
     */
    public LxDataConfigurationInt getData();

    /**
     * @return the cycle aspect, or {@code null} to fall through
     */
    public LxCycleConfigurationInt getCycle();

    /**
     * @return the resource aspect, or {@code null} to fall through
     */
    public LxResourceConfigurationInt getResource();

    /**
     * @return the cancellation aspect, or {@code null} to fall through
     */
    public LxCancellationConfigurationInt getCancellation();

    /**
     * Validates the whole configuration. Validators log their own concrete
     * failure through {@link ProcessingResult} and then return
     * {@code false}.
     *
     * @return {@code true} when all present aspects are valid
     */
    public ProcessingResult<Boolean> validate();
}
