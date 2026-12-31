package io.github.dp3510.core.modules.perf;
// java
import java.lang.management.BufferPoolMXBean;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryUsage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import javax.management.ObjectName;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.builders.variables.modules.PerformanceTuningModuleBuilder;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.performance.LxGcMonitoringInt;
import io.github.dp3510.core.interfaces.logging.LxLogInterceptorInt;
import io.github.dp3510.core.modules.PerformanceTuningModule;
import io.github.dp3510.core.modules.perf.models.CleanupPoint;
import io.github.dp3510.core.modules.perf.models.GcRequestContext;
import io.github.dp3510.core.modules.perf.models.GcRequestDecision;
import io.github.dp3510.core.modules.perf.models.GcStatsSnapshot;
import io.github.dp3510.core.modules.perf.models.MemoryPressureState;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// mat-09e — module-level memory-pressure drive: fake MXBean readings
// injected through the EXISTING MemoryCaptureModule 4-arg ctor (no new
// seam) are sampled synchronously through MemoryManagerModule's private
// sampleTick (reflection-invoked after flipping the private ACTIVE flag —
// the same reflection precedent mat-07/ki tests use; the sampler
// scheduler is never started, so no sleeps and no async ticks) into the
// MemoryPressureMachine hysteresis, the PRESSURE cleanup gating and the
// LxGcMonitoringInt verdict chain end to end. Complements
// MemoryPressureMachineTest's unit-level sample injection and
// MemoryManagerModuleTest's gate/threshold legs — this file asserts the
// FULL NORMAL -> WARNING -> CRITICAL -> NORMAL cycle plus once-per-
// escalation cleanup and GC rate-limit behavior through the real
// GcControllerModule policy
public class MemoryManagerPressureDriveTest {

    // SUPPORT
    private static final long HEAP_MAX_BYTES = 10_000L;

    // heap readings are scripted in heapUsedBytes; a null reading
    // reproduces an MXBean that reports no heap usage at all
    private static final class ScriptedMemoryMXBean implements MemoryMXBean {

        private volatile Long heapUsedBytes;
        private final MemoryUsage NON_HEAP_USAGE;

        private ScriptedMemoryMXBean(
            long heapUsedBytes
        ) {
            this.heapUsedBytes = Long.valueOf(heapUsedBytes);
            this.NON_HEAP_USAGE = new MemoryUsage(0L, 10L, 20L, -1L);
        }

        public void setHeapUsedBytes(
            long heapUsedBytes
        ) {
            this.heapUsedBytes = Long.valueOf(heapUsedBytes);
        }

        public void setHeapUsageUnavailable(

        ) {
            this.heapUsedBytes = null;
        }

        public MemoryUsage getHeapMemoryUsage() {
            Long usedBytes = this.heapUsedBytes;

            if (usedBytes == null)
                return null;

            return new MemoryUsage(0L, usedBytes.longValue(), usedBytes.longValue(), HEAP_MAX_BYTES);
        }

        public MemoryUsage getNonHeapMemoryUsage() { return this.NON_HEAP_USAGE; }
        @SuppressWarnings("deprecation")
        public int getObjectPendingFinalizationCount() { return 0; }
        public void gc() { }
        public boolean isVerbose() { return false; }
        public void setVerbose(boolean verbose) { }
        public ObjectName getObjectName() { return null; }
    }

    private static final class UnavailableAllocationProbe implements MemoryAllocationProbeInt {

        public boolean isSupported() { return false; }
        public boolean isEnabled() { return false; }
        public long fetchAllocatedBytesTotal() { return -1L; }
        public long fetchAllocatedBytes(long threadId) { return -1L; }
    }

    // counts every GC verdict request and delegates the decision to a
    // real GcControllerModule so cooldown/window rate limits are
    // exercised end to end, not stubbed away
    private static final class RecordingGcMonitoring implements LxGcMonitoringInt {

        private final GcControllerModule DELEGATE;
        private final List<GcRequestContext> CONTEXTS;
        private final List<GcRequestDecision> DECISIONS;
        private final AtomicInteger EVALUATION_COUNT;

        private RecordingGcMonitoring(
            GcControllerModule delegate
        ) {
            this.DELEGATE = delegate;
            this.CONTEXTS = new ArrayList<>();
            this.DECISIONS = new ArrayList<>();
            this.EVALUATION_COUNT = new AtomicInteger(0);
        }

        public ProcessingResult<GcStatsSnapshot> fetchGcStatsSnapshot() {
            return this.DELEGATE.fetchGcStatsSnapshot();
        }

