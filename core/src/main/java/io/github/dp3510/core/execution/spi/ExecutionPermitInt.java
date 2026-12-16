package io.github.dp3510.core.execution.spi;
// java
// mvn
// own

/**
 * Engine SPI — opaque concurrency permit handle granted by
 * {@link WorkerPoolInt}; carries the permit identity and the
 * owner/concurrency scope it was acquired for. NOT a consumer contract —
 * implementers are built-in engine modules only.
 *
 * @since 2.0.0-beta
 */
public interface ExecutionPermitInt {

    /**
     * @return the unique identifier of this permit
     */
    public String getPermitId();

    /**
     * @return the owner/scope id the permit was acquired for
     */
    public String getOwnerId();

    /**
     * @return the concurrency demand the permit was acquired for
     *         (post-clamp grant)
     */
    public int getMaxConcurrency();
}
