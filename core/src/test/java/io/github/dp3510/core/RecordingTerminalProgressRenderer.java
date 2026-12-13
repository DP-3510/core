package io.github.dp3510.core;
// java
import java.util.ArrayList;
// mvn
// own
import io.github.dp3510.core.interfaces.LxTerminalProgressRendererInt;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class RecordingTerminalProgressRenderer implements LxTerminalProgressRendererInt {

    // VARIABLES
    private final Object RECORD_LOCK;
    private final int terminalWidth;

    private final ArrayList<TerminalFooterLine> renderedLines;
    private final ArrayList<TerminalFooterLine> committedLines;
    private final ArrayList<TerminalFooterLine> renderedCaptionLines;

    private int renderInvocationCount;
    private int commitInvocationCount;
    private int renderCaptionInvocationCount;
    private int clearCaptionInvocationCount;
    private boolean failOnRender;
    private boolean failOnCommit;

    // CONSTRUCTORS
    public RecordingTerminalProgressRenderer(
        int terminalWidth
    ) {
        this.RECORD_LOCK = new Object();
        this.terminalWidth = terminalWidth;

        this.renderedLines = new ArrayList<>();
        this.committedLines = new ArrayList<>();
        this.renderedCaptionLines = new ArrayList<>();

        this.renderInvocationCount = 0;
        this.commitInvocationCount = 0;
        this.renderCaptionInvocationCount = 0;
        this.clearCaptionInvocationCount = 0;
        this.failOnRender = false;
        this.failOnCommit = false;
    }

    // GETTERS
    @Override
    public boolean isLive() { return true; }

    @Override
    public int fetchTerminalWidth() { return this.terminalWidth; }

    @Override
    public String fetchRendererName() { return "recording-test-renderer"; }

    public int fetchRenderInvocationCount() {
        synchronized (RECORD_LOCK) {
            return this.renderInvocationCount;
        }
    }

    public int fetchCommitInvocationCount() {
        synchronized (RECORD_LOCK) {
            return this.commitInvocationCount;
        }
    }

    public ArrayList<TerminalFooterLine> fetchRenderedLines() {
        synchronized (RECORD_LOCK) {
            return new ArrayList<>(this.renderedLines);
        }
    }

    public ArrayList<TerminalFooterLine> fetchCommittedLines() {
        synchronized (RECORD_LOCK) {
            return new ArrayList<>(this.committedLines);
        }
    }

    public TerminalFooterLine fetchLastRenderedLine() {
        synchronized (RECORD_LOCK) {
            if (this.renderedLines.isEmpty())
                return null;

            return this.renderedLines.get(this.renderedLines.size() - 1);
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

    public ArrayList<TerminalFooterLine> fetchRenderedCaptionLines() {
        synchronized (RECORD_LOCK) {
            return new ArrayList<>(this.renderedCaptionLines);
        }
    }

    // WRITE
    public void failOnRender(
        boolean failOnRender
    ) {
        synchronized (RECORD_LOCK) {
            this.failOnRender = failOnRender;
        }
    }

    public void failOnCommit(
        boolean failOnCommit
    ) {
        synchronized (RECORD_LOCK) {
            this.failOnCommit = failOnCommit;
        }
    }

    // IMPL
    @Override
    public ProcessingResult<Boolean> render(
        TerminalFooterLine footerLine
    ) {
        synchronized (RECORD_LOCK) {
            this.renderInvocationCount++;

            if (this.failOnRender)
                return ProcessingResult.error(LogStatus.ERROR, "Recording renderer was configured to fail rendering.");

            this.renderedLines.add(footerLine);
        }

        return ProcessingResult.success(LogStatus.INFO, "Recording renderer captured a frame.", true);
    }

    @Override
    public ProcessingResult<Boolean> commitFinal(
        TerminalFooterLine footerLine
    ) {
        synchronized (RECORD_LOCK) {
            this.commitInvocationCount++;

            if (this.failOnCommit)
                return ProcessingResult.error(LogStatus.ERROR, "Recording renderer was configured to fail the final commit.");

            this.committedLines.add(footerLine);
        }

        return ProcessingResult.success(LogStatus.INFO, "Recording renderer captured a final commit.", true);
    }

    @Override
    public ProcessingResult<Boolean> renderCaption(
        TerminalFooterLine captionLine
    ) {
        synchronized (RECORD_LOCK) {
            this.renderCaptionInvocationCount++;
            this.renderedCaptionLines.add(captionLine);
        }

        return ProcessingResult.success(LogStatus.INFO, "Recording renderer captured a caption.", true);
    }

    @Override
    public ProcessingResult<Boolean> clearCaption() {
        synchronized (RECORD_LOCK) {
            this.clearCaptionInvocationCount++;
        }

        return ProcessingResult.success(LogStatus.INFO, "Recording renderer cleared the caption.", true);
    }
}
