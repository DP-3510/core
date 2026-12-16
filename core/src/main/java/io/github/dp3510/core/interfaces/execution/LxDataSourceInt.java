package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// consumer-implemented role interface for the actual dataset; the engine
// treats the loaded data as an opaque Object — consumers cast it back inside
// their own processor
public interface LxDataSourceInt {

    public String getSourceId();

    // raw dataset object (type is the consumer's; engine treats it as opaque)
    public ProcessingResult<Object> load();

    // for COPY_PER_TASK — produces this task's own copy of the source data
    public ProcessingResult<Object> copyData(
        Object source
    );

    // for RELOAD_PER_TASK — implementations may delegate to load()
    public ProcessingResult<Object> reload();

    public ProcessingResult<Boolean> validateSource(
        Object data
    );
}
