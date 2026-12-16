package io.github.dp3510.core.execution.models;
// java
// mvn
// own

/**
 * Execution strategy selection recorded into the execution profile
 * (batch distribution vs upfront partitioning vs sequential fallback,
 * sections/04 §4.6).
 *
 * @since 2.0.0-beta
 */
public enum ExecutionStrategyType {
    /** Work spread as a stream of batches across workers. */
    BATCH_DISTRIBUTION,
    /** Dataset partitioned upfront, one partition per worker slice. */
    PARTITIONING,
    /** Single-threaded sequential execution fallback. */
    SEQUENTIAL_SINGLE
}
