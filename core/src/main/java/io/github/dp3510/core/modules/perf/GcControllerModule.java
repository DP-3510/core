package io.github.dp3510.core.modules.perf;
// java
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.RuntimeMXBean;
import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.performance.LxGcMonitoringInt;
import io.github.dp3510.core.interfaces.performance.LxMemoryManagementInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStartableInt;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.modules.PerformanceTuningModule;
import io.github.dp3510.core.modules.perf.models.GcRequestContext;
import io.github.dp3510.core.modules.perf.models.GcRequestDecision;
import io.github.dp3510.core.modules.perf.models.GcStatsSnapshot;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// GC policy engine (sections/08 §2) — PERF-05 impl of LxGcMonitoringInt;
// implements LxStartableInt/LxTeardownInt so PerfCoordinatorModule manages
// its lifecycle (started only when PERF_GC_MONITOR_ENABLED). Owns the
// GcMonitorModule capture layer (MXBean counters + notification ring)
// and the explicit-GC request policy: evaluateGcRequest applies the
// PERF_EXPLICIT_GC_ENABLED / PERF_GC_AUTO_REQUEST_ENABLED gates, the
// DisableExplicitGC flag shared from PERF-04a, the cooldown and the
// max-per-window rate limits, then the automatic-trigger check (heap%
// threshold, allocation-rate spike, cleanup-point request). The module
// NEVER calls System.gc() itself — it returns an allow/deny verdict and
// the consumer (PERF-04b cleanup pipeline, operator paths) executes the
// collection; "$ gc" remains an unconditional operator override.
// Dangerous features stay OFF by default: PERF_EXPLICIT_GC_ENABLED and
// PERF_GC_AUTO_REQUEST_ENABLED both default to false.
// Lifecycle (F36): stop() publishes STOPPING for the whole drain
// (listener unregister + bounded scheduler shutdown) so a concurrent
// start() is rejected with WARNING instead of building a second
// scheduler; the guarantee is "start() may not proceed while a stop
// drain is outstanding" — an in-flight housekeeping tick may still
// overlap the drain by design.
// The scheduler daemon "perf-gc-controller" only does housekeeping
// (event-ring pruning) — monitoring counters are read on demand.
public class GcControllerModule implements LxGcMonitoringInt, LxStartableInt, LxTeardownInt {

    // VARIABLES
    private static final long DEFAULT_MONITOR_TICK_MS = 1000L;
    private static final long MIN_MONITOR_TICK_MS = 100L;
    private static final long MIN_REQUEST_WINDOW_MS = 60_000L;
    private static final long SCHEDULER_SHUTDOWN_DRAIN_MS = 1000L;
    private static final long SCHEDULER_SHUTDOWN_FORCE_AWAIT_MS = 1000L;
    private static final double ALLOCATION_SPIKE_FACTOR = 2.0;
    // rate-limit bookkeeping sentinel — nanoTime() has an arbitrary
    // (possibly negative) origin, so "no request recorded yet" is
    // Long.MIN_VALUE, never a clock reading
    private static final long NO_ALLOWED_REQUEST_RECORDED = Long.MIN_VALUE;
    private static final PerformanceTuningModule DEFAULT_TUNING_MODULE = new PerformanceTuningModule();

    private final Object LIFECYCLE_LOCK;
    private final Object POLICY_LOCK;
    private final GcMonitorModule MONITOR;
    private final PerformanceTuningModule PERFORMANCE_TUNING_MODULE;
    private final boolean EXPLICIT_GC_DISABLED;
    private final ArrayDeque<Long> ALLOWED_REQUEST_TIMES_NANOS;

    private volatile ScheduledExecutorService controllerScheduler;
    private volatile long monitoringStartNanos;
    // hard-H wall-clock fix — cooldown/window bookkeeping is monotonic
    // nanoTime, never wall clock: a backward/forward wall-clock step
    // (NTP sync, manual change) must not stall or burst the rate limits
    private volatile long lastAllowedRequestTimeNanos;
    private volatile boolean ACTIVE;
    // F36 tri-state: true from the moment stop() detaches the scheduler
    // until the drain (listener unregister + bounded shutdown) completes;
    // start() rejects while set
    private volatile boolean STOPPING;

