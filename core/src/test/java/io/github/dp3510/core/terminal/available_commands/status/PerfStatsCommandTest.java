package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.TestSupport;
// sdk
// own
import io.github.dp3510.core.interfaces.LxPerformanceMonitorInt;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.terminal.Terminal;
import io.github.dp3510.core.terminal.tools.ConsoleController;

public class PerfStatsCommandTest {

    private final Terminal originalTerminal = ModuleManager.fetchTerminal();
    private final LxPerformanceMonitorInt originalPerformanceMonitor = ModuleManager.getPerformanceMonitor();

    @AfterEach
    public void restoreRuntimeState() {
        // never leak a live monitor scheduler or the static metrics lease
        LxPerformanceMonitorInt performanceMonitor = ModuleManager.getPerformanceMonitor();
        if (performanceMonitor != null && performanceMonitor.isActive())
            performanceMonitor.stop();

        if (performanceMonitor != null) {
            ConsoleController cleanupController = new ConsoleController(
                new PrintStream(new ByteArrayOutputStream()),
                new PrintStream(new ByteArrayOutputStream()),
                new ByteArrayInputStream(new byte[0])
            );
            cleanupController.releaseMetricsLease(performanceMonitor);
        }

        ModuleManager.setPerformanceMonitor(this.originalPerformanceMonitor);
        ModuleManager.setTerminal(this.originalTerminal);
    }

    // SUPPORT
    private String runWithCapturedOutput(
        Runnable commandRun
    ) {
        PrintStream realOut = System.out;
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();

        try {
            System.setOut(new PrintStream(outputCapture));
            commandRun.run();
        }
        finally {
            System.setOut(realOut);
        }

        return outputCapture.toString(StandardCharsets.UTF_8);
    }

    // TESTS
    @Test
    public void testPrintStatsSectionRunsWithoutExceptionAndPrintsMetrics() {
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new PerfStatsCommand().printStatsSection();
            }
        });

        assertTrue(output.contains("=== Performance"));
        assertTrue(output.contains("HEAP_USED_BYTES"));
        assertTrue(output.contains("GC_COLLECTION_COUNT"));
        assertTrue(output.contains("THREAD_COUNT"));
        assertTrue(output.contains("UPTIME_MS"));
        assertTrue(output.contains("AVAILABLE_PROCESSORS"));
    }

    @Test
    public void testProcessingFallsBackToOneShotSectionWithoutTerminal() {
        ModuleManager.setTerminal(null);
        ModuleManager.setPerformanceMonitor(null);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new PerfStatsCommand().processing();
            }
        });

        // without an interactive console the command prints the one-shot
        // section and never starts the live monitor
        assertTrue(output.contains("=== Performance"));

        LxPerformanceMonitorInt performanceMonitor = ModuleManager.getPerformanceMonitor();
        assertTrue(performanceMonitor == null || !performanceMonitor.isActive());
    }

    @Test
    public void testProcessingFallsBackWhenConsoleStreamsAreNotInstalled() {
        ModuleManager.setTerminal(new Terminal(true));
        ModuleManager.setPerformanceMonitor(null);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new PerfStatsCommand().processing();
            }
        });

        assertTrue(output.contains("=== Performance"));

        LxPerformanceMonitorInt performanceMonitor = ModuleManager.getPerformanceMonitor();
        assertTrue(performanceMonitor == null || !performanceMonitor.isActive());
    }

    @Test
    public void testProcessingTogglesMonitorWhenInteractiveConsoleIsInstalled() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        ConsoleController consoleController = new ConsoleController(
            new PrintStream(outputCapture),
            new PrintStream(new ByteArrayOutputStream()),
            new ByteArrayInputStream(new byte[0])
        );
        TestSupport.markConsoleStreamsInstalled(consoleController);

        Terminal terminal = new Terminal(true);
        TestSupport.installConsoleController(terminal, consoleController);
        ModuleManager.setTerminal(terminal);
        ModuleManager.setPerformanceMonitor(null);

        // first invocation enables the live metrics row
        new PerfStatsCommand().processing();

        LxPerformanceMonitorInt performanceMonitor = ModuleManager.getPerformanceMonitor();
        assertNotNull(performanceMonitor);
        assertTrue(performanceMonitor.isActive());

        // second invocation disables it again
        new PerfStatsCommand().processing();

        assertFalse(performanceMonitor.isActive());
        assertFalse(consoleController.fetchMetricsLineActive());
    }
}
