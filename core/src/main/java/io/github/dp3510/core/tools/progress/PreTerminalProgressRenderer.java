package io.github.dp3510.core.tools.progress;
// java
import java.io.PrintStream;
// mvn
// own
import io.github.dp3510.core.interfaces.LxTerminalProgressRendererInt;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.terminal.tools.TerminalFooterLineValidator;
import io.github.dp3510.core.tools.debugging.LogOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class PreTerminalProgressRenderer implements LxTerminalProgressRendererInt {

    // VARIABLES
    private final Object WRITE_LOCK;
    private final PrintStream TARGET_STREAM;
    private final boolean consoleAttached;
    private final int terminalWidth;

    private boolean liveOutputClosed;

    // CONSTRUCTORS
    public PreTerminalProgressRenderer(
        PrintStream targetStream,
        boolean consoleAttached,
        int terminalWidth
    ) {
        this.WRITE_LOCK = new Object();
        this.TARGET_STREAM = targetStream;
        this.consoleAttached = consoleAttached;
        this.terminalWidth = terminalWidth;

        this.liveOutputClosed = false;
    }

    // GETTERS
    @Override
    public boolean isLive() { return this.consoleAttached; }

    @Override
    public int fetchTerminalWidth() { return this.terminalWidth; }

    @Override
    public String fetchRendererName() { return "pre-terminal-transient"; }

    // VALIDATORS
    private boolean validateInputArgs(
        TerminalFooterLine footerLine
    ) {
        try {
            if (!TerminalFooterLineValidator.validateStructure(footerLine))
                return false;

            if (this.consoleAttached && !TerminalFooterLineValidator.validateWidth(footerLine, this.terminalWidth))
                return false;

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating pre-terminal progress renderer input arguments.", e);
            return false;
        }
    }

    // IMPL
    @Override
    public ProcessingResult<Boolean> render(
        TerminalFooterLine footerLine
    ) {
        try {
            if (!validateInputArgs(footerLine))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            if (!this.consoleAttached || this.liveOutputClosed)
                return ProcessingResult.success(LogStatus.INFO, "Pre-terminal progress live rendering is not active.", false);

            if (this.TARGET_STREAM == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot render pre-terminal progress because variable [targetStream] is null.");

            Exception caughtException = null;

            synchronized (WRITE_LOCK) {
                try {
                    String padding = repeatChars(' ', footerLine.getAllocatedVisibleWidth() - footerLine.getVisibleWidth());
                    writeFrame("\r" + footerLine.getColoredText() + padding + "\r");
                }
                catch (Exception e) {
                    caughtException = e;
                }
            }

            if (caughtException != null)
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while rendering pre-terminal progress.", caughtException);

            return ProcessingResult.success(LogStatus.INFO, "Pre-terminal progress frame was rendered.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing pre-terminal progress rendering.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> commitFinal(
        TerminalFooterLine footerLine
    ) {
        try {
            if (!validateInputArgs(footerLine))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            if (!this.consoleAttached || this.liveOutputClosed)
                return ProcessingResult.success(LogStatus.INFO, "Pre-terminal progress live rendering is already inactive.", false);

            if (this.TARGET_STREAM == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot commit pre-terminal progress because variable [targetStream] is null.");

            Exception caughtException = null;

            synchronized (WRITE_LOCK) {
                try {
                    writeFrame("\r" + repeatChars(' ', footerLine.getAllocatedVisibleWidth()) + "\r");
                    this.liveOutputClosed = true;
                }
                catch (Exception e) {
                    caughtException = e;
                }
            }

            if (caughtException != null)
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while committing pre-terminal progress.", caughtException);

            return ProcessingResult.success(LogStatus.INFO, "Pre-terminal progress frame was deactivated.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing pre-terminal progress commit.", e);
        }
    }

    // TOOLS
    private void writeFrame(
        String frame
    ) {
        if (this.TARGET_STREAM == System.out) {
            LogOutput.printCommandOutput(frame);
            this.TARGET_STREAM.flush();
            return;
        }

        this.TARGET_STREAM.print(frame);
        this.TARGET_STREAM.flush();
    }

    private String repeatChars(
        char repeatChar,
        int count
    ) {
        StringBuilder repeatBuilder = new StringBuilder();
        for (int i = 0; i < count; i++)
            repeatBuilder.append(repeatChar);

        return repeatBuilder.toString();
    }
}