    // CONSTRUCTORS
    public GcControllerModule() {
        this(null, null, null, 0, 0);
    }

    public GcControllerModule(
        PerformanceTuningModule performanceTuningModule
    ) {
        this(performanceTuningModule, null, null, 0, 0);
    }

    public GcControllerModule(
        PerformanceTuningModule performanceTuningModule,
        Boolean explicitGcDisabled,
        List<GarbageCollectorMXBean> gcMxBeans,
        int eventRingCapacity,
        int statsWindowSize
    ) {
        this.LIFECYCLE_LOCK = new Object();
        this.POLICY_LOCK = new Object();
        this.MONITOR = new GcMonitorModule(gcMxBeans, eventRingCapacity, statsWindowSize);
        this.PERFORMANCE_TUNING_MODULE = performanceTuningModule;
        this.EXPLICIT_GC_DISABLED = explicitGcDisabled != null ?
            explicitGcDisabled.booleanValue() : resolveExplicitGcDisabled();
        this.ALLOWED_REQUEST_TIMES_NANOS = new ArrayDeque<>();

        this.controllerScheduler = null;
        this.monitoringStartNanos = -1L;
        this.lastAllowedRequestTimeNanos = NO_ALLOWED_REQUEST_RECORDED;
        this.ACTIVE = false;
        this.STOPPING = false;

        if (this.EXPLICIT_GC_DISABLED)
            ProcessingResult.error(LogStatus.WARNING, "The JVM runs with [-XX:+DisableExplicitGC]; explicit GC requests will be denied by the GC policy.");
    }

    // GETTERS & SETTERS
    public boolean isActive() { return this.ACTIVE; }

    public boolean isExplicitGcDisabled() { return this.EXPLICIT_GC_DISABLED; }

    public long getLastAllowedRequestTimeNanos() { return this.lastAllowedRequestTimeNanos; }

    // TEST SEAM — exposes the stop-drain window so lifecycle tests can
    // prove start() rejection deterministically instead of racing the
    // drain timing; not part of any contract
    boolean isStopping() { return this.STOPPING; }

    // LIFECYCLE
    public ProcessingResult<Boolean> start() {
        try {
            long monitorTickMs = fetchMonitorTickMs();
            ScheduledExecutorService scheduler;

            synchronized (this.LIFECYCLE_LOCK) {
                // F36: a stop drain is outstanding — starting now would
                // race the old scheduler's termination and could leave
                // two schedulers alive; the caller may retry after the
                // drain completes
                if (this.STOPPING)
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot start the GC controller module because it is stopping.");

                if (this.ACTIVE)
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot start the GC controller module because it is already active.");

                scheduler = createControllerScheduler();
                scheduler.scheduleAtFixedRate(new Runnable() {
                    @Override
                    public void run() {
                        housekeepingTick();
                    }
                }, monitorTickMs, monitorTickMs, TimeUnit.MILLISECONDS);

                this.controllerScheduler = scheduler;
                this.monitoringStartNanos = System.nanoTime();
                this.ACTIVE = true;
            }

            this.MONITOR.setPauseWarningThresholdMillis(fetchPauseWarningThresholdMillis());

            // PERF_GC_NOTIFICATION_ENABLED gates the §2.1 notification
            // listener; counters keep flowing either way
            if (fetchTuningModule().PERF_GC_NOTIFICATION_ENABLED) {
                ProcessingResult<Boolean> notificationsResult = this.MONITOR.registerNotifications();

                if (!notificationsResult.getSuccess())
                    ProcessingResult.error(LogStatus.WARNING, "The GC notification listener registration failed; monitoring continues on collection counters only.");
            }
            else
                ProcessingResult.success(LogStatus.INFO, "The GC notification listener was skipped because [PERF_GC_NOTIFICATION_ENABLED=false]; monitoring continues on collection counters only.");

            return ProcessingResult.success(LogStatus.MESSAGE, "The GC controller module was started; monitor tick [" + monitorTickMs + "] ms.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting the GC controller module.", e);
        }
    }

