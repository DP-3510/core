package io.github.dp3510.core.execution.models;
// java
// mvn
// own

/**
 * Engine-internal dispatch state of one task run — the per-slot
 * submission accounting primitive of AUD-001 (D-EXE-1/D-EXE-2):
 * distinguishes "never reached the pool" from "accepted by the pool"
 * independently of the terminal {@link TaskRunOutcome} and the
 * diagnostic {@link TaskRunState} bookkeeping projection.
 *
 * <p>Transitions are claimed through the synchronized check-and-set
 * methods on {@link TaskRun} ({@code tryMarkSubmissionStarted},
 * {@code tryMarkDispatchAccepted}, {@code tryMarkDispatchRejected},
 * {@code tryMarkExecutionStarted}); worker start is proof of
 * acceptance, so a slot that reaches a worker without a prior
 * dispatcher mark is retro-marked {@link #ACCEPTED}.
 *
 * @since 2.0.0-beta
 */
public enum TaskDispatchState {
    /** Built but never submitted to the worker pool. */
    NOT_SUBMITTED,
    /** Submit attempt in progress on the dispatch thread; transient. */
    SUBMISSION_IN_PROGRESS,
    /** Accepted by {@code WorkerPoolInt.submit} or proven by worker start. */
    ACCEPTED,
    /** Rejected by the pool or proven undispatched by its dispatcher. */
    REJECTED
}
