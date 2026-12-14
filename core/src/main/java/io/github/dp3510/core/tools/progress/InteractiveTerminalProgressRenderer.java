package io.github.dp3510.core.tools.progress;
// java
import java.util.List;
// mvn
// own
import io.github.dp3510.core.interfaces.LxTerminalLeaseOwnerInt;
import io.github.dp3510.core.interfaces.LxTerminalProgressBlockRendererInt;
import io.github.dp3510.core.interfaces.LxTerminalProgressRendererInt;
import io.github.dp3510.core.terminal.tools.ConsoleController;
import io.github.dp3510.core.terminal.tools.TerminalFooterBlock;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.terminal.tools.TerminalFooterLineValidator;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class InteractiveTerminalProgressRenderer implements LxTerminalProgressBlockRendererInt, LxTerminalLeaseOwnerInt {

    // VARIABLES
    private final ConsoleController CONSOLE_CONTROLLER;
    private final Object FOOTER_OWNER;

    // the session stays alive until the final commit path has run; after it the
    // renderer can never hold the footer lease legitimately again, so a lease
    // still recorded under its owner is stale and may be reclaimed
    private volatile boolean footerSessionAlive;

    // CONSTRUCTORS
    public InteractiveTerminalProgressRenderer(
        ConsoleController consoleController
    ) {
        this.CONSOLE_CONTROLLER = consoleController;
        this.FOOTER_OWNER = this;
        this.footerSessionAlive = true;
    }

    // GETTERS
    @Override
    public boolean isLive() { return this.CONSOLE_CONTROLLER != null; }

    @Override
    public boolean isLeaseOwnerAlive() { return this.footerSessionAlive; }

    @Override
    public int fetchTerminalWidth() {
        if (this.CONSOLE_CONTROLLER == null)
            return TerminalProgressLineBuilder.DEFAULT_TERMINAL_WIDTH;
        return this.CONSOLE_CONTROLLER.fetchTerminalWidth();
    }

    @Override
    public String fetchRendererName() { return "interactive-footer"; }

    // VALIDATORS
    private boolean validateInputArgs(
        TerminalFooterLine footerLine
    ) {
        try {
            if (this.CONSOLE_CONTROLLER == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [consoleController] is null.");
                return false;
            }

            if (!TerminalFooterLineValidator.validateStructure(footerLine))
                return false;

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating interactive terminal progress renderer input arguments.", e);
            return false;
        }
    }

    private boolean validateFooterBlockInputArgs(
        TerminalFooterBlock footerBlock
    ) {
        try {
            if (this.CONSOLE_CONTROLLER == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [consoleController] is null.");
                return false;
            }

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

                if (!TerminalFooterLineValidator.validateWidth(footerLine, this.CONSOLE_CONTROLLER.fetchTerminalWidth()))
                    return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating interactive terminal progress renderer footer block input arguments.", e);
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

            return CONSOLE_CONTROLLER.renderFooterLine(footerLine, this.FOOTER_OWNER);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while rendering interactive terminal progress.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> renderFooterBlock(
        TerminalFooterBlock footerBlock
    ) {
        try {
            if (!validateFooterBlockInputArgs(footerBlock))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            return CONSOLE_CONTROLLER.renderFooterBlock(footerBlock, this.FOOTER_OWNER);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while rendering interactive terminal progress footer block.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> clearFooterBlock() {
        try {
            if (this.CONSOLE_CONTROLLER == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [consoleController] is null.");

            // releasing the footer lease erases the drawn block and frees the
            // console footer slot without ending this renderer session
            return CONSOLE_CONTROLLER.releaseFooterLease(this.FOOTER_OWNER);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while clearing interactive terminal progress footer block.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> commitFinal(
        TerminalFooterLine footerLine
    ) {
        try {
            // the caption row shares the footer session lifecycle: it is released
            // before the final commit so no caption row can outlive the session
            if (this.CONSOLE_CONTROLLER != null)
                this.CONSOLE_CONTROLLER.releaseCaptionLease(this.FOOTER_OWNER);

            if (!validateInputArgs(footerLine)) {
                // a final commit without a usable line must still release the console
                // footer lease so the live frame is never left owned forever
                if (this.CONSOLE_CONTROLLER != null)
                    this.CONSOLE_CONTROLLER.releaseFooterLease(this.FOOTER_OWNER);

                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");
            }

            return CONSOLE_CONTROLLER.commitFooterLine(footerLine, this.FOOTER_OWNER);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while committing interactive terminal progress.", e);
        }
        finally {
            // once the final commit path ran, this session can never own the
            // footer lease legitimately again; a lease it still holds is stale
            this.footerSessionAlive = false;
        }
    }

    @Override
    public ProcessingResult<Boolean> renderCaption(
        TerminalFooterLine captionLine
    ) {
        try {
            if (!validateInputArgs(captionLine))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            return CONSOLE_CONTROLLER.renderCaptionLine(captionLine, this.FOOTER_OWNER);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while rendering interactive terminal progress caption.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> clearCaption() {
        try {
            if (this.CONSOLE_CONTROLLER == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [consoleController] is null.");

            return CONSOLE_CONTROLLER.releaseCaptionLease(this.FOOTER_OWNER);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while clearing interactive terminal progress caption.", e);
        }
    }
}
