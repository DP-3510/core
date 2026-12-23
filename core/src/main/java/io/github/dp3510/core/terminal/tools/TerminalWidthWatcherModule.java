package io.github.dp3510.core.terminal.tools;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.lifecycle.LxStoppableInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// built-in terminal width watcher (known-issues ws-b): there is no
// SIGWINCH hook on the stty-based probe path, so hosts that want
// automatic resize tracking opt in through
// TERMINAL_WIDTH_WATCH_ENABLED (TerminalConfigurationsModule) and
// TerminalModule.start() engages this daemon. Each tick runs ONE
// `stty size` probe through its own TerminalWidthProbeModule; when the
// probed width differs from the width latched on the
// ConsoleControllerModule the watcher delegates to
// ConsoleControllerModule.refreshTerminalWidth() — the SAME hook
// host-driven callers use — which re-probes, latches the new width and
// repaints the drawn footer under the console lock
// (TerminalInputStreamModule.refreshTerminalWidth() delegates to the
// same controller, so both documented hooks stay covered by the single
// call). Bounded: one daemon thread, one probe per
// TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS (default 2000 ms, floor 100 ms —
// every tick spawns a subprocess, so sub-100 ms cadences are rejected),
// interrupt-driven sleep (no busy-spin), stopped by TerminalModule.stop()
// and by the shutdown teardown walk through LxStoppableInt
public class TerminalWidthWatcherModule implements LxStoppableInt {

    // VARIABLES
    private static final long MIN_POLL_INTERVAL_MILLIS = 100;
    private static final String WATCHER_THREAD_NAME = "terminal-width-watcher";

    private final ConsoleControllerModule CONSOLE_CONTROLLER;
    private final TerminalWidthProbeModule WIDTH_PROBE;
    private final long POLL_INTERVAL_MILLIS;

    private final Object WATCH_LOCK = new Object();
    private volatile boolean STOPPED;
    // volatile: isRunning()/fetchWatcherThread() read it outside
    // WATCH_LOCK while start()/stop() mutate it under the lock
    private volatile Thread watcherThread;

    // CONSTRUCTORS
    public TerminalWidthWatcherModule(
        ConsoleControllerModule consoleController
    ) {
        this(consoleController, null, 2000);
    }

    public TerminalWidthWatcherModule(
        ConsoleControllerModule consoleController,
        long pollIntervalMillis
    ) {
        this(consoleController, null, pollIntervalMillis);
    }

    // package-private probe seam: tests inject a stubbed
    // TerminalWidthProbeModule so the watch loop is deterministic
    // without a real TTY; null keeps the executor-backed default
    TerminalWidthWatcherModule(
        ConsoleControllerModule consoleController,
        TerminalWidthProbeModule terminalWidthProbe,
        long pollIntervalMillis
    ) {
        this.CONSOLE_CONTROLLER = consoleController;
        this.WIDTH_PROBE = terminalWidthProbe != null
            ? terminalWidthProbe
            : new TerminalWidthProbeModule();
        this.POLL_INTERVAL_MILLIS = pollIntervalMillis;
        this.STOPPED = true;
        this.watcherThread = null;
    }

    // OTHER
    public ProcessingResult<Boolean> start() {
        synchronized (WATCH_LOCK) {
            try {
                if (this.CONSOLE_CONTROLLER == null)
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot start the terminal width watcher because the console controller is null.");

                if (this.POLL_INTERVAL_MILLIS < MIN_POLL_INTERVAL_MILLIS)
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot start the terminal width watcher because the poll interval [" + this.POLL_INTERVAL_MILLIS + "] is below the minimum [" + MIN_POLL_INTERVAL_MILLIS + "] ms.");

                Thread existingThread = this.watcherThread;
                if (existingThread != null && existingThread.isAlive())
                    return ProcessingResult.success(LogStatus.INFO, "The terminal width watcher is already running.", false);

                this.STOPPED = false;
                Thread thread = new Thread(this::watchLoop);
                thread.setName(WATCHER_THREAD_NAME);
                thread.setDaemon(true);
                this.watcherThread = thread;

                try {
                    thread.start();
                }
                catch (RuntimeException | Error t) {
                    // never leave STOPPED=false with no live thread — a
                    // leaked false flag would reject every later start()
                    // while isRunning() reports nothing alive
                    this.watcherThread = null;
                    this.STOPPED = true;
                    throw t;
                }

                return ProcessingResult.success(LogStatus.INFO, "The terminal width watcher was started with a poll interval of [" + this.POLL_INTERVAL_MILLIS + "] ms.", true);
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting the terminal width watcher.", e);
            }
        }
    }

