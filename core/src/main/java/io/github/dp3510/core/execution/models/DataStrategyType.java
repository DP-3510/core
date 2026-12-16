package io.github.dp3510.core.execution.models;
// java
// mvn
// own

/**
 * Dataset strategy selection resolved into the execution profile
 * ({@code DataStrategyType}). {@code SHARED_*} strategies prepare data
 * once per workload run; {@code COPY_PER_TASK}/{@code RELOAD_PER_TASK}
 * prepare data per task (or per cycle when reload-per-cycle is set).
 *
 * @since 2.0.0-beta
 */
public enum DataStrategyType {
    /** Data prepared once per workload run, read-only sharing. */
    SHARED_READ_ONLY,
    /** Data prepared once per workload run, mutable sharing. */
    SHARED_MUTABLE,
    /** Each task gets its own copy of the source data. */
    COPY_PER_TASK,
    /** Data is reloaded for each task (or each cycle). */
    RELOAD_PER_TASK
}
