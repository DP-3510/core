package io.github.dp3510.core.lifecycle;
// java
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// jvm liveness sentinel (core-survivable-liveness): a dedicated
// NON-DAEMON park thread that pins the JVM for the app lifetime when a
// survivable-mode flag (MAIN_MODULE_FAILSAFE_MODE /
// MAIN_MODULE_NEVER_TERMINATE_MODE) is set at bootstrap. Core creates no
// other non-daemon threads of its own, so without the sentinel a
// main()-return on an all-daemon thread set exits the process even though
// the flags demand it stays alive for the operator.
//
// The sentinel is INVISIBLE to shutdown: it never calls SHUTDOWN_HANDLER
// or System.exit and never initiates an exit — shutdown(0), $ terminate,
// $ g-stop and Runtime.halt are unaffected, and every real exit path
// kills the thread together with the JVM. It only polls the core
// lifecycle state so its loop can exit cleanly once SHUTTING_DOWN or
// TERMINATED is marked; interrupting the thread (test reset) has the
// same effect. Single-flight — the whole engage sequence runs under
// SENTINEL_LOCK so concurrent callers cannot double-start.
public final class JvmLivenessSentinelModule {

    // VARIABLES
    private static final Object SENTINEL_LOCK = new Object();
    private static final String SENTINEL_THREAD_NAME = "jvm-liveness-sentinel";
    private static final long DEFAULT_SENTINEL_POLL_INTERVAL_MS = 30000;
    private static final long STOP_JOIN_TIMEOUT_MS = 5000;

    private static volatile Thread sentinelThread = null;
    // volatile so tests can shorten the poll interval and observe the
    // lifecycle-state exit without waiting for the production default
    private static volatile long sentinelPollIntervalMs = DEFAULT_SENTINEL_POLL_INTERVAL_MS;

    // CONSTRUCTORS
    private JvmLivenessSentinelModule(

    ) {

    }

    // GETTERS & SETTERS
    // engagement latch: true once ensureSentinelEngaged() stored the
    // thread reference and until resetForTests() clears it or a later
    // engagement replaces it — a sentinel that already exited on
    // SHUTTING_DOWN/TERMINATED still reports engaged until cleanup,
    // which is exactly what ModuleManager.resetForTests() needs to
    // decide whether the stop hook must run
    public static boolean isSentinelEngaged() {
        return sentinelThread != null;
    }

    // OTHER
    public static ProcessingResult<Boolean> ensureSentinelEngaged() {
        synchronized (SENTINEL_LOCK) {
            try {
                Thread existingThread = sentinelThread;

                // an already-engaged sentinel is never replaced or
                // re-started: engagement is idempotent
                if (existingThread != null && existingThread.isAlive())
                    return ProcessingResult.success(LogStatus.INFO, "The JVM liveness sentinel is already engaged.", true);

                Thread thread = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        sentinelLoop();
                    }
                });
                thread.setName(SENTINEL_THREAD_NAME);
                // NON-daemon on purpose: the thread IS the liveness pin —
                // a daemon thread would not keep the JVM alive
                thread.setDaemon(false);
                sentinelThread = thread;
                thread.start();

