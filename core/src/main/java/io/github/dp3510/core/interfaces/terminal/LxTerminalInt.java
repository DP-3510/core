package io.github.dp3510.core.interfaces.terminal;
// java
import java.util.List;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.commands.LxTerminalMetaFlagInt;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;

/**
 * Terminal facade contract: the command registry, meta-flag registry and
 * dispatch surface behind {@code ModuleManager.getTerminal()}.
 *
 * <p>Implemented by {@code TerminalModule}. Command names are normalized
 * by the implementation: surrounding whitespace and casing are normalized,
 * ONE leading {@code '$'} (and any whitespace after it) is stripped as a
 * cosmetic legacy alias, and the canonical registry key is the bare
 * lowercase kebab name — {@code "$ help"}, {@code "$help"},
 * {@code " help "} and {@code "HELP"} all resolve to {@code "help"}.
 * Registration additionally enforces the kebab/reserved-name rule: a
 * normalized name must match {@code [a-z0-9][a-z0-9-]*} and must not equal
 * a registered meta-flag long name (e.g. {@code --help}, {@code -y},
 * {@code --opt}, {@code --change-args}); violations are rejected at registration time.
 * Note the actual semantics verified against {@code TerminalModule}:
 * {@link #placeCommand} registers only when the name is free (existing
 * entries are kept silently), and {@link #replaceCommand} reports success
 * even when the name was not previously registered — it does not
 * upsert-check.
 *
 * @since 2.0.0-beta
 */
public interface LxTerminalInt {

    /**
     * @param commandName the command name to look up; accepts the bare
     *        kebab name or the legacy {@code "$"}-prefixed alias —
     *        normalization is applied internally
     * @return the registered {@link LxCommandInt}, or {@code null} when
     *         the name is invalid or unregistered
     */
    public LxCommandInt fetchCommand(
        String commandName
    );

    /**
     * @return immutable snapshot of all registered normalized command
     *         names, sorted; {@code "$"}-alias and bare registrations of
     *         the same command appear once under the canonical name.
     *         Serves registry-driven {@code help} grouping and tab
     *         completion — callers never iterate a live registry view
     */
    public List<String> fetchCommandNames();

    /**
     * Registers a command under a free name.
     *
     * @param commandName the command name (bare kebab or with the
     *        legacy {@code "$"} prefix — normalized internally); must
     *        match {@code [a-z0-9][a-z0-9-]*} after normalization and
     *        must not collide with a registered meta-flag long name
     * @param implementation the command instance; must not be
     *        {@code null}
     * @return {@code true} when accepted; an error {@link ProcessingResult}
     *         on invalid arguments. When the name is already registered
     *         the existing command is kept and success is still reported.
     */
    public ProcessingResult<Boolean> placeCommand(
        String commandName,
        LxCommandInt implementation
    );

    /**
     * Replaces the command registered under {@code commandName}.
     *
     * @param commandName the command name (bare kebab or with the
     *        legacy {@code "$"} prefix — normalized internally); same
     *        kebab/reserved-name rules as {@link #placeCommand}
     * @param implementation the new command instance; must not be
     *        {@code null}
     * @return {@code true} when accepted; an error {@link ProcessingResult}
     *         on invalid arguments. Success is reported even when the name
     *         was not previously registered (no upsert check).
     */
    public ProcessingResult<Boolean> replaceCommand(
        String commandName,
        LxCommandInt implementation
    );

    /**
     * Removes a command registration.
     *
     * @param commandName the command name (bare kebab or with the
     *        legacy {@code "$"} prefix — normalized internally)
     * @return {@code true} when accepted; an error {@link ProcessingResult}
     *         on invalid arguments (removing an unknown name still
     *         reports success)
     */
    public ProcessingResult<Boolean> removeCommand(
        String commandName
    );

    /**
     * Looks up the command named by {@code invocation} and starts it
     * through the command controller. The command name comes from
     * {@link TerminalCommandInvocation#fetchCommandName()} — the single
     * dispatch entry point; parsing a raw command line is the engine's
     * job, not this facade's.
     *
     * @param invocation the immutable invocation snapshot to dispatch;
     *        must not be {@code null}
     *        ({@link TerminalCommandInvocation#EMPTY} degrades to an
     *        empty-name lookup which reports the command as missing)
     * @return {@code true} when the command was started; a WARNING
     *         {@link ProcessingResult} when the command does not exist;
     *         an error result when dispatch fails
     */
    public ProcessingResult<Boolean> invokeCommand(
        TerminalCommandInvocation invocation
    );

    /**
     * Registers a terminal meta flag ({@code -y}, {@code --help},
     * {@code --opt}, {@code --change-args} and upper-layer flags). Same
     * exists/replace semantics family as {@link #placeCommand}: place
     * keeps an existing registration for the same tokens, replace
     * upserts.
     *
     * @param metaFlag the meta flag instance; must not be {@code null}
     * @return {@code true} when accepted; an error {@link ProcessingResult}
     *         on invalid arguments
     */
    public ProcessingResult<Boolean> placeMetaFlag(
        LxTerminalMetaFlagInt metaFlag
    );

    /**
     * @return all registered {@link LxTerminalMetaFlagInt} instances;
     *         an immutable snapshot — callers never iterate a live
     *         registry view
     */
    public List<LxTerminalMetaFlagInt> fetchMetaFlags();

    /**
     * Interrupts the currently active interactive command — delegates to
     * {@link io.github.dp3510.core.interfaces.commands.LxCommandControllerInt#interruptActiveCommand()}.
     * "Interactive command" means a command whose
     * {@link LxCommandInt#fetchInteractiveInput()} returns {@code true}.
     *
     * @return {@code true} when the interrupt was requested; an error
     *         {@link ProcessingResult} otherwise
     */
    public ProcessingResult<Boolean> interruptActiveCommand();

    /**
     * @return {@code true} when an interactive command
     *         ({@link LxCommandInt#fetchInteractiveInput()} ==
     *         {@code true}) is currently running
     */
    public boolean hasActiveInputCommand();

    /**
     * @return {@code true} when the terminal input loop is enabled
     */
    public boolean fetchTerminalEnabled();

    /**
     * @return the P2 terminal input gate through which non-stdin
     *         frontends submit synthetic input lines and secret answers
     *         into the shared terminal lane; {@code null} when the
     *         implementation has no input gate (default — preserves
     *         compatibility for third-party {@link LxTerminalInt}
     *         implementers)
     */
    public default LxTerminalInputGateInt fetchInputGate() {
        return null;
    }
}
