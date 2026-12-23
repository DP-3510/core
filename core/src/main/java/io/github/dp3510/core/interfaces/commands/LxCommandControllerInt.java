package io.github.dp3510.core.interfaces.commands;
// java
import java.io.InputStream;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.tools.CommandInputStreamModule;

/**
 * Terminal command controller contract: dispatches
 * {@link LxCommandInt} instances onto dedicated command threads, tracks
 * per-dispatch completion for chain gating, tracks the single active
 * interactive command, and routes interactive input.
 *
 * <p>Implemented by {@code TerminalCommandControllerModule}. Only one
 * interactive command may run at a time — "interactive" means
 * {@link LxCommandInt#fetchInteractiveInput()} returns {@code true}
 * (default {@code true}); starting a second interactive command while one
 * is active is rejected, while commands with
 * {@code fetchInteractiveInput()==false} may run concurrently. State
 * reads and mutations are guarded by an internal lock;
 * {@link ProcessingResult}-producing calls are made outside the monitor.
 *
 * @since 1.5.0
 */
public interface LxCommandControllerInt {

    /**
     * @return the input stream that feeds interactive commands
     */
    public InputStream fetchCommandInputStream();

    /**
     * Starts {@code command} on a dedicated daemon-or-configured thread.
     * The command name for thread naming and status reporting comes from
     * {@code invocation.fetchCommandName()}. Interactive commands
     * ({@link LxCommandInt#fetchInteractiveInput()} == {@code true}) are
     * rejected while another interactive command is active; non-interactive
     * commands may run concurrently.
     *
     * @param invocation the immutable invocation snapshot to dispatch;
     *        must not be {@code null}
     *        ({@link TerminalCommandInvocation#EMPTY} is the programmatic
     *        path — its empty command name is used for thread naming and
     *        the dispatch is not required to register in the
     *        completion-tracking map)
     * @param command the command to run
     * @return {@code true} when the command thread was started; an error
     *         {@link ProcessingResult} on invalid arguments or when an
     *         interactive command is already active
     */
    public ProcessingResult<Boolean> startCommand(
        TerminalCommandInvocation invocation,
        LxCommandInt command
    );

    /**
     * Waits up to {@code timeoutMs} for the dispatch of {@code invocation}
     * to finish. Keyed by {@code invocation.fetchInvocationId()} —
     * UNIQUE per dispatch — so duplicate command names and concurrent
     * chains never collide (NOT keyed by command name). Tracks ALL
     * dispatched command threads (interactive and non-interactive) in a
     * BOUNDED map invocationId→Thread (cap =
     * {@code TERMINAL_COMMAND_TRACKER_MAX_ENTRIES}, default 64).
     *
     * <p>RETENTION LIFECYCLE (pinned): a completed entry is RETAINED until
     * it is awaited — completion does NOT evict it; a completion racing
     * ahead of its awaiter can never lose the outcome. Eviction happens
     * ONLY when the cap is exceeded (oldest-inserted-first) or the entry
     * is removed after a successful await; an entry evicted before being
     * awaited reports timeout→{@code &&}-failure.
     *
     * <p>SINGLE-AWAITER: at most one await per invocationId consumes the
     * retained entry; a second await on the same id returns immediately
     * (already-consumed → treated as completed, or timeout if still
     * running).
     *
     * <p>PROGRAMMATIC PATH: dispatches without a terminal line (e.g.
     * {@code invokeCommand} callers, {@link TerminalCommandInvocation#EMPTY}
     * with invocationId {@code "programmatic"}) never block —
     * {@code awaitCommandCompletion} on a {@code "programmatic"}/untracked
     * id returns {@code false} immediately rather than waiting, and
     * programmatic dispatches are not required to register in the
     * tracking map.
     *
     * <p>The dispatch-OUTCOME map (invocationId→{@link ProcessingResult}
     * stored for {@code &&} gating) follows the SAME cap +
     * retention/eviction rule: bounded by
     * {@code TERMINAL_COMMAND_TRACKER_MAX_ENTRIES}, retained until
     * consumed by the chain executor or cap-evicted.
     *
     * @param invocation the invocation whose dispatch to await; the key
     *        is {@code invocation.fetchInvocationId()}
     * @param timeoutMs maximum wait in milliseconds; values below 0 are
     *        treated as 0
     * @return {@code true} when the dispatch completed within the
     *         timeout; {@code false} on timeout (caller maps to
     *         {@code &&}-failure outcome), when called from the command
     *         thread itself, on interrupt (flag restored), or for
     *         {@code "programmatic"}/untracked ids (non-blocking)
     */
    public boolean awaitCommandCompletion(
        TerminalCommandInvocation invocation,
        long timeoutMs
    );

