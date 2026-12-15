package io.github.dp3510.core.terminal.tools;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.progress.TerminalProgressLineBuilderModule;
import io.github.dp3510.core.tools.progress.TerminalProgressMode;
import io.github.dp3510.core.tools.progress.TerminalProgressState;
import io.github.dp3510.core.tools.progress.TerminalProgressStatus;

public class TerminalFooterLineValidatorTest {

    // SUPPORT
    private TerminalFooterLine buildProgressLine(
        int terminalWidth
    ) {
        TerminalProgressState state = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 38, 0, 0, 0, TerminalProgressStatus.RUNNING, false, 1, System.nanoTime(), null, -1, 0, System.nanoTime());

        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilderModule().processing(state, terminalWidth);
        assertTrue(lineResult.getSuccess());
        return lineResult.getData();
    }

    private TerminalFooterLine buildHandMadeLine(
        int visibleWidth,
        int allocatedVisibleWidth
    ) {
        String plainText = TestSupport.repeatChars('x', visibleWidth);
        return new TerminalFooterLine(plainText, plainText, visibleWidth, allocatedVisibleWidth);
    }

    // TESTS
    @Test
    public void testExactFitAllocatedWidthEqualsTerminalWidthIsAccepted() {
        // the smallest rendered line is 71 columns wide (MIN_LINE_WIDTH)
        TerminalFooterLine footerLine = buildProgressLine(72);

        assertEquals(71, footerLine.getAllocatedVisibleWidth());
        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 71));
        assertFalse(TerminalFooterLineValidator.validateWidth(footerLine, 70));
    }

    @Test
    public void testProgressLineSpansFullTerminalWidth() {
        TerminalFooterLine footerLine = buildProgressLine(80);

        assertEquals(79, footerLine.getAllocatedVisibleWidth());
        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 80));
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 79));
        assertFalse(TerminalFooterLineValidator.validateWidth(footerLine, 78));
    }

    @Test
    public void testHandMadeExactFitLinePassesStructureAndWidth() {
        TerminalFooterLine footerLine = buildHandMadeLine(40, 40);

        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 40));
        assertFalse(TerminalFooterLineValidator.validateWidth(footerLine, 39));
    }

    @Test
    public void testAllocatedWidthAboveTerminalWidthIsRejected() {
        TerminalFooterLine footerLine = buildHandMadeLine(40, 41);

        // the structure is still valid: allocation may exceed the visible width
        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
        assertFalse(TerminalFooterLineValidator.validateWidth(footerLine, 40));
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 41));
    }

    @Test
    public void testNullLineAndInvalidWidthAreRejected() {
        TerminalFooterLine footerLine = buildHandMadeLine(40, 40);

        assertFalse(TerminalFooterLineValidator.validateStructure(null));
        assertFalse(TerminalFooterLineValidator.validateWidth(null, 80));
        assertFalse(TerminalFooterLineValidator.validateWidth(footerLine, 0));
        assertFalse(TerminalFooterLineValidator.validateWidth(footerLine, -3));
    }

    @Test
    public void testVisibleWidthMismatchIsRejected() {
        String plainText = TestSupport.repeatChars('x', 40);
        TerminalFooterLine footerLine = new TerminalFooterLine(plainText, plainText, 39, 40);

        assertFalse(TerminalFooterLineValidator.validateStructure(footerLine));
    }
}
