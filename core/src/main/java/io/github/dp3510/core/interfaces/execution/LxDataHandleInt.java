package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// opaque data view produced by a data strategy; consumers read data only
// through it so strategies stay interchangeable
public interface LxDataHandleInt {

    public int getPartitionCount();

    public ProcessingResult<Object> fetchPartition(
        int partitionIndex
    );

    public boolean isReloadRequired();
}
