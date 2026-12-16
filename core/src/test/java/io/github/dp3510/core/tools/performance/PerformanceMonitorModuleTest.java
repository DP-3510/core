package io.github.dp3510.core.tools.performance;
// java
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
// core
import io.github.dp3510.core.TestSupport;
// sdk
// own
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.PerformanceModule;
import io.github.dp3510.core.interfaces.performance.LxPerfMetricsInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceMonitorInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.modules.perf.PerfMetricsRegistryModule;
import io.github.dp3510.core.modules.perf.models.MemoryPressureState;
import io.github.dp3510.core.modules.perf.models.MemorySample;
import io.github.dp3510.core.modules.perf.models.PerfSample;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.tools.ConsoleControllerModule;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;

public class PerformanceMonitorModuleTest {

    @TempDir
    Path tempDir;

    private final TerminalModule originalTerminal = ModuleManager.fetchTerminal();
    private final PerformanceModule originalPerformanceModule = ModuleManager.getPerformanceModule();
    private final FileLoggingModule originalFileLoggingModule = ModuleManager.getFileLoggingModule();
    private final FileLoggingControllerModule originalFileLoggingControllerModule = ModuleManager.getFileLoggingControllerModule();
    private final LxPerfMetricsInt originalPerfMetrics = ModuleManager.getModule(LxPerfMetricsInt.class);

