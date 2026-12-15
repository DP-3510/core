package io.github.dp3510.core.execution.spi;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// engine SPI — batch distribution (which worker gets which batch);
// implemented by built-in strategy modules only, consumed by the
// BATCH_DISTRIBUTION execution strategy. Work-conserving contract: batches are
// handed to whichever worker asks next; the producer calls finish() when no
// more batches will be offered, workers drain the remaining batches and only
// then observe the terminal error from takeBatch
public interface BatchDistributorInt {

    // producer side — offers one opaque batch; returns error once finish()
    // was called or the distributor is closed
    public ProcessingResult<Boolean> offerBatch(
        Object batch
    );

    // worker side — returns the next batch, waiting up to timeoutMillis;
    // returns error when finish() was called AND all offered batches were
    // taken (drained)
    public ProcessingResult<Object> takeBatch(
        long timeoutMillis
    );

    // producer signals that no more batches will be offered; idempotent
    public ProcessingResult<Boolean> finish();
}
