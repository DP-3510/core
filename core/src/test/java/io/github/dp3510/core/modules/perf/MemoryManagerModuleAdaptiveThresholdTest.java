package io.github.dp3510.core.modules.perf;
// java
import java.lang.management.BufferPoolMXBean;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryUsage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import javax.management.ObjectName;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.RuntimeDegradedState;
import io.github.dp3510.core.execution.AdaptiveDirectiveApplierModule;
import io.github.dp3510.core.execution.DefaultAdmissionPolicyModule;
import io.github.dp3510.core.interfaces.execution.AdmissionContext;
import io.github.dp3510.core.interfaces.execution.AdmissionDecision;
import io.github.dp3510.core.interfaces.execution.LxAdaptiveRuntimeStateInt;
import io.github.dp3510.core.interfaces.runtime.LxDegradedModeInt;
import io.github.dp3510.core.modules.PerformanceTuningModule;
import io.github.dp3510.core.modules.perf.models.AdaptiveDirective;
import io.github.dp3510.core.modules.perf.models.AdaptiveDirectiveTarget;
import io.github.dp3510.core.modules.perf.models.MemoryPressureState;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// s4 (plan/adaptive-policy-targets) — adaptive MEMORY_THRESHOLD effect
// path: a scripted heap reading above the applied directive threshold
// must reach LxDegradedModeInt.reportMemoryPressure exactly through the
// sampleTick consult, while every disarmed/absent/unavailable leg stays
// silent. Mirrors the MemoryManagerPressureDriveTest fixture: fake
// MXBean readings injected through the existing MemoryCaptureModule
// ctor, private sampleTick invoked synchronously via reflection (the
// sampler scheduler is never started), fake LxAdaptiveRuntimeStateInt /
// LxDegradedModeInt stored through the standard typed-module registry —
// the consult is contract-based, never class-based.
public class MemoryManagerModuleAdaptiveThresholdTest {

    // SUPPORT
    private static final long HEAP_MAX_BYTES = 10_000L;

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

    // fake applied-directive state — only the MEMORY_THRESHOLD getter
    // is meaningful; every other getter returns the unconstrained
    // sentinel so this fake cannot leak into sibling consults
    private static final class FakeAdaptiveRuntimeState implements LxAdaptiveRuntimeStateInt {

        private volatile int memoryThresholdHeapPercent;

        private FakeAdaptiveRuntimeState(
            int memoryThresholdHeapPercent
        ) {
            this.memoryThresholdHeapPercent = memoryThresholdHeapPercent;
        }

        public void setMemoryThresholdHeapPercent(
            int memoryThresholdHeapPercent
        ) {
            this.memoryThresholdHeapPercent = memoryThresholdHeapPercent;
        }

        public int getConcurrencyCeiling() { return 0; }
        public int getWorkerPriorityLevel() { return 0; }
        public int getSchedulingDelayMillis() { return 0; }
        public int getMemoryThresholdHeapPercent() { return this.memoryThresholdHeapPercent; }
        public int getBatchSizeItems() { return 0; }
        public long getAppliedDirectiveVersion() { return 0L; }
    }

    // fake degraded-mode controller — records every report context and
    // mimics the real controller's upward transition (NORMAL ->
    // PRESSURE) unless reportFails is armed; getState() is settable so
    // tests can simulate probe-driven recovery back to NORMAL
    private static final class RecordingDegradedMode implements LxDegradedModeInt {

        private final List<String> REPORT_CONTEXTS;
        private volatile RuntimeDegradedState state;
        private volatile boolean reportFails;

        private RecordingDegradedMode(

        ) {
            this.REPORT_CONTEXTS = new ArrayList<>();
            this.state = RuntimeDegradedState.NORMAL;
            this.reportFails = false;
        }

        public void setState(
            RuntimeDegradedState state
        ) {
            this.state = state;
        }

        public void setReportFails(
            boolean reportFails
        ) {
            this.reportFails = reportFails;
        }

        public List<String> fetchReportContexts() { return this.REPORT_CONTEXTS; }

        public RuntimeDegradedState getState() { return this.state; }
        public boolean isDegraded() { return getState() != RuntimeDegradedState.NORMAL; }

        public ProcessingResult<Boolean> reportMemoryPressure(
            String context
        ) {
            this.REPORT_CONTEXTS.add(context);

            if (this.reportFails)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "The fake degraded-mode report failed.");