    /**
     * Interrupts the currently active interactive command: the command
     * thread is interrupted and its {@link LxCommandInt#interrupt()}
     * hook is invoked unconditionally (the default is a no-op success —
     * commands that need cooperative cleanup override it).
     *
     * @return {@code true} when the interrupt was requested; a WARNING
     *         {@link ProcessingResult} when no command is active, or an
     *         error result when the command's interrupt hook fails (thread
     *         interruption is still requested in that case)
     */
    public ProcessingResult<Boolean> interruptActiveCommand();

    /**
     * Writes one line of interactive input to the active command's input
     * stream.
     *
     * @param input the input line; must not be {@code null}
     * @return {@code true} when the line was written; an error
     *         {@link ProcessingResult} when input is {@code null} or no
     *         interactive command is active
     */
    public ProcessingResult<Boolean> writeCommandInput(
        String input
    );

    /**
     * Secret-lane variant of {@link #writeCommandInput(String)}
     * (lifecycle-hardening c-05): delivers one secret answer to the
     * active interactive command as {@code char[]} through
     * {@link CommandInputStreamModule#writeSecret(char[])} — the
     * consume-and-destroy contract applies (the array is zeroed before
     * this call returns, success or failure; callers MUST NOT reuse
     * it). The command-side reader sees the same byte stream as an
     * ordinary line.
     *
     * <p>Admission asymmetry: the secret lane is control-plane
     * interactive input and bypasses the degraded-state admission gate
     * (a blocked secret prompt could strand operator recovery); it
     * still rejects on a closed stream and on core lifecycle
     * {@code TERMINATED}/{@code FAILED}.
     *
     * <p>On a SUCCESSFUL queue the active command's
     * {@link LxCommandInt#consumeSecretInputExpected()} hook is invoked
     * (outside the controller monitor) so its pending-secret marker is
     * cleared exactly once per delivered answer.
     *
     * @param secretChars the secret answer; ownership is transferred —
     *        wiped before return
     * @return {@code true} when the secret line was queued; an error
     *         {@link ProcessingResult} on {@code null} input, no active
     *         interactive command, an unsupported input stream, or a
     *         lane-level rejection — error messages never contain
     *         secret material
     */
    public default ProcessingResult<Boolean> writeSecretCommandInput(
        char[] secretChars
    ) {
        try {
            if (secretChars == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Variable [terminal command secret input] is null.");

            if (!hasActiveInputCommand()) {
                // consume-and-destroy holds on EVERY exit — an
                // undelivered secret must not survive in the caller's
                // array (matches CommandInputStreamModule.writeSecret)
                java.util.Arrays.fill(secretChars, '\0');
                return ProcessingResult.error(LogStatus.WARNING,
                    "Cannot write terminal command secret input because there is no active terminal command.");
            }

            InputStream commandInput = fetchCommandInputStream();
            if (commandInput instanceof CommandInputStreamModule)
                return ((CommandInputStreamModule) commandInput).writeSecret(secretChars);

            // consume-and-destroy holds on EVERY exit — an undeliverable
            // secret must not survive in the caller's array
            java.util.Arrays.fill(secretChars, '\0');
            return ProcessingResult.error(LogStatus.ERROR,
                "The terminal command input stream does not support the secret input lane.");
        }
        catch (Exception e) {
            // consume-and-destroy holds on EVERY exit — an exception
            // before the lane call must not leave secret material behind
            if (secretChars != null)
                java.util.Arrays.fill(secretChars, '\0');
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while writing terminal command secret input.", e);
        }
    }

    /**
     * @return {@code true} when the ACTIVE interactive command reports
     *         its next awaited input line is secret material (the
     *         {@link LxCommandInt#fetchSecretInputExpected()} marker) —
     *         the terminal input loop routes that answer through the
     *         masked secret lane; {@code false} when no interactive
     *         command is active or the command does not expect secret
     *         input. Default {@code false}.
     */
    public default boolean isSecretInputExpected() {
        return false;
    }

    /**
     * @return {@code true} when an interactive command thread
     *         ({@link LxCommandInt#fetchInteractiveInput()} ==
     *         {@code true}) exists and is still alive
     */
    public boolean hasActiveInputCommand();

    /**
     * @return the name of the active interactive command, or {@code null}
     *         when none is active
     */
    public String fetchActiveInputCommandName();

    /**
     * Waits up to {@code timeoutMs} for the active command thread to
     * finish.
     *
     * @param timeoutMs maximum wait in milliseconds; values below 0 are
     *        treated as 0
     * @return {@code true} when no command is active or the command
     *         finished within the timeout; {@code false} on timeout,
     *         when called from the command thread itself, or when the
     *         waiting thread was interrupted (interrupt flag is restored)
     */
    public boolean waitForActiveCommand(
        long timeoutMs
    );
}
