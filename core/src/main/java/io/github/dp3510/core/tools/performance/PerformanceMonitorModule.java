package io.github.dp3510.core.tools.performance;
// java
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
// mvn
// own
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.PerformanceModule;
import io.github.dp3510.core.interfaces.performance.LxPerfMetricsInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceMonitorInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalLeaseOwnerInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.tools.ConsoleControllerModule;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.modules.perf.PerfMetricsRegistryModule;
import io.github.dp3510.core.modules.perf.models.PerfSample;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class PerformanceMonitorModule implements LxPerformanceMonitorInt, LxTerminalLeaseOwnerInt {

    // VARIABLES
    public static final long REFRESH_INTERVAL_MS = 1000;
    private static final long SCHEDULER_SHUTDOWN_DRAIN_MS = 1000L;
    private static final long SCHEDULER_SHUTDOWN_FORCE_AWAIT_MS = 1000L;
    private static final DateTimeFormatter SESSION_ENTRY_TIMESTAMP_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    private final Object MONITOR_LOCK;
    private final Object METRICS_OWNER;
    private final PerformanceLineBuilderModule LINE_BUILDER;

    private volatile ConsoleControllerModule consoleController;
    private volatile ScheduledExecutorService refreshScheduler;
    private volatile boolean active;

    private volatile long lastStatsFileWriteAtMs;

    // CONSTRUCTORS
    public PerformanceMonitorModule() {
        this(new PerformanceLineBuilderModule());
    }

    public PerformanceMonitorModule(
        PerformanceLineBuilderModule lineBuilder
    ) {
        this.MONITOR_LOCK = new Object();
        this.METRICS_OWNER = this;
        this.LINE_BUILDER = lineBuilder == null ? new PerformanceLineBuilderModule() : lineBuilder;

        this.consoleController = null;
        this.refreshScheduler = null;
        this.active = false;

        this.lastStatsFileWriteAtMs = 0;
    }

    // GETTERS & SETTERS
    @Override
    public boolean isActive() { return this.active; }

    // an inactive monitor can never release the metrics lease it still owns,
    // so the console may reclaim it
    @Override
    public boolean isLeaseOwnerAlive() { return this.active; }

    // VALIDATORS
    private boolean validateConsoleAvailable(
        ConsoleControllerModule consoleController
    ) {
        try {
            if (consoleController == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [consoleController] is null; the interactive console is not available.");
                return false;
            }

            if (!consoleController.fetchConsoleStreamsInstalled()) {
                ProcessingResult.error(LogStatus.ERROR, "The console stream controller is not installed on [consoleController].");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating performance monitor console availability.", e);
            return false;
        }
    }

    // IMPL
    @Override
    public ProcessingResult<Boolean> start() {
        try {
            ConsoleControllerModule resolvedConsoleController = resolveConsoleController();

            if (!validateConsoleAvailable(resolvedConsoleController))
                return ProcessingResult.error(LogStatus.WARNING, "Cannot start the performance monitor without an installed interactive console.");

            synchronized (MONITOR_LOCK) {
                if (this.active)
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot start the performance monitor because it is already active.");

                this.consoleController = resolvedConsoleController;
                this.refreshScheduler = createRefreshScheduler();
                this.lastStatsFileWriteAtMs = 0;
                this.active = true;

                this.refreshScheduler.scheduleAtFixedRate(new Runnable() {
                    @Override
                    public void run() {
                        refreshTick();
                    }
                }, 0L, REFRESH_INTERVAL_MS, TimeUnit.MILLISECONDS);
            }

            return ProcessingResult.success(LogStatus.MESSAGE, "The performance monitor was started; refresh interval [" + REFRESH_INTERVAL_MS + "] ms.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting the performance monitor.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> stop() {
        try {
            boolean wasActive = stopMonitorInternal();
            if (!wasActive)
                return ProcessingResult.error(LogStatus.WARNING, "Cannot stop the performance monitor because it is not active.");

            return ProcessingResult.success(LogStatus.MESSAGE, "The performance monitor was stopped.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while stopping the performance monitor.", e);
        }
    }

    // the metrics row is console-independent: it captures a fresh snapshot and
    // builds the footer line without touching the interactive console, so
    // headless consumers can reuse it
    @Override
    public ProcessingResult<TerminalFooterLine> fetchMetricsRow(
        int terminalWidth
    ) {
        try {
            if (terminalWidth < 1)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [terminalWidth] has an invalid value [" + terminalWidth + "].");

            PerformanceMetrics metrics = captureMetrics();

            return LINE_BUILDER.build(metrics, terminalWidth);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the performance metrics row.", e);
        }
    }

    // TOOLS
    private void refreshTick() {
        try {
            if (!this.active)
                return;

            ConsoleControllerModule consoleControllerSnapshot = this.consoleController;
            if (consoleControllerSnapshot == null || !consoleControllerSnapshot.fetchConsoleStreamsInstalled()) {
                stopMonitorSelf("the console stream controller is not installed");
                return;
            }

            PerformanceMetrics metrics = captureMetrics();

            ProcessingResult<TerminalFooterLine> metricsLineResult = LINE_BUILDER.build(metrics, consoleControllerSnapshot.fetchTerminalWidth());
            if (!metricsLineResult.getSuccess()) {
                ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to build the performance metrics line.");
                return;
            }

            writeStatsFileEntry(metricsLineResult.getData().getPlainText());

            synchronized (MONITOR_LOCK) {
                if (!this.active)
                    return;

                ProcessingResult<Boolean> renderResult = consoleControllerSnapshot.renderMetricsLine(metricsLineResult.getData(), METRICS_OWNER);
                if (!renderResult.getSuccess())
                    stopMonitorSelf("rendering the metrics line failed");
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while refreshing the performance metrics line.", e);
        }
    }

    // PERF-09 — display reads the headless registry snapshot when the perf
    // metrics engine is registered and active; the collector never depends
    // on this monitor, and the monitor degrades to a direct MXBean capture
    // when the registry is absent, inactive or has no sample yet
    private PerformanceMetrics captureMetrics() {
        try {
            LxPerfMetricsInt perfMetrics = ModuleManager.getModule(LxPerfMetricsInt.class);

            // the snapshot query API is module-class public on
            // PerfMetricsRegistryModule (PERF-07), not part of the frozen
            // LxPerfMetricsInt contract — other implementations degrade to
            // the direct MXBean capture
            if (!(perfMetrics instanceof PerfMetricsRegistryModule) || !perfMetrics.isActive())
                return PerformanceMetrics.capture();

            ProcessingResult<PerfSample> sampleResult =
                ((PerfMetricsRegistryModule) perfMetrics).fetchLatestSample();

            if (sampleResult == null || !sampleResult.getSuccess() || sampleResult.getData() == null)
                return PerformanceMetrics.capture();

            return PerformanceMetrics.fromPerfSample(sampleResult.getData());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while capturing the performance metrics for display.", e);
            return PerformanceMetrics.capture();
        }
    }

    private void writeStatsFileEntry(
        String metricsLineText
    ) {
        try {
            if (metricsLineText == null)
                return;

            String statsFileLine = metricsLineText.trim();
            if (statsFileLine.isEmpty())
                return;

            PerformanceModule performanceModule = ModuleManager.getPerformanceModule();
            if (performanceModule == null)
                performanceModule = new PerformanceModule();

            if (!performanceModule.PERF_STATS_LOG_ENABLED)
                return;

            long now = System.currentTimeMillis();
            if (now - this.lastStatsFileWriteAtMs < performanceModule.PERF_STATS_LOG_INTERVAL_MS)
                return;

            if (!this.active)
                return;

            this.lastStatsFileWriteAtMs = now;
            ProcessingResult.success(LogStatus.INFO, statsFileLine, true);

            writeSessionFileEntry(statsFileLine);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while writing the performance stats file entry.", e);
        }
    }

    // the same throttled stats line is mirrored into the terminal session file so
    // the perf picture is interleaved with the actual terminal output; the write
    // is best-effort and skipped silently when no capture session is active
    private void writeSessionFileEntry(
        String statsFileLine
    ) {
        try {
            FileLoggingControllerModule fileLoggingController = ModuleManager.getFileLoggingControllerModule();
            if (fileLoggingController == null)
                return;

            String sessionEntry = "[perf-stats] " + fetchSessionEntryTimestamp() + " " + statsFileLine;
            ProcessingResult<Boolean> sessionEntryResult = fileLoggingController.recordTerminalSessionEntry(sessionEntry);
            if (!sessionEntryResult.getSuccess())
                ProcessingResult.error(LogStatus.ERROR, "Cannot write the performance stats entry into the terminal session file.");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while writing the performance stats session entry.", e);
        }
    }

    // the timestamp matches the [date] [time] log prefix of ProcessingResult,
    // including the configured toggle-time offset
    private String fetchSessionEntryTimestamp() {
        DebuggingModule debuggingModule = ModuleManager.getDebuggingModule();
        if (debuggingModule == null)
            debuggingModule = new DebuggingModule();

        return ZonedDateTime.now().minusHours(debuggingModule.TOGGLE_TIME_HOURS).format(SESSION_ENTRY_TIMESTAMP_FORMATTER);
    }

    private void stopMonitorSelf(
        String stopReason
    ) {
        boolean wasActive = stopMonitorInternal();
        if (wasActive)
            ProcessingResult.success(LogStatus.MESSAGE, "The performance monitor was stopped because " + stopReason + ".", true);
    }

    private boolean stopMonitorInternal() {
        ScheduledExecutorService schedulerSnapshot;
        ConsoleControllerModule consoleControllerSnapshot;

        synchronized (MONITOR_LOCK) {
            if (!this.active)
                return false;

            this.active = false;

            schedulerSnapshot = this.refreshScheduler;
            this.refreshScheduler = null;

            consoleControllerSnapshot = this.consoleController;
            this.consoleController = null;
        }

        if (schedulerSnapshot != null)
            shutdownRefreshScheduler(schedulerSnapshot);

        if (consoleControllerSnapshot != null)
            consoleControllerSnapshot.releaseMetricsLease(METRICS_OWNER);

        return true;
    }

    // bounded drain mirrors ExecutionWorkerPoolModule.shutdown: a live
    // tick finishes inside the drain window; a hung tick is interrupted
    // through shutdownNow and given one short bounded wait, so stop()
    // never returns while leaving an unbounded scheduler behind
    private void shutdownRefreshScheduler(
        ScheduledExecutorService scheduler
    ) {
        try {
            scheduler.shutdown();

            if (awaitSchedulerTermination(scheduler, SCHEDULER_SHUTDOWN_DRAIN_MS))
                return;

            ProcessingResult.error(LogStatus.WARNING, "The performance monitor refresh scheduler did not drain within [" + SCHEDULER_SHUTDOWN_DRAIN_MS + "] ms, forcing shutdownNow.");
            scheduler.shutdownNow();
            awaitSchedulerTermination(scheduler, SCHEDULER_SHUTDOWN_FORCE_AWAIT_MS);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while shutting down the performance monitor refresh scheduler.", e);
        }
    }

    private boolean awaitSchedulerTermination(
        ScheduledExecutorService scheduler,
        long timeoutMillis
    ) {
        try {
            return scheduler.awaitTermination(timeoutMillis, TimeUnit.MILLISECONDS);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            scheduler.shutdownNow();
            return false;
        }
    }

    private ScheduledExecutorService createRefreshScheduler() {
        return Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(
                Runnable runnable
            ) {
                Thread refreshThread = new Thread(runnable);
                refreshThread.setName("perf-monitor-refresh");
                refreshThread.setDaemon(true);
                return refreshThread;
            }
        });
    }

    private ConsoleControllerModule resolveConsoleController() {
        try {
            TerminalModule terminal = ModuleManager.fetchTerminal();
            if (terminal == null)
                return null;

            return terminal.fetchConsoleController();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the console controller.", e);
            return null;
        }
    }
}
