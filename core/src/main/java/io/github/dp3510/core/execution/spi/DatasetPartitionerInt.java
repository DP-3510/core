package io.github.dp3510.core.execution.spi;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Engine SPI — dataset partitioning (how the source dataset is sliced);
 * implemented by built-in strategy modules only, consumed by the
 * {@code PARTITIONING} execution strategy. NOT a consumer contract.
 *
 * <p>The dataset is the opaque {@code Object} produced by a data
 * strategy's {@code LxDataHandleInt}/{@code fetchPartition}; partitioning
 * must be deterministic for a given {@code (dataset, maxPartitions)}
 * pair.
 *
 * @since 2.0.0-beta
 */
public interface DatasetPartitionerInt {

    /**
     * Resolves how many partitions the dataset is split into.
     *
     * @param dataset the opaque dataset object
     * @param maxPartitions the upper bound for the partition count
     * @return the partition count in {@code [1, maxPartitions]}; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<Integer> resolvePartitionCount(
        Object dataset,
        int maxPartitions
    );

    /**
     * Returns the partition at {@code partitionIndex}.
     *
     * @param dataset the opaque dataset object
     * @param partitionIndex zero-based index; valid range is
     *        {@code [0, partitionCount)} where {@code partitionCount}
     *        comes from {@link #resolvePartitionCount} for the same
     *        dataset
     * @param partitionCount the resolved partition count
     * @return the partition payload; an error {@link ProcessingResult} on
     *         invalid index or failure
     */
    public ProcessingResult<Object> fetchPartition(
        Object dataset,
        int partitionIndex,
        int partitionCount
    );
}
