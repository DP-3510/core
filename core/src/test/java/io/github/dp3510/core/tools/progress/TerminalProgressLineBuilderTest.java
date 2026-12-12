package io.github.dp3510.core.tools.progress;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.terminal.tools.TerminalFooterLineValidator;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class TerminalProgressLineBuilderTest {

    private static final String RESET = "\u001B[0m";
    private static final String GREEN = "\u001B[32m";
    private static final String YELLOW = "\u001B[33m";
    private static final String RED = "\u001B[31m";

    // SUPPORT
    private TerminalProgressState buildPercentState(
        int percent,
        TerminalProgressStatus status,
        boolean interrupted
    ) {
        return new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, percent, 0, 0, 0, status, interrupted, 1);
    }

    private TerminalProgressState buildStepState(
        int percent,
        long completedSteps,
        long skippedSteps,
        long totalSteps,
        TerminalProgressStatus status,
        boolean interrupted
    ) {
        return new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.STEPS, percent, completedSteps, skippedSteps, totalSteps, status, interrupted, 1);
    }

    private TerminalFooterLine buildLine(
        TerminalProgressState state,
        int terminalWidth
    ) {
        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilder().processing(state, terminalWidth);
        assertTrue(lineResult.getSuccess());
        assertNotNull(lineResult.getData());
        return lineResult.getData();
    }

    // TESTS
    @Test
    public void testWidthEightyZeroPercentHasExactShape() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(0, TerminalProgressStatus.RUNNING, false), 80);

        String expectedPlain = padRightVisible("[" + repeatDots(69) + "] 0 %", 80);
        assertEquals(expectedPlain, footerLine.getPlainText());
        assertEquals(footerLine.getPlainText().length(), footerLine.getVisibleWidth());
        assertEquals(80, footerLine.getVisibleWidth());
        assertEquals(80, footerLine.getAllocatedVisibleWidth());
    }

    @Test
    public void testWidthEightyThirtyEightPercentHasExactCellCounts() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, false), 80);

        String expectedPlain = padRightVisible("[" + repeatHashes(26) + repeatDots(43) + "] 38 %", 80);
        assertEquals(expectedPlain, footerLine.getPlainText());
    }

    @Test
    public void testWidthEightyHundredPercentHasExactCellCounts() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(100, TerminalProgressStatus.COMPLETED, false), 80);

        String expectedPlain = padRightVisible("[" + repeatHashes(69) + "] 100 %", 80);
        assertEquals(expectedPlain, footerLine.getPlainText());
    }

    @Test
    public void testPlainTextContainsNoAnsiAndMatchesShape() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, false), 80);

        assertFalse(footerLine.getPlainText().contains("\u001B"));
        assertTrue(footerLine.getPlainText().matches("\\[#*\\.*\\] \\d+(\\.\\d+)? % *"));
        assertFalse(footerLine.getPlainText().contains("<"));
        assertFalse(footerLine.getPlainText().contains(">"));
        assertEquals(80, footerLine.getPlainText().length());
    }

    @Test
    public void testRunningColorsWrapHashesAndDigitsYellowOnly() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, false), 80);

        String expectedColored = padRightVisible("[" + YELLOW + repeatHashes(26) + RESET + repeatDots(43) + "] " + YELLOW + "38" + RESET + " %", 80);
        assertEquals(expectedColored, footerLine.getColoredText());
    }

    @Test
    public void testRunningZeroPercentOmitsEmptyFilledSegment() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(0, TerminalProgressStatus.RUNNING, false), 80);

        String expectedColored = padRightVisible("[" + repeatDots(69) + "] " + YELLOW + "0" + RESET + " %", 80);
        assertEquals(expectedColored, footerLine.getColoredText());
        assertFalse(footerLine.getColoredText().contains(GREEN));
    }

    @Test
    public void testCompletedLineColorsFilledCellsAndPercentGreenOnly() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(100, TerminalProgressStatus.COMPLETED, false), 80);

        String expectedColored = padRightVisible("[" + GREEN + repeatHashes(69) + RESET + "] " + GREEN + "100" + RESET + " %", 80);
        assertEquals(expectedColored, footerLine.getColoredText());
        assertFalse(footerLine.getColoredText().contains(YELLOW));
        assertFalse(footerLine.getColoredText().contains(RED));
    }

    @Test
    public void testStickyInterruptedRunningLineUsesRedCellsAndDigits() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, true), 80);

        String expectedColored = padRightVisible("[" + RED + repeatHashes(26) + RESET + repeatDots(43) + "] " + RED + "38" + RESET + " %", 80);
        assertEquals(expectedColored, footerLine.getColoredText());
    }

    @Test
    public void testInterruptedFinalLineUsesRedCellsAndDigits() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.INTERRUPTED, true), 80);

        assertTrue(footerLine.getColoredText().contains(RED + repeatHashes(26) + RESET));
        assertTrue(footerLine.getColoredText().contains(RED + "38" + RESET));
        assertFalse(footerLine.getColoredText().contains(GREEN));
        assertFalse(footerLine.getColoredText().contains(YELLOW));
    }

    @Test
    public void testFailedFinalLineUsesRedCellsAndDigits() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.FAILED, false), 80);

        String expectedColored = padRightVisible("[" + RED + repeatHashes(26) + RESET + repeatDots(43) + "] " + RED + "38" + RESET + " %", 80);
        assertEquals(expectedColored, footerLine.getColoredText());
    }

    @Test
    public void testColoredTextContainsOnlyColorSequences() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, false), 80);

        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
    }

    @Test
    public void testWidthBelowMinimumIsNormalizedForFormatting() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(50, TerminalProgressStatus.RUNNING, false), 5);

        String expectedPlain = "[" + repeatHashes(1) + repeatDots(2) + "] 50 %";
        assertEquals(expectedPlain, footerLine.getPlainText());
        assertEquals(10, footerLine.getAllocatedVisibleWidth());
        assertFalse(TerminalFooterLineValidator.validateWidth(footerLine, 5));
    }

    @Test
    public void testExactMinimumWidthUsesMinimumBar() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(100, TerminalProgressStatus.COMPLETED, false), 13);

        String expectedPlain = padRightVisible("[" + repeatHashes(3) + "] 100 %", 13);
        assertEquals(expectedPlain, footerLine.getPlainText());
        assertEquals(13, footerLine.getAllocatedVisibleWidth());
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 13));
    }

    @Test
    public void testWidthFourteenUsesMinimumBar() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(50, TerminalProgressStatus.RUNNING, false), 14);

        String expectedPlain = padRightVisible("[" + repeatHashes(1) + repeatDots(2) + "] 50 %", 14);
        assertEquals(expectedPlain, footerLine.getPlainText());
        assertEquals(14, footerLine.getAllocatedVisibleWidth());
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 14));
    }

    @Test
    public void testLineIsPaddedToFullTerminalWidth() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(0, TerminalProgressStatus.RUNNING, false), 80);

        int expectedBarWidth = 80 - TerminalProgressLineBuilder.FIXED_VISIBLE_OVERHEAD - TerminalProgressLineBuilder.WRAP_SAFETY_MARGIN;
        assertEquals(69, expectedBarWidth);
        assertEquals(80, footerLine.getVisibleWidth());
        assertEquals(80, footerLine.getAllocatedVisibleWidth());
        assertEquals(footerLine.getPlainText().length(), footerLine.getVisibleWidth());
        assertTrue(footerLine.getPlainText().contains("[" + repeatDots(expectedBarWidth) + "]"));
        assertEquals(80, io.github.dp3510.core.TestSupport.stripAnsiSequences(footerLine.getColoredText()).length());
        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 80));
    }

    @Test
    public void testColoredTextPaddingIsMeasuredByVisibleWidth() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, false), 80);

        // ANSI escape bytes must not count toward the padding: the visible
        // (ANSI-stripped) colored text occupies exactly the allocated width
        assertEquals(footerLine.getAllocatedVisibleWidth(), io.github.dp3510.core.TestSupport.stripAnsiSequences(footerLine.getColoredText()).length());
        assertEquals(footerLine.getPlainText(), io.github.dp3510.core.TestSupport.stripAnsiSequences(footerLine.getColoredText()));
        assertTrue(footerLine.getColoredText().endsWith("    "));
    }

    @Test
    public void testStepModeDisplaysPrecisePercent() {
        TerminalFooterLine footerLine = buildLine(buildStepState(38, 5, 0, 13, TerminalProgressStatus.RUNNING, false), 80);

        assertTrue(footerLine.getPlainText().trim().endsWith("] 38.46 %"));
    }

    @Test
    public void testSkippedStepsCountTowardsPercent() {
        TerminalFooterLine footerLine = buildLine(buildStepState(53, 1, 6, 13, TerminalProgressStatus.RUNNING, false), 80);

        assertTrue(footerLine.getPlainText().trim().endsWith("] 53.85 %"));
    }

    @Test
    public void testCompletedStepModeRequiresFullCoverage() {
        TerminalFooterLine footerLine = buildLine(buildStepState(100, 7, 6, 13, TerminalProgressStatus.COMPLETED, false), 80);

        assertTrue(footerLine.getPlainText().trim().endsWith("] 100 %"));
    }

    @Test
    public void testNullStateIsRejected() {
        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilder().processing(null, 80);

        assertFalse(lineResult.getSuccess());
    }

    @Test
    public void testInvalidWidthIsRejected() {
        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilder().processing(buildPercentState(38, TerminalProgressStatus.RUNNING, false), 0);

        assertFalse(lineResult.getSuccess());
    }

    @Test
    public void testInvalidPercentIsRejected() {
        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilder().processing(buildPercentState(101, TerminalProgressStatus.RUNNING, false), 80);

        assertFalse(lineResult.getSuccess());
    }

    @Test
    public void testStepModeRejectsPercentMismatch() {
        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilder().processing(buildStepState(50, 5, 0, 13, TerminalProgressStatus.RUNNING, false), 80);

        assertFalse(lineResult.getSuccess());
    }

    @Test
    public void testPercentModeRejectsNonZeroStepCounts() {
        TerminalProgressState invalidState = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 38, 1, 0, 5, TerminalProgressStatus.RUNNING, false, 1);

        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilder().processing(invalidState, 80);

        assertFalse(lineResult.getSuccess());
    }

    @Test
    public void testCompletedStatusRejectsInterruptedFlag() {
        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilder().processing(buildPercentState(100, TerminalProgressStatus.COMPLETED, true), 80);

        assertFalse(lineResult.getSuccess());
    }

    @Test
    public void testFailedStatusRejectsInterruptedFlag() {
        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilder().processing(buildPercentState(38, TerminalProgressStatus.FAILED, true), 80);

        assertFalse(lineResult.getSuccess());
    }

    // TOOLS
    private String padRightVisible(
        String text,
        int width
    ) {
        int visibleLength = io.github.dp3510.core.TestSupport.stripAnsiSequences(text).length();
        int padding = width - visibleLength;

        if (padding <= 0)
            return text;

        return text + io.github.dp3510.core.TestSupport.repeatChars(' ', padding);
    }

    private String repeatHashes(
        int count
    ) {
        return io.github.dp3510.core.TestSupport.repeatChars('#', count);
    }

    private String repeatDots(
        int count
    ) {
        return io.github.dp3510.core.TestSupport.repeatChars('.', count);
    }
}
