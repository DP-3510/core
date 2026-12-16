package io.github.dp3510.core;
// java
import java.lang.reflect.Field;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.tools.ConsoleControllerModule;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.tools.performance.PerformanceMonitorModule;
import io.github.dp3510.core.tools.progress.InteractiveTerminalProgressRendererModule;

public final class TestSupport {

    // CONSTRUCTORS
    private TestSupport() {

    }

    // TOOLS
    public static DebuggingModule allOutputEnabledModule() {
        return new DebuggingModule(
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
        LogOutputModule.getInstance().setSink(new LxLogSinkInt() {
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
        ConsoleControllerModule consoleController
    ) {
        try {
            Field consoleStreamsInstalledField = ConsoleControllerModule.class.getDeclaredField("consoleStreamsInstalled");
            consoleStreamsInstalledField.setAccessible(true);
            consoleStreamsInstalledField.setBoolean(consoleController, true);
        }
        catch (Exception e) {
            throw new IllegalStateException("Cannot mark console streams as installed.", e);
        }
    }

    // TerminalModule.setConsoleController is package-private, so tests outside the
    // terminal package inject a fake console controller reflectively
    public static void installConsoleController(
        TerminalModule terminal,
        ConsoleControllerModule consoleController
    ) {
        try {
            Field consoleControllerField = TerminalModule.class.getDeclaredField("consoleController");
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
        InteractiveTerminalProgressRendererModule renderer
    ) {
        try {
            Field footerSessionAliveField = InteractiveTerminalProgressRendererModule.class.getDeclaredField("footerSessionAlive");
            footerSessionAliveField.setAccessible(true);
            footerSessionAliveField.setBoolean(renderer, false);
        }
        catch (Exception e) {
            throw new IllegalStateException("Cannot terminate interactive renderer session.", e);
        }
    }

    // fixed roots cannot be cleared through the public registry API since
    // fix-11 (D7 option a); tests that must observe the absent state remove
    // both registry entries reflectively — restore via the public setters
    // when the captured original was not null, or repeat this call when the
    // original state was absent
    public static void uninstallFixedRootModule(
        Class<?> type,
        String key
    ) {
        try {
            ModuleManagerModule registry = ModuleManager.getModule(ModuleManagerModule.class);
            if (registry == null)
                return;

            Field typedModulesField = ModuleManagerModule.class.getDeclaredField("TYPED_MODULES");
            typedModulesField.setAccessible(true);
            ((Map<?, ?>) typedModulesField.get(registry)).remove(type);

            Field additionalModulesField = ModuleManagerModule.class.getDeclaredField("ADDITIONAL_MODULES");
            additionalModulesField.setAccessible(true);
            ((Map<?, ?>) additionalModulesField.get(registry)).remove(key);
        }
        catch (Exception e) {
            throw new IllegalStateException("Cannot uninstall fixed root module [" + key + "].", e);
        }
    }

    // fake monitor death: mirrors the field writes of stopMonitorInternal but
    // skips the metrics lease release, so the lease stays owned by a dead owner
    public static void terminatePerformanceMonitorSession(
        PerformanceMonitorModule performanceMonitor
    ) {
        try {
            Field activeField = PerformanceMonitorModule.class.getDeclaredField("active");
            activeField.setAccessible(true);
            activeField.setBoolean(performanceMonitor, false);

            Field refreshSchedulerField = PerformanceMonitorModule.class.getDeclaredField("refreshScheduler");
            refreshSchedulerField.setAccessible(true);
            Object refreshScheduler = refreshSchedulerField.get(performanceMonitor);
            refreshSchedulerField.set(performanceMonitor, null);

            Field consoleControllerField = PerformanceMonitorModule.class.getDeclaredField("consoleController");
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
