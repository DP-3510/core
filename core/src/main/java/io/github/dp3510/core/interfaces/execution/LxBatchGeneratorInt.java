package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// consumer-facing batch generation role — pulls the next batch out of a
// strategy-produced data handle; the engine treats each batch as an opaque
// Object and hands distribution to the execution strategy
public interface LxBatchGeneratorInt {

    public ProcessingResult<Boolean> hasNextBatch(
        LxDataHandleInt data,
        LxExecutionContextInt context
    );

    // returns the next opaque batch, or an error result when exhausted
    public ProcessingResult<Object> fetchNextBatch(
        LxDataHandleInt data,
        LxExecutionContextInt context
    );
}