    public boolean isRunning() {
        Thread thread = this.watcherThread;
        return thread != null && thread.isAlive() && !this.STOPPED;
    }

    // test seam: the live watcher thread (null when stopped) so tests can
    // join it deterministically instead of sleeping on wall-clock ticks
    Thread fetchWatcherThread() {
        return this.watcherThread;
    }

    // IMPL — LxStoppableInt: idempotent, non-blocking; the daemon exits
    // its interruptible sleep and the loop observes STOPPED. The thread
    // is deliberately NOT joined: stop() must never block the shutdown
    // walk, and a probe in flight finishes inside the stty 5 s timeout
    @Override
    public ProcessingResult<Boolean> stop() {
        Thread thread;

        synchronized (WATCH_LOCK) {
            this.STOPPED = true;
            thread = this.watcherThread;
            this.watcherThread = null;
        }

        if (thread != null)
            thread.interrupt();

        return ProcessingResult.success(LogStatus.INFO, "The terminal width watcher was stopped.", true);
    }

    // the watch loop: probe -> compare against the width currently
    // latched on the console controller -> delegate the refresh hook on
    // change only. A failed probe keeps the last latched width and is
    // reported once per failure streak (a per-tick WARNING would spam
    // the log for the whole session); the next successful probe
    // re-arms the report
    private void watchLoop() {
        boolean probeFailureReported = false;

        while (!this.STOPPED) {
            sleepPollInterval();
            if (this.STOPPED)
                return;

            ProcessingResult<Integer> probeResult;
            try {
                // the QUIET probe variant: a per-tick `stty size` probe
                // must never flood the log sinks — the watcher reports
                // its own once-per-streak WARNING below instead
                probeResult = this.WIDTH_PROBE.processingQuietly();
            }
            catch (Throwable t) {
                probeResult = null;
                ProcessingResult.error(LogStatus.EXCEPTION, "Exception while probing the terminal width in the width watcher.", t);
            }

            if (probeResult == null || !probeResult.getSuccess() || probeResult.getData() == null) {
                if (!probeFailureReported) {
                    probeFailureReported = true;
                    ProcessingResult.error(LogStatus.WARNING, "The terminal width watch probe failed; the watcher keeps the last known width and retries on the next tick.");
                }
                continue;
            }

            probeFailureReported = false;

            int probedWidth = probeResult.getData();
            int latchedWidth = this.CONSOLE_CONTROLLER.fetchTerminalWidth();
            if (probedWidth == latchedWidth)
                continue;

            // change detected — the refresh hook re-probes and latches
            // the new width itself; reading the latched width back after
            // the call keeps the comparison honest even when the probe
            // and the refresh observed different intermediate sizes
            ProcessingResult<Integer> refreshResult = this.CONSOLE_CONTROLLER.refreshTerminalWidth();

            if (refreshResult == null || !refreshResult.getSuccess())
                ProcessingResult.error(LogStatus.WARNING, "The terminal width changed to [" + probedWidth + "] but the refresh hook failed; the watcher retries on the next tick.");
        }
    }

    private void sleepPollInterval() {
        try {
            Thread.sleep(this.POLL_INTERVAL_MILLIS);
        }
        catch (InterruptedException e) {
            // stop() interrupts the sleep to end the loop promptly; the
            // interrupt status is intentionally NOT restored — a
            // spurious interrupt must not turn the next sleep into an
            // immediate throw (busy-spin). STOPPED is checked before the
            // next probe either way
        }
    }
}
