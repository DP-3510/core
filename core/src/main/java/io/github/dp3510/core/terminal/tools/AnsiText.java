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
