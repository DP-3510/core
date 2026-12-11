package io.github.dp3510.core.terminal.tools;
// java
// mvn
// own

public final class TerminalFooterLine {

    // VARIABLES
    private final String COLORED_TEXT;
    private final String PLAIN_TEXT;
    private final int VISIBLE_WIDTH;
    private final int ALLOCATED_VISIBLE_WIDTH;

    // CONSTRUCTORS
    public TerminalFooterLine(
        String coloredText,
        String plainText,
        int visibleWidth,
        int allocatedVisibleWidth
    ) {
        this.COLORED_TEXT = coloredText;
        this.PLAIN_TEXT = plainText;
        this.VISIBLE_WIDTH = visibleWidth;
        this.ALLOCATED_VISIBLE_WIDTH = allocatedVisibleWidth;
    }

    // GETTERS
    public String getColoredText() { return this.COLORED_TEXT; }
    public String getPlainText() { return this.PLAIN_TEXT; }
    public int getVisibleWidth() { return this.VISIBLE_WIDTH; }
    public int getAllocatedVisibleWidth() { return this.ALLOCATED_VISIBLE_WIDTH; }
}
