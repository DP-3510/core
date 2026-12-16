package io.github.dp3510.core.execution.models;
// java
// mvn
// own

/**
 * Per-workload/task/cycle lifecycle state machine; terminal states are
 * {@link #COMPLETED}, {@link #STOPPED} and {@link #FAILED}.
 *
 * <p>Transitions are enforced by {@code LifecycleControllerInt}'s
 * allowed-transition table; this enum is the vocabulary, not the gate.
 *
 * @since 2.0.0-beta
 */
public enum ExecutionLifecycleState {
    /** Registered but not yet ready to run. */
    REGISTERED,
    /** Ready to run, waiting for dispatch. */
    READY,
    /** Actively executing. */
    RUNNING,
    /** Cooperative stop requested; drain in progress. */
    STOP_REQUESTED,
    /** Draining/stopping. */
    STOPPING,
    /** Stopped by request (terminal). */
    STOPPED,
    /** Completed all work successfully (terminal). */
    COMPLETED,
    /** Failed (terminal). */
    FAILED
}
