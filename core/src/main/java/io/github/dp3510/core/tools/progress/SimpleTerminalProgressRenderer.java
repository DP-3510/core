package io.github.dp3510.core.tools.progress;
// java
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

public class SimpleTerminalProgressRenderer implements LxTerminalProgressBlockRendererInt {

    // VARIABLES
    private final int terminalWidth;

    // CONSTRUCTORS
    public SimpleTerminalProgressRenderer(
        int terminalWidth
    ) {
        this.terminalWidth = terminalWidth;
    }

    // GETTERS
    @Override
    public boolean isLive() { return false; }

    @Override
    public int fetchTerminalWidth() { return this.terminalWidth; }

    @Override
    public String fetchRendererName() { return "simple-state-only"; }

    // VALIDATORS
    private boolean validateInputArgs(
        TerminalFooterLine footerLine
    ) {
        try {
            if (!TerminalFooterLineValidator.validateStructure(footerLine))
                return false;

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating simple terminal progress renderer input arguments.", e);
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
                if (!TerminalFooterLineValidator.validateStructure(footerLines.get(i)))
                    return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating simple terminal progress renderer footer block input arguments.", e);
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

            return ProcessingResult.success(LogStatus.INFO, "Simple terminal progress rendering has no live frame.", false);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing simple terminal progress rendering.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> renderFooterBlock(
        TerminalFooterBlock footerBlock
    ) {
        try {
            if (!validateFooterBlockInputArgs(footerBlock))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            return ProcessingResult.success(LogStatus.INFO, "Simple terminal progress rendering has no live frame.", false);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing simple terminal progress footer block rendering.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> clearFooterBlock() {
        try {
            return ProcessingResult.success(LogStatus.INFO, "Simple terminal progress rendering has no live frame to clear.", false);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing simple terminal progress footer block clearing.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> commitFinal(
        TerminalFooterLine footerLine
    ) {
        try {
            if (!validateInputArgs(footerLine))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            return ProcessingResult.success(LogStatus.INFO, "Simple terminal progress rendering has no live frame to deactivate.", false);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing simple terminal progress commit.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> renderCaption(
        TerminalFooterLine captionLine
    ) {
        try {
            if (!validateInputArgs(captionLine))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            return ProcessingResult.success(LogStatus.INFO, "Simple terminal progress rendering has no live caption row.", false);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing simple terminal progress caption rendering.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> clearCaption() {
        try {
            return ProcessingResult.success(LogStatus.INFO, "Simple terminal progress rendering has no live caption row to clear.", false);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing simple terminal progress caption clearing.", e);
        }
    }
}