            this.state = RuntimeDegradedState.PRESSURE;
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The memory pressure was reported.", true);
        }

        public ProcessingResult<Boolean> reportOutOfMemory(
            String context,
            OutOfMemoryError error
        ) {
            this.state = RuntimeDegradedState.EMERGENCY;
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The out-of-memory was reported.", true);
        }

        public ProcessingResult<Boolean> requestRecoveryEvaluation() {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The recovery evaluation completed.", isDegraded());
        }

        public ProcessingResult<RuntimeDegradedState> transitionTo(
            RuntimeDegradedState target,
            String reason
        ) {
            if (target != null && target.worseThan(getState()))
                this.state = target;

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The degraded state transitioned.", getState());
        }
    }

    // VARIABLES — module-registry originals restored after every test
    private LxAdaptiveRuntimeStateInt originalAdaptiveState;
    private LxDegradedModeInt originalDegradedMode;

    @BeforeEach
    public void captureModules() {
        this.originalAdaptiveState = ModuleManager.getModule(LxAdaptiveRuntimeStateInt.class);
        this.originalDegradedMode = ModuleManager.getModule(LxDegradedModeInt.class);
    }

    @AfterEach
    public void restoreModules() {
        restoreModule(LxAdaptiveRuntimeStateInt.class, this.originalAdaptiveState);
        restoreModule(LxDegradedModeInt.class, this.originalDegradedMode);
    }

    private static <T> void restoreModule(
        Class<T> type,
        T module
    ) {
        if (module == null)
            ModuleManager.removeModule(type);
        else
            ModuleManager.getModuleRegistry().storeModule(type, module);
    }

    // SUPPORT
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

    private MemoryManagerModule activateManager(
        ScriptedMemoryMXBean memoryMXBean
    ) throws Exception {
        MemoryCaptureModule captureModule = buildCaptureModule(memoryMXBean);
        MemoryManagerModule memoryManager = new MemoryManagerModule(new PerformanceTuningModule(), captureModule, new ArrayList<String>());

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

    private void consultDirectly(
        MemoryManagerModule memoryManager,
        double heapUsedPercent
    ) throws Exception {
        Method consultMethod = MemoryManagerModule.class.getDeclaredMethod("consultAdaptiveMemoryThreshold", double.class);
        consultMethod.setAccessible(true);
        consultMethod.invoke(memoryManager, Double.valueOf(heapUsedPercent));
    }

    private void storeAdaptiveState(
        LxAdaptiveRuntimeStateInt adaptiveState
    ) {
        ModuleManager.getModuleRegistry().storeModule(LxAdaptiveRuntimeStateInt.class, adaptiveState);
    }

    private void storeDegradedMode(
        RecordingDegradedMode degradedMode
    ) {
        ModuleManager.getModuleRegistry().storeModule(LxDegradedModeInt.class, degradedMode);
    }

    // TESTS
    // armed threshold=80, observed heap=85% -> exactly one
    // reportMemoryPressure whose context names both the directive
    // trigger and the observed value; the machine classifier is
    // irrelevant to the consult (85% is also CRITICAL for the machine,
    // but the report must come from the consult, not the classifier)
    @Test
    public void testBreachedThresholdReportsPressureWithContext() throws Exception {
        ScriptedMemoryMXBean memoryMXBean = new ScriptedMemoryMXBean(8_500L);
        MemoryManagerModule memoryManager = activateManager(memoryMXBean);
        FakeAdaptiveRuntimeState adaptiveState = new FakeAdaptiveRuntimeState(80);
        RecordingDegradedMode degradedMode = new RecordingDegradedMode();
        storeAdaptiveState(adaptiveState);
        storeDegradedMode(degradedMode);

        try {
            driveSampleTick(memoryManager);

            assertEquals(1, degradedMode.fetchReportContexts().size(),
                "a breached directive threshold must report memory pressure exactly once per consult");
            String context = degradedMode.fetchReportContexts().get(0);
            assertTrue(context.contains("80"), "the context must name the directive threshold: " + context);
            assertTrue(context.contains("85"), "the context must name the observed heap percent: " + context);
        }
        finally {
            memoryManager.stop();
        }
    }

    // observed heap below the directive trigger -> silent; the
    // consult compares OBSERVED heap% only, never configured budgets
    @Test
    public void testBelowThresholdDoesNotReport() throws Exception {
        ScriptedMemoryMXBean memoryMXBean = new ScriptedMemoryMXBean(7_500L);
        MemoryManagerModule memoryManager = activateManager(memoryMXBean);
        FakeAdaptiveRuntimeState adaptiveState = new FakeAdaptiveRuntimeState(80);
        RecordingDegradedMode degradedMode = new RecordingDegradedMode();
        storeAdaptiveState(adaptiveState);
        storeDegradedMode(degradedMode);

        try {
            driveSampleTick(memoryManager);
            driveSampleTick(memoryManager);

            assertTrue(degradedMode.fetchReportContexts().isEmpty(),
                "heap below the directive threshold must never report pressure");
        }
        finally {
            memoryManager.stop();
        }
    }

    // directive trigger BELOW the machine's WARNING band (60 < 75):
    // the consult still fires while MemoryPressureMachine stays NORMAL
    // — the adaptive trigger is independent of the classifier, and the
    // two pressure models remain distinct
    @Test
    public void testThresholdBelowClassifierBandStillReports() throws Exception {
        ScriptedMemoryMXBean memoryMXBean = new ScriptedMemoryMXBean(6_500L);
        MemoryManagerModule memoryManager = activateManager(memoryMXBean);
        FakeAdaptiveRuntimeState adaptiveState = new FakeAdaptiveRuntimeState(60);
        RecordingDegradedMode degradedMode = new RecordingDegradedMode();
        storeAdaptiveState(adaptiveState);
        storeDegradedMode(degradedMode);

        try {
            driveSampleTick(memoryManager);

            assertEquals(MemoryPressureState.NORMAL, memoryManager.fetchPressureState().getData(),
                "65% heap must stay NORMAL for the classifier (below the 75% WARNING band)");
            assertEquals(1, degradedMode.fetchReportContexts().size(),
                "the directive trigger fires independently of the classifier state");
        }
        finally {
            memoryManager.stop();
        }
    }

    // observed heap exactly AT the threshold breaches (the guard is
    // strictly-below); sentinel semantics: threshold <= 0 disarms
    @Test
    public void testExactThresholdBreachesAndDisarmedSentinelsStaySilent() throws Exception {
        ScriptedMemoryMXBean memoryMXBean = new ScriptedMemoryMXBean(8_000L);
        MemoryManagerModule memoryManager = activateManager(memoryMXBean);
        FakeAdaptiveRuntimeState adaptiveState = new FakeAdaptiveRuntimeState(80);
        RecordingDegradedMode degradedMode = new RecordingDegradedMode();
        storeAdaptiveState(adaptiveState);
        storeDegradedMode(degradedMode);

        try {
            // 80.0% == threshold 80 -> breach
            driveSampleTick(memoryManager);
            assertEquals(1, degradedMode.fetchReportContexts().size(), "heap at the threshold must breach");

            // disarm (expired directive sentinel) -> silent even though
            // heap is still above the old trigger
            adaptiveState.setMemoryThresholdHeapPercent(-1);
            driveSampleTick(memoryManager);
            adaptiveState.setMemoryThresholdHeapPercent(0);
            driveSampleTick(memoryManager);

            assertEquals(1, degradedMode.fetchReportContexts().size(),
                "a disarmed/expired directive must never report");
        }
        finally {
            memoryManager.stop();
        }
    }

    // absent LxAdaptiveRuntimeStateInt -> disarmed, never reports
    @Test
    public void testAbsentAdaptiveStateNeverReports() throws Exception {
        ScriptedMemoryMXBean memoryMXBean = new ScriptedMemoryMXBean(9_500L);
        MemoryManagerModule memoryManager = activateManager(memoryMXBean);
        RecordingDegradedMode degradedMode = new RecordingDegradedMode();
        storeDegradedMode(degradedMode);
        ModuleManager.removeModule(LxAdaptiveRuntimeStateInt.class);

        try {
            driveSampleTick(memoryManager);
            driveSampleTick(memoryManager);

            assertTrue(degradedMode.fetchReportContexts().isEmpty(),
                "without an applied-directive state module the consult is disarmed");
            assertTrue(memoryManager.fetchLatestSample().getSuccess(),
                "sampling must continue unaffected while disarmed");
        }
        finally {
            memoryManager.stop();
        }
    }

    // unavailable heap reading (-1 sentinel) can never breach — driven
    // directly against the consult because a failed MXBean capture
    // returns before sampleTick reaches the consult anyway
    @Test
    public void testUnavailableHeapPercentNeverBreaches() throws Exception {
        ScriptedMemoryMXBean memoryMXBean = new ScriptedMemoryMXBean(9_500L);
        MemoryManagerModule memoryManager = activateManager(memoryMXBean);
        FakeAdaptiveRuntimeState adaptiveState = new FakeAdaptiveRuntimeState(1);
        RecordingDegradedMode degradedMode = new RecordingDegradedMode();
        storeAdaptiveState(adaptiveState);
        storeDegradedMode(degradedMode);

        try {
            consultDirectly(memoryManager, -1.0);

            assertTrue(degradedMode.fetchReportContexts().isEmpty(),
                "an unavailable heap reading must never breach the directive threshold");
        }
        finally {
            memoryManager.stop();
        }
    }

    // dedup: once a report lands the runtime is PRESSURE, so further
    // breached samples with the SAME trigger value must NOT re-report —
    // reportMemoryPressure is not same-state idempotent (each call
    // bumps the c-01 recovery epoch and logs), and epoch churn would
    // pin PRESSURE by voiding the probe's recovery streak
    @Test
    public void testRepeatedBreachesDedupWhileDegraded() throws Exception {
        ScriptedMemoryMXBean memoryMXBean = new ScriptedMemoryMXBean(8_500L);
        MemoryManagerModule memoryManager = activateManager(memoryMXBean);
        FakeAdaptiveRuntimeState adaptiveState = new FakeAdaptiveRuntimeState(80);
        RecordingDegradedMode degradedMode = new RecordingDegradedMode();
        storeAdaptiveState(adaptiveState);
        storeDegradedMode(degradedMode);

        try {
            driveSampleTick(memoryManager);
            driveSampleTick(memoryManager);
            driveSampleTick(memoryManager);

            assertEquals(1, degradedMode.fetchReportContexts().size(),
                "breached samples while already degraded must dedup to a single report");
            assertEquals(RuntimeDegradedState.PRESSURE, degradedMode.getState());
        }
        finally {
            memoryManager.stop();
        }
    }

    // recovery re-arms the report ONLY after the observed heap clears
    // below the trigger (prod-audit M-3 hysteresis): a probe-driven
    // recovery to NORMAL while heap is still above the trigger must
    // NOT re-report — that was the flap cycle — but once heap dips
    // below the trigger and breaches again the next report re-enters
    // PRESSURE (the downward leg stays probe-cadence bound)
    @Test
    public void testRecoveredRuntimeReReportsOnNextBreach() throws Exception {
        ScriptedMemoryMXBean memoryMXBean = new ScriptedMemoryMXBean(8_500L);
        MemoryManagerModule memoryManager = activateManager(memoryMXBean);
        FakeAdaptiveRuntimeState adaptiveState = new FakeAdaptiveRuntimeState(80);
        RecordingDegradedMode degradedMode = new RecordingDegradedMode();
        storeAdaptiveState(adaptiveState);
        storeDegradedMode(degradedMode);

        try {
            driveSampleTick(memoryManager);
            assertEquals(1, degradedMode.fetchReportContexts().size());

            // simulate the c-01 probe completing its recovery streak
            // while heap is STILL above the trigger: the hysteresis
            // latch holds — no re-report, no epoch churn
            degradedMode.setState(RuntimeDegradedState.NORMAL);

            driveSampleTick(memoryManager);

            assertEquals(1, degradedMode.fetchReportContexts().size(),
                "a NORMAL recovery without an observed heap clear must not re-report (M-3 hysteresis)");
            assertEquals(RuntimeDegradedState.NORMAL, degradedMode.getState(),
                "with no re-report the runtime stays NORMAL — the consult only pushes INTO PRESSURE");

            // the directive is not dead: heap dips below the trigger
            // (clears the latch) then breaches again -> one more report
            memoryMXBean.setHeapUsedBytes(7_000L);
            driveSampleTick(memoryManager);
            memoryMXBean.setHeapUsedBytes(8_500L);
            driveSampleTick(memoryManager);

            assertEquals(2, degradedMode.fetchReportContexts().size(),
                "a fresh breach after an observed heap clear must re-enter PRESSURE");
            assertEquals(RuntimeDegradedState.PRESSURE, degradedMode.getState());
        }
        finally {
            memoryManager.stop();
        }
    }

    // prod-audit M-3 — flap prevention: a directive threshold BELOW the
    // classifier WARNING band (60 < 75) with heap parked BETWEEN them
    // (65%). The c-01 probe legitimately recovers to NORMAL on heap the
    // classifier considers fine while the directive still reads a
    // breach; the consult must not re-report on every such recovery —
    // reportMemoryPressure is not same-state idempotent and each call
    // bumps the recovery epoch, voiding the probe's streak (the flap
    // cycle). Only an observed heap dip below the trigger re-arms.
    @Test
    public void testProbeRecoveryWithoutHeapClearDoesNotFlap() throws Exception {
        ScriptedMemoryMXBean memoryMXBean = new ScriptedMemoryMXBean(6_500L);
        MemoryManagerModule memoryManager = activateManager(memoryMXBean);
        FakeAdaptiveRuntimeState adaptiveState = new FakeAdaptiveRuntimeState(60);
        RecordingDegradedMode degradedMode = new RecordingDegradedMode();
        storeAdaptiveState(adaptiveState);
        storeDegradedMode(degradedMode);

        try {
            // breach -> report #1 -> PRESSURE
            driveSampleTick(memoryManager);
            assertEquals(1, degradedMode.fetchReportContexts().size());
            assertEquals(RuntimeDegradedState.PRESSURE, degradedMode.getState());

            // flap cycle: repeated probe-driven recoveries on heap the
            // CLASSIFIER considers fine (65% is below the machine's
            // WARNING band) while the directive still reads a breach —
            // none of them may re-report
            for (int i = 0; i < 3; i++) {
                degradedMode.setState(RuntimeDegradedState.NORMAL);
                driveSampleTick(memoryManager);
            }

            assertEquals(1, degradedMode.fetchReportContexts().size(),
                "probe recoveries without an observed heap clear must not re-report (M-3 flap guard)");
            assertEquals(RuntimeDegradedState.NORMAL, degradedMode.getState(),
                "with no re-report the runtime stays NORMAL between recoveries");

            // the directive is not dead: once heap dips below the
            // trigger (latch cleared) and breaches again, the consult
            // reports exactly once more
            memoryMXBean.setHeapUsedBytes(5_500L);
            driveSampleTick(memoryManager);
            memoryMXBean.setHeapUsedBytes(6_500L);
            driveSampleTick(memoryManager);

            assertEquals(2, degradedMode.fetchReportContexts().size(),
                "an observed heap clear below the trigger re-arms the report");
            assertEquals(RuntimeDegradedState.PRESSURE, degradedMode.getState());
        }
        finally {
            memoryManager.stop();
        }
    }

    // a changed directive trigger value re-arms the report even while
    // still degraded — the memo is keyed on the reported threshold
    @Test
    public void testChangedThresholdValueReReports() throws Exception {
        ScriptedMemoryMXBean memoryMXBean = new ScriptedMemoryMXBean(8_500L);
        MemoryManagerModule memoryManager = activateManager(memoryMXBean);
        FakeAdaptiveRuntimeState adaptiveState = new FakeAdaptiveRuntimeState(80);
        RecordingDegradedMode degradedMode = new RecordingDegradedMode();
        storeAdaptiveState(adaptiveState);
        storeDegradedMode(degradedMode);

        try {
            driveSampleTick(memoryManager);
            assertEquals(1, degradedMode.fetchReportContexts().size());

            adaptiveState.setMemoryThresholdHeapPercent(70);
            driveSampleTick(memoryManager);

            assertEquals(2, degradedMode.fetchReportContexts().size(),
                "a new directive trigger value must report once more");
            assertTrue(degradedMode.fetchReportContexts().get(1).contains("70"),
                "the second report must name the new threshold: " + degradedMode.fetchReportContexts().get(1));
        }
        finally {
            memoryManager.stop();
        }
    }

    // absent LxDegradedModeInt (pre-c-area embedding): warn-once + skip,
    // sampling continues — MEMORY_THRESHOLD degrades to emission-only
    // and never breaks the sampler
    @Test
    public void testAbsentDegradedModeWarnsOnceAndSamplingContinues() throws Exception {
        ScriptedMemoryMXBean memoryMXBean = new ScriptedMemoryMXBean(8_500L);
        MemoryManagerModule memoryManager = activateManager(memoryMXBean);
        FakeAdaptiveRuntimeState adaptiveState = new FakeAdaptiveRuntimeState(80);
        storeAdaptiveState(adaptiveState);
        ModuleManager.removeModule(LxDegradedModeInt.class);

        try {
            driveSampleTick(memoryManager);
            driveSampleTick(memoryManager);

            assertTrue(memoryManager.fetchLatestSample().getSuccess(),
                "sampling must continue when the degraded-mode module is absent");
            assertEquals(MemoryPressureState.WARNING, memoryManager.fetchPressureState().getData(),
                "the classifier still evaluates independently of the degraded-mode consult");
        }
        finally {
            memoryManager.stop();
        }
    }

    // a failing reportMemoryPressure must not throw into sampleTick,
    // must not latch the dedup memo (the next sample retries), and must
    // warn at most once
    @Test
    public void testFailedReportRetriesOnNextSample() throws Exception {
        ScriptedMemoryMXBean memoryMXBean = new ScriptedMemoryMXBean(8_500L);
        MemoryManagerModule memoryManager = activateManager(memoryMXBean);
        FakeAdaptiveRuntimeState adaptiveState = new FakeAdaptiveRuntimeState(80);
        RecordingDegradedMode degradedMode = new RecordingDegradedMode();
        storeAdaptiveState(adaptiveState);
        storeDegradedMode(degradedMode);

        try {
            degradedMode.setReportFails(true);
            driveSampleTick(memoryManager);
            driveSampleTick(memoryManager);

            assertEquals(2, degradedMode.fetchReportContexts().size(),
                "a failed report must be retried on the next sample, not memoized");
            assertEquals(RuntimeDegradedState.NORMAL, degradedMode.getState(),
                "the fake never transitioned because every report failed");

            degradedMode.setReportFails(false);
            driveSampleTick(memoryManager);

            assertEquals(3, degradedMode.fetchReportContexts().size(),
                "the retry after the failure clears must succeed");
            assertEquals(RuntimeDegradedState.PRESSURE, degradedMode.getState());
        }
        finally {
            memoryManager.stop();
        }
    }

    // TESTS — s7 budget-vs-pressure distinction (spec requirement):
    // the configured memory budgets (ExecutionProfile.
    // getMemoryBudgetBytes / getMaxHeapPercent / getMaxDirectMemoryMb,
    // LxWorkloadPerformanceProfileInt) are DORMANT and must NEVER feed
    // the consult. The claim is pinned structurally: the consult's only
    // inputs are the observed heapUsedPercent argument and the applied
    // directive threshold — no budget/profile parameter exists on the
    // path, so tiny budgets cannot suppress a breach and huge budgets
    // cannot cause one. The reflection assertion locks the signature;
    // the two consultDirectly legs prove the observed-heap semantics
    // the signature implies
    @Test
    public void testConfiguredBudgetsAreNeverConsulted() throws Exception {
        // structural pin: consultAdaptiveMemoryThreshold(double) takes
        // exactly one argument — the OBSERVED heap percent — so no
        // budget value can reach it
        Method consultMethod = MemoryManagerModule.class.getDeclaredMethod("consultAdaptiveMemoryThreshold", double.class);
        assertEquals(1, consultMethod.getParameterCount(),
            "the adaptive consult must take only the observed heap percent — budgets are structurally unreachable");
        assertEquals(double.class, consultMethod.getParameterTypes()[0]);

        ScriptedMemoryMXBean memoryMXBean = new ScriptedMemoryMXBean(8_500L);
        MemoryManagerModule memoryManager = activateManager(memoryMXBean);
        FakeAdaptiveRuntimeState adaptiveState = new FakeAdaptiveRuntimeState(80);
        RecordingDegradedMode degradedMode = new RecordingDegradedMode();
        storeAdaptiveState(adaptiveState);
        storeDegradedMode(degradedMode);

        try {
            // heap BELOW the directive trigger: silent — a hypothetical
            // "budget exceeded" reading cannot create a report either,
            // because budgets are not inputs at all
            consultDirectly(memoryManager, 50.0);
            assertTrue(degradedMode.fetchReportContexts().isEmpty(),
                "heap below the directive threshold must never report, regardless of any configured budget");

            // heap ABOVE the trigger: reports — no budget magnitude can
            // suppress an observed breach
            consultDirectly(memoryManager, 90.0);
            assertEquals(1, degradedMode.fetchReportContexts().size(),
                "an observed breach must report even though no budget comparison exists on the path");
        }
        finally {
            memoryManager.stop();
        }
    }

    // TESTS — s7 oscillation: heap alternating across the threshold
    // while the degraded runtime stays PRESSURE dedups to a single
    // report (the c-01 epoch-churn guard); each probe-driven recovery
    // re-arms the consult so the NEXT breach reports again — the
    // directive keeps working across pressure oscillations without
    // flapping the report log
    @Test
    public void testHeapOscillationAcrossThreshold() throws Exception {
        ScriptedMemoryMXBean memoryMXBean = new ScriptedMemoryMXBean(8_500L);
        MemoryManagerModule memoryManager = activateManager(memoryMXBean);
        FakeAdaptiveRuntimeState adaptiveState = new FakeAdaptiveRuntimeState(80);
        RecordingDegradedMode degradedMode = new RecordingDegradedMode();
        storeAdaptiveState(adaptiveState);
        storeDegradedMode(degradedMode);

        try {
            // breach -> PRESSURE, report #1
            driveSampleTick(memoryManager);
            assertEquals(1, degradedMode.fetchReportContexts().size());

            // oscillate: below, above, below, above — all while the
            // runtime stays PRESSURE, so the dedup memo holds and NO
            // further reportMemoryPressure calls are made (each call
            // would bump the c-01 recovery epoch and void the probe's
            // recovery streak — that is the damping the consult owns)
            memoryMXBean.setHeapUsedBytes(7_000L);
            driveSampleTick(memoryManager);
            memoryMXBean.setHeapUsedBytes(9_000L);
            driveSampleTick(memoryManager);
            memoryMXBean.setHeapUsedBytes(7_500L);
            driveSampleTick(memoryManager);
            memoryMXBean.setHeapUsedBytes(8_800L);
            driveSampleTick(memoryManager);

            assertEquals(1, degradedMode.fetchReportContexts().size(),
                "breach samples while already degraded must dedup — oscillation must not flap reports");
            assertEquals(RuntimeDegradedState.PRESSURE, degradedMode.getState());

            // probe-driven recovery (c-01 owns the downward leg): the
            // runtime returns to NORMAL while heap is still above the
            // trigger — the next sample re-reports and re-enters
            // PRESSURE; the consult adds no recovery logic of its own
            degradedMode.setState(RuntimeDegradedState.NORMAL);
            driveSampleTick(memoryManager);

            assertEquals(2, degradedMode.fetchReportContexts().size(),
                "a breach after probe recovery must report once more");
            assertEquals(RuntimeDegradedState.PRESSURE, degradedMode.getState());
        }
        finally {
            memoryManager.stop();
        }
    }

    // TESTS — s7 directive expiry mid-PRESSURE: once the applied
    // directive expires (getter returns the disarmed sentinel) the
    // consult stops reporting even at extreme heap — and the degraded
    // runtime is NOT prematurely recovered: the consult can only push
    // INTO PRESSURE, never out; recovery stays the c-01 probe's job
    @Test
    public void testExpiredDirectiveStopsConsultWithoutPrematureRecovery() throws Exception {
        ScriptedMemoryMXBean memoryMXBean = new ScriptedMemoryMXBean(9_500L);
        MemoryManagerModule memoryManager = activateManager(memoryMXBean);
        FakeAdaptiveRuntimeState adaptiveState = new FakeAdaptiveRuntimeState(80);
        RecordingDegradedMode degradedMode = new RecordingDegradedMode();
        storeAdaptiveState(adaptiveState);
        storeDegradedMode(degradedMode);

        try {
            // armed breach -> PRESSURE
            driveSampleTick(memoryManager);
            assertEquals(1, degradedMode.fetchReportContexts().size());
            assertEquals(RuntimeDegradedState.PRESSURE, degradedMode.getState());

            // directive expires (applier read-time filter yields the
            // <=0 sentinel) while the runtime is still PRESSURE
            adaptiveState.setMemoryThresholdHeapPercent(-1);
            driveSampleTick(memoryManager);
            driveSampleTick(memoryManager);

            assertEquals(1, degradedMode.fetchReportContexts().size(),
                "an expired directive must disarm the consult even at 95% heap");
            assertEquals(RuntimeDegradedState.PRESSURE, degradedMode.getState(),
                "the consult adds NO recovery logic — the runtime must stay PRESSURE until the c-01 probe recovers it");

            // even a NEW breach cannot be reported while disarmed
            adaptiveState.setMemoryThresholdHeapPercent(0);
            memoryMXBean.setHeapUsedBytes(9_900L);
            driveSampleTick(memoryManager);

            assertEquals(1, degradedMode.fetchReportContexts().size());
            assertEquals(RuntimeDegradedState.PRESSURE, degradedMode.getState());
        }
        finally {
            memoryManager.stop();
        }
    }

    // TESTS — s7 admission/concurrency under pressure (the s4
    // end-to-end proof): the REAL AdaptiveDirectiveApplierModule
    // receives a MEMORY_THRESHOLD directive, a scripted heap breach
    // drives sampleTick into LxDegradedModeInt.PRESSURE, and the REAL
    // DefaultAdmissionPolicyModule then sheds WORKLOAD admission while
    // still admitting control-plane — probe-driven recovery re-admits.
    // Deterministic: no sleeps; the directive TTL is far-future so
    // expiry is not under test here (the injected-clock expiry path is
    // covered in the applier suite)
    @Test
    public void testPressureReachesAdmissionPolicyEndToEnd() throws Exception {
        ScriptedMemoryMXBean memoryMXBean = new ScriptedMemoryMXBean(8_500L);
        MemoryManagerModule memoryManager = activateManager(memoryMXBean);

        // REAL applier as the applied-directive state — the same object
        // ModuleManager.initWorkerPool registers in production
        AdaptiveDirectiveApplierModule applier = new AdaptiveDirectiveApplierModule();
        storeAdaptiveState(applier);

        RecordingDegradedMode degradedMode = new RecordingDegradedMode();
        storeDegradedMode(degradedMode);

        // armed directive through the real write path (clamps 1..100)
        assertTrue(applier.onAdaptiveDirective(new AdaptiveDirective(
            AdaptiveDirectiveTarget.MEMORY_THRESHOLD, null, 80L, "admission-e2e",
            System.nanoTime() + java.util.concurrent.TimeUnit.DAYS.toNanos(1L), 0
        )).getSuccess());
        assertEquals(80, applier.getMemoryThresholdHeapPercent());

        DefaultAdmissionPolicyModule admissionPolicy = new DefaultAdmissionPolicyModule();

        try {
            // below the trigger: admission admits WORKLOAD
            memoryMXBean.setHeapUsedBytes(7_000L);
            driveSampleTick(memoryManager);
            assertTrue(degradedMode.fetchReportContexts().isEmpty());
            assertTrue(admissionPolicy.evaluate(
                AdmissionContext.snapshot(AdmissionContext.WORK_KIND_WORKLOAD, "run-normal", false)
            ).isAdmitted(), "NORMAL runtime must admit WORKLOAD");

            // scripted heap breach -> consult -> reportMemoryPressure
            // -> degraded state PRESSURE -> admission sheds WORKLOAD
            memoryMXBean.setHeapUsedBytes(8_500L);
            driveSampleTick(memoryManager);

            assertEquals(1, degradedMode.fetchReportContexts().size());
            assertEquals(RuntimeDegradedState.PRESSURE, degradedMode.getState());

            AdmissionDecision workloadDecision = admissionPolicy.evaluate(
                AdmissionContext.snapshot(AdmissionContext.WORK_KIND_WORKLOAD, "run-pressure", false)
            );
            assertFalse(workloadDecision.isAdmitted(),
                "PRESSURE must shed new WORKLOAD admission (c-03 contract)");
            assertEquals(AdmissionDecision.RejectionKind.DEGRADED, workloadDecision.getRejectionKind());

            // control-plane still admits under PRESSURE — gc/stats/
            // shutdown must stay reachable for recovery
            assertTrue(admissionPolicy.evaluate(
                AdmissionContext.snapshot(AdmissionContext.WORK_KIND_INTERNAL, "stats", true)
            ).isAdmitted(), "control-plane work must admit under PRESSURE");

            // probe-driven recovery (c-01 owns the downward leg): once
            // the degraded state returns to NORMAL, admission resumes —
            // no per-submit heap bypass exists
            degradedMode.setState(RuntimeDegradedState.NORMAL);
            assertTrue(admissionPolicy.evaluate(
                AdmissionContext.snapshot(AdmissionContext.WORK_KIND_WORKLOAD, "run-recovered", false)
            ).isAdmitted(), "probe-driven recovery must re-admit WORKLOAD");
        }
        finally {
            memoryManager.stop();
        }
    }
}
