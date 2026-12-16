package io.github.dp3510.core.terminal.tools;
// java
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Immutable multi-line footer block (a list of
 * {@link TerminalFooterLine}s) pushed through
 * {@code LxTerminalProgressBlockRendererInt}; invalid line lists are
 * rejected at construction (empty block stored) and the line list is
 * exposed as an unmodifiable view.
 *
 * @since 2.0.0-beta
 */
public final class TerminalFooterBlock {

    // VARIABLES
    private final List<TerminalFooterLine> LINES;
    private final int VISIBLE_WIDTH;

    // CONSTRUCTORS
    public TerminalFooterBlock(
        List<TerminalFooterLine> lines
    ) {
        if (validateLines(lines))
            this.LINES = Collections.unmodifiableList(new ArrayList<>(lines));
        else
            this.LINES = Collections.emptyList();

        this.VISIBLE_WIDTH = fetchVisibleWidth(this.LINES);
    }

    // GETTERS
    public List<TerminalFooterLine> getLines() { return this.LINES; }
    public int getVisibleWidth() { return this.VISIBLE_WIDTH; }

    // VALIDATORS
    private boolean validateLines(
        List<TerminalFooterLine> lines
    ) {
        try {
            if (lines == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [lines] is null.");
                return false;
            }

            if (lines.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [lines] is empty.");
                return false;
            }

            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i) == null) {
                    ProcessingResult.error(LogStatus.ERROR, "Variable [lines] contains a null line at index [" + i + "].");
                    return false;
                }
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal footer block lines.", e);
            return false;
        }
    }

    // TOOLS
    private static int fetchVisibleWidth(
        List<TerminalFooterLine> lines
    ) {
        int visibleWidth = 0;

        for (int i = 0; i < lines.size(); i++) {
            TerminalFooterLine line = lines.get(i);
            if (line == null)
                continue;

            if (line.getAllocatedVisibleWidth() > visibleWidth)
                visibleWidth = line.getAllocatedVisibleWidth();
        }

        return visibleWidth;
    }
}
