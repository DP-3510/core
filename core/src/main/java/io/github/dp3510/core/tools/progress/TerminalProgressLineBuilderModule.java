package io.github.dp3510.core.tools.progress;
// java
import java.math.BigDecimal;
import java.math.RoundingMode;
// mvn
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.ProgressModule;
// own
import io.github.dp3510.core.terminal.tools.AnsiText;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class TerminalProgressLineBuilderModule {

    // VARIABLES
    // width-budget defaults are tripled (80 -> 240, 120 -> 360) per
    // plan/terminal-rework A-prog-1 so progress bars render ~3x longer on
    // wide terminals; MIN_LINE_WIDTH stays the degenerate-layout floor and
    // every value remains env-overridable via the ProgressModule knobs
    public static final int DEFAULT_TERMINAL_WIDTH = 240;
    public static final int PROGRESS_NAME_MAX_LENGTH = 24;
    public static final int PROGRESS_DESCRIPTION_MAX_LENGTH = 48;
    public static final int PROGRESS_PERCENT_WIDTH = 13;
    public static final int PROGRESS_ETA_WIDTH = 9;
    public static final int FIXED_COLUMNS_OVERHEAD = 53;
    public static final int MIN_BAR_WIDTH = 10;
    public static final int MIN_DESCRIPTION_WIDTH = 8;
    public static final int MIN_LINE_WIDTH = 71;
    public static final int MAX_LINE_WIDTH = 360;
    public static final int WRAP_SAFETY_MARGIN = 1;
    public static final int MIN_TERMINAL_WIDTH = 13;

    // progress-module env wiring: the public constants above stay the
    // fail-safe defaults AND the public API; every layout read below
    // resolves the latched ProgressModule lazily so consumers honor
    // TERMINAL_PROGRESS_* even when they were constructed before the
    // module was built. An absent module (or a failed lookup)
    // reproduces the constants exactly
    static int resolveDefaultTerminalWidth() {
        try {
            ProgressModule progressModule = ModuleManager.getModule(ProgressModule.class);

            if (progressModule != null && progressModule.TERMINAL_PROGRESS_DEFAULT_WIDTH > 0)
                return progressModule.TERMINAL_PROGRESS_DEFAULT_WIDTH;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the default terminal width.", e);
        }

        return DEFAULT_TERMINAL_WIDTH;
    }

    static int resolveMinTerminalWidth() {
        try {
            ProgressModule progressModule = ModuleManager.getModule(ProgressModule.class);

            if (progressModule != null && progressModule.TERMINAL_PROGRESS_MIN_WIDTH > 0)
                return progressModule.TERMINAL_PROGRESS_MIN_WIDTH;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the minimum terminal width.", e);
        }

        return MIN_TERMINAL_WIDTH;
    }

    // effective line width shared by processing() and the session's
    // pre-build render signature so both always agree on the budget
    static int resolveEffectiveWidth(
        int terminalWidth
    ) {
        return Math.min(Math.max(terminalWidth - WRAP_SAFETY_MARGIN, resolveMinLineWidth()), resolveMaxLineWidth());
    }

    static int resolveMinLineWidth() {
        try {
            ProgressModule progressModule = ModuleManager.getModule(ProgressModule.class);

            if (progressModule != null && progressModule.TERMINAL_PROGRESS_MIN_LINE_WIDTH > 0)
                return progressModule.TERMINAL_PROGRESS_MIN_LINE_WIDTH;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the minimum progress line width.", e);
        }

        return MIN_LINE_WIDTH;
    }

    static int resolveMaxLineWidth() {
        try {
            ProgressModule progressModule = ModuleManager.getModule(ProgressModule.class);

            if (progressModule != null && progressModule.TERMINAL_PROGRESS_MAX_LINE_WIDTH > 0)
                return progressModule.TERMINAL_PROGRESS_MAX_LINE_WIDTH;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the maximum progress line width.", e);
        }

        return MAX_LINE_WIDTH;
    }

    static int resolveNameMaxLength() {
        try {
            ProgressModule progressModule = ModuleManager.getModule(ProgressModule.class);

            if (progressModule != null && progressModule.TERMINAL_PROGRESS_NAME_MAX_LENGTH > 0)
                return progressModule.TERMINAL_PROGRESS_NAME_MAX_LENGTH;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the progress name max length.", e);
        }

        return PROGRESS_NAME_MAX_LENGTH;
    }

    static int resolveDescriptionMaxLength() {
        try {
            ProgressModule progressModule = ModuleManager.getModule(ProgressModule.class);

            if (progressModule != null && progressModule.TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH > 0)
                return progressModule.TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the progress description max length.", e);
        }

        return PROGRESS_DESCRIPTION_MAX_LENGTH;
    }

    // CONSTRUCTORS
    public TerminalProgressLineBuilderModule() {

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
        return processing(state, terminalWidth, false);
    }

    public ProcessingResult<TerminalFooterLine> processing(
        TerminalProgressState state,
        int terminalWidth,
        boolean frontierCellFilled
    ) {
        try {
            if (!validateInputArgs(state, terminalWidth))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            int effectiveWidth = resolveEffectiveWidth(terminalWidth);
            BigDecimal percentValue = resolvePercentValue(state);
            int descriptionWidth = resolveDescriptionWidth(effectiveWidth);
            int barWidth = effectiveWidth - FIXED_COLUMNS_OVERHEAD - descriptionWidth;

            int filledCells = percentValue.multiply(BigDecimal.valueOf(barWidth)).divide(BigDecimal.valueOf(100), 0, RoundingMode.DOWN).intValue();
            int emptyCells = barWidth - filledCells;

            // the frontier cell is the first not-yet-filled cell right after the
            // '#' run; it renders as '#' while the blink phase is on and as '.'
            // while off, and it does not exist on a full bar
            boolean frontierCellActive = frontierCellFilled && filledCells < barWidth;

            String filledText = AnsiText.repeatChars('#', filledCells + (frontierCellActive ? 1 : 0));
            String emptyText = AnsiText.repeatChars('.', emptyCells - (frontierCellActive ? 1 : 0));
            String percentDigits = formatPercentDigits(percentValue);
            String percentText = percentDigits + "%";
            String etaText = buildEtaField(state, percentValue);
            String nameText = buildNameText(state);
            String descriptionText = buildDescriptionText(state, descriptionWidth);

            String plainText = nameText + " [" + filledText + emptyText + "] " + percentText + " " + etaText + " " + descriptionText;
            String coloredText = buildColoredText(state, nameText, filledText, emptyText, percentDigits, etaText, descriptionText);

            int lineWidth = Math.max(plainText.length(), effectiveWidth);
            plainText = AnsiText.padRight(plainText, lineWidth);
            coloredText = AnsiText.padRight(coloredText, lineWidth);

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
            return formatPercentDigits(resolvePercentValue(state)) + "%";
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while formatting terminal progress percent text.", e);
            return AnsiText.padLeft("0", PROGRESS_PERCENT_WIDTH) + "%";
        }
    }

    static String formatPercentDigits(
        BigDecimal percentValue
    ) {
        try {
            return AnsiText.padLeft(percentValue.setScale(9, RoundingMode.HALF_UP).toPlainString(), PROGRESS_PERCENT_WIDTH);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while formatting terminal progress percent digits.", e);
            return AnsiText.padLeft("0", PROGRESS_PERCENT_WIDTH);
        }
    }

    static BigDecimal resolvePercentValue(
        TerminalProgressState state
    ) {
        try {
            if (state.getMode() == TerminalProgressMode.STEPS && state.getTotalSteps() > 0) {
                BigDecimal resolvedSteps = BigDecimal.valueOf(state.getCompletedSteps() + state.getSkippedSteps());
                return resolvedSteps.multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(state.getTotalSteps()), 9, RoundingMode.DOWN);
            }

            return BigDecimal.valueOf(state.getPercent());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving terminal progress percent value.", e);
            return BigDecimal.ZERO;
        }
    }

    private int resolveDescriptionWidth(
        int effectiveWidth
    ) {
        int descriptionWidth = Math.min(resolveDescriptionMaxLength(), effectiveWidth - FIXED_COLUMNS_OVERHEAD - MIN_BAR_WIDTH);

        if (descriptionWidth < MIN_DESCRIPTION_WIDTH)
            descriptionWidth = MIN_DESCRIPTION_WIDTH;

        return descriptionWidth;
    }

    private String buildNameText(
        TerminalProgressState state
    ) {
        try {
            int nameMaxLength = resolveNameMaxLength();
            return AnsiText.padRight(AnsiText.truncate(state.getProgressName(), nameMaxLength, '~'), nameMaxLength);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building terminal progress name text.", e);
            return AnsiText.padRight("", resolveNameMaxLength());
        }
    }

    private String buildDescriptionText(
        TerminalProgressState state,
        int descriptionWidth
    ) {
        try {
            String progressDescription = state.getProgressDescription();

            if (progressDescription == null)
                progressDescription = "";

            return AnsiText.padRight(AnsiText.truncate(progressDescription, descriptionWidth, '~'), descriptionWidth);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building terminal progress description text.", e);
            return AnsiText.padRight("", descriptionWidth);
        }
    }

    private String buildColoredText(
        TerminalProgressState state,
        String nameText,
        String filledText,
        String emptyText,
        String percentDigits,
        String etaText,
        String descriptionText
    ) {
        boolean unsuccessfulColor = state.getInterrupted() ||
            state.getStatus() == TerminalProgressStatus.INTERRUPTED ||
            state.getStatus() == TerminalProgressStatus.FAILED;

        String lineColor = unsuccessfulColor ? AnsiText.RED :
            (state.getStatus() == TerminalProgressStatus.COMPLETED ? AnsiText.GREEN : AnsiText.YELLOW);

        StringBuilder coloredTextBuilder = new StringBuilder();
        coloredTextBuilder.append(nameText);
        coloredTextBuilder.append(" [");

        if (!filledText.isEmpty())
            coloredTextBuilder.append(lineColor).append(filledText).append(AnsiText.RESET);

        coloredTextBuilder.append(emptyText);
        coloredTextBuilder.append("] ");
        coloredTextBuilder.append(lineColor).append(percentDigits).append(AnsiText.RESET);
        coloredTextBuilder.append("% ");
        coloredTextBuilder.append(etaText);
        coloredTextBuilder.append(" ");
        coloredTextBuilder.append(descriptionText);

        return coloredTextBuilder.toString();
    }

    private String buildEtaField(
        TerminalProgressState state,
        BigDecimal percentValue
    ) {
        try {
            long remainingSeconds = resolveEtaRemainingSeconds(state, percentValue);

            if (remainingSeconds < 0)
                return "~--:--:--";

            return "~" + formatEtaDuration(remainingSeconds);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building terminal progress ETA field.", e);
            return "~--:--:--";
        }
    }

    // ETA hot-path helper: returns the remaining-seconds value that
    // buildEtaField would format, or -1 when the field renders the
    // "~--:--:--" placeholder; the session's pre-build render signature
    // uses it to detect ETA-second drift without paying the full line
    // build (the formatted text is a pure function of this value)
    static long resolveEtaRemainingSeconds(
        TerminalProgressState state,
        BigDecimal percentValue
    ) {
        try {
            if (state.getStatus() != TerminalProgressStatus.RUNNING)
                return -1L;

            if (state.getInterrupted())
                return -1L;

            if (percentValue.compareTo(BigDecimal.ZERO) <= 0)
                return -1L;

            if (percentValue.compareTo(BigDecimal.valueOf(100)) >= 0)
                return -1L;

            double percentNow = percentValue.doubleValue();
            double velocityRemainingNanos = -1;

            // velocity ETA between the last two progress samples
            double previousPercent = state.getPreviousPercent();
            long previousUpdateNanos = state.getPreviousUpdateNanos();
            long updatedAtNanos = state.getUpdatedAtNanos();

            if (previousPercent >= 0 && updatedAtNanos > previousUpdateNanos) {
                double percentPerNanos = (percentNow - previousPercent) / (updatedAtNanos - previousUpdateNanos);

                if (percentPerNanos > 0)
                    velocityRemainingNanos = (100.0 - percentNow) / percentPerNanos;
            }

            // since-start average ETA: the conservative long-run projection
            double averageRemainingNanos = -1;
            long elapsedNanos = System.nanoTime() - state.getStartedAtNanos();

            if (elapsedNanos > 0)
                averageRemainingNanos = elapsedNanos * (100.0 - percentNow) / percentNow;

            // ETA must never be smaller than the since-start average projection
            double remainingNanos = Math.max(velocityRemainingNanos, averageRemainingNanos);
            if (remainingNanos < 0)
                return -1L;

            long remainingSeconds = (long) (remainingNanos / 1000000000.0);
            if (remainingSeconds < 1)
                return -1L;

            return remainingSeconds;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the terminal progress ETA remaining seconds.", e);
            return -1L;
        }
    }

    static String formatEtaDuration(
        long totalSeconds
    ) {
        try {
            long hours = totalSeconds / 3600;

            if (hours > 99)
                return "99:59:59";

            long minutes = (totalSeconds % 3600) / 60;
            long seconds = totalSeconds % 60;

            return String.format("%02d:%02d:%02d", hours, minutes, seconds);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while formatting terminal progress ETA duration.", e);
            return "00:00:00";
        }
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

}
