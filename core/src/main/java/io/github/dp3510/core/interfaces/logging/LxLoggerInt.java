package io.github.dp3510.core.interfaces.logging;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Logger contract: the output facade behind
 * {@code ProcessingResult}-produced log calls. Routes text to the
 * configured {@link LxLogSinkInt} (console sink by default), with
 * optional file-sink fan-out.
 *
 * <p>Implemented by {@code LogOutputModule}. All {@code print} overloads
 * return {@code void} — logging must never fail the caller; sink failures
 * are reported through {@link #printStreamFailure} instead.
 *
 * @since 2.0.0-beta
 */
public interface LxLoggerInt {

    /**
     * Prints a line to the active sink.
     *
     * @param output the text to print
     * @param errorStream {@code true} routes to the error stream,
     *        {@code false} to the standard stream
     */
    public void print(
        String output,
        boolean errorStream
    );

    /**
     * Prints a line with an explicit {@link ProcessingResult.LogStatus}.
     *
     * @param output the text to print
     * @param errorStream {@code true} routes to the error stream
     * @param logStatus the severity/status of the line
     */
    public void print(
        String output,
        boolean errorStream,
        ProcessingResult.LogStatus logStatus
    );

    /**
     * Prints a line with status and console-visibility control.
     *
     * @param output the text to print
     * @param errorStream {@code true} routes to the error stream
     * @param logStatus the severity/status of the line
     * @param consoleOutput {@code false} suppresses console output (file
     *        sink only)
     */
    public void print(
        String output,
        boolean errorStream,
        ProcessingResult.LogStatus logStatus,
        boolean consoleOutput
    );

    /**
     * Prints command-produced output (interactive command results).
     *
     * @param output the text to print
     */
    public void printCommandOutput(
        String output
    );

    /**
     * Reports that a sink failed while writing — used internally when a
     * file/console sink throws.
     *
     * @param message the failure description
     */
    public void printStreamFailure(
        String message
    );

    /**
     * Replaces the primary sink.
     *
     * @param sink the new primary sink
     */
    public void setSink(
        LxLogSinkInt sink
    );

    /**
     * Restores the default primary sink.
     */
    public void resetSink();

    /**
     * Registers an additional file sink receiving a copy of every line.
     *
     * @param sink the file sink to add
     */
    public void setFileSink(
        LxLogSinkInt sink
    );

    /**
     * Removes a previously registered file sink.
     *
     * @param sink the file sink to remove
     */
    public void clearFileSink(
        LxLogSinkInt sink
    );
}