                return ProcessingResult.success(LogStatus.MESSAGE, "The JVM liveness sentinel was engaged; the JVM stays alive until an explicit shutdown.", true);
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while engaging the JVM liveness sentinel.", e);
            }
        }
    }

    // PRODUCTION TEARDOWN SEAM (lifecycle-hardening a-03/a-03-b-03
    // shared seam): disengages the sentinel for BOTH bootstrap rollback
    // (BootstrapTransactionModule's liveness-sentinel compensation) and
    // the shutdown teardown walk — ONE mechanism, two callers.
    // Idempotent and re-entrant per the LxStoppableInt discipline: a
    // never-engaged sentinel returns success-without-output
    // (data=false), a prior failed stop can be retried, and the bounded
    // join never blocks indefinitely. Unlike resetForTests() this is a
    // production path — it does NOT restore the poll interval (that is
    // test-only state) — but it performs the same interrupt + bounded
    // join + reference clear so isSentinelEngaged() reports honestly
    // afterwards. The sentinel exits on its own at SHUTTING_DOWN/
    // TERMINATED; this seam covers the FAILED-bootstrap rollback where
    // the lifecycle never reaches those states
    public static ProcessingResult<Boolean> stopTeardown() {
        Thread thread;

        synchronized (SENTINEL_LOCK) {
            thread = sentinelThread;
        }

        if (thread == null)
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The JVM liveness sentinel was not engaged.", false);

        thread.interrupt();

        try {
            thread.join(STOP_JOIN_TIMEOUT_MS);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        // clear the reference only when the thread actually died — a
        // join timeout leaves the pin alive and the next engagement
        // must still see it as engaged instead of double-starting
        synchronized (SENTINEL_LOCK) {
            if (sentinelThread == thread && !thread.isAlive())
                sentinelThread = null;
        }

        if (thread.isAlive())
            return ProcessingResult.error(LogStatus.ERROR, "The JVM liveness sentinel did not stop in time.");

        return ProcessingResult.success(LogStatus.INFO, "The JVM liveness sentinel was disengaged.", true);
    }

    // TEST SUPPORT — test-scoped only, not a production API: stops the
    // sentinel thread (interrupt + bounded join) and clears the engaged
    // reference so a later ensureSentinelEngaged() starts fresh; the poll
    // interval is restored to the production default. Production code
    // must never call this; ModuleManager.resetForTests() invokes it —
    // production disengagement goes through stopTeardown() above
    public static ProcessingResult<Boolean> resetForTests() {
        Thread thread;

        synchronized (SENTINEL_LOCK) {
            thread = sentinelThread;
        }

        if (thread == null)
            return ProcessingResult.success(LogStatus.INFO, "The JVM liveness sentinel was not engaged.", false);

        thread.interrupt();

        try {
            thread.join(STOP_JOIN_TIMEOUT_MS);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        // clear the reference only when the thread actually died — a
        // join timeout leaves the pin alive and the next engagement
        // must still see it as engaged instead of double-starting
        synchronized (SENTINEL_LOCK) {
            if (sentinelThread == thread && !thread.isAlive())
                sentinelThread = null;
        }

        sentinelPollIntervalMs = DEFAULT_SENTINEL_POLL_INTERVAL_MS;

        if (thread.isAlive())
            return ProcessingResult.error(LogStatus.ERROR, "The JVM liveness sentinel did not stop in time.");

        return ProcessingResult.success(LogStatus.INFO, "The JVM liveness sentinel was stopped.", true);
    }

    // TEST SUPPORT — test-scoped only, not a production API: shortens the
    // sentinel poll interval so tests can observe the lifecycle-state
    // loop exit without waiting for the production default; a non-positive
    // value restores the default. Production code must never call this.
    static void setSentinelPollIntervalForTests(
        long pollIntervalMs
    ) {
        if (pollIntervalMs <= 0)
            pollIntervalMs = DEFAULT_SENTINEL_POLL_INTERVAL_MS;

        sentinelPollIntervalMs = pollIntervalMs;
    }

    // TOOLS
    // interruptible park loop: sleeps for the poll interval, then
    // re-checks the interrupt flag and the core lifecycle state; exits
    // on interrupt, on SHUTTING_DOWN/TERMINATED, or on an unexpected
    // error (logged — the pin simply stops, it never escalates)
    private static void sentinelLoop() {
        try {
            while (!Thread.currentThread().isInterrupted() && !isShutdownLifecycleState()) {
                Thread.sleep(sentinelPollIntervalMs);
            }
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while running the JVM liveness sentinel loop.", e);
        }
    }

    private static boolean isShutdownLifecycleState() {
        try {
            CoreLifecycleStatus lifecycleStatus = ModuleManager.getCoreLifecycleStatus();

            if (lifecycleStatus == null || lifecycleStatus.getState() == null)
                return false;

            CoreLifecycleState state = lifecycleStatus.getState();

            return state == CoreLifecycleState.SHUTTING_DOWN ||
                state == CoreLifecycleState.TERMINATED;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reading the core lifecycle state for the JVM liveness sentinel.", e);
            return false;
        }
    }
}
