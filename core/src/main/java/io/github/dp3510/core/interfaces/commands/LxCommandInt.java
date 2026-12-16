package io.github.dp3510.core.interfaces.commands;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.interfaces.lifecycle.LxExecutableInt;

/**
 * Terminal command contract: one class per command registered via
 * {@code terminal.placeCommand("$ kebab-name", new XCommand())}.
 *
 * <p>The command body lives in {@link #processing()} (void, wrapped in
 * try/catch by convention). {@link #execute()} adapts the command to the
 * generic one-shot {@link LxExecutableInt} role for non-terminal callers:
 * it invokes {@link #processing()} and maps the outcome to a
 * {@link ProcessingResult} — success after {@code processing()} returns,
 * {@link LogStatus#EXCEPTION} error on a thrown exception.
 *
 * @since 1.5.0
 */
public interface LxCommandInt extends LxExecutableInt {

    /**
     * Runs the command. Implementations wrap the body in try/catch and
     * report failures through {@link ProcessingResult}-producing log calls
     * rather than throwing.
     */
    public void processing();

    // the terminal dispatch contract stays void-based; execute() adapts the
    // command to the generic one-shot work-unit role for non-terminal callers
    /**
     * Executes {@link #processing()} and adapts the void contract to
     * {@link LxExecutableInt}.
     *
     * @return {@code true} when {@link #processing()} returned normally;
     *         an error {@link ProcessingResult} when it threw
     */
    @Override
    public default ProcessingResult<Boolean> execute() {
        try {
            processing();

            return ProcessingResult.success(LogStatus.INFO, "The terminal command was processed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while executing the terminal command.", e);
        }
    }
}
