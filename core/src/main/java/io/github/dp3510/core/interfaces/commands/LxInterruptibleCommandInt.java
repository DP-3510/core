package io.github.dp3510.core.interfaces.commands;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Interruptible terminal command contract: a {@link LxCommandInt} that
 * exposes a cooperative interrupt hook invoked by
 * {@link LxCommandControllerInt#interruptActiveCommand()} after the
 * command thread has been interrupted.
 *
 * <p>Implementations should use the hook to cancel in-flight work
 * (tokens, flags) promptly; the thread interrupt alone may not be
 * sufficient for blocking I/O.
 *
 * @since 1.5.0
 */
public interface LxInterruptibleCommandInt extends LxCommandInt {

    /**
     * Cooperative interrupt hook, called after the command thread was
     * interrupted.
     *
     * @return {@code true} when the interrupt was handled; an error
     *         {@link ProcessingResult} when cleanup failed (the controller
     *         still reports the interrupt request as issued)
     */
    public ProcessingResult<Boolean> interrupt();
}
