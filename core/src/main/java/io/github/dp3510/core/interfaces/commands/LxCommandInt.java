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
 * {@link #fetchInteractiveInput()} (default {@code false} since 2.0.0 —
 * a plain command does NOT occupy the single interactive-input slot;
 * commands that read stdin MUST override to {@code true} explicitly).
 * This is an intentional backward-incompatible change (audit API-M5):
 * the old default-{@code true} let every downstream command that
 * forgot the override silently occupy the single interactive slot.
 * Commands migrating from the removed {@code LxNonInteractiveCommandInt}
 * marker keep their bypass automatically under the new default.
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
     * Declared layer id for layer-aware terminal output and {@code $ help}
     * grouping (plan/layer-colored-output api-contract §1/§6). When
     * non-blank it WINS over generic package inference —
     * {@code LayerOutput.resolveCommand} returns it verbatim — so a
     * command whose package namespace mislabels it (delegating
     * wrappers, foreign namespaces, relocated/shaded packages) declares
     * the id its owner actually belongs to. It is also the alignment
     * seam for the designed per-provenance divergence: a command may
     * declare the same kebab-case id its {@code .conf} manifest dir
     * uses (e.g. aligning a package-inferred id to a different
     * manifest-dir convention) so styling and grouping see ONE id.
     *
     * <p>Declare ONLY when generic resolution mislabels — the default
     * {@code null}/blank keeps the honest package-inference path and is
     * the correct choice for every conforming in-namespace command.
     * The id MUST be kebab-case ({@code [a-z0-9][a-z0-9-]*}) matching
     * the manifest-dir convention; it is NOT validated here — an
     * invalid declaration simply becomes the resolved id verbatim.
     *
     * @return the declared kebab-case layer id, or {@code null}/blank
     *         to fall back to generic package resolution; default
     *         {@code null}
     * @since 2.1.0
     */
    public default String fetchCommandLayer() {
        return null;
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
     * <p>DEFAULT IS {@code false} (changed from {@code true} in 2.0.0 —
     * intentional BC break, audit API-M5/S4): a command that does not
     * declare interactive input runs concurrently and never touches
     * the single interactive-input slot. Commands that read stdin via
     * the {@code LxCommandControllerInt.writeCommandInput}-fed scanner
     * (or {@code ModuleManager.getScanner()}) MUST override to
     * {@code true} explicitly — there is no longer a safe implicit
     * default. Commands that never read input need no override.
     *
     * @return {@code true} when the command may read interactive input
     *         and occupies the single interactive slot
     */
    public default boolean fetchInteractiveInput() {
        return false;
    }

    /**
     * Secret-input lane marker (lifecycle-hardening c-05): return
     * {@code true} while the command's NEXT awaited input line is
     * secret material (e.g. a var-set-style value prompt). The
     * terminal input loop polls this before each line read — when it
     * holds, the answer is collected through the masked
     * {@code LxSecretInputInt} lane and delivered via
     * {@code writeSecret(char[])} instead of the ordinary
     * {@code String} line path, and the session capture records only a
     * {@code "<secret>"} marker.
     *
     * <p>Implementations set the flag immediately BEFORE blocking on
     * the input read for the secret prompt and clear it via
     * {@link #consumeSecretInputExpected()} — which the command
     * controller invokes automatically after a secret line is
     * successfully queued. Commands that never prompt for secrets need
     * no override.
     *
     * <p>The flag is per-PROMPT, not per-command: a command that prompts
     * for a name (ordinary) and then a value (secret) reports
     * {@code true} only around the value read.
     *
     * @return {@code true} when the next awaited input line is secret
     *         material; default {@code false}
     */
    public default boolean fetchSecretInputExpected() {
        return false;
    }

    /**
     * Consume-once hook paired with {@link #fetchSecretInputExpected()}:
     * invoked by the command controller AFTER a secret-flagged answer
     * was successfully queued through the secret lane, so the command
     * can clear its pending-secret marker. Default no-op — commands
     * that report {@link #fetchSecretInputExpected()} MUST override to
     * clear the flag (typically a volatile boolean), otherwise every
     * subsequent line would be treated as secret.
     */
    public default void consumeSecretInputExpected() {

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
