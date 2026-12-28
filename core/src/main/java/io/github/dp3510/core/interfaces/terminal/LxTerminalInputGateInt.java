package io.github.dp3510.core.interfaces.terminal;

import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Terminal input gate contract (P2): the submission surface through
 * which non-stdin frontends (UI docks, embedded terminal panes) inject
 * synthetic input into the SAME terminal lane the physical stdin stream
 * uses.
 *
 * <p><b>Broadcast semantics — read before implementing.</b> There is ONE
 * shared terminal input lane: every frontend competes for it exactly
 * like the operator's keystrokes compete with each other. A line
 * submitted while an approval prompt or an interactive command awaits
 * an answer is routed by the SAME rules typed input follows (approval
 * answers, interactive-command answers, {@code '$'} escape hatch,
 * secret lane). {@code frontendId} is attribution/diagnostics only — it
 * grants no priority, no exclusivity and no ordering guarantee against
 * other frontends or against stdin.</p>
 *
 * <p><b>Secret discipline.</b> {@link #submitSecret} follows the
 * consume-and-destroy contract: the caller's {@code char[]} is wiped
 * before the call returns on EVERY exit path, success or failure, and
 * the queued copy is wiped when the gate is cleared. Secret material
 * must NEVER be submitted through {@link #submitLine} — the gate
 * itself re-routes a non-{@code '$'}-prefixed line to the secret queue
 * while a secret answer is pending (mirroring the terminal's documented
 * String residual fallback), but callers that already hold
 * {@code char[]} secret material should use {@link #submitSecret}
 * directly.</p>
 *
 * <p><b>Session scope.</b> Queued input is drained by the terminal
 * thread into the live input stream; {@code stop()} and the next
 * session start wipe both queues. Submissions accepted while no
 * terminal session is running simply wait (bounded) for the next drain
 * or are discarded at session reset — they are never replayed into a
 * later unrelated session silently beyond the queue bound.</p>
 *
 * @since 2.1.0
 */
public interface LxTerminalInputGateInt {

    /**
     * Queues one input line for delivery into the live terminal input
     * stream. The gate owns the line terminator — the line must NOT
     * contain an embedded {@code '\n'} or {@code '\r'}.
     *
     * <p>While an interactive command expects a SECRET answer
     * ({@code hasActiveInputCommand() && isSecretInputExpected()}), a
     * non-{@code '$'}-prefixed line is re-routed to the secret queue
     * (consume-and-destroy {@code char[]} lane, mirroring the terminal's
     * String residual fallback); a {@code '$'}-prefixed line stays a
     * normal input line — the escape hatch.</p>
     *
     * @param line the line content without terminator; may be empty
     *        (an Enter keypress on an empty prompt is valid input)
     * @param frontend the submitting frontend; {@code null} attributes
     *        the line to {@code "external"}
     * @return {@code true} when the line was queued; an error
     *         {@link ProcessingResult} on {@code null} input, embedded
     *         line breaks, oversize content or a full queue — failures
     *         are honest rejections, never silent drops
     */
    public ProcessingResult<Boolean> submitLine(
        String line,
        LxTerminalFrontendInt frontend
    );

    /**
     * Queues one secret answer for delivery through the command
     * controller's secret lane
     * ({@code writeSecretCommandInput}). Valid only while an interactive
     * command is active AND expects secret input; the caller's array is
     * wiped before this method returns on EVERY exit path.
     *
     * @param secretChars the secret answer; ownership is transferred —
     *        wiped before return
     * @param frontend the submitting frontend; {@code null} attributes
     *        the answer to {@code "external"}
     * @return {@code true} when the answer was queued; an error
     *         {@link ProcessingResult} on {@code null}/empty input, no
     *         active secret-expecting command, or a full secret queue —
     *         error messages never contain secret material
     */
    public ProcessingResult<Boolean> submitSecret(
        char[] secretChars,
        LxTerminalFrontendInt frontend
    );

    /**
     * @return the number of submitted lines still waiting for drain
     *         into the live input stream
     */
    public int fetchPendingLineCount();
}
