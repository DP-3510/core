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

        String expectedPlain = "[" + repeatDots(72) + "] 0%";
        assertEquals(expectedPlain, footerLine.getPlainText());
        assertEquals(footerLine.getPlainText().length(), footerLine.getVisibleWidth());
        assertEquals(79, footerLine.getAllocatedVisibleWidth());
    }

    @Test
    public void testWidthEightyThirtyEightPercentHasExactCellCounts() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, false), 80);

        String expectedPlain = "[" + repeatHashes(27) + repeatDots(45) + "] 38%";
        assertEquals(expectedPlain, footerLine.getPlainText());
    }

    @Test
    public void testWidthEightyHundredPercentHasExactCellCounts() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(100, TerminalProgressStatus.COMPLETED, false), 80);

        String expectedPlain = "[" + repeatHashes(72) + "] 100%";
        assertEquals(expectedPlain, footerLine.getPlainText());
    }

    @Test
    public void testPlainTextContainsNoAnsiAndMatchesShape() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, false), 80);

        assertFalse(footerLine.getPlainText().contains("\u001B"));
        assertTrue(footerLine.getPlainText().matches("\\[#*\\.*\\] \\d+%"));
        assertFalse(footerLine.getPlainText().contains("<"));
        assertFalse(footerLine.getPlainText().contains(">"));
        assertFalse(footerLine.getPlainText().endsWith(" "));
    }

    @Test
    public void testRunningColorsWrapHashesGreenAndDigitsYellowOnly() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, false), 80);

        String expectedColored = "[" + GREEN + repeatHashes(27) + RESET + repeatDots(45) + "] " + YELLOW + "38" + RESET + "%";
        assertEquals(expectedColored, footerLine.getColoredText());
    }

    @Test
    public void testRunningZeroPercentOmitsEmptyGreenSegment() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(0, TerminalProgressStatus.RUNNING, false), 80);

        String expectedColored = "[" + repeatDots(72) + "] " + YELLOW + "0" + RESET + "%";
        assertEquals(expectedColored, footerLine.getColoredText());
        assertFalse(footerLine.getColoredText().contains(GREEN));
    }

    @Test
    public void testCompletedLineColorsFilledCellsAndPercentGreenOnly() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(100, TerminalProgressStatus.COMPLETED, false), 80);

        String expectedColored = "[" + GREEN + repeatHashes(72) + RESET + "] " + GREEN + "100" + RESET + "%";
        assertEquals(expectedColored, footerLine.getColoredText());
        assertFalse(footerLine.getColoredText().contains(YELLOW));
        assertFalse(footerLine.getColoredText().contains(RED));
    }

    @Test
    public void testStickyInterruptedRunningLineUsesRedCellsAndDigits() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, true), 80);

        String expectedColored = "[" + RED + repeatHashes(27) + RESET + repeatDots(45) + "] " + RED + "38" + RESET + "%";
        assertEquals(expectedColored, footerLine.getColoredText());
    }

    @Test
    public void testInterruptedFinalLineUsesRedCellsAndDigits() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.INTERRUPTED, true), 80);

        assertTrue(footerLine.getColoredText().contains(RED + repeatHashes(27) + RESET));
        assertTrue(footerLine.getColoredText().contains(RED + "38" + RESET));
        assertFalse(footerLine.getColoredText().contains(GREEN));
        assertFalse(footerLine.getColoredText().contains(YELLOW));
    }

    @Test
    public void testFailedFinalLineUsesRedCellsAndDigits() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.FAILED, false), 80);

        String expectedColored = "[" + RED + repeatHashes(27) + RESET + repeatDots(45) + "] " + RED + "38" + RESET + "%";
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

        String expectedPlain = "[" + repeatHashes(2) + repeatDots(3) + "] 50%";
        assertEquals(expectedPlain, footerLine.getPlainText());
        assertEquals(12, footerLine.getAllocatedVisibleWidth());
    }

    @Test
    public void testExactMinimumWidthUsesMinimumBar() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(100, TerminalProgressStatus.COMPLETED, false), 13);

        String expectedPlain = "[" + repeatHashes(5) + "] 100%";
        assertEquals(expectedPlain, footerLine.getPlainText());
        assertEquals(12, footerLine.getAllocatedVisibleWidth());
    }

    @Test
    public void testWidthFourteenUsesSixCellBar() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(50, TerminalProgressStatus.RUNNING, false), 14);

        String expectedPlain = "[" + repeatHashes(3) + repeatDots(3) + "] 50%";
        assertEquals(expectedPlain, footerLine.getPlainText());
        assertEquals(13, footerLine.getAllocatedVisibleWidth());
    }

    @Test
    public void testStepModeUsesFloorDerivedPercent() {
        TerminalFooterLine footerLine = buildLine(buildStepState(38, 5, 0, 13, TerminalProgressStatus.RUNNING, false), 80);

        assertTrue(footerLine.getPlainText().endsWith("] 38%"));
    }

    @Test
    public void testSkippedStepsCountTowardsPercent() {
        TerminalFooterLine footerLine = buildLine(buildStepState(53, 1, 6, 13, TerminalProgressStatus.RUNNING, false), 80);

        assertTrue(footerLine.getPlainText().endsWith("] 53%"));
    }

    @Test
    public void testCompletedStepModeRequiresFullCoverage() {
        TerminalFooterLine footerLine = buildLine(buildStepState(100, 7, 6, 13, TerminalProgressStatus.COMPLETED, false), 80);

        assertTrue(footerLine.getPlainText().endsWith("] 100%"));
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
