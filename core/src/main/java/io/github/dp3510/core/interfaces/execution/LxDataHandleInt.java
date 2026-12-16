package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Opaque data view produced by a {@link LxDataStrategyInt}; consumers read
 * data only through it so strategies stay interchangeable.
 *
 * @since 2.0.0-beta
 */
public interface LxDataHandleInt {

    /**
     * @return the number of partitions the strategy split the data into
     */
    public int getPartitionCount();

    /**
     * Fetches one partition of the prepared data.
     *
     * @param partitionIndex zero-based partition index, must be
     *        {@code < getPartitionCount()}
     * @return the partition payload as an opaque {@code Object}; an error
     *         {@link ProcessingResult} on invalid index or failure
     */
    public ProcessingResult<Object> fetchPartition(
        int partitionIndex
    );

    /**
     * @return {@code true} when the handle's data must be reloaded before
     *         the next use (e.g. {@code reloadPerCycle} strategies)
     */
    public boolean isReloadRequired();
}