    // lifecycle-hardening b-03 — teardown ownership: perf/monitoring
    // infrastructure is CORE_INFRA; the declared CORE_INFRA/0 matches
    // the walk's former undeclared default exactly, so shutdown order
    // is unchanged — only the one-time migration WARNING goes away
    @Override
    public TeardownOwnership teardownOwnership() {
        return TeardownOwnership.CORE_INFRA;
    }

    public ProcessingResult<Boolean> stop() {
        try {
            ScheduledExecutorService schedulerSnapshot;

            synchronized (this.LIFECYCLE_LOCK) {
                if (!this.ACTIVE)
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot stop the GC controller module because it is not active.");

                this.ACTIVE = false;
                this.STOPPING = true;
                schedulerSnapshot = this.controllerScheduler;
                this.controllerScheduler = null;
            }

            // F36: STOPPING stays set for the whole drain (listener
            // unregister + bounded scheduler shutdown) and is cleared in
            // finally so start() stays rejected even on the error path
            try {
                ProcessingResult<Boolean> unregisterNotificationsResult = this.MONITOR.unregisterNotifications();

                if (schedulerSnapshot != null)
                    shutdownControllerScheduler(schedulerSnapshot);

                // the scheduler is always drained above; a partial listener
                // removal is still a failed stop so the caller can react
                if (unregisterNotificationsResult == null || !unregisterNotificationsResult.getSuccess())
                    return ProcessingResult.error(LogStatus.ERROR, "The GC controller module was stopped but the GC notification listener was not removed from every collector bean.");

                return ProcessingResult.success(LogStatus.MESSAGE, "The GC controller module was stopped.", true);
            }
            finally {
                synchronized (this.LIFECYCLE_LOCK) {
                    this.STOPPING = false;
                }
            }
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while stopping the GC controller module.", e);
        }
    }

    // READ — rolling-window stats snapshot (JVM-wide aggregates)
    public ProcessingResult<GcStatsSnapshot> fetchGcStatsSnapshot() {
        try {
            long startNanos = this.monitoringStartNanos;

            if (startNanos < 0L)
                startNanos = System.nanoTime();

            return this.MONITOR.buildSnapshot(startNanos);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the GC stats snapshot.", e);
        }
    }

