package io.github.dp3510.core.interfaces.commands;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.interfaces.lifecycle.LxExecutableInt;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;

/**
 * Terminal command contract: one class per command registered via
 * {@code terminal.placeCommand("$ kebab-name", new XCommand())}.
 *
 * <p>The command body lives in
 * {@link #processing(TerminalCommandInvocation)}, which receives the
 * immutable, approved invocation snapshot (normalized command name,
 * ordered raw argument map, approval flag, raw/masked source segment)
 * and reports its outcome through the returned
 * {@link ProcessingResult}{@code <Boolean>} — {@code data=true} means
 * the command completed successfully and is the truthful gate signal
 * for the {@code &&}/{@code &&*} chain operators. Implementations wrap
 * the body in try/catch by convention and report failures through
 * {@link ProcessingResult}-producing log calls rather than throwing.
 *
 * <p>{@link #execute()} and {@link #execute(TerminalCommandInvocation)}
 * adapt the command to the generic one-shot {@link LxExecutableInt}
 * role for non-terminal callers: they delegate to
 * {@link #processing(TerminalCommandInvocation)} and map a thrown
 * exception to an {@link LogStatus#EXCEPTION} error result.
 *
 * <p>Interactive-input eligibility is declared by
 * {@link #fetchInteractiveInput()} (default {@code true} — a plain
 * command occupies the single interactive-input slot, exactly like
 * pre-rework behavior). Commands that never read input SHOULD override
 * to {@code false} for concurrency; commands migrating from the removed
 * {@code LxNonInteractiveCommandInt} marker MUST override to
 * {@code false} to keep their bypass.
 *
 * @since 1.5.0
 */
public interface LxCommandInt extends LxExecutableInt {

    /**
     * Declared argument/docs contract for this command. Feeds
     * {@code --help}/{@code --opt} rendering, tab completion, approval rendering and
     * engine-side validation.
     *
     * @return docs metadata; default is a docs object with no args and
     *         the class simple name as short description
     */
    public default TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.empty(getClass().getSimpleName());
    }

    /**
     * Executes the command with the approved, immutable invocation.
     * Implementations wrap the body in try/catch per DP-3510 convention
     * and report the outcome via the returned {@link ProcessingResult}.
     *
     * @param invocation immutable snapshot of parsed name+args (never
     *        {@code null}; {@link TerminalCommandInvocation#EMPTY} for
     *        programmatic callers)
     * @return success/failure {@link ProcessingResult};
     *         {@code data=true} means the command completed successfully
     *         — this is the {@code &&} chain gate signal
     */
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    );

    /**
     * Cooperative interrupt hook — folded in from the removed
     * {@code LxInterruptibleCommandInt}. Default no-op success; the
     * controller invokes it for the ACTIVE command after thread
     * interruption.
     *
     * @return {@code true} when the interrupt was handled or the command
     *         does not handle cooperative interruption; an error
     *         {@link ProcessingResult} when cleanup failed (the
     *         controller still reports the interrupt request as issued)
     */
    public default ProcessingResult<Boolean> interrupt() {
        return ProcessingResult.success(LogStatus.INFO,
            "The command does not handle cooperative interruption.", true);
    }

    /**
     * Whether this command may occupy the single interactive-input slot
     * and read stdin via the
     * {@code LxCommandControllerInt.writeCommandInput}-fed scanner.
     * Replaces the removed {@code LxNonInteractiveCommandInt} marker —
     * INVERTED semantics handled by the default.
     *
     * <p>DEFAULT IS {@code true} — preserves exact pre-rework semantics:
     * a plain {@link LxCommandInt} occupies the interactive slot (only
     * one interactive command may run at a time). Commands that never
     * read input SHOULD override to {@code false} for concurrency;
     * commands migrating from {@code LxNonInteractiveCommandInt} MUST
     * override to {@code false} to keep their bypass — the old marker's
     * absence meant "interactive", so only former
     * {@code LxNonInteractiveCommandInt} implementers need the override.
     *
     * @return {@code true} when the command may read interactive input
     *         and occupies the single interactive slot
     */
    public default boolean fetchInteractiveInput() {
        return true;
    }

    /**
     * Legacy no-arg bridge for {@link LxExecutableInt} callers.
     *
     * @return the outcome of {@link #processing(TerminalCommandInvocation)}
     *         on {@link TerminalCommandInvocation#EMPTY}
     */
    @Override
    public default ProcessingResult<Boolean> execute() {
        return execute(TerminalCommandInvocation.EMPTY);
    }

    /**
     * Executes {@link #processing(TerminalCommandInvocation)} and adapts
     * the invocation-aware contract to {@link LxExecutableInt}.
     *
     * @param invocation the invocation snapshot to process; {@code null}
     *        degrades to {@link TerminalCommandInvocation#EMPTY}
     * @return the {@link ProcessingResult} produced by
     *         {@link #processing(TerminalCommandInvocation)}; an error
     *         {@link ProcessingResult} when it threw or returned
     *         {@code null}
     */
    public default ProcessingResult<Boolean> execute(
        TerminalCommandInvocation invocation
    ) {
        try {
            TerminalCommandInvocation effective = invocation != null
                ? invocation
                : TerminalCommandInvocation.EMPTY;

            ProcessingResult<Boolean> result = processing(effective);

            if (result == null)
                return ProcessingResult.error(LogStatus.EXCEPTION,
                    "The terminal command returned a null ProcessingResult.");

            return result;
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while executing the terminal command.", e);
        }
    }
}
