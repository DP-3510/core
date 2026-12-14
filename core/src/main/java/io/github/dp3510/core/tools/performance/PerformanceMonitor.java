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
import io.github.dp3510.core.configs.DebuggingConfigurations;
import io.github.dp3510.core.configs.PerformanceConfigurations;
import io.github.dp3510.core.interfaces.LxPerformanceMonitorInt;
import io.github.dp3510.core.interfaces.LxTerminalLeaseOwnerInt;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.terminal.Terminal;
import io.github.dp3510.core.terminal.tools.ConsoleController;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.FileLoggingController;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class PerformanceMonitor implements LxPerformanceMonitorInt, LxTerminalLeaseOwnerInt {

    // VARIABLES
    public static final long REFRESH_INTERVAL_MS = 1000;
    private static final DateTimeFormatter SESSION_ENTRY_TIMESTAMP_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    private final Object MONITOR_LOCK;
    private final Object METRICS_OWNER;
    private final PerformanceLineBuilder LINE_BUILDER;

    private volatile ConsoleController consoleController;
    private volatile ScheduledExecutorService refreshScheduler;
    private volatile boolean active;

    private volatile long lastStatsFileWriteAtMs;

    // CONSTRUCTORS
    public PerformanceMonitor() {
        this(new PerformanceLineBuilder());
    }

    public PerformanceMonitor(
        PerformanceLineBuilder lineBuilder
    ) {
        this.MONITOR_LOCK = new Object();
        this.METRICS_OWNER = this;
        this.LINE_BUILDER = lineBuilder == null ? new PerformanceLineBuilder() : lineBuilder;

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
        ConsoleController consoleController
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
    public ProcessingResult<LxPerformanceMonitorInt> processing() {
        try {
            ConsoleController resolvedConsoleController = resolveConsoleController();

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

            return ProcessingResult.success(LogStatus.MESSAGE, "The performance monitor was started; refresh interval [" + REFRESH_INTERVAL_MS + "] ms.", this);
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

    // TOOLS
    private void refreshTick() {
        try {
            if (!this.active)
                return;

            ConsoleController consoleControllerSnapshot = this.consoleController;
            if (consoleControllerSnapshot == null || !consoleControllerSnapshot.fetchConsoleStreamsInstalled()) {
                stopMonitorSelf("the console stream controller is not installed");
                return;
            }

            PerformanceMetrics metrics = PerformanceMetrics.capture();

            ProcessingResult<TerminalFooterLine> metricsLineResult = LINE_BUILDER.processing(metrics, consoleControllerSnapshot.fetchTerminalWidth());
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

    private void writeStatsFileEntry(
        String metricsLineText
    ) {
        try {
            if (metricsLineText == null)
                return;

            String statsFileLine = metricsLineText.trim();
            if (statsFileLine.isEmpty())
                return;

            PerformanceConfigurations performanceConfigurations = ModuleManager.getPerformanceConfigurations();
            if (performanceConfigurations == null)
                performanceConfigurations = new PerformanceConfigurations();

            if (!performanceConfigurations.PERF_STATS_LOG_ENABLED)
                return;

            long now = System.currentTimeMillis();
            if (now - this.lastStatsFileWriteAtMs < performanceConfigurations.PERF_STATS_LOG_INTERVAL_MS)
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
            FileLoggingController fileLoggingController = ModuleManager.getFileLoggingController();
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
        DebuggingConfigurations debuggingConfigurations = ModuleManager.getDebuggingConfigurations();
        if (debuggingConfigurations == null)
            debuggingConfigurations = new DebuggingConfigurations();

        return ZonedDateTime.now().minusHours(debuggingConfigurations.TOGGLE_TIME_HOURS).format(SESSION_ENTRY_TIMESTAMP_FORMATTER);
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
        ConsoleController consoleControllerSnapshot;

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
            schedulerSnapshot.shutdown();

        if (consoleControllerSnapshot != null)
            consoleControllerSnapshot.releaseMetricsLease(METRICS_OWNER);

        return true;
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

    private ConsoleController resolveConsoleController() {
        try {
            Terminal terminal = ModuleManager.fetchTerminal();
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
