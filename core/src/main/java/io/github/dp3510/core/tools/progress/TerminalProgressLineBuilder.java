package io.github.dp3510.core.tools.progress;
// java
import java.math.BigDecimal;
import java.math.RoundingMode;
// mvn
// own
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class TerminalProgressLineBuilder {

    // VARIABLES
    public static final int DEFAULT_TERMINAL_WIDTH = 80;
    public static final int MAX_WIDTH_DIVISOR = 3;
    public static final int FIXED_VISIBLE_OVERHEAD = 10;
    public static final int WRAP_SAFETY_MARGIN = 1;
    public static final int MIN_BAR_WIDTH = 3;
    public static final int MIN_TERMINAL_WIDTH = 13;

    private static final String RESET = "\u001B[0m";
    private static final String GREEN = "\u001B[32m";
    private static final String YELLOW = "\u001B[33m";
    private static final String RED = "\u001B[31m";

    // CONSTRUCTORS
    public TerminalProgressLineBuilder() {

    }

    // VALIDATORS
    private boolean validateInputArgs(
        TerminalProgressState state,
        int terminalWidth
    ) {
        try {
            if (state == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [state] is null.");
                return false;
            }

            if (terminalWidth < 1) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [terminalWidth] has an invalid value [" + terminalWidth + "].");
                return false;
            }

            if (state.getProgressId() == null || state.getProgressId().trim().isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [state progress id] is null or empty.");
                return false;
            }

            if (state.getProgressName() == null || state.getProgressName().trim().isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [state progress name] is null or empty.");
                return false;
            }

            if (state.getMode() == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [state mode] is null.");
                return false;
            }

            if (state.getStatus() == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [state status] is null.");
                return false;
            }

            if (state.getPercent() < 0 || state.getPercent() > 100) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [state percent] has an invalid value [" + state.getPercent() + "].");
                return false;
            }

            if (state.getCompletedSteps() < 0) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [state completed steps] has an invalid value [" + state.getCompletedSteps() + "].");
                return false;
            }

            if (state.getSkippedSteps() < 0) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [state skipped steps] has an invalid value [" + state.getSkippedSteps() + "].");
                return false;
            }

            if (state.getTotalSteps() < 0) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [state total steps] has an invalid value [" + state.getTotalSteps() + "].");
                return false;
            }

            if (state.getUpdateSequence() < 0) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [state update sequence] has an invalid value [" + state.getUpdateSequence() + "].");
                return false;
            }

            if (state.getMode() == TerminalProgressMode.PERCENT) {
                if (state.getTotalSteps() != 0 || state.getCompletedSteps() != 0 || state.getSkippedSteps() != 0) {
                    ProcessingResult.error(LogStatus.ERROR, "Variable [state step counts] must be zero in PERCENT mode.");
                    return false;
                }
            }

            if (state.getMode() == TerminalProgressMode.STEPS) {
                if (state.getTotalSteps() < 1) {
                    ProcessingResult.error(LogStatus.ERROR, "Variable [state total steps] has an invalid value [" + state.getTotalSteps() + "].");
                    return false;
                }

                if (state.getSkippedSteps() > state.getTotalSteps()) {
                    ProcessingResult.error(LogStatus.ERROR, "Variable [state skipped steps] exceeds total steps [" + state.getTotalSteps() + "].");
                    return false;
                }

                if (state.getCompletedSteps() > state.getTotalSteps() - state.getSkippedSteps()) {
                    ProcessingResult.error(LogStatus.ERROR, "Variables [state completed steps] and [state skipped steps] exceed total steps [" + state.getTotalSteps() + "].");
                    return false;
                }

                int expectedPercent = calculateStepPercent(state.getCompletedSteps(), state.getSkippedSteps(), state.getTotalSteps());
                if (state.getPercent() != expectedPercent) {
                    ProcessingResult.error(LogStatus.ERROR, "Variable [state percent] has value [" + state.getPercent() + "] but steps resolve to [" + expectedPercent + "].");
                    return false;
                }
            }

            if (state.getStatus() == TerminalProgressStatus.COMPLETED) {
                if (state.getInterrupted()) {
                    ProcessingResult.error(LogStatus.ERROR, "Variable [state interrupted] cannot be true in COMPLETED status.");
                    return false;
                }

                if (state.getPercent() != 100) {
                    ProcessingResult.error(LogStatus.ERROR, "Variable [state percent] must be [100] in COMPLETED status.");
                    return false;
                }

                if (state.getMode() == TerminalProgressMode.STEPS && state.getCompletedSteps() != state.getTotalSteps() - state.getSkippedSteps()) {
                    ProcessingResult.error(LogStatus.ERROR, "Variables [state completed steps] and [state skipped steps] must cover total steps in COMPLETED status.");
                    return false;
                }
            }

            if (state.getStatus() == TerminalProgressStatus.INTERRUPTED && !state.getInterrupted()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [state interrupted] must be true in INTERRUPTED status.");
                return false;
            }

            if (state.getStatus() == TerminalProgressStatus.FAILED && state.getInterrupted()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [state interrupted] cannot be true in FAILED status.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal progress line builder input arguments.", e);
            return false;
        }
    }

    // IMPL
    public ProcessingResult<TerminalFooterLine> processing(
        TerminalProgressState state,
        int terminalWidth
    ) {
        try {
            if (!validateInputArgs(state, terminalWidth))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            int maxLineWidth = Math.max(1, terminalWidth / MAX_WIDTH_DIVISOR);
            int effectiveWidth = Math.max(MIN_TERMINAL_WIDTH, Math.min(terminalWidth, maxLineWidth));
            int barWidth = Math.max(MIN_BAR_WIDTH, effectiveWidth - FIXED_VISIBLE_OVERHEAD - WRAP_SAFETY_MARGIN);
            BigDecimal percentValue = resolvePercentValue(state);
            int filledCells = percentValue.multiply(BigDecimal.valueOf(barWidth)).divide(BigDecimal.valueOf(100), 0, RoundingMode.DOWN).intValue();
            int emptyCells = barWidth - filledCells;

            String filledText = repeatChars('#', filledCells);
            String emptyText = repeatChars('.', emptyCells);
            String percentText = formatPercentText(state);
            String plainText = "[" + filledText + emptyText + "] " + percentText + " %";
            String coloredText = buildColoredText(state, filledText, emptyText, percentText);

            int lineWidth = Math.max(plainText.length(), Math.min(effectiveWidth, terminalWidth));
            plainText = padRight(plainText, lineWidth);
            coloredText = padRight(coloredText, lineWidth);

            TerminalFooterLine footerLine = new TerminalFooterLine(coloredText, plainText, plainText.length(), lineWidth);
            return ProcessingResult.success(LogStatus.INFO, "Terminal progress line was built.", footerLine);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building terminal progress line.", e);
        }
    }

    // TOOLS
    static String formatPercentText(
        TerminalProgressState state
    ) {
        try {
            return resolvePercentValue(state).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while formatting terminal progress percent text.", e);
            return "0";
        }
    }

    private static BigDecimal resolvePercentValue(
        TerminalProgressState state
    ) {
        try {
            if (state.getMode() == TerminalProgressMode.STEPS && state.getTotalSteps() > 0) {
                BigDecimal resolvedSteps = BigDecimal.valueOf(state.getCompletedSteps() + state.getSkippedSteps());
                return resolvedSteps.multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(state.getTotalSteps()), 4, RoundingMode.DOWN);
            }

            return BigDecimal.valueOf(state.getPercent());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving terminal progress percent value.", e);
            return BigDecimal.ZERO;
        }
    }

    private String buildColoredText(
        TerminalProgressState state,
        String filledText,
        String emptyText,
        String percentText
    ) {
        boolean unsuccessfulColor = state.getInterrupted() ||
            state.getStatus() == TerminalProgressStatus.INTERRUPTED ||
            state.getStatus() == TerminalProgressStatus.FAILED;

        String lineColor = unsuccessfulColor ? RED :
            (state.getStatus() == TerminalProgressStatus.COMPLETED ? GREEN : YELLOW);

        StringBuilder coloredTextBuilder = new StringBuilder();
        coloredTextBuilder.append("[");

        if (!filledText.isEmpty())
            coloredTextBuilder.append(lineColor).append(filledText).append(RESET);

        coloredTextBuilder.append(emptyText);
        coloredTextBuilder.append("] ");
        coloredTextBuilder.append(lineColor).append(percentText).append(RESET);
        coloredTextBuilder.append(" %");

        return coloredTextBuilder.toString();
    }

    private int calculateStepPercent(
        long completedSteps,
        long skippedSteps,
        long totalSteps
    ) {
        BigDecimal resolvedSteps = BigDecimal.valueOf(completedSteps + skippedSteps);
        BigDecimal percentValue = resolvedSteps.multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(totalSteps), 0, RoundingMode.DOWN);
        return percentValue.intValue();
    }

    private String padRight(
        String text,
        int width
    ) {
        StringBuilder paddingBuilder = new StringBuilder(text);
        int visibleLength = fetchVisibleLength(text);

        while (visibleLength < width) {
            paddingBuilder.append(' ');
            visibleLength++;
        }

        return paddingBuilder.toString();
    }

    private int fetchVisibleLength(
        String text
    ) {
        int visibleLength = 0;
        boolean insideAnsiSequence = false;

        for (int i = 0; i < text.length(); i++) {
            char currentChar = text.charAt(i);

            if (insideAnsiSequence) {
                if (currentChar == 'm')
                    insideAnsiSequence = false;

                continue;
            }

            if (currentChar == 27) {
                insideAnsiSequence = true;
                continue;
            }

            visibleLength++;
        }

        return visibleLength;
    }

    private String repeatChars(
        char repeatChar,
        int count
    ) {
        StringBuilder repeatBuilder = new StringBuilder();
        for (int i = 0; i < count; i++)
            repeatBuilder.append(repeatChar);

        return repeatBuilder.toString();
    }
}
