package io.github.dp3510.core.modules.perf;
// java
import java.lang.management.ManagementFactory;
import java.lang.management.RuntimeMXBean;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.RuntimeDegradedState;
import io.github.dp3510.core.interfaces.execution.LxAdaptiveRuntimeStateInt;
import io.github.dp3510.core.interfaces.performance.LxGcMonitoringInt;
import io.github.dp3510.core.interfaces.performance.LxMemoryManagementInt;
import io.github.dp3510.core.interfaces.runtime.LxDegradedModeInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStartableInt;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.modules.PerformanceTuningModule;
import io.github.dp3510.core.modules.perf.models.CleanupPoint;
import io.github.dp3510.core.modules.perf.models.GcRequestContext;
import io.github.dp3510.core.modules.perf.models.GcRequestDecision;
import io.github.dp3510.core.modules.perf.models.MemoryPressureState;
import io.github.dp3510.core.modules.perf.models.MemorySample;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// memory engine (sections/08 §1) — PERF-04a capture layer + PERF-04b
// policy layer impl of LxMemoryManagementInt. Owns the always-on sampler
// daemon "perf-memory-manager" that ticks every
// PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS, publishes the latest
// MemorySample for the read contract and feeds the MemoryPressureMachine
// NORMAL/WARNING/CRITICAL state machine (hysteresis per §1.4); a
// transition into CRITICAL triggers a PRESSURE cleanup evaluation (§1.6).
// The scope registry brackets worker-thread allocation counters around
// task markers (§1.3 — advisory allocation deltas, not live heap), the
// TempResourceRegistry tracks estimated releasable resources (§1.5) and
// requestCleanup runs the gated cleanup-point pipeline (§1.6):
// PERF_CLEANUP_AFTER_* flag + heap% threshold gates (PRESSURE bypasses
// the threshold), then independently-gated actions — temp sweep
// (PERF_TEMP_RESOURCE_SWEEP_ENABLED) and an explicit-GC request decided
// by the LxGcMonitoringInt verdict (PERF-05; the module never calls
// System.gc() itself — an allowed verdict is executed here as the
// documented synchronous cooperative pause). Cleanup degrades to
// sweep+report when PERF_EXPLICIT_GC_ENABLED=false or no GC controller
// is registered. The metric CleanupReport event is PERF-07 scope; the
// pipeline logs before/after heap in its result message meanwhile.
// Implements LxStartableInt / LxTeardownInt so PerfCoordinatorModule
// manages its lifecycle. Lifecycle (F36): stop() publishes STOPPING for
// the whole bounded scheduler drain so a concurrent start() is rejected
// with WARNING instead of building a second sampler; the guarantee is
// "start() may not proceed while a stop drain is outstanding" — an
// in-flight sampleTick may still overlap the drain by design. The
// DisableExplicitGC flag is detected once at
// construction from RuntimeMXBean input arguments and shared with
// GcControllerModule (PERF-05) through isExplicitGcDisabled(); non-flag
// mechanisms (agents, diagnostic commands) are a documented limitation.
public class MemoryManagerModule implements LxMemoryManagementInt, LxStartableInt, LxTeardownInt {

    // VARIABLES
    private static final long DEFAULT_SAMPLE_INTERVAL_MS = 5000L;
    private static final long SCHEDULER_SHUTDOWN_DRAIN_MS = 1000L;
    private static final long SCHEDULER_SHUTDOWN_FORCE_AWAIT_MS = 1000L;
    private static final PerformanceTuningModule DEFAULT_TUNING_MODULE = new PerformanceTuningModule();

    private final Object LIFECYCLE_LOCK;
    private final MemoryCaptureModule CAPTURE;
    private final PerformanceTuningModule PERFORMANCE_TUNING_MODULE;
    private final boolean EXPLICIT_GC_DISABLED;
    private final MemoryPressureMachine PRESSURE_MACHINE;
    private final MemoryScopeRegistry SCOPE_REGISTRY;
    private final TempResourceRegistry TEMP_RESOURCE_REGISTRY;
    private final MemoryAllocationProbeInt ALLOCATION_PROBE;

