package io.github.dp3510.core.tools.performance;
// java
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.Field;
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
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class PerformanceMonitorTest {

    private final Terminal originalTerminal = ModuleManager.fetchTerminal();

    private PerformanceMonitor startedMonitor;

    @AfterEach
    public void restoreRuntimeState() {
        // never leak a live scheduler thread or the static metrics lease
        if (this.startedMonitor != null) {
            this.startedMonitor.stop();
            releaseMetricsLease(this.startedMonitor);
            this.startedMonitor = null;
        }

        ModuleManager.setTerminal(this.originalTerminal);
    }

    // SUPPORT
    private ConsoleController installedConsoleController(
        ByteArrayOutputStream outputCapture
    ) {
        ConsoleController consoleController = new ConsoleController(
            new PrintStream(outputCapture),
            new PrintStream(new ByteArrayOutputStream()),
            new ByteArrayInputStream(new byte[0])
        );
        TestSupport.markConsoleStreamsInstalled(consoleController);
        return consoleController;
    }

    private void releaseMetricsLease(
        Object metricsOwner
    ) {
        if (metricsOwner == null)
            return;

        // the metrics lease is static, so any controller instance can release it
        ConsoleController cleanupController = new ConsoleController(
            new PrintStream(new ByteArrayOutputStream()),
            new PrintStream(new ByteArrayOutputStream()),
            new ByteArrayInputStream(new byte[0])
        );
        cleanupController.releaseMetricsLease(metricsOwner);
    }

    private boolean awaitOutput(
        ByteArrayOutputStream capturedBytes,
        String expectedContent,
        long timeoutMillis
    ) {
        long deadline = System.currentTimeMillis() + timeoutMillis;

        while (System.currentTimeMillis() < deadline) {
            synchronized (capturedBytes) {
                if (new String(capturedBytes.toByteArray(), StandardCharsets.UTF_8).contains(expectedContent))
                    return true;
            }

            try {
                Thread.sleep(10);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        return false;
    }

    private boolean awaitInactive(
        LxPerformanceMonitorInt performanceMonitor,
        long timeoutMillis
    ) {
        long deadline = System.currentTimeMillis() + timeoutMillis;

        while (System.currentTimeMillis() < deadline) {
            if (!performanceMonitor.isActive())
                return true;

            try {
                Thread.sleep(10);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        return false;
    }

    // TESTS
    @Test
    public void testProcessingFailsWithWarningWhenNoTerminalIsInstalled() {
        ModuleManager.setTerminal(null);

        PerformanceMonitor monitor = new PerformanceMonitor();
        ProcessingResult<LxPerformanceMonitorInt> startResult = monitor.processing();

        assertFalse(startResult.getSuccess());
        assertFalse(monitor.isActive());
    }

    @Test
    public void testProcessingFailsWithWarningWhenConsoleStreamsAreNotInstalled() {
        // a terminal without an installed console controller is simple mode
        ModuleManager.setTerminal(new Terminal(true));

        PerformanceMonitor monitor = new PerformanceMonitor();
        ProcessingResult<LxPerformanceMonitorInt> startResult = monitor.processing();

        assertFalse(startResult.getSuccess());
        assertFalse(monitor.isActive());
    }

    @Test
    public void testStopWithoutActiveMonitorFails() {
        PerformanceMonitor monitor = new PerformanceMonitor();

        ProcessingResult<Boolean> stopResult = monitor.stop();

        assertFalse(stopResult.getSuccess());
        assertFalse(monitor.isActive());
    }

    @Test
    public void testMonitorRendersMetricsLineAndStopsCleanly() throws Exception {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        ConsoleController consoleController = installedConsoleController(outputCapture);

        Terminal terminal = new Terminal(true);
        TestSupport.installConsoleController(terminal, consoleController);
        ModuleManager.setTerminal(terminal);

        PerformanceMonitor monitor = new PerformanceMonitor();
        this.startedMonitor = monitor;

        ProcessingResult<LxPerformanceMonitorInt> startResult = monitor.processing();
        assertTrue(startResult.getSuccess());
        assertTrue(monitor.isActive());

        // a second start while the monitor is active is rejected
        assertFalse(monitor.processing().getSuccess());
        assertTrue(monitor.isActive());

        // the first scheduled tick draws the metrics row into the console footer
        assertTrue(awaitOutput(outputCapture, "perf", 3000));
        assertTrue(consoleController.fetchMetricsLineActive());
        assertNotNull(consoleController.fetchMetricsLineColoredText());

        ProcessingResult<Boolean> stopResult = monitor.stop();
        assertTrue(stopResult.getSuccess());
        assertFalse(monitor.isActive());
        assertFalse(consoleController.fetchMetricsLineActive());
        assertNull(consoleController.fetchMetricsLineColoredText());

        // stopping an already stopped monitor is reported, not thrown
        assertFalse(monitor.stop().getSuccess());
        this.startedMonitor = null;
    }

    @Test
    public void testMonitorStopsItselfWhenConsoleStreamsDisappear() throws Exception {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        ConsoleController consoleController = installedConsoleController(outputCapture);

        Terminal terminal = new Terminal(true);
        TestSupport.installConsoleController(terminal, consoleController);
        ModuleManager.setTerminal(terminal);

        PerformanceMonitor monitor = new PerformanceMonitor();
        this.startedMonitor = monitor;

        assertTrue(monitor.processing().getSuccess());
        assertTrue(awaitOutput(outputCapture, "perf", 3000));

        // when the console is restored the next refresh tick stops the monitor
        Field consoleStreamsInstalledField = ConsoleController.class.getDeclaredField("consoleStreamsInstalled");
        consoleStreamsInstalledField.setAccessible(true);
        consoleStreamsInstalledField.setBoolean(consoleController, false);

        assertTrue(awaitInactive(monitor, 3000));
        this.startedMonitor = null;
    }
}
