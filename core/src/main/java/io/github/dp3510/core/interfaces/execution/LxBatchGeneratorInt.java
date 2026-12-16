package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Consumer-facing batch generation role — pulls the next batch out of a
 * strategy-produced {@link LxDataHandleInt}; the engine treats each batch
 * as an opaque {@code Object} and hands distribution to the execution
 * strategy.
 *
 * <p><b>Reserved consumer-facing role contract.</b> The engine does not
 * call {@code hasNextBatch}/{@code fetchNextBatch} itself — the owning
 * task implements this role and invokes the methods from inside its own
 * cycle/task processing (see the batched-workload example). The interface
 * is kept stable so consumers can structure batch pull polymorphically
 * and so a future engine revision can drive batch generation natively
 * without breaking implementors.
 *
 * @since 2.0.0-beta
 */
public interface LxBatchGeneratorInt {

    /**
     * @param data the data handle produced by the data strategy
     * @param context the task-scoped execution context
     * @return {@code true} when at least one more batch is available
     */
    public ProcessingResult<Boolean> hasNextBatch(
        LxDataHandleInt data,
        LxExecutionContextInt context
    );

    /**
     * @param data the data handle produced by the data strategy
     * @param context the task-scoped execution context
     * @return the next opaque batch, or an error
     *         {@link ProcessingResult} when exhausted or on failure
     */
    public ProcessingResult<Object> fetchNextBatch(
        LxDataHandleInt data,
        LxExecutionContextInt context
    );
}
