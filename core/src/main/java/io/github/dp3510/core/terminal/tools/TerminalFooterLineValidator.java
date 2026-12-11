package io.github.dp3510.core.terminal.tools;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public final class TerminalFooterLineValidator {

    // CONSTRUCTORS
    private TerminalFooterLineValidator() {

    }

    // VALIDATORS
    public static boolean validateStructure(
        TerminalFooterLine footerLine
    ) {
        try {
            if (footerLine == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [footerLine] is null.");
                return false;
            }

            if (footerLine.getColoredText() == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [footerLine colored text] is null.");
                return false;
            }

            if (footerLine.getPlainText() == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [footerLine plain text] is null.");
                return false;
            }

            if (footerLine.getPlainText().isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [footerLine plain text] is empty.");
                return false;
            }

            if (containsForbiddenLineControl(footerLine.getColoredText()) || containsForbiddenLineControl(footerLine.getPlainText())) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [footerLine] contains a carriage return or line feed.");
                return false;
            }

            if (containsAnsiEscape(footerLine.getPlainText())) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [footerLine plain text] contains ANSI control bytes.");
                return false;
            }

            if (footerLine.getVisibleWidth() != footerLine.getPlainText().length()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [footerLine visible width] does not match the plain text length.");
                return false;
            }

            if (footerLine.getAllocatedVisibleWidth() < footerLine.getVisibleWidth()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [footerLine allocated visible width] is smaller than the visible width.");
                return false;
            }

            if (!containsOnlyColorSequences(footerLine.getColoredText())) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [footerLine colored text] contains a non-color console control sequence.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal footer line.", e);
            return false;
        }
    }

    public static boolean validateWidth(
        TerminalFooterLine footerLine,
        int terminalWidth
    ) {
        try {
            if (footerLine == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [footerLine] is null.");
                return false;
            }

            if (terminalWidth < 1) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [terminalWidth] has an invalid value [" + terminalWidth + "].");
                return false;
            }

            if (footerLine.getAllocatedVisibleWidth() >= terminalWidth) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [footerLine allocated visible width] does not fit terminal width [" + terminalWidth + "].");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal footer line width.", e);
            return false;
        }
    }

    // TOOLS
    private static boolean containsForbiddenLineControl(
        String text
    ) {
        for (int i = 0; i < text.length(); i++) {
            char currentChar = text.charAt(i);
            if (currentChar == '\r' || currentChar == '\n')
                return true;
        }

        return false;
    }

    private static boolean containsAnsiEscape(
        String text
    ) {
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == 27)
                return true;
        }

        return false;
    }

    private static boolean containsOnlyColorSequences(
        String text
    ) {
        for (int i = 0; i < text.length(); i++) {
            char currentChar = text.charAt(i);

            if (currentChar == 27) {
                if (i + 2 >= text.length())
                    return false;

                if (text.charAt(i + 1) != '[')
                    return false;

                int sequenceEnd = i + 2;
                while (sequenceEnd < text.length()) {
                    char sequenceChar = text.charAt(sequenceEnd);
                    if ((sequenceChar >= '0' && sequenceChar <= '9') || sequenceChar == ';')
                        sequenceEnd++;
                    else
                        break;
                }

                if (sequenceEnd >= text.length())
                    return false;

                if (text.charAt(sequenceEnd) != 'm')
                    return false;

                i = sequenceEnd;
            }
            else if (currentChar < 32 || currentChar == 127) {
                return false;
            }
        }

        return true;
    }
}