        public ProcessingResult<GcRequestDecision> evaluateGcRequest(
            GcRequestContext context
        ) {
            this.EVALUATION_COUNT.incrementAndGet();
            this.CONTEXTS.add(context);

            ProcessingResult<GcRequestDecision> result = this.DELEGATE.evaluateGcRequest(context);

            this.DECISIONS.add(result.getSuccess() ? result.getData() : null);
            return result;
        }

        public boolean isExplicitGcDisabled() { return this.DELEGATE.isExplicitGcDisabled(); }
        public boolean isActive() { return this.DELEGATE.isActive(); }
        public int fetchEvaluationCount() { return this.EVALUATION_COUNT.get(); }
        public List<GcRequestContext> fetchContexts() { return this.CONTEXTS; }
        public List<GcRequestDecision> fetchDecisions() { return this.DECISIONS; }
    }

    private static final class DenyingGcMonitoring implements LxGcMonitoringInt {

        private final List<GcRequestContext> CONTEXTS;
        private final AtomicInteger EVALUATION_COUNT;

        private DenyingGcMonitoring(

        ) {
            this.CONTEXTS = new ArrayList<>();
            this.EVALUATION_COUNT = new AtomicInteger(0);
        }

        public ProcessingResult<GcStatsSnapshot> fetchGcStatsSnapshot() {
            return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "No GC stats in the denying fake.");
        }

        public ProcessingResult<GcRequestDecision> evaluateGcRequest(
            GcRequestContext context
        ) {
            this.EVALUATION_COUNT.incrementAndGet();
            this.CONTEXTS.add(context);
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The GC request was denied: test deny.", GcRequestDecision.deny("test deny"));
        }