    private PerformanceMonitorModule startedMonitor;
    private FileLoggingControllerModule startedFileLoggingControllerModule;
    private LxLogSinkInt installedFileSink;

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
            LogOutputModule.getInstance().clearFileSink(this.installedFileSink);
            this.installedFileSink = null;
        }

        // the file logging controller owns the terminal session capture streams
        if (this.startedFileLoggingControllerModule != null) {
            this.startedFileLoggingControllerModule.close();
            this.startedFileLoggingControllerModule = null;
        }

        if (this.originalTerminal != null)
            ModuleManager.setTerminal(this.originalTerminal);
        else
            TestSupport.uninstallFixedRootModule(TerminalModule.class, ModuleManagerModule.TERMINAL_KEY);
        ModuleManager.setPerformanceModule(this.originalPerformanceModule);
        ModuleManager.setFileLoggingModule(this.originalFileLoggingModule);
        ModuleManager.setFileLoggingControllerModule(this.originalFileLoggingControllerModule);
        restoreTyped(LxPerfMetricsInt.class, this.originalPerfMetrics);
    }

    private <T> void restoreTyped(
        Class<T> type,
        T module
    ) {
        if (module == null)
            ModuleManager.removeModule(type);
        else
            ModuleManager.getModuleRegistry().storeModule(type, module);
    }

    // PERF-09 — headless metrics source fake: subclasses the registry so
    // the module-class snapshot query API resolves, and serves one canned
    // PerfSample so the monitor's registry preference can be asserted
    // without a live sampler
    private static final class FakePerfMetrics extends PerfMetricsRegistryModule {

        private final PerfSample SAMPLE;
        private final boolean ACTIVE;

        private FakePerfMetrics(
            PerfSample sample,
            boolean active
        ) {
            super();
            this.SAMPLE = sample;
            this.ACTIVE = active;
        }

        @Override
        public boolean isActive() { return this.ACTIVE; }

        @Override
        public ProcessingResult<PerfSample> fetchLatestSample() {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok", this.SAMPLE);
        }
    }

    // SUPPORT
    private ConsoleControllerModule installedConsoleController(
        ByteArrayOutputStream outputCapture
    ) {
        ConsoleControllerModule consoleController = new ConsoleControllerModule(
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
        ConsoleControllerModule cleanupController = new ConsoleControllerModule(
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
        ProcessingResult<TerminalFooterLine> lineResult = new PerformanceLineBuilderModule().build(PerformanceMetrics.capture(), 80);
        assertTrue(lineResult.getSuccess());
        return lineResult.getData();
    }

    private PerformanceMonitorModule startInstalledMonitor(
        ByteArrayOutputStream outputCapture
    ) {
        ConsoleControllerModule consoleController = installedConsoleController(outputCapture);

        TerminalModule terminal = new TerminalModule(true);
        TestSupport.installConsoleController(terminal, consoleController);
        ModuleManager.setTerminal(terminal);

        PerformanceMonitorModule monitor = new PerformanceMonitorModule();
        this.startedMonitor = monitor;
        return monitor;
    }

    // the stats entry is emitted as a ProcessingResult INFO line, which reaches
    // the file sink only when the file logging INFO route is enabled
    private void enableInfoFileLoggingOutput() {
        ModuleManager.setFileLoggingModule(new FileLoggingModule(
            true,
            "not-set",
            FileLoggingModule.MODE_ALL_IN_ONE,
            "core.log",
            true,
            true,
            true,
            true,
            true,
            true,
            false,
            "terminal-session.log",
            "tasks",
            true
        ));
    }

    private StringBuilder installFileSinkCapture() {
        StringBuilder captured = new StringBuilder();

        this.installedFileSink = new LxLogSinkInt() {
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
        LogOutputModule.getInstance().setFileSink(this.installedFileSink);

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

    // B-STOP-NO-AWAIT regression — the line builder parks the refresh tick
    // until the scheduler interrupts it; without the bounded
    // awaitTermination + shutdownNow stop path the daemon thread would
    // survive stop() forever
    private static final class GatedLineBuilder extends PerformanceLineBuilderModule {

        private final CountDownLatch TICK_ENTERED = new CountDownLatch(1);

        @Override
        public ProcessingResult<TerminalFooterLine> build(
            PerformanceMetrics metrics,
            int terminalWidth
        ) {
            this.TICK_ENTERED.countDown();

            try {
                new CountDownLatch(1).await();
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }

            return ProcessingResult.error(LogStatus.WARNING, "The gated metrics line build was interrupted.");
        }
    }

    private boolean awaitNamedThreadCountAtMost(
        String threadName,
        int maximumCount,
        long timeoutMillis
    ) {
        long deadline = System.currentTimeMillis() + timeoutMillis;

        while (System.currentTimeMillis() < deadline) {
            if (countNamedThreadsAlive(threadName) <= maximumCount)
                return true;

            try {
                Thread.sleep(10);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        return countNamedThreadsAlive(threadName) <= maximumCount;
    }

    private int countNamedThreadsAlive(
        String threadName
    ) {
        int count = 0;

        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (threadName.equals(thread.getName()) && thread.isAlive())
                count++;
        }

        return count;
    }

    // TESTS
    @Test
    public void testProcessingFailsWithWarningWhenNoTerminalIsInstalled() {
        TestSupport.uninstallFixedRootModule(TerminalModule.class, ModuleManagerModule.TERMINAL_KEY);

        PerformanceMonitorModule monitor = new PerformanceMonitorModule();
        ProcessingResult<Boolean> startResult = monitor.start();

        assertFalse(startResult.getSuccess());
        assertFalse(monitor.isActive());
    }

    @Test
    public void testProcessingFailsWithWarningWhenConsoleStreamsAreNotInstalled() {
        // a terminal without an installed console controller is simple mode
        ModuleManager.setTerminal(new TerminalModule(true));

        PerformanceMonitorModule monitor = new PerformanceMonitorModule();
        ProcessingResult<Boolean> startResult = monitor.start();

        assertFalse(startResult.getSuccess());
        assertFalse(monitor.isActive());
    }

    @Test
    public void testStopWithoutActiveMonitorFails() {
        PerformanceMonitorModule monitor = new PerformanceMonitorModule();

        ProcessingResult<Boolean> stopResult = monitor.stop();

        assertFalse(stopResult.getSuccess());
        assertFalse(monitor.isActive());
    }

    @Test
    public void testMonitorRendersMetricsLineAndStopsCleanly() throws Exception {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        ConsoleControllerModule consoleController = installedConsoleController(outputCapture);

        TerminalModule terminal = new TerminalModule(true);
        TestSupport.installConsoleController(terminal, consoleController);
        ModuleManager.setTerminal(terminal);

        PerformanceMonitorModule monitor = new PerformanceMonitorModule();
        this.startedMonitor = monitor;

        ProcessingResult<Boolean> startResult = monitor.start();
        assertTrue(startResult.getSuccess());
        assertTrue(monitor.isActive());

        // a second start while the monitor is active is rejected
        assertFalse(monitor.start().getSuccess());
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
    public void testStopInterruptsHungRefreshTickAndDrainsScheduler() throws Exception {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        ConsoleControllerModule consoleController = installedConsoleController(outputCapture);

        TerminalModule terminal = new TerminalModule(true);
        TestSupport.installConsoleController(terminal, consoleController);
        ModuleManager.setTerminal(terminal);

        GatedLineBuilder gatedLineBuilder = new GatedLineBuilder();
        PerformanceMonitorModule monitor = new PerformanceMonitorModule(gatedLineBuilder);
        this.startedMonitor = monitor;

        // other tests may leak a daemon refresh thread — track the
        // baseline count so the assertion targets this monitor's thread
        int baselineRefreshThreads = countNamedThreadsAlive("perf-monitor-refresh");

        assertTrue(monitor.start().getSuccess());

        // wait until the first refresh tick is parked inside the gated builder
        assertTrue(gatedLineBuilder.TICK_ENTERED.await(3000L, TimeUnit.MILLISECONDS));

        long stopStartedAt = System.currentTimeMillis();
        ProcessingResult<Boolean> stopResult = monitor.stop();
        long stopElapsedMillis = System.currentTimeMillis() - stopStartedAt;

        assertTrue(stopResult.getSuccess());
        // bounded: drain window plus one forced await — stop() must never
        // hang on a stuck tick
        assertTrue(stopElapsedMillis < 15000L);

        // shutdownNow interrupted the parked tick; this monitor's scheduler
        // thread exits and the alive count returns to the pre-test baseline
        assertTrue(awaitNamedThreadCountAtMost("perf-monitor-refresh", baselineRefreshThreads, 5000L));

        this.startedMonitor = null;
    }

    @Test
    public void testMonitorStopsItselfWhenConsoleStreamsDisappear() throws Exception {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        ConsoleControllerModule consoleController = installedConsoleController(outputCapture);

        TerminalModule terminal = new TerminalModule(true);
        TestSupport.installConsoleController(terminal, consoleController);
        ModuleManager.setTerminal(terminal);

        PerformanceMonitorModule monitor = new PerformanceMonitorModule();
        this.startedMonitor = monitor;

        assertTrue(monitor.start().getSuccess());
        assertTrue(awaitOutput(outputCapture, "perf", 3000));

        // when the console is restored the next refresh tick stops the monitor
        Field consoleStreamsInstalledField = ConsoleControllerModule.class.getDeclaredField("consoleStreamsInstalled");
        consoleStreamsInstalledField.setAccessible(true);
        consoleStreamsInstalledField.setBoolean(consoleController, false);

        assertTrue(awaitInactive(monitor, 3000));
        this.startedMonitor = null;
    }

    @Test
    public void testMonitorWritesStatsFileEntryOnActivationWhenEnabled() throws Exception {
        ModuleManager.setPerformanceModule(new PerformanceModule(true, 60000));
        enableInfoFileLoggingOutput();

        StringBuilder fileCapture = installFileSinkCapture();

        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PerformanceMonitorModule monitor = startInstalledMonitor(outputCapture);

        assertTrue(monitor.start().getSuccess());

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
        ModuleManager.setPerformanceModule(new PerformanceModule(false, 50));
        enableInfoFileLoggingOutput();

        StringBuilder fileCapture = installFileSinkCapture();

        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PerformanceMonitorModule monitor = startInstalledMonitor(outputCapture);

        assertTrue(monitor.start().getSuccess());

        // the footer render proves refresh ticks run; the file entry must stay absent
        assertTrue(awaitOutput(outputCapture, "perf", 3000));
        Thread.sleep(1200);

        assertFalse(TestSupport.fetchCapturedText(fileCapture).contains("perf [cpu"));
    }

    @Test
    public void testMonitorWritesStatsFileEntryOnlyOncePerInterval() throws Exception {
        ModuleManager.setPerformanceModule(new PerformanceModule(true, 60000));
        enableInfoFileLoggingOutput();

        StringBuilder fileCapture = installFileSinkCapture();

        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PerformanceMonitorModule monitor = startInstalledMonitor(outputCapture);

        assertTrue(monitor.start().getSuccess());
        assertTrue(awaitCapturedText(fileCapture, "perf [cpu", 3000));

        // several refresh ticks pass while staying far below the 60 s stats interval
        Thread.sleep(2300);

        assertEquals(1, TestSupport.countOccurrences(TestSupport.fetchCapturedText(fileCapture), "perf [cpu"));
    }

    @Test
    public void testMonitorWritesStatsEntryIntoTerminalSessionFile() throws Exception {
        ModuleManager.setPerformanceModule(new PerformanceModule(true, 50));

        FileLoggingModule fileLoggingModule = new FileLoggingModule(
            true,
            this.tempDir.toString(),
            FileLoggingModule.MODE_ALL_IN_ONE,
            "core.log",
            false,
            true,
            true,
            true,
            true,
            true,
            true,
            "terminal-session.log",
            "tasks",
            true
        );
        ModuleManager.setFileLoggingModule(fileLoggingModule);

        FileLoggingControllerModule fileLoggingController = new FileLoggingControllerModule(fileLoggingModule);
        assertTrue(fileLoggingController.start().getSuccess());
        ModuleManager.setFileLoggingControllerModule(fileLoggingController);
        this.startedFileLoggingControllerModule = fileLoggingController;

        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PerformanceMonitorModule monitor = startInstalledMonitor(outputCapture);

        assertTrue(monitor.start().getSuccess());

        // the first refresh tick mirrors the throttled stats line into the
        // terminal session file inside the file-logging run directory
        Path sessionFile = fileLoggingController.getRunDirectory().resolve("terminal-session.log");
        assertTrue(awaitFileContent(sessionFile, "[perf-stats]", 3000));

        String sessionContent = new String(Files.readAllBytes(sessionFile), StandardCharsets.UTF_8);
        assertTrue(sessionContent.contains("[perf-stats]"));
        assertTrue(sessionContent.contains("perf [cpu"));

        assertTrue(monitor.stop().getSuccess());
        this.startedMonitor = null;

        assertTrue(fileLoggingController.stop().getSuccess());
        this.startedFileLoggingControllerModule = null;
    }

    @Test
    public void testMonitorKeepsTickingWhenFileSinkThrows() throws Exception {
        ModuleManager.setPerformanceModule(new PerformanceModule(true, 50));
        enableInfoFileLoggingOutput();

        this.installedFileSink = new LxLogSinkInt() {
            @Override
            public void print(
                String output,
                boolean errorStream
            ) {
                throw new RuntimeException("Simulated file sink failure.");
            }
        };
        LogOutputModule.getInstance().setFileSink(this.installedFileSink);

        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PerformanceMonitorModule monitor = startInstalledMonitor(outputCapture);

        assertTrue(monitor.start().getSuccess());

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
        ConsoleControllerModule consoleController = installedConsoleController(outputCapture);

        TerminalModule terminal = new TerminalModule(true);
        TestSupport.installConsoleController(terminal, consoleController);
        ModuleManager.setTerminal(terminal);

        StringBuilder logCapture = new StringBuilder();
        TestSupport.installCaptureSink(logCapture);

        Object foreignMetricsOwner = new Object();

        try {
            PerformanceMonitorModule monitor = new PerformanceMonitorModule();
            this.startedMonitor = monitor;
            assertTrue(monitor.start().getSuccess());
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
            LogOutputModule.getInstance().resetSink();
        }
    }

    // PERF-09 — the display prefers the headless registry sample over a
    // direct MXBean capture; an inactive/absent registry falls back
    private PerfSample buildRegistrySample() {
        MemorySample memorySample = new MemorySample(
            System.currentTimeMillis(),
            500L * 1048576L,
            600L * 1048576L,
            1000L * 1048576L,
            50.0,
            10L * 1048576L,
            20L * 1048576L,
            2L,
            3L * 1048576L,
            2L * 1048576L,
            0L,
            5.5 * 1048576L,
            new ArrayList<>(),
            new ArrayList<>()
        );

        return new PerfSample(
            System.currentTimeMillis(),
            memorySample,
            7L, 70L, 2L, 20L, 1.5, 30L, 4L,
            11, 5, 9,
            60000L, "RegistryVM", 1.5, 8, 0.42, 0.77, 6543L,
            MemoryPressureState.WARNING, 3
        );
    }

    @Test
    public void testFetchMetricsRowPrefersActiveRegistrySample() {
        ModuleManager.getModuleRegistry().storeModule(
            LxPerfMetricsInt.class, new FakePerfMetrics(buildRegistrySample(), true)
        );

        PerformanceMonitorModule monitor = new PerformanceMonitorModule();
        ProcessingResult<TerminalFooterLine> rowResult = monitor.fetchMetricsRow(200);

        assertTrue(rowResult.getSuccess());
        String plainText = rowResult.getData().getPlainText();

        // values only present in the canned registry sample
        assertTrue(plainText.contains("[cpu 42.0%]"));
        assertTrue(plainText.contains("[sys 77.0%]"));
        assertTrue(plainText.contains("[heap 500M/1000M]"));
        assertTrue(plainText.contains("[alloc 5.5M/s]"));
        assertTrue(plainText.contains("[direct 2M]"));
        assertTrue(plainText.contains("[RegistryVM]"));
    }

    @Test
    public void testFetchMetricsRowFallsBackToCaptureWhenRegistryInactive() {
        ModuleManager.getModuleRegistry().storeModule(
            LxPerfMetricsInt.class, new FakePerfMetrics(buildRegistrySample(), false)
        );

        PerformanceMonitorModule monitor = new PerformanceMonitorModule();
        ProcessingResult<TerminalFooterLine> rowResult = monitor.fetchMetricsRow(200);

        assertTrue(rowResult.getSuccess());
        String plainText = rowResult.getData().getPlainText();

        // the canned sample values must NOT appear — the live MXBean
        // capture path produced the row instead
        assertFalse(plainText.contains("RegistryVM"));
        assertTrue(plainText.contains("perf"));
        assertTrue(plainText.contains(" [cpu "));
    }

    @Test
    public void testFetchMetricsRowFallsBackToCaptureWhenRegistryAbsent() {
        ModuleManager.removeModule(LxPerfMetricsInt.class);

        PerformanceMonitorModule monitor = new PerformanceMonitorModule();
        ProcessingResult<TerminalFooterLine> rowResult = monitor.fetchMetricsRow(200);

        assertTrue(rowResult.getSuccess());
        assertTrue(rowResult.getData().getPlainText().contains("perf"));
    }
}
