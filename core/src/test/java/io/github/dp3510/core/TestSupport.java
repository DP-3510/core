package io.github.dp3510.core;
// java
import java.lang.reflect.Field;
import java.util.concurrent.ScheduledExecutorService;
// mvn
// own
import io.github.dp3510.core.configs.DebuggingConfigurations;
import io.github.dp3510.core.terminal.Terminal;
import io.github.dp3510.core.terminal.tools.ConsoleController;
import io.github.dp3510.core.tools.debugging.LogOutput;
import io.github.dp3510.core.tools.performance.PerformanceMonitor;
import io.github.dp3510.core.tools.progress.InteractiveTerminalProgressRenderer;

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

    // fake installed console: the private consoleStreamsInstalled field is read
    // directly by the metrics/footer render paths, so it has to be flipped
    // reflectively; this never installs real streams or touches System.out
    public static void markConsoleStreamsInstalled(
        ConsoleController consoleController
    ) {
        try {
            Field consoleStreamsInstalledField = ConsoleController.class.getDeclaredField("consoleStreamsInstalled");
            consoleStreamsInstalledField.setAccessible(true);
            consoleStreamsInstalledField.setBoolean(consoleController, true);
        }
        catch (Exception e) {
            throw new IllegalStateException("Cannot mark console streams as installed.", e);
        }
    }

    // Terminal.setConsoleController is package-private, so tests outside the
    // terminal package inject a fake console controller reflectively
    public static void installConsoleController(
        Terminal terminal,
        ConsoleController consoleController
    ) {
        try {
            Field consoleControllerField = Terminal.class.getDeclaredField("consoleController");
            consoleControllerField.setAccessible(true);
            consoleControllerField.set(terminal, consoleController);
        }
        catch (Exception e) {
            throw new IllegalStateException("Cannot install console controller on terminal.", e);
        }
    }

    // fake session end: the private footerSessionAlive flag is what the final
    // commit path clears when the renderer session ends; flipping it
    // reflectively simulates an owner that died without releasing the lease
    public static void terminateInteractiveRendererSession(
        InteractiveTerminalProgressRenderer renderer
    ) {
        try {
            Field footerSessionAliveField = InteractiveTerminalProgressRenderer.class.getDeclaredField("footerSessionAlive");
            footerSessionAliveField.setAccessible(true);
            footerSessionAliveField.setBoolean(renderer, false);
        }
        catch (Exception e) {
            throw new IllegalStateException("Cannot terminate interactive renderer session.", e);
        }
    }

    // fake monitor death: mirrors the field writes of stopMonitorInternal but
    // skips the metrics lease release, so the lease stays owned by a dead owner
    public static void terminatePerformanceMonitorSession(
        PerformanceMonitor performanceMonitor
    ) {
        try {
            Field activeField = PerformanceMonitor.class.getDeclaredField("active");
            activeField.setAccessible(true);
            activeField.setBoolean(performanceMonitor, false);

            Field refreshSchedulerField = PerformanceMonitor.class.getDeclaredField("refreshScheduler");
            refreshSchedulerField.setAccessible(true);
            Object refreshScheduler = refreshSchedulerField.get(performanceMonitor);
            refreshSchedulerField.set(performanceMonitor, null);

            Field consoleControllerField = PerformanceMonitor.class.getDeclaredField("consoleController");
            consoleControllerField.setAccessible(true);
            consoleControllerField.set(performanceMonitor, null);

            if (refreshScheduler instanceof ScheduledExecutorService)
                ((ScheduledExecutorService) refreshScheduler).shutdown();
        }
        catch (Exception e) {
            throw new IllegalStateException("Cannot terminate performance monitor session.", e);
        }
    }
}