    // POLICY — explicit-GC request verdict; every allow/deny decision is
    // logged through the returned ProcessingResult and carries its reason.
    // Order: config gates → JVM DisableExplicitGC → cooldown →
    // max-per-window → automatic-trigger check. Manual requests
    // (automatic=false, no cleanup point) pass the trigger check — they
    // are operator-initiated; automatic requests must show a trigger
    // (heap% threshold, allocation-rate spike, or cleanup point).
    public ProcessingResult<GcRequestDecision> evaluateGcRequest(
        GcRequestContext context
    ) {
        try {
            if (context == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [context] is null.");

            PerformanceTuningModule tuningModule = fetchTuningModule();
            // monotonic clock for the rate-limit windows — wall-clock
            // steps must not extend or collapse the cooldown/window
            long nowNanos = System.nanoTime();

            // config gates
            if (!tuningModule.PERF_EXPLICIT_GC_ENABLED)
                return denyGcRequest("Explicit GC requests are disabled by configuration [PERF_EXPLICIT_GC_ENABLED=false].");

            if (context.isAutomatic() && !tuningModule.PERF_GC_AUTO_REQUEST_ENABLED)
                return denyGcRequest("Automatic GC requests are disabled by configuration [PERF_GC_AUTO_REQUEST_ENABLED=false].");

            if (this.EXPLICIT_GC_DISABLED)
                return denyGcRequest("The JVM runs with [-XX:+DisableExplicitGC]; explicit GC requests are denied.");

            // rate limits + automatic trigger + recording — the whole
            // check-and-record runs inside ONE POLICY_LOCK critical
            // section so concurrent evaluators cannot exceed the window
            // limit or bypass the cooldown; the trigger predicate is
            // pure (context + tuning reads) and is evaluated before the
            // lock, but its verdict is applied inside it AFTER the
            // cooldown and window checks, preserving the deny precedence
            // and the record-only-on-allow semantics
            long cooldownMs = tuningModule.PERF_GC_REQUEST_COOLDOWN_MS;
            int maxPerWindow = tuningModule.PERF_GC_REQUEST_MAX_PER_WINDOW;
            long windowMs = maxPerWindow > 0 ? resolveRequestWindowMs(tuningModule) : 0L;
            // toNanos saturates on overflow, so extreme config values can
            // never wrap the comparisons below
            long cooldownNanos = TimeUnit.MILLISECONDS.toNanos(cooldownMs);
            long windowNanos = TimeUnit.MILLISECONDS.toNanos(windowMs);
            String triggerDenyReason = null;

            if (context.isAutomatic() && !isTriggerConditionMet(context, tuningModule))
                triggerDenyReason = "No automatic GC trigger condition was met: heap [" + context.getHeapUsedPercent() + "]%, allocation rate [" + context.getAllocationRateBytesPerSec() + "] B/s, cleanup point [" + context.getCleanupPoint() + "].";

            String denyReason = null;
            boolean allowed = false;

            // the lock covers only deque/cooldown state and plain verdict
            // data — no ProcessingResult is constructed inside the
            // monitor (T-0002 lock-audit rule); deny/allow results are
            // built after the release below
            synchronized (this.POLICY_LOCK) {
                if (cooldownMs > 0L && this.lastAllowedRequestTimeNanos != NO_ALLOWED_REQUEST_RECORDED &&
                    nowNanos - this.lastAllowedRequestTimeNanos < cooldownNanos)
                    denyReason = "The GC request cooldown [" + cooldownMs + "] ms has not elapsed since the last allowed request.";
                else {
                    if (maxPerWindow > 0) {
                        while (!this.ALLOWED_REQUEST_TIMES_NANOS.isEmpty() &&
                            nowNanos - this.ALLOWED_REQUEST_TIMES_NANOS.peekFirst().longValue() > windowNanos)
                            this.ALLOWED_REQUEST_TIMES_NANOS.pollFirst();

                        if (this.ALLOWED_REQUEST_TIMES_NANOS.size() >= maxPerWindow)
                            denyReason = "The GC request limit [" + maxPerWindow + "] per [" + windowMs + "] ms window was reached.";
                    }

                    if (denyReason == null)
                        denyReason = triggerDenyReason;

                    if (denyReason == null) {
                        this.ALLOWED_REQUEST_TIMES_NANOS.addLast(Long.valueOf(nowNanos));
                        this.lastAllowedRequestTimeNanos = nowNanos;
                        allowed = true;
                    }
                }
            }

            if (!allowed)
                return denyGcRequest(denyReason);

            GcRequestDecision decision = GcRequestDecision.allow(
                context.isAutomatic() ? "Automatic GC request allowed by policy." : "Manual GC request allowed by policy."
            );

            return ProcessingResult.success(LogStatus.INFO, "The GC request was allowed: " + decision.getReason(), decision);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while evaluating the GC request.", e);
        }
    }

    // TOOLS
    private ProcessingResult<GcRequestDecision> denyGcRequest(
        String reason
    ) {
        GcRequestDecision decision = GcRequestDecision.deny(reason);

        return ProcessingResult.success(LogStatus.INFO, "The GC request was denied: " + reason, decision);
    }

    private boolean isTriggerConditionMet(
        GcRequestContext context,
        PerformanceTuningModule tuningModule
    ) {
        try {
            if (context.getCleanupPoint() != null)
                return true;

            int autoRequestHeapPercent = tuningModule.PERF_GC_AUTO_REQUEST_HEAP_PERCENT;

            if (autoRequestHeapPercent > 0 && context.getHeapUsedPercent() >= autoRequestHeapPercent)
                return true;

            // allocation-rate spike: reading above 2x the warning ceiling;
            // "sustained" tracking is the caller's responsibility — the
            // context carries a single reading (MemoryManager pressure
            // samples repeatedly before issuing automatic requests)
            long warningCeiling = tuningModule.PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC;

            if (warningCeiling > 0L && context.getAllocationRateBytesPerSec() > ALLOCATION_SPIKE_FACTOR * (double) warningCeiling)
                return true;

            return false;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while evaluating the GC trigger conditions.", e);
            return false;
        }
    }

    // request window = PERF_MONITOR_INTERVAL_MS x 60 floored at 60 s —
    // the plan's open question resolved to the live-monitor-interval
    // variant with a sane floor so a 1 s monitor tick still yields a
    // minute-scale window
    private long resolveRequestWindowMs(
        PerformanceTuningModule tuningModule
    ) {
        try {
            long windowMs = tuningModule.PERF_MONITOR_INTERVAL_MS * 60L;

            if (windowMs < MIN_REQUEST_WINDOW_MS)
                windowMs = MIN_REQUEST_WINDOW_MS;

            return windowMs;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the GC request window.", e);
            return MIN_REQUEST_WINDOW_MS;
        }
    }

    // bounded drain mirrors ExecutionWorkerPoolModule.shutdown: a live
    // housekeeping tick finishes inside the drain window; a hung tick is
    // interrupted through shutdownNow and given one short bounded wait,
    // so stop() never returns while leaving an unbounded scheduler behind
    private void shutdownControllerScheduler(
        ScheduledExecutorService scheduler
    ) {
        try {
            scheduler.shutdown();

            if (awaitSchedulerTermination(scheduler, SCHEDULER_SHUTDOWN_DRAIN_MS))
                return;

            ProcessingResult.error(LogStatus.WARNING, "The GC controller scheduler did not drain within [" + SCHEDULER_SHUTDOWN_DRAIN_MS + "] ms, forcing shutdownNow.");
            scheduler.shutdownNow();
            awaitSchedulerTermination(scheduler, SCHEDULER_SHUTDOWN_FORCE_AWAIT_MS);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while shutting down the GC controller scheduler.", e);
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

    private void housekeepingTick() {
        try {
            if (!this.ACTIVE)
                return;

            this.MONITOR.pruneEventHistory();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while running the GC controller housekeeping tick.", e);
        }
    }

    private PerformanceTuningModule fetchTuningModule() {
        try {
            PerformanceTuningModule tuningModule = this.PERFORMANCE_TUNING_MODULE;

            if (tuningModule == null)
                tuningModule = ModuleManager.getPerformanceTuningModule();

            if (tuningModule == null)
                tuningModule = DEFAULT_TUNING_MODULE;

            return tuningModule;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the performance tuning module.", e);
            return DEFAULT_TUNING_MODULE;
        }
    }

    private long fetchMonitorTickMs() {
        try {
            PerformanceTuningModule tuningModule = fetchTuningModule();
            long tickMs = tuningModule.PERF_MONITOR_INTERVAL_MS;

            if (tickMs < MIN_MONITOR_TICK_MS)
                tickMs = MIN_MONITOR_TICK_MS;

            return tickMs;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the GC monitor tick interval.", e);
            return DEFAULT_MONITOR_TICK_MS;
        }
    }

    private long fetchPauseWarningThresholdMillis() {
        try {
            PerformanceTuningModule tuningModule = fetchTuningModule();
            long thresholdMs = tuningModule.PERF_GC_PAUSE_WARNING_MS;

            if (thresholdMs < 0L)
                thresholdMs = 0L;

            return thresholdMs;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the GC pause warning threshold.", e);
            return 0L;
        }
    }

    private ScheduledExecutorService createControllerScheduler() {
        return Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(
                Runnable runnable
            ) {
                Thread controllerThread = new Thread(runnable);
                controllerThread.setName("perf-gc-controller");
                controllerThread.setDaemon(true);
                return controllerThread;
            }
        });
    }

    // DisableExplicitGC resolution order: the PERF-04a memory engine flag
    // first (single source of truth), then the same RuntimeMXBean input-
    // argument detection MemoryManagerModule uses as fallback
    private static boolean resolveExplicitGcDisabled() {
        try {
            LxMemoryManagementInt memoryManagement = ModuleManager.getModule(LxMemoryManagementInt.class);

            if (memoryManagement != null && memoryManagement.isExplicitGcDisabled())
                return true;

            RuntimeMXBean runtimeMXBean = ManagementFactory.getRuntimeMXBean();

            if (runtimeMXBean == null)
                return false;

            return MemoryManagerModule.detectDisableExplicitGc(runtimeMXBean.getInputArguments());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the DisableExplicitGC flag.", e);
            return false;
        }
    }
}
