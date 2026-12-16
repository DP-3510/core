package io.github.dp3510.core;
// java
import java.util.ArrayList;
// mvn
// own
import io.github.dp3510.core.interfaces.terminal.LxTerminalProgressRendererInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalProgressRendererResolverInt;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class RecordingTerminalProgressRendererResolver implements LxTerminalProgressRendererResolverInt {

    // VARIABLES
    private final Object RECORD_LOCK;
    private final int terminalWidth;
    private final ArrayList<RecordingTerminalProgressRenderer> createdRenderers;

    // CONSTRUCTORS
    public RecordingTerminalProgressRendererResolver(
        int terminalWidth
    ) {
        this.RECORD_LOCK = new Object();
        this.terminalWidth = terminalWidth;
        this.createdRenderers = new ArrayList<>();
    }

    // GETTERS
    public ArrayList<RecordingTerminalProgressRenderer> fetchCreatedRenderers() {
        synchronized (RECORD_LOCK) {
            return new ArrayList<>(this.createdRenderers);
        }
    }

    public int fetchTotalRenderInvocationCount() {
        int totalCount = 0;
        ArrayList<RecordingTerminalProgressRenderer> renderersSnapshot = fetchCreatedRenderers();

        for (int i = 0; i < renderersSnapshot.size(); i++)
            totalCount = totalCount + renderersSnapshot.get(i).fetchRenderInvocationCount();

        return totalCount;
    }

    public int fetchTotalCommitInvocationCount() {
        int totalCount = 0;
        ArrayList<RecordingTerminalProgressRenderer> renderersSnapshot = fetchCreatedRenderers();

        for (int i = 0; i < renderersSnapshot.size(); i++)
            totalCount = totalCount + renderersSnapshot.get(i).fetchCommitInvocationCount();

        return totalCount;
    }

    public ArrayList<TerminalFooterLine> fetchAllRenderedLines() {
        ArrayList<TerminalFooterLine> allLines = new ArrayList<>();
        ArrayList<RecordingTerminalProgressRenderer> renderersSnapshot = fetchCreatedRenderers();

        for (int i = 0; i < renderersSnapshot.size(); i++)
            allLines.addAll(renderersSnapshot.get(i).fetchRenderedLines());

        return allLines;
    }

    public ArrayList<TerminalFooterLine> fetchAllCommittedLines() {
        ArrayList<TerminalFooterLine> allLines = new ArrayList<>();
        ArrayList<RecordingTerminalProgressRenderer> renderersSnapshot = fetchCreatedRenderers();

        for (int i = 0; i < renderersSnapshot.size(); i++)
            allLines.addAll(renderersSnapshot.get(i).fetchCommittedLines());

        return allLines;
    }

    // IMPL
    @Override
    public ProcessingResult<LxTerminalProgressRendererInt> processing() {
        RecordingTerminalProgressRenderer createdRenderer = new RecordingTerminalProgressRenderer(this.terminalWidth);

        synchronized (RECORD_LOCK) {
            this.createdRenderers.add(createdRenderer);
        }

        return ProcessingResult.success(LogStatus.INFO, "Recording test renderer was resolved.", createdRenderer);
    }
}
