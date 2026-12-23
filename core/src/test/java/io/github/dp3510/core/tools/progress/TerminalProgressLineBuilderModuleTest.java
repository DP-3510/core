package io.github.dp3510.core.tools.progress;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.terminal.tools.TerminalFooterLineValidator;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class TerminalProgressLineBuilderModuleTest {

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

    private TerminalProgressState buildPercentStateWithName(
        String progressName,
        int percent,
        TerminalProgressStatus status,
        boolean interrupted
    ) {
        return new TerminalProgressState("terminal-progress-1", progressName, TerminalProgressMode.PERCENT, percent, 0, 0, 0, status, interrupted, 1, System.nanoTime(), null, -1, 0, System.nanoTime());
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
        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilderModule().processing(state, terminalWidth, frontierCellFilled);
        assertTrue(lineResult.getSuccess());
        assertNotNull(lineResult.getData());
        return lineResult.getData();
    }

    // TESTS
    @Test
    public void testWidthEightyZeroPercentHasExactShape() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(0, TerminalProgressStatus.RUNNING, false), 80);

        // effectiveWidth = 79: name(24) + sp + bar(10 cells + brackets) + sp + pct(13)+% + sp + eta(9) + sp + desc(16)
        String expectedPlain = padRightVisible("test-progress", 24) + " [" + repeatDots(10) + "] " + padLeftVisible("0.000000000", 13) + "% ~--:--:-- " + repeatChars(' ', 16);
        assertEquals(expectedPlain, footerLine.getPlainText());
        assertEquals(footerLine.getPlainText().length(), footerLine.getVisibleWidth());
        assertEquals(79, footerLine.getVisibleWidth());
        assertEquals(79, footerLine.getAllocatedVisibleWidth());
    }

    @Test
    public void testWidthEightyThirtyEightPercentHasExactCellCounts() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, false), 80);

        String expectedPlain = padRightVisible("test-progress", 24) + " [" + repeatHashes(3) + repeatDots(7) + "] " + padLeftVisible("38.000000000", 13) + "% ~--:--:-- " + repeatChars(' ', 16);
        assertEquals(expectedPlain, footerLine.getPlainText());
    }

    @Test
    public void testWidthEightyHundredPercentHasExactCellCounts() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(100, TerminalProgressStatus.COMPLETED, false), 80);

        String expectedPlain = padRightVisible("test-progress", 24) + " [" + repeatHashes(10) + "] " + padLeftVisible("100.000000000", 13) + "% ~--:--:-- " + repeatChars(' ', 16);
        assertEquals(expectedPlain, footerLine.getPlainText());
    }

    @Test
    public void testPercentColumnHasExactlyNineDecimals() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, false), 80);

        // percent digits occupy a fixed 13-char right-aligned column followed by '%'
        assertTrue(footerLine.getPlainText().contains("] " + padLeftVisible("38.000000000", 13) + "% "));
        assertFalse(footerLine.getPlainText().contains("38.00 %"));
        assertFalse(footerLine.getPlainText().contains("38.00000000 %"));
    }

    @Test
    public void testStepModeRendersNineDecimalPercent() {
        TerminalFooterLine footerLine = buildLine(buildStepState(38, 5, 0, 13, TerminalProgressStatus.RUNNING, false), 80);

        // 500/13 resolves to 38.4615384615..., rendered with exactly 9 decimals
        assertTrue(footerLine.getPlainText().contains(padLeftVisible("38.461538461", 13) + "%"));
    }

    @Test
    public void testSkippedStepsCountTowardsNineDecimalPercent() {
        TerminalFooterLine footerLine = buildLine(buildStepState(53, 1, 6, 13, TerminalProgressStatus.RUNNING, false), 80);

        // 700/13 resolves to 53.8461538461..., rendered with exactly 9 decimals
        assertTrue(footerLine.getPlainText().contains(padLeftVisible("53.846153846", 13) + "%"));
    }

    @Test
    public void testPlainTextContainsNoAnsiAndMatchesShape() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, false), 80);

        assertFalse(footerLine.getPlainText().contains("\u001B"));
        assertTrue(footerLine.getPlainText().matches(".{24} \\[#[.#]*\\] +\\d+\\.\\d{9}% ~[\\d:-]{8} .{16}"));
        assertFalse(footerLine.getPlainText().contains("<"));
        assertFalse(footerLine.getPlainText().contains(">"));
        assertEquals(79, footerLine.getPlainText().length());
    }

    @Test
    public void testRunningColorsWrapHashesAndPercentDigitsYellowOnly() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, false), 80);

        String expectedColored = padRightVisible("test-progress", 24) + " [" + YELLOW + repeatHashes(3) + RESET + repeatDots(7) + "] " + YELLOW + padLeftVisible("38.000000000", 13) + RESET + "% ~--:--:-- " + repeatChars(' ', 16);
        assertEquals(expectedColored, footerLine.getColoredText());
    }

    @Test
    public void testRunningZeroPercentOmitsEmptyFilledSegment() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(0, TerminalProgressStatus.RUNNING, false), 80);

        String expectedColored = padRightVisible("test-progress", 24) + " [" + repeatDots(10) + "] " + YELLOW + padLeftVisible("0.000000000", 13) + RESET + "% ~--:--:-- " + repeatChars(' ', 16);
        assertEquals(expectedColored, footerLine.getColoredText());
        assertFalse(footerLine.getColoredText().contains(GREEN));
    }

    @Test
    public void testCompletedLineColorsFilledCellsAndPercentGreenOnly() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(100, TerminalProgressStatus.COMPLETED, false), 80);

        String expectedColored = padRightVisible("test-progress", 24) + " [" + GREEN + repeatHashes(10) + RESET + "] " + GREEN + padLeftVisible("100.000000000", 13) + RESET + "% ~--:--:-- " + repeatChars(' ', 16);
        assertEquals(expectedColored, footerLine.getColoredText());
        assertFalse(footerLine.getColoredText().contains(YELLOW));
        assertFalse(footerLine.getColoredText().contains(RED));
    }

    @Test
    public void testStickyInterruptedRunningLineUsesRedCellsAndDigits() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, true), 80);

        String expectedColored = padRightVisible("test-progress", 24) + " [" + RED + repeatHashes(3) + RESET + repeatDots(7) + "] " + RED + padLeftVisible("38.000000000", 13) + RESET + "% ~--:--:-- " + repeatChars(' ', 16);
        assertEquals(expectedColored, footerLine.getColoredText());
    }

    @Test
    public void testInterruptedFinalLineUsesRedCellsAndDigits() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.INTERRUPTED, true), 80);

        assertTrue(footerLine.getColoredText().contains(RED + repeatHashes(3) + RESET));
        assertTrue(footerLine.getColoredText().contains(RED + padLeftVisible("38.000000000", 13) + RESET));
        assertFalse(footerLine.getColoredText().contains(GREEN));
        assertFalse(footerLine.getColoredText().contains(YELLOW));
    }

    @Test
    public void testFailedFinalLineUsesRedCellsAndDigits() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.FAILED, false), 80);

        String expectedColored = padRightVisible("test-progress", 24) + " [" + RED + repeatHashes(3) + RESET + repeatDots(7) + "] " + RED + padLeftVisible("38.000000000", 13) + RESET + "% ~--:--:-- " + repeatChars(' ', 16);
        assertEquals(expectedColored, footerLine.getColoredText());
    }

    @Test
    public void testColoredTextContainsOnlyColorSequences() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, false), 80);

        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
    }

    @Test
    public void testColoredTextPaddingIsMeasuredByVisibleWidth() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, false), 80);

        // ANSI escape bytes must not count toward the padding: the visible
        // (ANSI-stripped) colored text occupies exactly the allocated width
        assertEquals(footerLine.getAllocatedVisibleWidth(), io.github.dp3510.core.TestSupport.stripAnsiSequences(footerLine.getColoredText()).length());
        assertEquals(footerLine.getPlainText(), io.github.dp3510.core.TestSupport.stripAnsiSequences(footerLine.getColoredText()));
    }

    @Test
    public void testNameColumnIsTruncatedWithTildeMarker() {
        TerminalFooterLine footerLine = buildLine(buildPercentStateWithName("a-very-long-progress-name-that-exceeds", 38, TerminalProgressStatus.RUNNING, false), 80);

        // 24-char name column: first 23 chars kept, last char replaced by '~'
        assertTrue(footerLine.getPlainText().startsWith("a-very-long-progress-na~ ["));
    }

    @Test
    public void testShortNameIsSpacePaddedToColumnWidth() {
        TerminalFooterLine footerLine = buildLine(buildPercentStateWithName("short", 38, TerminalProgressStatus.RUNNING, false), 80);

        assertTrue(footerLine.getPlainText().startsWith("short" + repeatChars(' ', 19) + " ["));
    }

    @Test
    public void testDescriptionRendersInsideLiveLine() {
        TerminalFooterLine footerLine = buildLine(buildPercentStateWithDescription(38, TerminalProgressStatus.RUNNING, false, "loading"), 80);

        // width 80 gives a 16-char description column at the end of the line
        assertTrue(footerLine.getPlainText().endsWith("loading" + repeatChars(' ', 9)));
        assertEquals(79, footerLine.getPlainText().length());
    }

    @Test
    public void testDescriptionIsTruncatedWithTildeMarker() {
        String oversizedDescription = io.github.dp3510.core.TestSupport.repeatChars('d', 200);
        TerminalFooterLine footerLine = buildLine(buildPercentStateWithDescription(38, TerminalProgressStatus.RUNNING, false, oversizedDescription), 80);

        // 16-char description column: 15 chars kept, last char replaced by '~'
        assertTrue(footerLine.getPlainText().endsWith(repeatChars('d', 15) + "~"));
        assertEquals(79, footerLine.getPlainText().length());
    }

    @Test
    public void testDescriptionNeverBreaksLineWidth() {
        String oversizedDescription = io.github.dp3510.core.TestSupport.repeatChars('d', 200);
        TerminalProgressState state = buildPercentStateWithDescription(38, TerminalProgressStatus.RUNNING, false, oversizedDescription);

        TerminalFooterLine footerLine = buildLine(state, 80);

        assertEquals(oversizedDescription, state.getProgressDescription());
        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 80));
    }

    @Test
    public void testRunningLineShowsEtaFieldForElapsedProgress() {
        long startedAtNanos = System.nanoTime() - 50000000000L;
        TerminalProgressState state = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 50, 0, 0, 0, TerminalProgressStatus.RUNNING, false, 1, startedAtNanos, null, -1, 0, System.nanoTime());

        TerminalFooterLine footerLine = buildLine(state, 80);

        // the ETA column is always reserved; ~00:00:50 sits between percent and description
        assertTrue(footerLine.getPlainText().contains("% ~00:00:50 "));
        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 80));
    }

    @Test
    public void testRunningLineShowsEtaFieldBelowTwoPercentWhenVelocityExists() {
        long updatedAtNanos = System.nanoTime();
        long previousUpdateNanos = updatedAtNanos - 10000000000L;
        TerminalProgressState state = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 1, 0, 0, 0, TerminalProgressStatus.RUNNING, false, 1, System.nanoTime(), null, 0.5, previousUpdateNanos, updatedAtNanos);

        TerminalFooterLine footerLine = buildLine(state, 120);

        assertTrue(footerLine.getPlainText().contains("% ~00:33:00 "));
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

        assertTrue(footerLine.getPlainText().contains("% ~00:01:20 "));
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

        assertTrue(footerLine.getPlainText().contains("% ~00:10:00 "));
        assertFalse(footerLine.getPlainText().contains("% ~00:00:25 "));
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

        assertTrue(footerLine.getPlainText().contains("% ~00:00:50 "));
        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 80));
    }

    @Test
    public void testEtaFieldIsAlwaysNineCharsWide() {
        TerminalProgressState runningState = buildPercentState(38, TerminalProgressStatus.RUNNING, false);
        TerminalProgressState completedState = buildPercentState(100, TerminalProgressStatus.COMPLETED, false);

        TerminalFooterLine runningLine = buildLine(runningState, 80);
        TerminalFooterLine completedLine = buildLine(completedState, 80);

        // eta occupies fixed chars [53..61] of the 79-char line at width 80:
        // name(24)+sp+bar(12)+sp+pct(14)+sp = 53, eta is the next 9 chars
        assertEquals("~--:--:--", runningLine.getPlainText().substring(53, 62));
        assertEquals("~--:--:--", completedLine.getPlainText().substring(53, 62));
    }

    @Test
    public void testInterruptedRunningLineShowsEmptyEtaField() {
        long startedAtNanos = System.nanoTime() - 50000000000L;
        TerminalProgressState state = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 50, 0, 0, 0, TerminalProgressStatus.RUNNING, true, 1, startedAtNanos, null, -1, 0, System.nanoTime());

        TerminalFooterLine footerLine = buildLine(state, 80);

        assertTrue(footerLine.getPlainText().contains("% ~--:--:-- "));
        assertFalse(footerLine.getPlainText().contains("% ~00:"));
    }

    @Test
    public void testNarrowTerminalKeepsMinimumLineWidth() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(0, TerminalProgressStatus.RUNNING, false), 30);

        // effectiveWidth clamps to MIN_LINE_WIDTH = 71 even on tiny terminals
        assertEquals(71, footerLine.getPlainText().length());
        assertEquals(71, footerLine.getAllocatedVisibleWidth());
        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
        assertFalse(TerminalFooterLineValidator.validateWidth(footerLine, 30));
    }

    @Test
    public void testWidthBelowMinimumIsNormalizedForFormatting() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(50, TerminalProgressStatus.RUNNING, false), 5);

        assertEquals(71, footerLine.getPlainText().length());
        assertEquals(71, footerLine.getAllocatedVisibleWidth());
        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
        assertFalse(TerminalFooterLineValidator.validateWidth(footerLine, 5));
    }

    @Test
    public void testTerminalWidthEightyUsesFullWidthBudget() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(0, TerminalProgressStatus.RUNNING, false), 80);

        // 80 - WRAP_SAFETY_MARGIN = 79 effective columns, description gets 16, bar keeps 10 cells
        assertEquals(79, footerLine.getVisibleWidth());
        assertEquals(79, footerLine.getAllocatedVisibleWidth());
        assertTrue(footerLine.getPlainText().contains("[" + repeatDots(10) + "]"));
        assertEquals(79, io.github.dp3510.core.TestSupport.stripAnsiSequences(footerLine.getColoredText()).length());
        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 80));
    }

    @Test
    public void testTerminalWidthOneHundredTwentyGrowsBarAndDescription() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(0, TerminalProgressStatus.RUNNING, false), 120);

        // effectiveWidth = 119: description reaches the 48-char cap, bar gets 18 cells
        assertEquals(119, footerLine.getVisibleWidth());
        assertTrue(footerLine.getPlainText().contains("[" + repeatDots(18) + "]"));
        assertTrue(footerLine.getPlainText().endsWith(repeatChars(' ', 48)));
        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 120));
    }

    @Test
    public void testTerminalWidthTwoHundredGrowsBarUnderTripledBudget() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(0, TerminalProgressStatus.RUNNING, false), 200);

        // effectiveWidth = min(200 - 1, MAX_LINE_WIDTH 360) = 199: the
        // description stays at the 48-char cap and the bar grows to 98
        // cells, roughly 5x the 18 cells the former 120 cap allowed
        assertEquals(199, footerLine.getVisibleWidth());
        assertTrue(footerLine.getPlainText().contains("[" + repeatDots(98) + "]"));
        assertTrue(footerLine.getPlainText().endsWith(repeatChars(' ', 48)));
        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 200));
    }

    @Test
    public void testTerminalWidthFourHundredCapsAtMaxLineWidth() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(0, TerminalProgressStatus.RUNNING, false), 400);

        // effectiveWidth caps at MAX_LINE_WIDTH = 360: description 48, bar
        // keeps 259 cells — the tripled budget still bounds very wide probes
        assertEquals(360, footerLine.getVisibleWidth());
        assertTrue(footerLine.getPlainText().contains("[" + repeatDots(259) + "]"));
        assertTrue(footerLine.getPlainText().endsWith(repeatChars(' ', 48)));
        assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
        assertTrue(TerminalFooterLineValidator.validateWidth(footerLine, 400));
    }

    @Test
    public void testLineWidthIsIdenticalAcrossStatesAndStatuses() {
        int[] widths = {80, 120, 200};
        int[] percents = {0, 38, 100};
        TerminalProgressStatus[] statuses = {TerminalProgressStatus.RUNNING, TerminalProgressStatus.COMPLETED, TerminalProgressStatus.FAILED};

        for (int widthIndex = 0; widthIndex < widths.length; widthIndex++) {
            // effectiveWidth = clamp(terminalWidth - WRAP_SAFETY_MARGIN,
            // MIN_LINE_WIDTH, MAX_LINE_WIDTH); derived from the public
            // constants so the expectation tracks the tripled budget
            int expectedWidth = Math.min(
                Math.max(widths[widthIndex] - TerminalProgressLineBuilderModule.WRAP_SAFETY_MARGIN, TerminalProgressLineBuilderModule.MIN_LINE_WIDTH),
                TerminalProgressLineBuilderModule.MAX_LINE_WIDTH
            );

            for (int percentIndex = 0; percentIndex < percents.length; percentIndex++) {
                for (int statusIndex = 0; statusIndex < statuses.length; statusIndex++) {
                    TerminalProgressStatus status = statuses[statusIndex];
                    int percent = percents[percentIndex];

                    // skip validator-invalid combinations
                    if (status == TerminalProgressStatus.COMPLETED && percent != 100)
                        continue;

                    if (status == TerminalProgressStatus.FAILED && percent == 100)
                        continue;

                    TerminalFooterLine footerLine = buildLine(buildPercentState(percent, status, false), widths[widthIndex]);

                    assertEquals(expectedWidth, footerLine.getPlainText().length(), "width [" + widths[widthIndex] + "], percent [" + percent + "], status [" + status + "]");
                    assertEquals(expectedWidth, footerLine.getVisibleWidth());
                    assertEquals(expectedWidth, footerLine.getAllocatedVisibleWidth());
                    assertEquals(footerLine.getPlainText().length(), footerLine.getVisibleWidth());
                    assertTrue(TerminalFooterLineValidator.validateStructure(footerLine));
                }
            }
        }
    }

    @Test
    public void testCompletedStepModeRequiresFullCoverage() {
        TerminalFooterLine footerLine = buildLine(buildStepState(100, 7, 6, 13, TerminalProgressStatus.COMPLETED, false), 80);

        assertTrue(footerLine.getPlainText().contains(padLeftVisible("100.000000000", 13) + "%"));
    }

    @Test
    public void testNullStateIsRejected() {
        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilderModule().processing(null, 80);

        assertFalse(lineResult.getSuccess());
    }

    @Test
    public void testInvalidWidthIsRejected() {
        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilderModule().processing(buildPercentState(38, TerminalProgressStatus.RUNNING, false), 0);

        assertFalse(lineResult.getSuccess());
    }

    @Test
    public void testInvalidPercentIsRejected() {
        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilderModule().processing(buildPercentState(101, TerminalProgressStatus.RUNNING, false), 80);

        assertFalse(lineResult.getSuccess());
    }

    @Test
    public void testStepModeRejectsPercentMismatch() {
        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilderModule().processing(buildStepState(50, 5, 0, 13, TerminalProgressStatus.RUNNING, false), 80);

        assertFalse(lineResult.getSuccess());
    }

    @Test
    public void testPercentModeRejectsNonZeroStepCounts() {
        TerminalProgressState invalidState = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 38, 1, 0, 5, TerminalProgressStatus.RUNNING, false, 1, System.nanoTime(), null, -1, 0, System.nanoTime());

        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilderModule().processing(invalidState, 80);

        assertFalse(lineResult.getSuccess());
    }

    @Test
    public void testCompletedStatusRejectsInterruptedFlag() {
        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilderModule().processing(buildPercentState(100, TerminalProgressStatus.COMPLETED, true), 80);

        assertFalse(lineResult.getSuccess());
    }

    @Test
    public void testFailedStatusRejectsInterruptedFlag() {
        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilderModule().processing(buildPercentState(38, TerminalProgressStatus.FAILED, true), 80);

        assertFalse(lineResult.getSuccess());
    }

    @Test
    public void testFrontierCellRendersHashWhenBlinkPhaseIsOn() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, false), 80, true);

        // bar width is 10 cells and 38% fills 3 cells, so the frontier cell adds
        // one more '#' and leaves 6 '.' cells
        String expectedPlain = padRightVisible("test-progress", 24) + " [" + repeatHashes(4) + repeatDots(6) + "] " + padLeftVisible("38.000000000", 13) + "% ~--:--:-- " + repeatChars(' ', 16);
        assertEquals(expectedPlain, footerLine.getPlainText());

        String expectedColored = padRightVisible("test-progress", 24) + " [" + YELLOW + repeatHashes(4) + RESET + repeatDots(6) + "] " + YELLOW + padLeftVisible("38.000000000", 13) + RESET + "% ~--:--:-- " + repeatChars(' ', 16);
        assertEquals(expectedColored, footerLine.getColoredText());
    }

    @Test
    public void testFrontierCellRendersDotWhenBlinkPhaseIsOff() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.RUNNING, false), 80, false);

        String expectedPlain = padRightVisible("test-progress", 24) + " [" + repeatHashes(3) + repeatDots(7) + "] " + padLeftVisible("38.000000000", 13) + "% ~--:--:-- " + repeatChars(' ', 16);
        assertEquals(expectedPlain, footerLine.getPlainText());
    }

    @Test
    public void testFrontierCellIsFirstCellOnEmptyBarWhenPhaseIsOn() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(0, TerminalProgressStatus.RUNNING, false), 80, true);

        String expectedPlain = padRightVisible("test-progress", 24) + " [" + repeatHashes(1) + repeatDots(9) + "] " + padLeftVisible("0.000000000", 13) + "% ~--:--:-- " + repeatChars(' ', 16);
        assertEquals(expectedPlain, footerLine.getPlainText());

        // the single '#' is still part of the colored filled segment
        String expectedColored = padRightVisible("test-progress", 24) + " [" + YELLOW + repeatHashes(1) + RESET + repeatDots(9) + "] " + YELLOW + padLeftVisible("0.000000000", 13) + RESET + "% ~--:--:-- " + repeatChars(' ', 16);
        assertEquals(expectedColored, footerLine.getColoredText());
    }

    @Test
    public void testFrontierCellDoesNotExistOnFullBar() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(100, TerminalProgressStatus.COMPLETED, false), 80, true);

        String expectedPlain = padRightVisible("test-progress", 24) + " [" + repeatHashes(10) + "] " + padLeftVisible("100.000000000", 13) + "% ~--:--:-- " + repeatChars(' ', 16);
        assertEquals(expectedPlain, footerLine.getPlainText());

        String expectedColored = padRightVisible("test-progress", 24) + " [" + GREEN + repeatHashes(10) + RESET + "] " + GREEN + padLeftVisible("100.000000000", 13) + RESET + "% ~--:--:-- " + repeatChars(' ', 16);
        assertEquals(expectedColored, footerLine.getColoredText());
    }

    @Test
    public void testFrontierCellRendersHashOnFinalPartialBar() {
        TerminalFooterLine footerLine = buildLine(buildPercentState(38, TerminalProgressStatus.FAILED, false), 80, true);

        // final frames pin the frontier cell to '#' so the scrollback line stays
        // steady; the cell keeps the failure color of the filled segment
        assertTrue(footerLine.getPlainText().contains("[" + repeatHashes(4) + repeatDots(6) + "]"));
        assertTrue(footerLine.getColoredText().contains(RED + repeatHashes(4) + RESET));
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

    private String padLeftVisible(
        String text,
        int width
    ) {
        int visibleLength = io.github.dp3510.core.TestSupport.stripAnsiSequences(text).length();
        int padding = width - visibleLength;

        if (padding <= 0)
            return text;

        return io.github.dp3510.core.TestSupport.repeatChars(' ', padding) + text;
    }

    private String repeatChars(
        char repeatChar,
        int count
    ) {
        return io.github.dp3510.core.TestSupport.repeatChars(repeatChar, count);
    }

    private String repeatHashes(
        int count
    ) {
        return repeatChars('#', count);
    }

    private String repeatDots(
        int count
    ) {
        return repeatChars('.', count);
    }
}
