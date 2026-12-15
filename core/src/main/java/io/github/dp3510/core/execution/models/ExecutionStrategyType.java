package io.github.dp3510.core.execution.models;
// java
// mvn
// own

// execution strategy selection recorded into the execution profile
// (batch distribution vs upfront partitioning vs sequential fallback)
public enum ExecutionStrategyType {
    BATCH_DISTRIBUTION,
    PARTITIONING,
    SEQUENTIAL_SINGLE
}
