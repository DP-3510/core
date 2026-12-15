package io.github.dp3510.core.execution.spi;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// engine SPI — dataset partitioning (how the source dataset is sliced);
// implemented by built-in strategy modules only, consumed by the
// PARTITIONING execution strategy. The dataset is the opaque Object produced
// by a data strategy's LxDataHandleInt/fetchPartition; partitioning must be
// deterministic for a given (dataset, maxPartitions) pair
public interface DatasetPartitionerInt {

    // resolves how many partitions the dataset is split into; must return a
    // value in [1, maxPartitions]
    public ProcessingResult<Integer> resolvePartitionCount(
        Object dataset,
        int maxPartitions
    );

    // returns the partition at partitionIndex; valid range is
    // [0, partitionCount) where partitionCount comes from
    // resolvePartitionCount for the same dataset
    public ProcessingResult<Object> fetchPartition(
        Object dataset,
        int partitionIndex,
        int partitionCount
    );
}