        public boolean isExplicitGcDisabled() { return false; }
        public boolean isActive() { return true; }
        public int fetchEvaluationCount() { return this.EVALUATION_COUNT.get(); }
        public List<GcRequestContext> fetchContexts() { return this.CONTEXTS; }
    }

    // VARIABLES
    private LxGcMonitoringInt originalGcMonitoring;

    @BeforeEach
    public void captureGcMonitoring() {
        this.originalGcMonitoring = ModuleManager.getModule(LxGcMonitoringInt.class);
    }

    @AfterEach
    public void restoreGcMonitoring() {
        if (this.originalGcMonitoring == null)
            ModuleManager.removeModule(LxGcMonitoringInt.class);
        else
            ModuleManager.getModuleRegistry().storeModule(LxGcMonitoringInt.class, this.originalGcMonitoring);
    }

    // SUPPORT
    private PerformanceTuningModule buildTuningModule(
        Map<String, String> overrides
    ) {
        return new PerformanceTuningModuleBuilder(VariablesModule.of(overrides)).build().getData();
    }

    private PerformanceTuningModule buildExplicitGcTuningModule() {
        Map<String, String> values = new HashMap<>();
        values.put("PERF_EXPLICIT_GC_ENABLED", "true");
        values.put("PERF_GC_AUTO_REQUEST_ENABLED", "true");
        return buildTuningModule(values);
    }

    private MemoryCaptureModule buildCaptureModule(
        ScriptedMemoryMXBean memoryMXBean
    ) {
        return new MemoryCaptureModule(
            memoryMXBean,
            new ArrayList<BufferPoolMXBean>(),
            new ArrayList<>(),
            new UnavailableAllocationProbe()
        );
    }

    // activates the module WITHOUT starting the sampler scheduler and
    // returns a driver that invokes the private sampleTick
    // synchronously — deterministic: every heap reading change is
    // folded by exactly one manual tick
    private MemoryManagerModule activateManager(
        PerformanceTuningModule tuningModule,
        MemoryCaptureModule captureModule
    ) throws Exception {
        MemoryManagerModule memoryManager = new MemoryManagerModule(tuningModule, captureModule, new ArrayList<String>());

        Field activeField = MemoryManagerModule.class.getDeclaredField("ACTIVE");
        activeField.setAccessible(true);
        activeField.setBoolean(memoryManager, true);

        return memoryManager;
    }

    private void driveSampleTick(
        MemoryManagerModule memoryManager
    ) throws Exception {
        Method sampleTickMethod = MemoryManagerModule.class.getDeclaredMethod("sampleTick");
        sampleTickMethod.setAccessible(true);
        sampleTickMethod.invoke(memoryManager);
    }

    private MemoryPressureState fetchPressureState(
        MemoryManagerModule memoryManager
    ) {
        ProcessingResult<MemoryPressureState> stateResult = memoryManager.fetchPressureState();
        assertTrue(stateResult.getSuccess(), "the pressure state must be readable after a driven tick: " + stateResult.getMessage());
        return stateResult.getData();
    }

    // TESTS
    // full hysteresis cycle: NORMAL -> WARNING -> CRITICAL -> WARNING ->
    // NORMAL -> CRITICAL; the PRESSURE cleanup pipeline (temp sweep +
    // GC verdict) fires exactly once per NORMAL->CRITICAL escalation,
    // stays silent while CRITICAL is held inside the hysteresis band,
    // and the real GC controller's cooldown denies the second verdict
    @Test
    public void testFullHysteresisCycleDrivesCleanupOncePerEscalation() throws Exception {
        ScriptedMemoryMXBean memoryMXBean = new ScriptedMemoryMXBean(500L);
        MemoryCaptureModule captureModule = buildCaptureModule(memoryMXBean);
        PerformanceTuningModule tuningModule = buildExplicitGcTuningModule();
        MemoryManagerModule memoryManager = activateManager(tuningModule, captureModule);
        RecordingGcMonitoring recordingGc = new RecordingGcMonitoring(
            new GcControllerModule(tuningModule, false, new ArrayList<>(), 0, 0)
        );
        ModuleManager.getModuleRegistry().storeModule(LxGcMonitoringInt.class, recordingGc);

        AtomicInteger sweptResources = new AtomicInteger(0);

        try {
            // the PRESSURE cleanup sweeps with scopeId=null — the global
            // sweep only releases expired entries and entries whose owner
            // scope already closed (§1.5), so the resource is registered
            // under a scope that is opened and closed before the drive
            assertTrue(memoryManager.beginScope("scope-pressure", 0L).getSuccess());
            assertTrue(memoryManager.registerTempResource("res-pressure", "scope-pressure", 100L, new Runnable() {
                @Override
                public void run() {
                    sweptResources.incrementAndGet();
                }
            }).getSuccess());
            assertTrue(memoryManager.endScope("scope-pressure").getSuccess());

            // 5% -> NORMAL baseline
            driveSampleTick(memoryManager);
            assertEquals(MemoryPressureState.NORMAL, fetchPressureState(memoryManager));

            // 74.99% stays below the PERF_HEAP_WARNING_PERCENT=75 edge -> NORMAL
            memoryMXBean.setHeapUsedBytes(7_499L);
            driveSampleTick(memoryManager);
            assertEquals(MemoryPressureState.NORMAL, fetchPressureState(memoryManager));

            // 75.0% crosses the warning threshold -> WARNING; no cleanup
            memoryMXBean.setHeapUsedBytes(7_500L);
            driveSampleTick(memoryManager);
            assertEquals(MemoryPressureState.WARNING, fetchPressureState(memoryManager));
            assertEquals(0, sweptResources.get(), "WARNING must not trigger the PRESSURE cleanup");
            assertEquals(0, recordingGc.fetchEvaluationCount(), "WARNING must not reach the GC verdict");

            // 72% is below 75 but above the 70 release threshold -> WARNING held
            memoryMXBean.setHeapUsedBytes(7_200L);
            driveSampleTick(memoryManager);
            assertEquals(MemoryPressureState.WARNING, fetchPressureState(memoryManager));

            // 95% crosses PERF_HEAP_CRITICAL_PERCENT=90 -> CRITICAL; the
            // escalation fires the PRESSURE cleanup exactly once: sweep
            // ran and the first GC verdict was allowed by the real policy
            memoryMXBean.setHeapUsedBytes(9_500L);
            driveSampleTick(memoryManager);
            assertEquals(MemoryPressureState.CRITICAL, fetchPressureState(memoryManager));
            assertEquals(1, sweptResources.get(), "the CRITICAL escalation must run the cleanup sweep once");
            assertEquals(1, recordingGc.fetchEvaluationCount(), "the CRITICAL escalation must request exactly one GC verdict");
            assertTrue(recordingGc.fetchDecisions().get(0).isAllowed(), "the first automatic verdict must be allowed: " + recordingGc.fetchDecisions().get(0).getReason());
            assertEquals(CleanupPoint.PRESSURE, recordingGc.fetchContexts().get(0).getCleanupPoint());
            assertTrue(recordingGc.fetchContexts().get(0).isAutomatic(), "the PRESSURE cleanup request is policy-driven (automatic)");

            // 87% is below 90 but above the 85 release threshold -> CRITICAL held,
            // NO second cleanup: the trigger is the transition, not the level
            memoryMXBean.setHeapUsedBytes(8_700L);
            driveSampleTick(memoryManager);
            assertEquals(MemoryPressureState.CRITICAL, fetchPressureState(memoryManager));
            assertEquals(1, sweptResources.get(), "a held CRITICAL state must not re-fire cleanup");
            assertEquals(1, recordingGc.fetchEvaluationCount());

            // 80% releases CRITICAL (below 85) but WARNING is still held (above 70)
            memoryMXBean.setHeapUsedBytes(8_000L);
            driveSampleTick(memoryManager);
            assertEquals(MemoryPressureState.WARNING, fetchPressureState(memoryManager));

            // 60% is below the 70 release threshold -> NORMAL
            memoryMXBean.setHeapUsedBytes(6_000L);
            driveSampleTick(memoryManager);
            assertEquals(MemoryPressureState.NORMAL, fetchPressureState(memoryManager));

            // second escalation -> second cleanup; the real controller's
            // 60 s cooldown denies the verdict while the sweep still runs.
            // the first resource was consumed by the first sweep, so a
            // fresh one is registered under the same (still closed) scope
            assertTrue(memoryManager.registerTempResource("res-pressure-2", "scope-pressure", 100L, new Runnable() {
                @Override
                public void run() {
                    sweptResources.incrementAndGet();
                }
            }).getSuccess());

            memoryMXBean.setHeapUsedBytes(9_500L);
            driveSampleTick(memoryManager);
            assertEquals(MemoryPressureState.CRITICAL, fetchPressureState(memoryManager));
            assertEquals(2, sweptResources.get(), "each escalation fires the cleanup once");
            assertEquals(2, recordingGc.fetchEvaluationCount());
            assertFalse(recordingGc.fetchDecisions().get(1).isAllowed(), "the second verdict inside the cooldown must be denied");
            assertTrue(recordingGc.fetchDecisions().get(1).getReason().contains("cooldown"),
                "the denial must name the cooldown rate limit: " + recordingGc.fetchDecisions().get(1).getReason());
        }
        finally {
            memoryManager.stop();
        }
    }

    // a denied GC verdict does not fail the cleanup: the temp sweep
    // still runs and the pipeline reports the denial in its result —
    // asserted through the public requestCleanup contract after the
    // tick-driven escalation
    @Test
    public void testDeniedGcVerdictStillRunsSweepAndReportsDenial() throws Exception {
        ScriptedMemoryMXBean memoryMXBean = new ScriptedMemoryMXBean(9_500L);
        MemoryCaptureModule captureModule = buildCaptureModule(memoryMXBean);
        PerformanceTuningModule tuningModule = buildExplicitGcTuningModule();
        MemoryManagerModule memoryManager = activateManager(tuningModule, captureModule);
        DenyingGcMonitoring denyingGc = new DenyingGcMonitoring();
        ModuleManager.getModuleRegistry().storeModule(LxGcMonitoringInt.class, denyingGc);

        AtomicInteger sweptResources = new AtomicInteger(0);

        try {
            // same global-sweep precondition as the hysteresis test: the
            // PRESSURE sweep (scopeId=null) only releases entries whose
            // owner scope already closed
            assertTrue(memoryManager.beginScope("scope-denied", 0L).getSuccess());
            assertTrue(memoryManager.registerTempResource("res-denied", "scope-denied", 100L, new Runnable() {
                @Override
                public void run() {
                    sweptResources.incrementAndGet();
                }
            }).getSuccess());
            assertTrue(memoryManager.endScope("scope-denied").getSuccess());

            driveSampleTick(memoryManager);
            assertEquals(MemoryPressureState.CRITICAL, fetchPressureState(memoryManager));
            assertEquals(1, sweptResources.get(), "the sweep action is independent of the GC verdict");
            assertEquals(1, denyingGc.fetchEvaluationCount());
            assertEquals(CleanupPoint.PRESSURE, denyingGc.fetchContexts().get(0).getCleanupPoint());
            assertTrue(denyingGc.fetchContexts().get(0).isAutomatic());

            // the same pipeline invoked directly reports the denial —
            // cleanup stays a success result, GC is the gated action
            ProcessingResult<Boolean> cleanupResult = memoryManager.requestCleanup(CleanupPoint.PRESSURE, "scope-denied");

            assertTrue(cleanupResult.getSuccess());
            assertTrue(cleanupResult.getData());
            assertTrue(cleanupResult.getMessage().contains("denied"),
                "the cleanup report must surface the denied GC verdict: " + cleanupResult.getMessage());
        }
        finally {
            memoryManager.stop();
        }
    }

    // an unavailable heap reading makes captureSample fail, so the tick
    // is a no-op: no sample is published and the pressure machine stays
    // unevaluated — degraded MXBean data cannot fabricate pressure
    @Test
    public void testUnavailableHeapReadingLeavesPressureUnevaluated() throws Exception {
        ScriptedMemoryMXBean memoryMXBean = new ScriptedMemoryMXBean(500L);
        memoryMXBean.setHeapUsageUnavailable();
        MemoryCaptureModule captureModule = buildCaptureModule(memoryMXBean);
        PerformanceTuningModule tuningModule = buildExplicitGcTuningModule();
        MemoryManagerModule memoryManager = activateManager(tuningModule, captureModule);

        try {
            driveSampleTick(memoryManager);

            assertFalse(memoryManager.fetchLatestSample().getSuccess(), "a failed capture must not publish a sample");
            assertFalse(memoryManager.fetchPressureState().getSuccess(), "the pressure machine must stay unevaluated without a sample");

            // a later good reading still drives the machine normally
            memoryMXBean.setHeapUsedBytes(9_500L);
            driveSampleTick(memoryManager);
            assertEquals(MemoryPressureState.CRITICAL, fetchPressureState(memoryManager));
        }
        finally {
            memoryManager.stop();
        }
    }

    // spam-sweep regression — a heap hovering near the WARNING band
    // flaps NORMAL<->WARNING and every re-entry used to emit a fresh
    // WARNING line. The FIRST escalation into WARNING keeps WARNING;
    // subsequent WARNING entries downgrade to INFO (still in the log
    // pipeline, console-suppressed); recovery and CRITICAL keep their
    // levels
    @Test
    public void testRepeatedWarningTransitionsDowngradeToInfo() throws Exception {
        ScriptedMemoryMXBean memoryMXBean = new ScriptedMemoryMXBean(500L);
        MemoryCaptureModule captureModule = buildCaptureModule(memoryMXBean);
        PerformanceTuningModule tuningModule = buildExplicitGcTuningModule();
        MemoryManagerModule memoryManager = activateManager(tuningModule, captureModule);

        List<LogStatus> transitionStatuses = new CopyOnWriteArrayList<>();
        LxLogInterceptorInt interceptor = new LxLogInterceptorInt() {
            @Override
            public String getInterceptorId() {
                return "test-pressure-transition-levels";
            }

            @Override
            public ProcessingResult<LogEvent<?>> intercept(
                LogEvent<?> event
            ) {
                if (event != null && event.getMessage() != null
                    && event.getMessage().contains("memory pressure state transitioned"))
                    transitionStatuses.add(event.getLogStatus());

                return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                    "pass-through.", event);
            }
        };

        try {
            LogOutputModule.getInstance().registerLogInterceptor(interceptor);

            // NORMAL baseline — no transition, no emission
            driveSampleTick(memoryManager);
            assertEquals(MemoryPressureState.NORMAL, fetchPressureState(memoryManager));

            // first WARNING escalation -> WARNING
            memoryMXBean.setHeapUsedBytes(7_500L);
            driveSampleTick(memoryManager);
            assertEquals(MemoryPressureState.WARNING, fetchPressureState(memoryManager));

            // recovery -> INFO
            memoryMXBean.setHeapUsedBytes(6_000L);
            driveSampleTick(memoryManager);
            assertEquals(MemoryPressureState.NORMAL, fetchPressureState(memoryManager));

            // second WARNING escalation -> INFO (flap telemetry)
            memoryMXBean.setHeapUsedBytes(7_500L);
            driveSampleTick(memoryManager);
            assertEquals(MemoryPressureState.WARNING, fetchPressureState(memoryManager));

            // recovery -> INFO
            memoryMXBean.setHeapUsedBytes(6_000L);
            driveSampleTick(memoryManager);
            assertEquals(MemoryPressureState.NORMAL, fetchPressureState(memoryManager));

            // third WARNING escalation -> still INFO
            memoryMXBean.setHeapUsedBytes(7_500L);
            driveSampleTick(memoryManager);
            assertEquals(MemoryPressureState.WARNING, fetchPressureState(memoryManager));

            assertEquals(List.of(
                    LogStatus.WARNING, LogStatus.INFO,
                    LogStatus.INFO, LogStatus.INFO,
                    LogStatus.INFO),
                transitionStatuses,
                "first WARNING escalation warns; repeats and recoveries are INFO: "
                    + transitionStatuses);
        }
        finally {
            LogOutputModule.getInstance().unregisterLogInterceptor(interceptor);
            memoryManager.stop();
        }
    }
}