    private volatile ScheduledExecutorService samplerScheduler;
    private volatile MemorySample LAST_SAMPLE;
    private volatile boolean ACTIVE;
    // adaptive MEMORY_THRESHOLD consult (plan/adaptive-policy-targets
    // s4): warn-once flags mirror AdaptivePolicyEngineModule's
    // MEMORY_INPUT_WARNED; LAST_ADAPTIVE_PRESSURE_THRESHOLD memoizes
    // the last successfully reported directive trigger so the 5 s
    // consult does not re-report into an already-degraded runtime —
    // reportMemoryPressure is NOT same-state idempotent (the c-01
    // controller's escalateTo bumps the recovery epoch and logs on
    // every call), so an un-deduped consult would spam logs and pin
    // PRESSURE by voiding the probe's epoch-guarded recovery streak.
    // ADAPTIVE_THRESHOLD_REARMED is the M-3 hysteresis latch: it
    // clears only when the observed heap% falls back BELOW the armed
    // trigger (or the consult disarms), so a probe-driven recovery to
    // NORMAL while heap is still >= the trigger does NOT re-report —
    // without it a directive threshold below the PERF_HEAP classifier
    // bands flapped once per c-01 recovery streak
    private volatile boolean ADAPTIVE_THRESHOLD_WARNED;
    private volatile boolean ADAPTIVE_THRESHOLD_REPORT_WARNED;
    private volatile int LAST_ADAPTIVE_PRESSURE_THRESHOLD;
    private volatile boolean ADAPTIVE_THRESHOLD_REARMED;
    // pressure-transition log discipline: the FIRST escalation into
    // WARNING keeps the WARNING level (a real state change worth a
    // console line); subsequent WARNING entries are routine flap
    // telemetry — the machine already hysteresis-gates them, but a
    // heap hovering near the band can still re-enter WARNING every
    // recovery streak, so repeats downgrade to INFO (still in the
    // log pipeline, console-suppressed by default). CRITICAL stays
    // ERROR on every entry — it is a genuine problem signal
    private volatile int WARNING_TRANSITION_COUNT;
    // F36 tri-state: true from the moment stop() detaches the scheduler
    // until the bounded drain completes; start() rejects while set
    private volatile boolean STOPPING;

    // CONSTRUCTORS
    public MemoryManagerModule() {
        this(null, null, null);
    }

    public MemoryManagerModule(
        PerformanceTuningModule performanceTuningModule
    ) {
        this(performanceTuningModule, null, null);
    }

    public MemoryManagerModule(
        PerformanceTuningModule performanceTuningModule,
        MemoryCaptureModule memoryCapture,
        List<String> jvmInputArguments
    ) {
        this(performanceTuningModule, memoryCapture, jvmInputArguments, null);
    }

    public MemoryManagerModule(
        PerformanceTuningModule performanceTuningModule,
        MemoryCaptureModule memoryCapture,
        List<String> jvmInputArguments,
        MemoryAllocationProbeInt allocationProbe
    ) {
        this.LIFECYCLE_LOCK = new Object();
        this.CAPTURE = memoryCapture == null ? new MemoryCaptureModule() : memoryCapture;
        this.PERFORMANCE_TUNING_MODULE = performanceTuningModule;
        this.EXPLICIT_GC_DISABLED = detectDisableExplicitGc(resolveJvmInputArguments(jvmInputArguments));
        this.ALLOCATION_PROBE = allocationProbe == null ? new ThreadAllocationProbeModule() : allocationProbe;
        this.PRESSURE_MACHINE = new MemoryPressureMachine();
        this.SCOPE_REGISTRY = new MemoryScopeRegistry(this.ALLOCATION_PROBE);
        this.TEMP_RESOURCE_REGISTRY = new TempResourceRegistry(this.SCOPE_REGISTRY);

        this.samplerScheduler = null;
        this.LAST_SAMPLE = null;
        this.ACTIVE = false;
        this.STOPPING = false;
        this.ADAPTIVE_THRESHOLD_WARNED = false;
        this.ADAPTIVE_THRESHOLD_REPORT_WARNED = false;
        this.LAST_ADAPTIVE_PRESSURE_THRESHOLD = -1;
        this.ADAPTIVE_THRESHOLD_REARMED = true;

        if (this.EXPLICIT_GC_DISABLED)
            ProcessingResult.error(LogStatus.WARNING, "The JVM runs with [-XX:+DisableExplicitGC]; explicit GC requests will be denied by the GC policy.");
    }

    // GETTERS & SETTERS
    public boolean isActive() { return this.ACTIVE; }

    public boolean isExplicitGcDisabled() { return this.EXPLICIT_GC_DISABLED; }

    // TEST SEAM — exposes the stop-drain window so lifecycle tests can
    // prove start() rejection deterministically instead of racing the
    // drain timing; not part of any contract
    boolean isStopping() { return this.STOPPING; }

