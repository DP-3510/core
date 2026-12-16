package io.github.dp3510.core.execution.models;
// java
// mvn
// own
import io.github.dp3510.core.execution.spi.DatasetPartitionerInt;
import io.github.dp3510.core.interfaces.execution.LxDataHandleInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// default LxDataHandleInt produced by the built-in data strategy modules;
// wraps the opaque dataset object (or a partitioned view of it when a
// DatasetPartitionerInt is attached). The mutable flag is informational for
// the engine — SHARED_MUTABLE gating itself is enforced engine-side
public class DataHandle implements LxDataHandleInt {

    // VARIABLES
    private final Object data;
    private final int partitionCount;
    private final DatasetPartitionerInt partitioner;
    private final boolean reloadRequired;
    private final boolean mutable;

    // CONSTRUCTORS
    public DataHandle(
        Object data
    ) {
        this(data, 1, null, false, false);
    }

    public DataHandle(
        Object data,
        boolean mutable
    ) {
        this(data, 1, null, false, mutable);
    }

    public DataHandle(
        Object data,
        int partitionCount,
        DatasetPartitionerInt partitioner,
        boolean reloadRequired,
        boolean mutable
    ) {
        this.data = data;
        this.partitionCount = partitionCount < 1 ? 1 : partitionCount;
        this.partitioner = partitioner;
        this.reloadRequired = reloadRequired;
        this.mutable = mutable;
    }

    // GETTERS & SETTERS
    public Object getData() { return this.data; }

    public DatasetPartitionerInt getPartitioner() { return this.partitioner; }

    public boolean isMutable() { return this.mutable; }

    // VALIDATORS
    private boolean validatePartitionIndex(
        int partitionIndex
    ) {
        try {
            if (partitionIndex < 0 || partitionIndex >= this.partitionCount) {
                ProcessingResult.error(LogStatus.ERROR, "Partition index [" + partitionIndex + "] is out of range [0, " + this.partitionCount + ").");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating partition index.", e);
            return false;
        }
    }

    // READ
    @Override
    public int getPartitionCount() {
        return this.partitionCount;
    }

    @Override
    public ProcessingResult<Object> fetchPartition(
        int partitionIndex
    ) {
        try {
            if (!validatePartitionIndex(partitionIndex))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot fetch partition, validations are not passed.");

            if (this.partitioner != null)
                return this.partitioner.fetchPartition(this.data, partitionIndex, this.partitionCount);

            if (this.partitionCount == 1)
                return ProcessingResult.success(this.data);

            return ProcessingResult.error(LogStatus.ERROR, "Cannot fetch partition [" + partitionIndex + "], no partitioner is attached to the data handle.");
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching partition [" + partitionIndex + "].", e);
        }
    }

    @Override
    public boolean isReloadRequired() {
        return this.reloadRequired;
    }
}
