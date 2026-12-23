package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Cooperative cancellation token exposed to consumers through the
 * execution contexts. Tokens form a parent/child hierarchy — a child
 * observes its own cancellation plus every ancestor's (cascade check at
 * checkpoint time).
 *
 * <p>Cancellation is cooperative: consumers poll {@link #checkpoint(String)}
 * (or the boolean getters) at safe points; {@code requestCancellation} with
 * {@code interruptThreads=true} additionally escalates via
 * {@link Thread#interrupt()} on tracked threads for long operations stuck
 * in I/O.
 *
 * @since 2.0.0-beta
 */
public interface LxCancellationTokenInt {

    /**
     * @return {@code true} when cancellation was requested on this token or
     *         any ancestor
     */
    public boolean isCancellationRequested();

    /**
     * @return the cancellation reason, or {@code null} until cancellation
     *         was requested
     */
    public String getCancellationReason();

    /**
     * Pure hot-path cooperative check — returns {@code true} to continue,
     * {@code false} once cancellation was requested; records the location
     * for diagnostics. Cannot fail, so it returns a plain {@code boolean};
     * MUST NOT allocate/log per call — safe for per-batch/per-cycle hot
     * loops.
     *
     * @param location diagnostic name of the checkpoint location
     * @return {@code true} when execution may continue
     */
    public boolean checkpoint(
        String location
    );

    /**
     * Idempotent cancellation request; the single-arg form escalates via
     * {@link Thread#interrupt()} on tracked threads
     * ({@code interruptThreads=true}).
     *
     * @param reason human-readable cancellation reason
     * @return {@code true} when the cancellation state was applied
     */
    public ProcessingResult<Boolean> requestCancellation(
        String reason
    );

    /**
     * @param reason human-readable cancellation reason
     * @param interruptThreads {@code true} escalates via
     *        {@link Thread#interrupt()} on tracked threads — for long ops
     *        stuck in I/O; cooperative polling remains the primary
     *        mechanism. Escalation can only reach threads registered on
     *        the engine's own token implementation: foreign
     *        {@code LxCancellationTokenInt} implementations expose no
     *        thread-tracking contract, so their workers degrade to
     *        cooperative-cancel-only (the execution manager logs a
     *        once-per-run degraded WARNING and counts
     *        {@code execution.cancellation.escalation.degraded} when it
     *        detects this at abandon-escalation time). Interrupting a
     *        tracked thread also interrupts every ANCESTOR token's
     *        tracked set — engine token trees share worker threads by
     *        design
     * @return {@code true} when the cancellation state was applied
     */
    public ProcessingResult<Boolean> requestCancellation(
        String reason,
        boolean interruptThreads
    );

    /**
     * Engine-internal hook: registers a checkpoint listener notified at
     * checkpoint locations.
     *
     * @param checkpoint the checkpoint hook to register
     */
    public void registerCheckpoint(
        LxCancellationCheckpointInt checkpoint
    );

    /**
     * Blocking wait variant for long operations — parks until a checkpoint
     * fires on THIS token, cancellation is requested (self or ancestor),
     * or the timeout elapses.
     *
     * <p>Pinned result semantics (EXE-08): {@code success=true} +
     * {@code data=true} means a checkpoint fired during the wait;
     * {@code success=true} + {@code data=false} means the timeout elapsed;
     * {@code success=false} (WARNING) means cancellation was requested or
     * the wait was interrupted (interrupt flag restored).
     * {@code timeoutMillis <= 0} performs a single non-parking check.
     *
     * @param timeoutMillis maximum park time in milliseconds
     * @return the wait outcome per the pinned semantics above
     */
    public ProcessingResult<Boolean> awaitCheckpoint(
        long timeoutMillis
    );

    /**
     * @return the parent token in the hierarchy; {@code null} for root
     *         (workload/global) tokens
     */
    public LxCancellationTokenInt getParentToken();
}