    // LIFECYCLE
    public ProcessingResult<Boolean> start() {
        try {
            long sampleIntervalMs = fetchSampleIntervalMs();
            ScheduledExecutorService scheduler;

            synchronized (this.LIFECYCLE_LOCK) {
                // F36: a stop drain is outstanding — starting now would
                // race the old scheduler's termination and could leave
                // two samplers alive; the caller may retry after the
                // drain completes
                if (this.STOPPING)
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot start the memory manager module because it is stopping.");

                if (this.ACTIVE)
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot start the memory manager module because it is already active.");

                scheduler = createSamplerScheduler();
                scheduler.scheduleAtFixedRate(new Runnable() {
                    @Override
                    public void run() {
                        sampleTick();
                    }
                }, 0L, sampleIntervalMs, TimeUnit.MILLISECONDS);

                this.samplerScheduler = scheduler;
                this.ACTIVE = true;
            }

            return ProcessingResult.success(LogStatus.MESSAGE, "The memory manager module was started; sample interval [" + sampleIntervalMs + "] ms.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting the memory manager module.", e);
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
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot stop the memory manager module because it is not active.");

                this.ACTIVE = false;
                this.STOPPING = true;
                schedulerSnapshot = this.samplerScheduler;
                this.samplerScheduler = null;
            }

            // F36: STOPPING stays set for the whole bounded drain and is
            // cleared in finally so start() stays rejected even on the
            // error path
            try {
                if (schedulerSnapshot != null)
                    shutdownSamplerScheduler(schedulerSnapshot);
            }
            finally {
                synchronized (this.LIFECYCLE_LOCK) {
                    this.STOPPING = false;
                }
            }

            return ProcessingResult.success(LogStatus.MESSAGE, "The memory manager module was stopped.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while stopping the memory manager module.", e);
        }
    }

    // READ — capture side (PERF-04a)
    public ProcessingResult<MemorySample> fetchLatestSample() {
        try {
            MemorySample lastSample = this.LAST_SAMPLE;

            if (lastSample == null)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "No memory sample has been captured yet.");

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The latest memory sample was fetched.", lastSample);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the latest memory sample.", e);
        }
    }

    // POLICY — pressure state machine (PERF-04b, sections/08 §1.4);
    // quiet-path read like fetchLatestSample — error until the first
    // sample has been evaluated
    public ProcessingResult<MemoryPressureState> fetchPressureState() {
        try {
            if (!this.PRESSURE_MACHINE.hasEvaluated())
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "No memory sample has been evaluated by the pressure machine yet.");

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The memory pressure state was fetched.", this.PRESSURE_MACHINE.fetchState());
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the memory pressure state.", e);
        }
    }

    // PERF-08 read — cumulative allocated bytes attributed to one memory
    // scope (sections/08 §1.3, sections/09 §2.3 workload summaries).
    // Module-class public like the PERF-07 registry query API because
    // the frozen LxMemoryManagementInt contract has no scope-allocation
    // read; quiet-path like fetchLatestSample. The value is allocation,
    // not live-heap retention; 0 means no attributed allocation or
    // unsupported ThreadMXBean allocation counters (a ScopeSample cannot
    // distinguish the two), and unknown scopeIds are errors
    public ProcessingResult<Long> fetchScopeAllocatedBytes(
        String scopeId
    ) {
        try {
            if (scopeId == null || scopeId.isEmpty())
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [scopeId] is null or empty.");

            MemoryScopeRegistry.ScopeSample scopeSample = this.SCOPE_REGISTRY.fetchScopeSample(scopeId.trim());

            if (scopeSample == null)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "No memory scope sample exists for scope [" + scopeId + "].");

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The scope allocated bytes were fetched for scope [" + scopeId + "].", scopeSample.getCumulativeAllocatedBytes());
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the scope allocated bytes [" + scopeId + "].", e);
        }
    }

    // scope markers (sections/08 §1.3) — quiet-path: emitted per task by
    // the execution engine, so routine results stay output-free
    public ProcessingResult<Boolean> beginScope(
        String scopeId,
        long threadId
    ) {
        try {
            return this.SCOPE_REGISTRY.beginScope(scopeId, threadId);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while beginning the memory scope [" + scopeId + "].", e);
        }
    }

    public ProcessingResult<Boolean> endScope(
        String scopeId
    ) {
        try {
            return this.SCOPE_REGISTRY.endScope(scopeId);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while ending the memory scope [" + scopeId + "].", e);
        }
    }

    // retention bound (F37) — the scope registry accumulates ScopeSamples
    // for the process lifetime by default; production callers that finish
    // attributing a scope MUST removeScope/clearScopes it so the map
    // cannot grow without bound. Quiet-path passthroughs like the other
    // scope markers
    public ProcessingResult<Boolean> removeScope(
        String scopeId
    ) {
        try {
            return this.SCOPE_REGISTRY.removeScope(scopeId);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while removing the memory scope [" + scopeId + "].", e);
        }
    }

    public ProcessingResult<Boolean> clearScopes() {
        try {
            return this.SCOPE_REGISTRY.clearScopes();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while clearing the memory scopes.", e);
        }
    }

    // cleanup-point pipeline (sections/08 §1.6) — gate first
    // (PERF_CLEANUP_AFTER_* flag + heap% threshold; PRESSURE bypasses the
    // threshold because pressure already breached, MANUAL is the
    // operator-initiated point with no AFTER_* flag), then the
    // independently-gated actions: temp-resource sweep and the GC
    // verdict executed through LxGcMonitoringInt. Degrades to
    // sweep+report when explicit GC is not permitted; the CleanupReport
    // metric event itself is PERF-07 scope.
    public ProcessingResult<Boolean> requestCleanup(
        CleanupPoint cleanupPoint,
        String scopeId
    ) {
        try {
            if (cleanupPoint == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [cleanupPoint] is null.");

            PerformanceTuningModule tuningModule = fetchTuningModule();
            MemorySample lastSample = this.LAST_SAMPLE;
            double heapUsedPercent = lastSample == null ? -1.0 : lastSample.getHeapUsedPercent();
            long allocationRateBytesPerSec = lastSample == null ? -1L : (long) lastSample.getAllocationRateBytesPerSec();

            // gate 1 — the matching PERF_CLEANUP_AFTER_* flag; MANUAL and
            // PRESSURE have no flag (operator point / engine-triggered on
            // breach) so they always pass this step
            if (!isCleanupGateEnabled(cleanupPoint, tuningModule))
                return ProcessingResult.success(LogStatus.INFO, "The memory cleanup [" + cleanupPoint + "] was skipped because its PERF_CLEANUP_AFTER_* gate is disabled.", false);

            // gate 2 — heap% threshold; PRESSURE bypasses it per §1.6
            if (cleanupPoint != CleanupPoint.PRESSURE &&
                (heapUsedPercent < 0.0 || heapUsedPercent < (double) tuningModule.PERF_CLEANUP_HEAP_PERCENT_THRESHOLD))
                return ProcessingResult.success(LogStatus.INFO, "The memory cleanup [" + cleanupPoint + "] was skipped because heap [" + heapUsedPercent + "]% is below the threshold [" + tuningModule.PERF_CLEANUP_HEAP_PERCENT_THRESHOLD + "]% or no sample exists yet.", false);

            // action 1 — temp-resource sweep, independently gated
            int sweptResources = 0;
            String sweepNote = "disabled";

            if (tuningModule.PERF_TEMP_RESOURCE_SWEEP_ENABLED) {
                ProcessingResult<Integer> sweepResult = sweepTempResourcesInternal(scopeId);

                if (sweepResult.getSuccess() && sweepResult.getData() != null) {
                    sweptResources = sweepResult.getData().intValue();
                    sweepNote = "released [" + sweptResources + "]";
                }
                else
                    sweepNote = "failed";
            }

            // action 2 — explicit GC through the GC-controller verdict;
            // the consumer (this pipeline) executes an allowed verdict —
            // System.gc() is a synchronous cooperative pause (§1.6)
            boolean gcExecuted = false;
            String gcNote = "skipped";

            if (tuningModule.PERF_EXPLICIT_GC_ENABLED) {
                LxGcMonitoringInt gcMonitoring = ModuleManager.getModule(LxGcMonitoringInt.class);

                if (gcMonitoring == null) {
                    gcNote = "no GC controller registered";
                }
                else {
                    // MANUAL cleanup is operator-initiated → the GC request
                    // is manual too (skips the automatic gates/triggers);
                    // every other point is policy-driven → automatic
                    GcRequestContext gcRequestContext = new GcRequestContext(
                        heapUsedPercent < 0.0 ? 0 : (int) Math.round(heapUsedPercent),
                        allocationRateBytesPerSec < 0L ? 0L : allocationRateBytesPerSec,
                        cleanupPoint,
                        scopeId,
                        cleanupPoint != CleanupPoint.MANUAL
                    );

                    ProcessingResult<GcRequestDecision> gcEvaluationResult = gcMonitoring.evaluateGcRequest(gcRequestContext);

                    if (gcEvaluationResult.getSuccess() && gcEvaluationResult.getData() != null && gcEvaluationResult.getData().isAllowed()) {
                        System.gc();
                        gcExecuted = true;
                        gcNote = "executed (" + gcEvaluationResult.getData().getReason() + ")";
                    }
                    else if (gcEvaluationResult.getSuccess() && gcEvaluationResult.getData() != null)
                        gcNote = "denied (" + gcEvaluationResult.getData().getReason() + ")";
                    else
                        gcNote = "evaluation failed";
                }
            }
            else
                gcNote = "disabled by [PERF_EXPLICIT_GC_ENABLED=false]";

            // report — before/after heap replaces the PERF-07 CleanupReport
            // metric event until the metrics registry lands
            double heapAfterPercent = -1.0;
            ProcessingResult<MemorySample> afterSampleResult = this.CAPTURE.captureSample();

            if (afterSampleResult.getSuccess() && afterSampleResult.getData() != null)
                heapAfterPercent = afterSampleResult.getData().getHeapUsedPercent();

            return ProcessingResult.success(LogStatus.INFO, "The memory cleanup [" + cleanupPoint + "] for scope [" + scopeId + "] was evaluated: sweep " + sweepNote + ", GC " + gcNote + ", heap [" + heapUsedPercent + "]% → [" + heapAfterPercent + "]%.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requesting the memory cleanup [" + cleanupPoint + "].", e);
        }
    }

    // temp-resource registry surface (sections/08 §1.5) — sweep is gated
    // by PERF_TEMP_RESOURCE_SWEEP_ENABLED; explicit release is not
    public ProcessingResult<Boolean> registerTempResource(
        String resourceId,
        String ownerScopeId,
        long estimatedBytes,
        Runnable releasableAction
    ) {
        try {
            return this.TEMP_RESOURCE_REGISTRY.registerTempResource(resourceId, ownerScopeId, estimatedBytes, releasableAction);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering the temp resource [" + resourceId + "].", e);
        }
    }

    public ProcessingResult<Boolean> releaseTempResource(
        String resourceId
    ) {
        try {
            return this.TEMP_RESOURCE_REGISTRY.releaseTempResource(resourceId);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while releasing the temp resource [" + resourceId + "].", e);
        }
    }

    public ProcessingResult<Boolean> sweepTempResources() {
        try {
            return sweepTempResourcesByGate(null);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while sweeping the temp resources.", e);
        }
    }

    public ProcessingResult<Boolean> sweepTempResources(
        String scopeId
    ) {
        try {
            return sweepTempResourcesByGate(scopeId);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while sweeping the temp resources of scope [" + scopeId + "].", e);
        }
    }

    // TOOLS
    private void sampleTick() {
        try {
            if (!this.ACTIVE)
                return;

            ProcessingResult<MemorySample> captureResult = this.CAPTURE.captureSample();

            if (!captureResult.getSuccess() || captureResult.getData() == null)
                return;

            MemorySample memorySample = captureResult.getData();
            this.LAST_SAMPLE = memorySample;

            // pressure machine (§1.4): every transition emits a
            // ProcessingResult — ERROR for →CRITICAL, WARNING for the
            // FIRST →WARNING escalation (repeats are INFO flap
            // telemetry), INFO for recovery; the §09 metric event is
            // PERF-07 scope. Entering CRITICAL triggers the PRESSURE
            // cleanup evaluation once per escalation (§1.4/§1.6); the
            // cleanup gates and the GC-controller rate limits decide
            // what actually runs
            MemoryPressureState previousState = this.PRESSURE_MACHINE.fetchState();
            MemoryPressureState nextState = this.PRESSURE_MACHINE.evaluate(memorySample, fetchTuningModule());

            // adaptive MEMORY_THRESHOLD consult (s4) — runs EVERY
            // sample, not only on machine transitions: the directive
            // trigger can sit BELOW the machine's WARNING band, so it
            // must be evaluated against the observed heap% of every
            // capture. Inert unless an adaptive MEMORY_THRESHOLD
            // directive is applied (PERF_ADAPTIVE_ENABLED opt-in)
            consultAdaptiveMemoryThreshold(memorySample.getHeapUsedPercent());

            if (nextState == previousState)
                return;

            logPressureTransition(previousState, nextState, memorySample);

            if (nextState == MemoryPressureState.CRITICAL)
                requestCleanup(CleanupPoint.PRESSURE, null);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while sampling the memory state.", e);
        }
    }

    private void logPressureTransition(
        MemoryPressureState previousState,
        MemoryPressureState nextState,
        MemorySample memorySample
    ) {
        try {
            String transitionMessage = "The memory pressure state transitioned [" + previousState + "] → [" + nextState + "]; heap [" +
                memorySample.getHeapUsedPercent() + "]%, non-heap committed [" + memorySample.getNonHeapCommittedBytes() +
                "] bytes, direct used [" + memorySample.getDirectBufferUsedBytes() + "] bytes, allocation rate [" +
                memorySample.getAllocationRateBytesPerSec() + "] bytes/sec.";

            if (nextState == MemoryPressureState.CRITICAL)
                ProcessingResult.error(LogStatus.ERROR, transitionMessage);
            else if (nextState == MemoryPressureState.WARNING) {
                // first WARNING escalation warns; repeated entries
                // (NORMAL↔WARNING flap around the band) are INFO —
                // the transition is still recorded, just not at a
                // level that floods the console/warning log
                if (this.WARNING_TRANSITION_COUNT++ == 0)
                    ProcessingResult.error(LogStatus.WARNING, transitionMessage);
                else
                    ProcessingResult.success(LogStatus.INFO, transitionMessage, true);
            }
            else
                ProcessingResult.success(LogStatus.INFO, transitionMessage, true);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while logging the memory pressure transition.", e);
        }
    }

    // adaptive MEMORY_THRESHOLD consult (plan/adaptive-policy-targets
    // s4): the applied directive value is an OBSERVED heap-used-percent
    // trigger — an additional, possibly tighter PRESSURE-entry signal
    // layered on top of the c-01 probe, NOT a mutation of the
    // PERF_HEAP_* classifier thresholds and NOT a comparison against
    // the dormant configured budgets (getMemoryBudgetBytes /
    // maxHeapPercent / maxDirectMemoryMb are never consulted here).
    // When the observed heap% crosses the directive value the breach
    // is reported into the c-01 degraded-state model via
    // LxDegradedModeInt.reportMemoryPressure; admission/concurrency
    // enforcement is entirely c-03's PRESSURE rules downstream, and
    // recovery is entirely the c-01 probe's epoch-guarded streak —
    // this consult adds NO recovery logic and can only ever push the
    // runtime INTO PRESSURE (never EMERGENCY). Runs on the
    // perf-memory-manager daemon every PERF_MEMORY_PRESSURE_CHECK_
    // INTERVAL_MS — off hot paths, so ProcessingResult allocations are
    // fine here; nothing throws into sampleTick.
    private void consultAdaptiveMemoryThreshold(
        double heapUsedPercent
    ) {
        try {
            // -1 (MXBean unavailable) can never breach — same sentinel
            // semantics as MemoryPressureMachine; early-out for clarity
            if (heapUsedPercent < 0.0)
                return;

            // quiet CHM read — absent applier (adaptive directives not
            // wired, or L1/L2 substituted impl) means disarmed
            LxAdaptiveRuntimeStateInt adaptiveState = ModuleManager.getModule(LxAdaptiveRuntimeStateInt.class);

            if (adaptiveState == null)
                return;

            // volatile read + expiry check owned by the applier (s1);
            // <=0 = disarmed/expired sentinel — a disarmed consult
            // observes no breach, so the hysteresis latch re-arms: a
            // later re-issued directive starts eligible to report
            int threshold = adaptiveState.getMemoryThresholdHeapPercent();

            if (threshold <= 0) {
                this.ADAPTIVE_THRESHOLD_REARMED = true;
                return;
            }

            // hysteresis clear leg (M-3): the observed heap% falling
            // back BELOW the trigger is the only way a reported breach
            // becomes reportable again — the breach is "cleared"
            if (heapUsedPercent < (double) threshold) {
                this.ADAPTIVE_THRESHOLD_REARMED = true;
                return;
            }

            LxDegradedModeInt degradedMode = ModuleManager.getDegradedMode();

            if (degradedMode == null) {
                warnAdaptiveThresholdMissing();
                return;
            }

            // dedup + hysteresis: reportMemoryPressure is NOT
            // same-state idempotent — the c-01 controller's
            // escalateTo bumps the recovery epoch and emits a CORE log
            // line on EVERY call even while already PRESSURE, and each
            // epoch bump voids the probe's in-flight recovery streak.
            // Skip the re-report while the SAME trigger value is
            // already reported AND either the runtime is still degraded
            // (the original dedup) OR the observed heap has NOT cleared
            // below the trigger since that report (the M-3 flap guard).
            // The second leg matters when the directive threshold sits
            // BELOW the PERF_HEAP classifier bands: the c-01 probe then
            // legitimately recovers to NORMAL on heap the classifier
            // considers fine while the directive still reads a breach —
            // a NORMAL-state re-arm alone would re-report once per
            // recovery streak, bumping the epoch and flapping
            // ERROR/WARNING transitions. A changed threshold value, a
            // disarm/re-arm cycle, or an observed heap dip below the
            // trigger re-arms the report (a fresh breach after a real
            // clearing still re-enters PRESSURE — that is the
            // directive's semantics). getState() is the contract's
            // allocation-free volatile read.
            if (this.LAST_ADAPTIVE_PRESSURE_THRESHOLD == threshold &&
                (degradedMode.getState() != RuntimeDegradedState.NORMAL || !this.ADAPTIVE_THRESHOLD_REARMED))
                return;

            ProcessingResult<Boolean> reportResult = degradedMode.reportMemoryPressure(
                "adaptive MEMORY_THRESHOLD [" + threshold + "] breached at observed heap [" +
                heapUsedPercent + "]% (directive-adjusted trigger)");

            if (reportResult != null && reportResult.getSuccess()) {
                this.LAST_ADAPTIVE_PRESSURE_THRESHOLD = threshold;
                // latch the breach: only an observed heap dip below the
                // trigger (or a disarm) clears ADAPTIVE_THRESHOLD_REARMED
                this.ADAPTIVE_THRESHOLD_REARMED = false;
            }
            else
                warnAdaptiveThresholdReportFailed();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while consulting the adaptive memory threshold.", e);
        }
    }

    // warn-once for the absent-LxDegradedModeInt defensive path
    // (pre-c-area or custom embedding): MEMORY_THRESHOLD degrades to
    // emission-only and sampling continues unaffected
    private void warnAdaptiveThresholdMissing() {
        try {
            if (this.ADAPTIVE_THRESHOLD_WARNED)
                return;

            this.ADAPTIVE_THRESHOLD_WARNED = true;
            ProcessingResult.error(LogStatus.WARNING, "The adaptive MEMORY_THRESHOLD consult skipped a breached directive because no LxDegradedModeInt module is registered; degraded-mode reporting is unavailable.");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while logging the missing degraded-mode warning.", e);
        }
    }

    // warn-once for reportMemoryPressure failures — the consult retries
    // on the next sample; a persistently failing controller must not
    // spam the log every tick
    private void warnAdaptiveThresholdReportFailed() {
        try {
            if (this.ADAPTIVE_THRESHOLD_REPORT_WARNED)
                return;

            this.ADAPTIVE_THRESHOLD_REPORT_WARNED = true;
            ProcessingResult.error(LogStatus.WARNING, "The adaptive MEMORY_THRESHOLD consult failed to report memory pressure to the degraded-mode controller; the consult will keep retrying on subsequent samples.");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while logging the degraded-mode report failure.", e);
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

    private long fetchSampleIntervalMs() {
        try {
            long intervalMs = fetchTuningModule().PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS;

            if (intervalMs <= 0L)
                intervalMs = DEFAULT_SAMPLE_INTERVAL_MS;

            return intervalMs;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the memory sample interval.", e);
            return DEFAULT_SAMPLE_INTERVAL_MS;
        }
    }

    // cleanup gate mapping (§1.6): AFTER_* points map to their
    // PERF_CLEANUP_AFTER_* flag; MANUAL (operator point) and PRESSURE
    // (engine-triggered on breach) have no flag and always pass —
    // PRESSURE additionally bypasses the heap threshold in
    // requestCleanup
    private boolean isCleanupGateEnabled(
        CleanupPoint cleanupPoint,
        PerformanceTuningModule tuningModule
    ) {
        try {
            switch (cleanupPoint) {
                case AFTER_BATCH: return tuningModule.PERF_CLEANUP_AFTER_BATCH;
                case AFTER_TASK:  return tuningModule.PERF_CLEANUP_AFTER_TASK;
                case AFTER_CYCLE: return tuningModule.PERF_CLEANUP_AFTER_CYCLE;
                case MANUAL:      return true;
                case PRESSURE:    return true;
                default:          return false;
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while evaluating the cleanup gate [" + cleanupPoint + "].", e);
            return false;
        }
    }

    private ProcessingResult<Boolean> sweepTempResourcesByGate(
        String scopeId
    ) {
        try {
            if (!fetchTuningModule().PERF_TEMP_RESOURCE_SWEEP_ENABLED)
                return ProcessingResult.success(LogStatus.INFO, "The temp-resource sweep was skipped because [PERF_TEMP_RESOURCE_SWEEP_ENABLED=false].", false);

            ProcessingResult<Integer> sweepResult = sweepTempResourcesInternal(scopeId);

            if (!sweepResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot sweep the temp resources.");

            return ProcessingResult.success(LogStatus.INFO, "The temp-resource sweep completed; released [" + sweepResult.getData() + "] resource(s).", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while sweeping the temp resources.", e);
        }
    }

    // internal sweep used by the public contract methods AND the cleanup
    // pipeline — the PERF_TEMP_RESOURCE_SWEEP_ENABLED gate is applied by
    // the callers (public sweep gates here via sweepTempResourcesByGate,
    // cleanup checks the same flag before invoking)
    private ProcessingResult<Integer> sweepTempResourcesInternal(
        String scopeId
    ) {
        try {
            return this.TEMP_RESOURCE_REGISTRY.sweepTempResources(scopeId);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while sweeping the temp resources.", e);
        }
    }

    // bounded drain mirrors ExecutionWorkerPoolModule.shutdown: a live
    // sample tick finishes inside the drain window; a hung tick is
    // interrupted through shutdownNow and given one short bounded wait,
    // so stop() never returns while leaving an unbounded scheduler behind
    private void shutdownSamplerScheduler(
        ScheduledExecutorService scheduler
    ) {
        try {
            scheduler.shutdown();

            if (awaitSchedulerTermination(scheduler, SCHEDULER_SHUTDOWN_DRAIN_MS))
                return;

            ProcessingResult.error(LogStatus.WARNING, "The memory manager sampler did not drain within [" + SCHEDULER_SHUTDOWN_DRAIN_MS + "] ms, forcing shutdownNow.");
            scheduler.shutdownNow();
            awaitSchedulerTermination(scheduler, SCHEDULER_SHUTDOWN_FORCE_AWAIT_MS);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while shutting down the memory manager sampler.", e);
        }
    }

    private boolean awaitSchedulerTermination(
        ScheduledExecutorService scheduler,
        long timeoutMillis
    ) {
        try {
            return scheduler.awaitTermination(timeoutMillis, TimeUnit.MILLISECONDS);
        }
        catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            scheduler.shutdownNow();
            return false;
        }
    }

    private ScheduledExecutorService createSamplerScheduler() {
        return Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(
                Runnable runnable
            ) {
                Thread samplerThread = new Thread(runnable);
                samplerThread.setName("perf-memory-manager");
                samplerThread.setDaemon(true);
                return samplerThread;
            }
        });
    }

    private static List<String> resolveJvmInputArguments(
        List<String> jvmInputArguments
    ) {
        try {
            if (jvmInputArguments != null)
                return jvmInputArguments;

            RuntimeMXBean runtimeMXBean = ManagementFactory.getRuntimeMXBean();

            if (runtimeMXBean == null)
                return null;

            return runtimeMXBean.getInputArguments();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the JVM input arguments.", e);
            return null;
        }
    }

    // pragmatic DisableExplicitGC detection (sections/08 §1.7): scans the
    // RuntimeMXBean input arguments for the "-XX:+DisableExplicitGC" flag;
    // "-XX:-DisableExplicitGC" explicitly re-enables explicit GC. Agents
    // or diagnostic-command mechanisms that disable System.gc() without
    // the flag are NOT detected — documented limitation.
    static boolean detectDisableExplicitGc(
        List<String> jvmInputArguments
    ) {
        try {
            if (jvmInputArguments == null)
                return false;

            for (int i = 0; i < jvmInputArguments.size(); i++) {
                String inputArgument = jvmInputArguments.get(i);

                if (inputArgument == null)
                    continue;

                String normalizedArgument = inputArgument.trim();

                if (normalizedArgument.startsWith("-XX:"))
                    normalizedArgument = normalizedArgument.substring(4);

                if ("+DisableExplicitGC".equals(normalizedArgument))
                    return true;
            }

            return false;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while detecting the DisableExplicitGC flag.", e);
            return false;
        }
    }
}
