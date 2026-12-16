package io.github.dp3510.core.execution.models;
// java
// mvn
// own

/**
 * Task scheduling mode inside a workload run. Built-in schedulers map
 * {@link #SEQUENTIAL} to {@code SequentialTaskSchedulerModule} and
 * {@link #PARALLEL} to {@code ParallelTaskSchedulerModule};
 * {@link #MIXED} is part of the contract vocabulary.
 *
 * @since 2.0.0-beta
 */
public enum TaskSchedulingMode {
    /** Tasks run one after another. */
    SEQUENTIAL,
    /** Tasks run concurrently on the worker pool. */
    PARALLEL,
    /** Mix of sequential and parallel scheduling. */
    MIXED
}
