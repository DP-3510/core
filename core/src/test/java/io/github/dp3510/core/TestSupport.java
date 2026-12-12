package io.github.dp3510.core;
// java
// mvn
// own
import io.github.dp3510.core.configs.DebuggingConfigurations;
import io.github.dp3510.core.tools.debugging.LogOutput;

public final class TestSupport {

    // CONSTRUCTORS
    private TestSupport() {

    }

    // TOOLS
    public static DebuggingConfigurations allOutputEnabledConfigurations() {
        return new DebuggingConfigurations(
            0,
            true,
            true,
            true,
            true,
            true,
            true
        );
    }

    public static void installCaptureSink(
        StringBuilder captured
    ) {
        LogOutput.setSink(new LogOutput.Sink() {
            @Override
            public void print(
                String output,
                boolean errorStream
            ) {
                synchronized (captured) {
                    captured.append(output);
                    captured.append('\n');
                }
            }
        });
    }

    public static int countOccurrences(
        String text,
        String token
    ) {
        int count = 0;
        int searchPosition = 0;

        while (true) {
            int foundPosition = text.indexOf(token, searchPosition);
            if (foundPosition < 0)
                return count;

            count++;
            searchPosition = foundPosition + token.length();
        }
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

    public static String stripAnsiSequences(
        String text
    ) {
        if (text == null)
            return null;

        return text.replaceAll("\u001B\\[[0-9;]*[A-Za-z]", "");
    }

    public static String fetchCapturedText(
        StringBuilder captured
    ) {
        synchronized (captured) {
            return captured.toString();
        }
    }
}
