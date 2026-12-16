package io.github.dp3510.core.interfaces.commands;
// java
import java.io.InputStream;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Terminal command controller contract: dispatches
 * {@link LxCommandInt} instances onto dedicated command threads, tracks the
 * single active interactive command, and routes interactive input.
 *
 * <p>Implemented by {@code TerminalCommandControllerModule}. Only one
 * interactive command may run at a time — starting a second interactive
 * command while one is active is rejected; {@link LxNonInteractiveCommandInt}
 * commands bypass this check. State reads and mutations are guarded by an
 * internal lock; {@link ProcessingResult}-producing calls are made outside
 * the monitor.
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
     * Interactive commands are rejected while another interactive command
     * is active; {@link LxNonInteractiveCommandInt} commands may run
     * concurrently.
     *
     * @param commandName the terminal command name (used for thread naming
     *        and status reporting)
     * @param command the command to run
     * @return {@code true} when the command thread was started; an error
     *         {@link ProcessingResult} on invalid arguments or when an
     *         interactive command is already active
     */
    public ProcessingResult<Boolean> startCommand(
        String commandName,
        LxCommandInt command
    );

    /**
     * Interrupts the currently active interactive command: the command
     * thread is interrupted and, when the command implements
     * {@link LxInterruptibleCommandInt}, its {@code interrupt()} hook is
     * invoked.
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
     * @return {@code true} when an interactive command thread exists and is
     *         still alive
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
