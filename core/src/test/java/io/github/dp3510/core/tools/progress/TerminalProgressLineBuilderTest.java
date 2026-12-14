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
        return new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, percent, 0, 0, 0, status, interrupted, 1, System.nanoTime(), null, -1, 0, System.nanoTime());
    }

    private TerminalProgressState buildStepState(
        int percent,
        long completedSteps,
        long skippedSteps,
        long totalSteps,
        TerminalProgressStatus status,
        boolean interrupted
    ) {
        return new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.STEPS, percent, completedSteps, skippedSteps, totalSteps, status, interrupted, 1, System.nanoTime(), null, -1, 0, System.nanoTime());
    }

    private TerminalProgressState buildPercentStateWithDescription(
        int percent,
        TerminalProgressStatus status,
        boolean interrupted,
        String progressDescription
    ) {
        return new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, percent, 0, 0, 0, status, interrupted, 1, System.nanoTime(), progressDescription, -1, 0, System.nanoTime());
    }

    private TerminalFooterLine buildLine(
        TerminalProgressState state,
        int terminalWidth
    ) {
        return buildLine(state, terminalWidth, false);
    }

    private TerminalFooterLine buildLine(
        TerminalProgressState state,
        int terminalWidth,
        boolean frontierCellFilled
    ) {
        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilder().processing(state, terminalWidth, frontierCellFilled);
        assertTrue(lineResult.getSuccess());
        assertNotNull(lineResult.getData());
        return lineResult.getData();
    }

    // TESTS
    @Test
    public void testWidthEightyZeroPercentHasExactShape() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(0, TerminalProgressStatus.RUNNING, false), 80);

        String expectedPlain = padRightVisible("[" + repeatDots(15) + "] 0 %", 26);
        assertEquals(expectedPlain, footerLine.getPlainText());
        assertEquals(footerLine.getPlainText().length(), footerLine.getVisibleWidth());
        assertEquals(26, footerLine.getVisibleWidth());
        assertEquals(26, footerLine.getAllocatedVisibleWidth());
    }

    @Test
    public void testWidthEightyThirtyEightPercentHasExactCellCounts() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, false), 80);

        String expectedPlain = padRightVisible("[" + repeatHashes(5) + repeatDots(10) + "] 38 %", 26);
        assertEquals(expectedPlain, footerLine.getPlainText());
    }

    @Test
    public void testWidthEightyHundredPercentHasExactCellCounts() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(100, TerminalProgressStatus.COMPLETED, false), 80);

        String expectedPlain = padRightVisible("[" + repeatHashes(15) + "] 100 %", 26);
        assertEquals(expectedPlain, footerLine.getPlainText());
    }

    @Test
    public void testPlainTextContainsNoAnsiAndMatchesShape() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, false), 80);

        assertFalse(footerLine.getPlainText().contains("\u001B"));
        assertTrue(footerLine.getPlainText().matches("\\[#*\\.*\\] \\d+(\\.\\d+)? % *"));
        assertFalse(footerLine.getPlainText().contains("<"));
        assertFalse(footerLine.getPlainText().contains(">"));
        assertEquals(26, footerLine.getPlainText().length());
    }

    @Test
    public void testRunningColorsWrapHashesAndDigitsYellowOnly() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, false), 80);

        String expectedColored = padRightVisible("[" + YELLOW + repeatHashes(5) + RESET + repeatDots(10) + "] " + YELLOW + "38" + RESET + " %", 26);
        assertEquals(expectedColored, footerLine.getColoredText());
    }

    @Test
    public void testRunningZeroPercentOmitsEmptyFilledSegment() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(0, TerminalProgressStatus.RUNNING, false), 80);

        String expectedColored = padRightVisible("[" + repeatDots(15) + "] " + YELLOW + "0" + RESET + " %", 26);
        assertEquals(expectedColored, footerLine.getColoredText());
        assertFalse(footerLine.getColoredText().contains(GREEN));
    }

    @Test
    public void testCompletedLineColorsFilledCellsAndPercentGreenOnly() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(100, TerminalProgressStatus.COMPLETED, false), 80);

        String expectedColored = padRightVisible("[" + GREEN + repeatHashes(15) + RESET + "] " + GREEN + "100" + RESET + " %", 26);
        assertEquals(expectedColored, footerLine.getColoredText());
        assertFalse(footerLine.getColoredText().contains(YELLOW));
        assertFalse(footerLine.getColoredText().contains(RED));
    }

    @Test
    public void testStickyInterruptedRunningLineUsesRedCellsAndDigits() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, true), 80);

        String expectedColored = padRightVisible("[" + RED + repeatHashes(5) + RESET + repeatDots(10) + "] " + RED + "38" + RESET + " %", 26);
        assertEquals(expectedColored, footerLine.getColoredText());
    }

    @Test
    public void testInterruptedFinalLineUsesRedCellsAndDigits() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.INTERRUPTED, true), 80);

        assertTrue(footerLine.getColoredText().contains(RED + repeatHashes(5) + RESET));
        assertTrue(footerLine.getColoredText().contains(RED + "38" + RESET));
        assertFalse(footerLine.getColoredText().contains(GREEN));
        assertFalse(footerLine.getColoredText().contains(YELLOW));
    }

    @Test
    public void testFailedFinalLineUsesRedCellsAndDigits() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.FAILED, false), 80);

        String expectedColored = padRightVisible("[" + RED + repeatHashes(5) + RESET + repeatDots(10) + "] " + RED + "38" + RESET + " %", 26);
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

        String expectedPlain = padRightVisible("[" + repeatHashes(1) + repeatDots(2) + "] 50 %", 13);
        assertEquals(expectedPlain, footerLine.getPlainText());
        assertEquals(13, footerLine.getAllocatedVisibleWidth());
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 14));
    }

    @Test
    public void testLineIsCappedAtOneThirdOfTerminalWidth() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(0, TerminalProgressStatus.RUNNING, false), 80);

        int expectedLineWidth = 80 / TerminalProgressLineBuilder.MAX_WIDTH_DIVISOR;
        int expectedBarWidth = expectedLineWidth - TerminalProgressLineBuilder.FIXED_VISIBLE_OVERHEAD - TerminalProgressLineBuilder.WRAP_SAFETY_MARGIN;
        assertEquals(15, expectedBarWidth);
        assertEquals(26, footerLine.getVisibleWidth());
        assertEquals(26, footerLine.getAllocatedVisibleWidth());
        assertEquals(footerLine.getPlainText().length(), footerLine.getVisibleWidth());
        assertTrue(footerLine.getPlainText().contains("[" + repeatDots(expectedBarWidth) + "]"));
        assertEquals(26, io.github.dp3510.core.TestSupport.stripAnsiSequences(footerLine.getColoredText()).length());
        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 80));
    }

    @Test
    public void testWidthNinetyScalesWithTheThirdCap() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(0, TerminalProgressStatus.RUNNING, false), 90);

        String expectedPlain = padRightVisible("[" + repeatDots(19) + "] 0 %", 30);
        assertEquals(expectedPlain, footerLine.getPlainText());
        assertEquals(30, footerLine.getAllocatedVisibleWidth());
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 90));
    }

    @Test
    public void testNarrowTerminalKeepsMinimumWidthGuarantee() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(0, TerminalProgressStatus.RUNNING, false), 30);

        String expectedPlain = padRightVisible("[" + repeatDots(3) + "] 0 %", 13);
        assertEquals(expectedPlain, footerLine.getPlainText());
        assertEquals(13, footerLine.getAllocatedVisibleWidth());
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 30));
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
        TerminalProgressState invalidState = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 38, 1, 0, 5, TerminalProgressStatus.RUNNING, false, 1, System.nanoTime(), null, -1, 0, System.nanoTime());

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

    @Test
    public void testRunningLineShowsEtaSuffixForElapsedProgress() {
        long startedAtNanos = System.nanoTime() - 50000000000L;
        TerminalProgressState state = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 50, 0, 0, 0, TerminalProgressStatus.RUNNING, false, 1, startedAtNanos, null, -1, 0, System.nanoTime());

        TerminalFooterLine footerLine = buildLine(state, 80);

        assertTrue(footerLine.getPlainText().contains(" · ~"));
        assertTrue(footerLine.getPlainText().contains(" left"));
        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 80));
    }

    @Test
    public void testRunningLineShowsEtaSuffixBelowTwoPercentWhenVelocityExists() {
        long updatedAtNanos = System.nanoTime();
        long previousUpdateNanos = updatedAtNanos - 10000000000L;
        TerminalProgressState state = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 1, 0, 0, 0, TerminalProgressStatus.RUNNING, false, 1, System.nanoTime(), null, 0.5, previousUpdateNanos, updatedAtNanos);

        TerminalFooterLine footerLine = buildLine(state, 120);

        assertTrue(footerLine.getPlainText().contains(" · ~00:33:00 left"));
        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 120));
    }

    @Test
    public void testRunningLineUsesLargerVelocityEtaOverSinceStartAverage() {
        long updatedAtNanos = System.nanoTime();
        long previousUpdateNanos = updatedAtNanos - 10000000000L;
        long startedAtNanos = updatedAtNanos - 15000000000L;
        TerminalProgressState state = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 20, 0, 0, 0, TerminalProgressStatus.RUNNING, false, 1, startedAtNanos, null, 10, previousUpdateNanos, updatedAtNanos);

        TerminalFooterLine footerLine = buildLine(state, 120);

        assertTrue(footerLine.getPlainText().contains(" · ~00:01:20 left"));
        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 120));
    }

    @Test
    public void testRunningLineUsesSinceStartAverageWhenVelocityIsOptimistic() {
        long updatedAtNanos = System.nanoTime();
        long previousUpdateNanos = updatedAtNanos - 500000000L;
        long startedAtNanos = updatedAtNanos - 600000000000L;
        TerminalProgressState state = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 50, 0, 0, 0, TerminalProgressStatus.RUNNING, false, 1, startedAtNanos, null, 49, previousUpdateNanos, updatedAtNanos);

        TerminalFooterLine footerLine = buildLine(state, 120);

        assertTrue(footerLine.getPlainText().contains(" · ~00:10:00"));
        assertFalse(footerLine.getPlainText().contains(" · ~00:00:25"));
        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 120));
    }

    @Test
    public void testRunningLineShowsSameEtaWhenVelocityMatchesAverage() {
        long updatedAtNanos = System.nanoTime();
        long previousUpdateNanos = updatedAtNanos - 300000000000L;
        long startedAtNanos = updatedAtNanos - 600000000000L;
        TerminalProgressState state = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 50, 0, 0, 0, TerminalProgressStatus.RUNNING, false, 1, startedAtNanos, null, 25, previousUpdateNanos, updatedAtNanos);

        TerminalFooterLine footerLine = buildLine(state, 120);

        assertTrue(footerLine.getPlainText().contains(" · ~00:10:00"));
        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 120));
    }

    @Test
    public void testRunningLineFallsBackToAverageEtaWhenProgressIsFlat() {
        long updatedAtNanos = System.nanoTime();
        long previousUpdateNanos = updatedAtNanos - 10000000000L;
        long startedAtNanos = updatedAtNanos - 50000000000L;
        TerminalProgressState state = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 50, 0, 0, 0, TerminalProgressStatus.RUNNING, false, 1, startedAtNanos, null, 50, previousUpdateNanos, updatedAtNanos);

        TerminalFooterLine footerLine = buildLine(state, 80);

        assertTrue(footerLine.getPlainText().contains(" · ~00:00:50 left"));
        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 80));
    }

    @Test
    public void testInterruptedRunningLineHidesEtaSuffix() {
        long startedAtNanos = System.nanoTime() - 50000000000L;
        TerminalProgressState state = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 50, 0, 0, 0, TerminalProgressStatus.RUNNING, true, 1, startedAtNanos, null, -1, 0, System.nanoTime());

        TerminalFooterLine footerLine = buildLine(state, 80);

        assertFalse(footerLine.getPlainText().contains(" · ~"));
        assertFalse(footerLine.getPlainText().contains(" left"));
    }

    @Test
    public void testNarrowTerminalDropsEtaSuffix() {
        long startedAtNanos = System.nanoTime() - 50000000000L;
        TerminalProgressState state = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 50, 0, 0, 0, TerminalProgressStatus.RUNNING, false, 1, startedAtNanos, null, -1, 0, System.nanoTime());

        TerminalFooterLine footerLine = buildLine(state, 20);

        assertFalse(footerLine.getPlainText().contains(" · ~"));
        assertFalse(footerLine.getPlainText().contains(" left"));
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 20));
    }

    @Test
    public void testCompletedLineHidesEtaSuffix() {
        long startedAtNanos = System.nanoTime() - 50000000000L;
        TerminalProgressState state = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 100, 0, 0, 0, TerminalProgressStatus.COMPLETED, false, 1, startedAtNanos, null, -1, 0, System.nanoTime());

        TerminalFooterLine footerLine = buildLine(state, 80);

        assertFalse(footerLine.getPlainText().contains(" · ~"));
        assertFalse(footerLine.getPlainText().contains(" left"));
    }

    @Test
    public void testRunningLineOmitsDescriptionFromBarLine() {
        TerminalFooterLine footerLine = buildLine(buildPercentStateWithDescription(38, TerminalProgressStatus.RUNNING, false, "loading"), 80);

        // the description renders as its own caption row above the bar, so the
        // bar line itself must be byte-identical to the no-description line
        TerminalFooterLine referenceLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, false), 80);

        assertFalse(footerLine.getPlainText().contains("loading"));
        assertEquals(referenceLine.getPlainText(), footerLine.getPlainText());
        assertEquals(referenceLine.getColoredText(), footerLine.getColoredText());
        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 80));
    }

    @Test
    public void testFinalLineOmitsDescriptionFromBarLine() {
        TerminalFooterLine footerLine = buildLine(buildPercentStateWithDescription(100, TerminalProgressStatus.COMPLETED, false, "loading"), 80);

        assertFalse(footerLine.getPlainText().startsWith("loading"));
        assertTrue(footerLine.getPlainText().trim().startsWith("["));
    }

    @Test
    public void testDescriptionNeverAppearsInBarLineRegardlessOfSize() {
        String oversizedDescription = io.github.dp3510.core.TestSupport.repeatChars('d', 200);
        TerminalProgressState state = buildPercentStateWithDescription(38, TerminalProgressStatus.RUNNING, false, oversizedDescription);

        TerminalFooterLine footerLine = buildLine(state, 80);

        assertFalse(footerLine.getPlainText().contains("ddd"));
        assertEquals(oversizedDescription, state.getProgressDescription());
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 80));
    }

    @Test
    public void testBarWidthIsUnaffectedByDescriptionAndEtaSuffix() {
        long startedAtNanos = System.nanoTime() - 50000000000L;
        TerminalProgressState stateWithDescription = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 50, 0, 0, 0, TerminalProgressStatus.RUNNING, false, 1, startedAtNanos, "load", -1, 0, System.nanoTime());
        TerminalProgressState stateWithoutDescription = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 50, 0, 0, 0, TerminalProgressStatus.RUNNING, false, 1, startedAtNanos, null, -1, 0, System.nanoTime());

        TerminalFooterLine footerLine = buildLine(stateWithDescription, 120);
        TerminalFooterLine referenceLine = buildLine(stateWithoutDescription, 120);

        assertFalse(footerLine.getPlainText().contains("load"));
        assertTrue(footerLine.getPlainText().contains(" · ~"));
        assertTrue(footerLine.getPlainText().contains(" left"));
        assertEquals(referenceLine.getAllocatedVisibleWidth(), footerLine.getAllocatedVisibleWidth());
        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 120));
    }

    @Test
    public void testFrontierCellRendersHashWhenBlinkPhaseIsOn() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, false), 80, true);

        // bar width is 15 and 38% fills 5 cells, so the frontier cell adds one
        // more '#' and leaves 9 '.' cells
        String expectedPlain = padRightVisible("[" + repeatHashes(6) + repeatDots(9) + "] 38 %", 26);
        assertEquals(expectedPlain, footerLine.getPlainText());

        String expectedColored = padRightVisible("[" + YELLOW + repeatHashes(6) + RESET + repeatDots(9) + "] " + YELLOW + "38" + RESET + " %", 26);
        assertEquals(expectedColored, footerLine.getColoredText());
    }

    @Test
    public void testFrontierCellRendersDotWhenBlinkPhaseIsOff() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, false), 80, false);

        String expectedPlain = padRightVisible("[" + repeatHashes(5) + repeatDots(10) + "] 38 %", 26);
        assertEquals(expectedPlain, footerLine.getPlainText());
    }

    @Test
    public void testFrontierCellIsFirstCellOnEmptyBarWhenPhaseIsOn() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(0, TerminalProgressStatus.RUNNING, false), 80, true);

        String expectedPlain = padRightVisible("[" + repeatHashes(1) + repeatDots(14) + "] 0 %", 26);
        assertEquals(expectedPlain, footerLine.getPlainText());

        // the single '#' is still part of the colored filled segment
        String expectedColored = padRightVisible("[" + YELLOW + repeatHashes(1) + RESET + repeatDots(14) + "] " + YELLOW + "0" + RESET + " %", 26);
        assertEquals(expectedColored, footerLine.getColoredText());
    }

    @Test
    public void testFrontierCellDoesNotExistOnFullBar() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(100, TerminalProgressStatus.COMPLETED, false), 80, true);

        String expectedPlain = padRightVisible("[" + repeatHashes(15) + "] 100 %", 26);
        assertEquals(expectedPlain, footerLine.getPlainText());

        String expectedColored = padRightVisible("[" + GREEN + repeatHashes(15) + RESET + "] " + GREEN + "100" + RESET + " %", 26);
        assertEquals(expectedColored, footerLine.getColoredText());
    }

    @Test
    public void testFrontierCellRendersHashOnFinalPartialBar() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.FAILED, false), 80, true);

        // final frames pin the frontier cell to '#' so the scrollback line stays
        // steady; the cell keeps the failure color of the filled segment
        assertTrue(footerLine.getPlainText().contains("[" + repeatHashes(6) + repeatDots(9) + "]"));
        assertTrue(footerLine.getColoredText().contains(RED + repeatHashes(6) + RESET));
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
