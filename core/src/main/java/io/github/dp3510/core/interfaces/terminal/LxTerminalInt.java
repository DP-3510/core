package io.github.dp3510.core.interfaces.terminal;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;

/**
 * Terminal facade contract: the command registry and dispatch surface
 * behind {@code ModuleManager.getTerminal()}.
 *
 * <p>Implemented by {@code TerminalModule}. Command names are normalized
 * (the {@code "$ "} prompt prefix and casing rules are applied by the
 * implementation). Note the actual semantics verified against
 * {@code TerminalModule}: {@link #placeCommand} registers only when the
 * name is free (existing entries are kept silently), and
 * {@link #replaceCommand} reports success even when the name was not
 * previously registered — it does not upsert-check.
 *
 * @since 2.0.0-beta
 */
public interface LxTerminalInt {

    /**
     * @param commandName the command name to look up
     * @return the registered {@link LxCommandInt}, or {@code null} when
     *         the name is invalid or unregistered
     */
    public LxCommandInt fetchCommand(
        String commandName
    );

    /**
     * Registers a command under a free name.
     *
     * @param commandName the command name (with or without the
     *        {@code "$ "} prefix)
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
     * @param commandName the command name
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
     * @param commandName the command name
     * @return {@code true} when accepted; an error {@link ProcessingResult}
     *         on invalid arguments (removing an unknown name still
     *         reports success)
     */
    public ProcessingResult<Boolean> removeCommand(
        String commandName
    );

    /**
     * Looks up and starts the named command through the command
     * controller.
     *
     * @param commandName the command name
     * @return {@code true} when the command was started; a WARNING
     *         {@link ProcessingResult} when the command does not exist;
     *         an error result when dispatch fails
     */
    public ProcessingResult<Boolean> invokeCommand(
        String commandName
    );

    /**
     * Interrupts the currently active interactive command — delegates to
     * {@link io.github.dp3510.core.interfaces.commands.LxCommandControllerInt#interruptActiveCommand()}.
     *
     * @return {@code true} when the interrupt was requested; an error
     *         {@link ProcessingResult} otherwise
     */
    public ProcessingResult<Boolean> interruptActiveCommand();

    /**
     * @return {@code true} when an interactive command is currently
     *         running
     */
    public boolean hasActiveInputCommand();

    /**
     * @return {@code true} when the terminal input loop is enabled
     */
    public boolean fetchTerminalEnabled();
}
