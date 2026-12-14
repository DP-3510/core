package io.github.dp3510.core.tools.progress;
// java
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
// mvn
// own
import io.github.dp3510.core.interfaces.LxTerminalProgressBlockRendererInt;
import io.github.dp3510.core.interfaces.LxTerminalProgressRendererInt;
import io.github.dp3510.core.terminal.tools.TerminalFooterBlock;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.terminal.tools.TerminalFooterLineValidator;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class PreTerminalProgressRenderer implements LxTerminalProgressBlockRendererInt {

    // VARIABLES
    private final PrintStream TARGET_STREAM;
    private final boolean consoleAttached;
    private final int terminalWidth;
    private final TransientProgressFooterController FOOTER_CONTROLLER;

    private boolean liveOutputClosed;

    // CONSTRUCTORS
    public PreTerminalProgressRenderer(
        PrintStream targetStream,
        boolean consoleAttached,
        int terminalWidth
    ) {
        this.TARGET_STREAM = targetStream;
        this.consoleAttached = consoleAttached;
        this.terminalWidth = terminalWidth;

        this.FOOTER_CONTROLLER = consoleAttached && targetStream != null ? new TransientProgressFooterController(targetStream) : null;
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

    private boolean validateFooterBlockInputArgs(
        TerminalFooterBlock footerBlock
    ) {
        try {
            if (footerBlock == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [footerBlock] is null.");
                return false;
            }

            List<TerminalFooterLine> footerLines = footerBlock.getLines();
            if (footerLines == null || footerLines.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [footerBlock lines] is empty.");
                return false;
            }

            for (int i = 0; i < footerLines.size(); i++) {
                TerminalFooterLine footerLine = footerLines.get(i);

                if (!TerminalFooterLineValidator.validateStructure(footerLine))
                    return false;

                if (this.consoleAttached && !TerminalFooterLineValidator.validateWidth(footerLine, this.terminalWidth))
                    return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating pre-terminal progress renderer footer block input arguments.", e);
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

            if (this.FOOTER_CONTROLLER == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot render pre-terminal progress because the transient progress footer controller is null.");

            return this.FOOTER_CONTROLLER.render(footerLine);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing pre-terminal progress rendering.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> renderFooterBlock(
        TerminalFooterBlock footerBlock
    ) {
        try {
            if (!validateFooterBlockInputArgs(footerBlock))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            if (!this.consoleAttached || this.liveOutputClosed)
                return ProcessingResult.success(LogStatus.INFO, "Pre-terminal progress live rendering is not active.", false);

            if (this.TARGET_STREAM == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot render pre-terminal progress because variable [targetStream] is null.");

            if (this.FOOTER_CONTROLLER == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot render pre-terminal progress because the transient progress footer controller is null.");

            return this.FOOTER_CONTROLLER.renderFooterBlock(footerBlock);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing pre-terminal progress footer block rendering.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> clearFooterBlock() {
        try {
            if (!this.consoleAttached || this.liveOutputClosed)
                return ProcessingResult.success(LogStatus.INFO, "Pre-terminal progress live rendering is not active.", false);

            if (this.TARGET_STREAM == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot clear pre-terminal progress footer because variable [targetStream] is null.");

            if (this.FOOTER_CONTROLLER == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot clear pre-terminal progress footer because the transient progress footer controller is null.");

            return this.FOOTER_CONTROLLER.hideFooter();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing pre-terminal progress footer block clearing.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> commitFinal(
        TerminalFooterLine footerLine
    ) {
        try {
            if (!validateInputArgs(footerLine)) {
                // a final commit without a usable line must still deactivate the live
                // footer and restore the original output stream
                if (this.FOOTER_CONTROLLER != null)
                    this.FOOTER_CONTROLLER.commit();

                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");
            }

            if (!this.consoleAttached || this.liveOutputClosed)
                return ProcessingResult.success(LogStatus.INFO, "Pre-terminal progress live rendering is already inactive.", false);

            if (this.TARGET_STREAM == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot commit pre-terminal progress because variable [targetStream] is null.");

            if (this.FOOTER_CONTROLLER == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot commit pre-terminal progress because the transient progress footer controller is null.");

            ProcessingResult<Boolean> commitResult = this.FOOTER_CONTROLLER.commit();
            if (!commitResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot commit pre-terminal progress footer.");

            this.liveOutputClosed = true;

            return ProcessingResult.success(LogStatus.INFO, "Pre-terminal progress footer was deactivated.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing pre-terminal progress commit.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> renderCaption(
        TerminalFooterLine captionLine
    ) {
        try {
            if (!validateInputArgs(captionLine))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            if (!this.consoleAttached || this.liveOutputClosed)
                return ProcessingResult.success(LogStatus.INFO, "Pre-terminal progress live rendering is not active.", false);

            if (this.TARGET_STREAM == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot render pre-terminal progress caption because variable [targetStream] is null.");

            if (this.FOOTER_CONTROLLER == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot render pre-terminal progress caption because the transient progress footer controller is null.");

            // the caption is emitted once as a permanent scrollback line above the
            // transient footer through the same footer-aware write protocol; a
            // mid-line application output is never interrupted by the caption
            if (!this.FOOTER_CONTROLLER.fetchCursorAtLineStart())
                return ProcessingResult.success(LogStatus.INFO, "Pre-terminal progress caption was skipped because application output is mid-line.", false);

            byte[] captionBytes = (captionLine.getColoredText() + "\n").getBytes(StandardCharsets.UTF_8);
            this.FOOTER_CONTROLLER.writeAppChunk(this.TARGET_STREAM, captionBytes, 0, captionBytes.length);

            return ProcessingResult.success(LogStatus.INFO, "Pre-terminal progress caption line was emitted.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing pre-terminal progress caption rendering.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> clearCaption() {
        try {
            // the caption was emitted as a permanent scrollback line, so there is
            // no live caption row to deactivate
            return ProcessingResult.success(LogStatus.INFO, "Pre-terminal progress caption has no live row to clear.", false);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing pre-terminal progress caption clearing.", e);
        }
    }
}
