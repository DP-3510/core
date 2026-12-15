package io.github.dp3510.core.execution.models;
// java
// mvn
// own

// dataset strategy selection resolved into the execution profile
public enum DataStrategyType {
    SHARED_READ_ONLY,
    SHARED_MUTABLE,
    COPY_PER_TASK,
    RELOAD_PER_TASK
}
