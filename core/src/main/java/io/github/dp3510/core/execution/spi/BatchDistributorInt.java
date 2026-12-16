package io.github.dp3510.core.execution.spi;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Engine SPI — batch distribution (which worker gets which batch);
 * implemented by built-in strategy modules only, consumed by the
 * {@code BATCH_DISTRIBUTION} execution strategy. NOT a consumer contract.
 *
 * <p><b>Work-conserving contract:</b> batches are handed to whichever
 * worker asks next; the producer calls {@link #finish()} when no more
 * batches will be offered, workers drain the remaining batches and only
 * then observe the terminal error from {@link #takeBatch}.
 *
 * @since 2.0.0-beta
 */
public interface BatchDistributorInt {

    /**
     * Producer side — offers one opaque batch.
     *
     * @param batch the opaque batch payload
     * @return {@code true} when accepted; an error {@link ProcessingResult}
     *         once {@link #finish()} was called or the distributor is
     *         closed
     */
    public ProcessingResult<Boolean> offerBatch(
        Object batch
    );

    /**
     * Worker side — returns the next batch, waiting up to
     * {@code timeoutMillis}.
     *
     * @param timeoutMillis maximum wait in milliseconds
     * @return the next batch; an error {@link ProcessingResult} when
     *         {@link #finish()} was called AND all offered batches were
     *         taken (drained), or on timeout with no batch
     */
    public ProcessingResult<Object> takeBatch(
        long timeoutMillis
    );

    /**
     * Producer signals that no more batches will be offered.
     *
     * @return {@code true} when the signal was recorded; idempotent —
     *         repeated calls succeed
     */
    public ProcessingResult<Boolean> finish();
}
