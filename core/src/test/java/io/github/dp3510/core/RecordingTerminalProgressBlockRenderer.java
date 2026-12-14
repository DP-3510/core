package io.github.dp3510.core;
// java
import java.util.ArrayList;
import java.util.List;
// mvn
// own
import io.github.dp3510.core.interfaces.LxTerminalProgressBlockRendererInt;
import io.github.dp3510.core.terminal.tools.TerminalFooterBlock;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class RecordingTerminalProgressBlockRenderer implements LxTerminalProgressBlockRendererInt {

    // VARIABLES
    private final Object RECORD_LOCK;
    private final int terminalWidth;

    private final ArrayList<TerminalFooterBlock> renderedBlocks;
    private final ArrayList<TerminalFooterLine> committedLines;
    private final ArrayList<TerminalFooterLine> renderedCaptionLines;

    private int renderBlockInvocationCount;
    private int commitInvocationCount;
    private int renderCaptionInvocationCount;
    private int clearCaptionInvocationCount;
    private int clearBlockInvocationCount;
    private boolean live;

    // CONSTRUCTORS
    public RecordingTerminalProgressBlockRenderer(
        int terminalWidth
    ) {
        this.RECORD_LOCK = new Object();
        this.terminalWidth = terminalWidth;

        this.renderedBlocks = new ArrayList<>();
        this.committedLines = new ArrayList<>();
        this.renderedCaptionLines = new ArrayList<>();

        this.renderBlockInvocationCount = 0;
        this.commitInvocationCount = 0;
        this.renderCaptionInvocationCount = 0;
        this.clearCaptionInvocationCount = 0;
        this.clearBlockInvocationCount = 0;
        this.live = true;
    }

    // GETTERS
    @Override
    public boolean isLive() {
        synchronized (RECORD_LOCK) {
            return this.live;
        }
    }

    @Override
    public int fetchTerminalWidth() { return this.terminalWidth; }

    @Override
    public String fetchRendererName() { return "recording-block-renderer"; }

    public int fetchRenderBlockInvocationCount() {
        synchronized (RECORD_LOCK) {
            return this.renderBlockInvocationCount;
        }
    }

    public int fetchCommitInvocationCount() {
        synchronized (RECORD_LOCK) {
            return this.commitInvocationCount;
        }
    }

    public int fetchRenderCaptionInvocationCount() {
        synchronized (RECORD_LOCK) {
            return this.renderCaptionInvocationCount;
        }
    }

    public int fetchClearCaptionInvocationCount() {
        synchronized (RECORD_LOCK) {
            return this.clearCaptionInvocationCount;
        }
    }

    public int fetchClearBlockInvocationCount() {
        synchronized (RECORD_LOCK) {
            return this.clearBlockInvocationCount;
        }
    }

    public ArrayList<TerminalFooterBlock> fetchRenderedBlocks() {
        synchronized (RECORD_LOCK) {
            return new ArrayList<>(this.renderedBlocks);
        }
    }

    public TerminalFooterBlock fetchLastRenderedBlock() {
        synchronized (RECORD_LOCK) {
            if (this.renderedBlocks.isEmpty())
                return null;

            return this.renderedBlocks.get(this.renderedBlocks.size() - 1);
        }
    }

    public ArrayList<TerminalFooterLine> fetchCommittedLines() {
        synchronized (RECORD_LOCK) {
            return new ArrayList<>(this.committedLines);
        }
    }

    public ArrayList<TerminalFooterLine> fetchRenderedCaptionLines() {
        synchronized (RECORD_LOCK) {
            return new ArrayList<>(this.renderedCaptionLines);
        }
    }

    // WRITE
    public void setLive(
        boolean live
    ) {
        synchronized (RECORD_LOCK) {
            this.live = live;
        }
    }

    // IMPL
    @Override
    public ProcessingResult<Boolean> render(
        TerminalFooterLine footerLine
    ) {
        // the composite display only pushes whole blocks; a bare single-line
        // render is recorded as a one-row block so both entry points agree
        if (footerLine == null)
            return ProcessingResult.error(LogStatus.ERROR, "Variable [footerLine] is null.");

        return renderFooterBlock(new TerminalFooterBlock(List.of(footerLine)));
    }

    @Override
    public ProcessingResult<Boolean> renderFooterBlock(
        TerminalFooterBlock footerBlock
    ) {
        synchronized (RECORD_LOCK) {
            this.renderBlockInvocationCount++;

            if (footerBlock != null)
                this.renderedBlocks.add(footerBlock);
        }

        return ProcessingResult.success(LogStatus.INFO, "Recording block renderer captured a footer block.", true);
    }

    @Override
    public ProcessingResult<Boolean> clearFooterBlock() {
        synchronized (RECORD_LOCK) {
            this.clearBlockInvocationCount++;
        }

        return ProcessingResult.success(LogStatus.INFO, "Recording block renderer cleared the footer block.", true);
    }

    @Override
    public ProcessingResult<Boolean> commitFinal(
        TerminalFooterLine footerLine
    ) {
        synchronized (RECORD_LOCK) {
            this.commitInvocationCount++;
            this.committedLines.add(footerLine);
        }

        return ProcessingResult.success(LogStatus.INFO, "Recording block renderer captured a final commit.", true);
    }

    @Override
    public ProcessingResult<Boolean> renderCaption(
        TerminalFooterLine captionLine
    ) {
        synchronized (RECORD_LOCK) {
            this.renderCaptionInvocationCount++;
            this.renderedCaptionLines.add(captionLine);
        }

        return ProcessingResult.success(LogStatus.INFO, "Recording block renderer captured a caption.", true);
    }

    @Override
    public ProcessingResult<Boolean> clearCaption() {
        synchronized (RECORD_LOCK) {
            this.clearCaptionInvocationCount++;
        }

        return ProcessingResult.success(LogStatus.INFO, "Recording block renderer cleared the caption.", true);
    }
}
