package io.github.dp3510.core.terminal.tools;
// java
// mvn
// own

// shared ANSI text primitives for line and footer renderers; escape
// sequences are treated as zero-width so padding math stays identical
// for colored and plain output
public class AnsiText {

    // VARIABLES
    public static final String RESET = "\u001B[0m";
    public static final String GREEN = "\u001B[32m";
    public static final String YELLOW = "\u001B[33m";
    public static final String RED = "\u001B[31m";

    // CONSTRUCTORS
    private AnsiText(

    ) {

    }

    // TOOLS
    public static String padLeft(
        String text,
        int width
    ) {
        StringBuilder paddingBuilder = new StringBuilder();
        int visibleLength = fetchVisibleLength(text);

        while (visibleLength < width) {
            paddingBuilder.append(' ');
            visibleLength++;
        }

        paddingBuilder.append(text);

        return paddingBuilder.toString();
    }

    public static String padRight(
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

    public static int fetchVisibleLength(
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

    // ANSI-aware truncation: keeps the first (maxLength - 1) visible
    // characters followed by the marker; escape sequences inside the kept
    // prefix and trailing sequences (for example RESET) are preserved.
    // maxLength <= 0 returns an empty string, maxLength == 1 returns only
    // the marker; text at or below maxLength visible characters is unchanged
    public static String truncate(
        String text,
        int maxLength,
        char marker
    ) {
        if (maxLength <= 0)
            return "";

        String resolvedText = text == null ? "" : text;
        int visibleLength = fetchVisibleLength(resolvedText);

        if (visibleLength <= maxLength)
            return resolvedText;

        int keepCount = maxLength - 1;
        StringBuilder resultBuilder = new StringBuilder();
        int visibleSeen = 0;
        int cursor = 0;
        boolean insideAnsiSequence = false;

        for (; cursor < resolvedText.length(); cursor++) {
            char currentChar = resolvedText.charAt(cursor);

            if (insideAnsiSequence) {
                resultBuilder.append(currentChar);
                if (currentChar == 'm')
                    insideAnsiSequence = false;

                continue;
            }

            if (currentChar == 27) {
                insideAnsiSequence = true;
                resultBuilder.append(currentChar);
                continue;
            }

            if (visibleSeen >= keepCount)
                break;

            resultBuilder.append(currentChar);
            visibleSeen++;
        }

        resultBuilder.append(marker);

        // append ANSI sequences that follow the kept prefix so colors reset correctly
        insideAnsiSequence = false;
        for (int i = cursor; i < resolvedText.length(); i++) {
            char currentChar = resolvedText.charAt(i);

            if (insideAnsiSequence) {
                resultBuilder.append(currentChar);
                if (currentChar == 'm')
                    insideAnsiSequence = false;

                continue;
            }

            if (currentChar == 27) {
                insideAnsiSequence = true;
                resultBuilder.append(currentChar);
            }
        }

        return resultBuilder.toString();
    }

    public static String repeatChars(
        char repeatChar,
        int count
    ) {
        StringBuilder repeatBuilder = new StringBuilder();
        for (int i = 0; i < count; i++)
            repeatBuilder.append(repeatChar);

        return repeatBuilder.toString();
    }
}
