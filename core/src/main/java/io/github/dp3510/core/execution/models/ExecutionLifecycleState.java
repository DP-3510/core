package io.github.dp3510.core.execution.models;
// java
// mvn
// own

// per-workload/task/cycle lifecycle state machine; terminal states are
// COMPLETED, STOPPED and FAILED
public enum ExecutionLifecycleState {
    REGISTERED,
    READY,
    RUNNING,
    STOP_REQUESTED,
    STOPPING,
    STOPPED,
    COMPLETED,
    FAILED
}
