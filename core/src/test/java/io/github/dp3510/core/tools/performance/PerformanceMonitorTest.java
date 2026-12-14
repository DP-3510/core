package io.github.dp3510.core.tools.performance;
// java
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
// core
import io.github.dp3510.core.TestSupport;
// sdk
// own
import io.github.dp3510.core.configs.FileLoggingConfigurations;
import io.github.dp3510.core.configs.PerformanceConfigurations;
import io.github.dp3510.core.interfaces.LxPerformanceMonitorInt;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.terminal.Terminal;
import io.github.dp3510.core.terminal.tools.ConsoleController;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.FileLoggingController;
import io.github.dp3510.core.tools.debugging.LogOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class PerformanceMonitorTest {

    @TempDir
    Path tempDir;

    private final Terminal originalTerminal = ModuleManager.fetchTerminal();
    private final PerformanceConfigurations originalPerformanceConfigurations = ModuleManager.getPerformanceConfigurations();
    private final FileLoggingConfigurations originalFileLoggingConfigurations = ModuleManager.getFileLoggingConfigurations();
    private final FileLoggingController originalFileLoggingController = ModuleManager.getFileLoggingController();

    private PerformanceMonitor startedMonitor;
    private FileLoggingController startedFileLoggingController;
    private LogOutput.Sink installedFileSink;

    @AfterEach
    public void restoreRuntimeState() {
        // never leak a live scheduler thread or the static metrics lease
        if (this.startedMonitor != null) {
            this.startedMonitor.stop();
            releaseMetricsLease(this.startedMonitor);
            this.startedMonitor = null;
        }

        // the file sink is static, so a test-installed capture must be released
        if (this.installedFileSink != null) {
            LogOutput.clearFileSink(this.installedFileSink);
            this.installedFileSink = null;
        }

        // the file logging controller owns the terminal session capture streams
        if (this.startedFileLoggingController != null) {
            this.startedFileLoggingController.close();
            this.startedFileLoggingController = null;
        }

        ModuleManager.setTerminal(this.originalTerminal);
        ModuleManager.setPerformanceConfigurations(this.originalPerformanceConfigurations);
        ModuleManager.setFileLoggingConfigurations(this.originalFileLoggingConfigurations);
        ModuleManager.setFileLoggingController(this.originalFileLoggingController);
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

    private int consoleOutputOccurrences(
        ByteArrayOutputStream capturedBytes,
        String token
    ) {
        synchronized (capturedBytes) {
            return TestSupport.countOccurrences(new String(capturedBytes.toByteArray(), StandardCharsets.UTF_8), token);
        }
    }

    private boolean awaitOutputCount(
        ByteArrayOutputStream capturedBytes,
        String expectedContent,
        int minimumCount,
        long timeoutMillis
    ) {
        long deadline = System.currentTimeMillis() + timeoutMillis;

        while (System.currentTimeMillis() < deadline) {
            if (consoleOutputOccurrences(capturedBytes, expectedContent) >= minimumCount)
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

    private TerminalFooterLine buildMetricsLine(
    ) {
        ProcessingResult<TerminalFooterLine> lineResult = new PerformanceLineBuilder().processing(PerformanceMetrics.capture(), 80);
        assertTrue(lineResult.getSuccess());
        return lineResult.getData();
    }

    private PerformanceMonitor startInstalledMonitor(
        ByteArrayOutputStream outputCapture
    ) {
        ConsoleController consoleController = installedConsoleController(outputCapture);

        Terminal terminal = new Terminal(true);
        TestSupport.installConsoleController(terminal, consoleController);
        ModuleManager.setTerminal(terminal);

        PerformanceMonitor monitor = new PerformanceMonitor();
        this.startedMonitor = monitor;
        return monitor;
    }

    // the stats entry is emitted as a ProcessingResult INFO line, which reaches
    // the file sink only when the file logging INFO route is enabled
    private void enableInfoFileLoggingOutput() {
        ModuleManager.setFileLoggingConfigurations(new FileLoggingConfigurations(
            true,
            "not-set",
            FileLoggingConfigurations.MODE_ALL_IN_ONE,
            "core.log",
            true,
            true,
            true,
            true,
            true,
            true,
            false,
            "terminal-session.log"
        ));
    }

    private StringBuilder installFileSinkCapture() {
        StringBuilder captured = new StringBuilder();

        this.installedFileSink = new LogOutput.Sink() {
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
        };
        LogOutput.setFileSink(this.installedFileSink);

        return captured;
    }

    private boolean awaitCapturedText(
        StringBuilder captured,
        String expectedContent,
        long timeoutMillis
    ) {
        long deadline = System.currentTimeMillis() + timeoutMillis;

        while (System.currentTimeMillis() < deadline) {
            if (TestSupport.fetchCapturedText(captured).contains(expectedContent))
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

    private boolean awaitFileContent(
        Path file,
        String expectedContent,
        long timeoutMillis
    ) {
        long deadline = System.currentTimeMillis() + timeoutMillis;

        while (System.currentTimeMillis() < deadline) {
            try {
                if (Files.exists(file) && new String(Files.readAllBytes(file), StandardCharsets.UTF_8).contains(expectedContent))
                    return true;
            }
            catch (Exception ignored) {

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

    @Test
    public void testMonitorWritesStatsFileEntryOnActivationWhenEnabled() throws Exception {
        ModuleManager.setPerformanceConfigurations(new PerformanceConfigurations(true, 60000));
        enableInfoFileLoggingOutput();

        StringBuilder fileCapture = installFileSinkCapture();

        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PerformanceMonitor monitor = startInstalledMonitor(outputCapture);

        assertTrue(monitor.processing().getSuccess());

        // the first refresh tick writes a timestamped stats line into the file sink
        assertTrue(awaitCapturedText(fileCapture, "perf [cpu", 3000));

        String fileContent = TestSupport.fetchCapturedText(fileCapture);
        int statsTokenIndex = fileContent.indexOf("perf [cpu");
        int statsLineStart = fileContent.lastIndexOf('\n', statsTokenIndex) + 1;
        int statsLineEnd = fileContent.indexOf('\n', statsTokenIndex);
        String statsLine = statsLineEnd < 0 ? fileContent.substring(statsLineStart) : fileContent.substring(statsLineStart, statsLineEnd);

        // the file entry carries the standard [date] [time] [INFO] log prefix
        assertTrue(statsLine.matches("^\\[\\d{4}-\\d{2}-\\d{2}\\] \\[\\d{2}:\\d{2}:\\d{2}\\.\\d{3}\\].*"));

        // the perf payload tail itself stays free of ANSI escapes
        String statsPayload = statsLine.substring(statsLine.indexOf("perf [cpu"));
        assertFalse(statsPayload.contains("\u001B["));
    }

    @Test
    public void testMonitorSkipsStatsFileEntryWhenDisabled() throws Exception {
        ModuleManager.setPerformanceConfigurations(new PerformanceConfigurations(false, 50));
        enableInfoFileLoggingOutput();

        StringBuilder fileCapture = installFileSinkCapture();

        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PerformanceMonitor monitor = startInstalledMonitor(outputCapture);

        assertTrue(monitor.processing().getSuccess());

        // the footer render proves refresh ticks run; the file entry must stay absent
        assertTrue(awaitOutput(outputCapture, "perf", 3000));
        Thread.sleep(1200);

        assertFalse(TestSupport.fetchCapturedText(fileCapture).contains("perf [cpu"));
    }

    @Test
    public void testMonitorWritesStatsFileEntryOnlyOncePerInterval() throws Exception {
        ModuleManager.setPerformanceConfigurations(new PerformanceConfigurations(true, 60000));
        enableInfoFileLoggingOutput();

        StringBuilder fileCapture = installFileSinkCapture();

        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PerformanceMonitor monitor = startInstalledMonitor(outputCapture);

        assertTrue(monitor.processing().getSuccess());
        assertTrue(awaitCapturedText(fileCapture, "perf [cpu", 3000));

        // several refresh ticks pass while staying far below the 60 s stats interval
        Thread.sleep(2300);

        assertEquals(1, TestSupport.countOccurrences(TestSupport.fetchCapturedText(fileCapture), "perf [cpu"));
    }

    @Test
    public void testMonitorWritesStatsEntryIntoTerminalSessionFile() throws Exception {
        ModuleManager.setPerformanceConfigurations(new PerformanceConfigurations(true, 50));

        FileLoggingConfigurations fileLoggingConfigurations = new FileLoggingConfigurations(
            true,
            this.tempDir.toString(),
            FileLoggingConfigurations.MODE_ALL_IN_ONE,
            "core.log",
            false,
            true,
            true,
            true,
            true,
            true,
            true,
            "terminal-session.log"
        );
        ModuleManager.setFileLoggingConfigurations(fileLoggingConfigurations);

        FileLoggingController fileLoggingController = new FileLoggingController(fileLoggingConfigurations);
        assertTrue(fileLoggingController.startWithResult().getSuccess());
        ModuleManager.setFileLoggingController(fileLoggingController);
        this.startedFileLoggingController = fileLoggingController;

        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PerformanceMonitor monitor = startInstalledMonitor(outputCapture);

        assertTrue(monitor.processing().getSuccess());

        // the first refresh tick mirrors the throttled stats line into the
        // terminal session file inside the file-logging run directory
        Path sessionFile = fileLoggingController.getRunDirectory().resolve("terminal-session.log");
        assertTrue(awaitFileContent(sessionFile, "[perf-stats]", 3000));

        String sessionContent = new String(Files.readAllBytes(sessionFile), StandardCharsets.UTF_8);
        assertTrue(sessionContent.contains("[perf-stats]"));
        assertTrue(sessionContent.contains("perf [cpu"));

        assertTrue(monitor.stop().getSuccess());
        this.startedMonitor = null;

        assertTrue(fileLoggingController.stopWithResult().getSuccess());
        this.startedFileLoggingController = null;
    }

    @Test
    public void testMonitorKeepsTickingWhenFileSinkThrows() throws Exception {
        ModuleManager.setPerformanceConfigurations(new PerformanceConfigurations(true, 50));
        enableInfoFileLoggingOutput();

        this.installedFileSink = new LogOutput.Sink() {
            @Override
            public void print(
                String output,
                boolean errorStream
            ) {
                throw new RuntimeException("Simulated file sink failure.");
            }
        };
        LogOutput.setFileSink(this.installedFileSink);

        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PerformanceMonitor monitor = startInstalledMonitor(outputCapture);

        assertTrue(monitor.processing().getSuccess());

        // the first refresh tick renders the footer even though the file sink throws
        assertTrue(awaitOutput(outputCapture, "perf", 3000));
        int firstPerfCount = consoleOutputOccurrences(outputCapture, "perf");

        // a later refresh tick still renders: the scheduler survived the sink failure
        assertTrue(awaitOutputCount(outputCapture, "perf", firstPerfCount + 1, 3000));
        assertTrue(monitor.isActive());
    }

    @Test
    public void testStaleMetricsLeaseIsReclaimedAfterMonitorDiesWithoutRelease() throws Exception {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        ConsoleController consoleController = installedConsoleController(outputCapture);

        Terminal terminal = new Terminal(true);
        TestSupport.installConsoleController(terminal, consoleController);
        ModuleManager.setTerminal(terminal);

        StringBuilder logCapture = new StringBuilder();
        TestSupport.installCaptureSink(logCapture);

        Object foreignMetricsOwner = new Object();

        try {
            PerformanceMonitor monitor = new PerformanceMonitor();
            this.startedMonitor = monitor;
            assertTrue(monitor.processing().getSuccess());
            assertTrue(awaitOutput(outputCapture, "perf", 3000));
            assertTrue(consoleController.fetchMetricsLineActive());

            TerminalFooterLine metricsLine = buildMetricsLine();

            // a live monitor keeps its metrics lease against foreign sessions
            assertFalse(consoleController.renderMetricsLine(metricsLine, foreignMetricsOwner).getSuccess());

            // the monitor dies without releasing the metrics lease
            TestSupport.terminatePerformanceMonitorSession(monitor);
            this.startedMonitor = null;

            ProcessingResult<Boolean> reclaimResult = consoleController.renderMetricsLine(metricsLine, foreignMetricsOwner);
            assertTrue(reclaimResult.getSuccess());
            assertEquals(metricsLine.getColoredText(), consoleController.fetchMetricsLineColoredText());
            assertTrue(TestSupport.fetchCapturedText(logCapture).contains("stale terminal metrics lease"));

            // the reclaimed lease behaves like a normal one afterwards
            assertTrue(consoleController.releaseMetricsLease(foreignMetricsOwner).getData());
        }
        finally {
            // the metrics lease is static; a failure mid-test must not wedge the suite
            releaseMetricsLease(foreignMetricsOwner);
            LogOutput.resetSink();
        }
    }
}
