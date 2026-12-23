package io.github.dp3510.core.execution;

// java
import java.util.ArrayList;
import java.util.List;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.BatchDistributionMode;
import io.github.dp3510.core.execution.models.DataStrategyType;
import io.github.dp3510.core.execution.models.ExecutionDefaults;
import io.github.dp3510.core.execution.models.ExecutionFailurePolicy;
import io.github.dp3510.core.execution.models.ExecutionStrategyType;
import io.github.dp3510.core.execution.models.TaskSchedulingMode;
import io.github.dp3510.core.execution.spi.ConfigurationResolverInt;
import io.github.dp3510.core.interfaces.configuration.LxBatchConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxCancellationConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxConcurrencyConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxCycleConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxAdaptiveRuntimeStateInt;
import io.github.dp3510.core.interfaces.execution.LxCycleTerminationConditionInt;
import io.github.dp3510.core.interfaces.configuration.LxDataConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxDataSourceInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionProfileInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceConstraintsInt;
import io.github.dp3510.core.interfaces.configuration.LxResourceConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxTaskConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
// own

import static org.junit.jupiter.api.Assertions.*;

// EXE-05 acceptance: deterministic task>workload>core-defaults>global-
// constraints resolution, composed cross-plane ceiling with 0->MAX_VALUE
// normalization, clamp logging path, validation ordering, absent-perf
// sentinel path
public class ExecutionProfileResolverModuleTest {

    private final ConfigurationResolverInt resolver = new ExecutionProfileResolverModule();
    private LxAdaptiveRuntimeStateInt originalAdaptiveRuntimeState;

    // adaptive-directive seam (s10): capture/restore whatever
    // LxAdaptiveRuntimeStateInt the shared ModuleManager registry holds
    // so directive fixtures can never leak into unrelated tests
    @BeforeEach
    public void captureAdaptiveRuntimeState() {
        this.originalAdaptiveRuntimeState = ModuleManager.getModule(LxAdaptiveRuntimeStateInt.class);
    }

    @AfterEach
    public void restoreAdaptiveRuntimeState() {
        if (this.originalAdaptiveRuntimeState == null)
            ModuleManager.removeModule(LxAdaptiveRuntimeStateInt.class);
        else
            ModuleManager.getModuleRegistry().storeModule(LxAdaptiveRuntimeStateInt.class, this.originalAdaptiveRuntimeState);
    }

    // DETERMINISM — same inputs produce equal profiles (§4.8)
    @Test
    public void testSameInputsProduceEqualProfiles() {
        FakeWorkload workload = new FakeWorkload("wl-1", configurationWithConcurrency(3));
        FakeTask task = new FakeTask("task-1", configurationWithConcurrency(2));

        ProcessingResult<LxExecutionProfileInt> first = this.resolver.resolve(workload, task, new ExecutionModule(), null);
        ProcessingResult<LxExecutionProfileInt> second = this.resolver.resolve(workload, task, new ExecutionModule(), null);

        assertTrue(first.getSuccess());
        assertTrue(second.getSuccess());
        assertEquals(first.getData(), second.getData());
        assertEquals(first.getData().hashCode(), second.getData().hashCode());
    }

    // DEFAULTS — null configs + null global + null perfConstraints resolve
    // to the ExecutionDefaults table without NPE (absent-perf sentinel path)
    @Test
    public void testNullConfigsResolveToDefaults() {
        FakeWorkload workload = new FakeWorkload("wl-defaults", null);
        FakeTask task = new FakeTask("task-defaults", null);

        ProcessingResult<LxExecutionProfileInt> result = this.resolver.resolve(workload, task, null, null);

        assertTrue(result.getSuccess());

        LxExecutionProfileInt profile = result.getData();

        assertEquals(ExecutionDefaults.DEFAULT_MAX_PARALLEL_TASKS, profile.getMaxParallelTasks());
        assertEquals(ExecutionDefaults.DEFAULT_MAX_PARALLEL_SUBTASKS, profile.getMaxParallelSubtasks());
        assertEquals(ExecutionDefaults.DEFAULT_BATCH_SIZE, profile.getBatchSize());
        assertEquals(ExecutionDefaults.DEFAULT_DATA_STRATEGY, profile.getEffectiveDataStrategy());
        assertEquals(ExecutionDefaults.DEFAULT_MAX_CYCLES, profile.getMaxCycles());
        assertEquals(ExecutionDefaults.DEFAULT_SHUTDOWN_TIMEOUT_MILLIS, profile.getShutdownTimeoutMillis());
        assertEquals(TaskSchedulingMode.SEQUENTIAL, profile.getEffectiveSchedulingMode());
        assertEquals(ExecutionStrategyType.SEQUENTIAL_SINGLE, profile.getExecutionStrategy());
        assertTrue(profile.isCancellationEnabled());
        assertTrue(profile.isDataReusedAcrossTasks());
        // composed ceiling with all consumer requests unspecified:
        // min(MAX_CONCURRENCY=availableProcessors, MAX_PARALLEL_TASKS_PER_WORKLOAD=4, proc)
        assertEquals(Math.min(4, Runtime.getRuntime().availableProcessors()), profile.getEffectiveMaxConcurrency());
        assertEquals(profile.getEffectiveMaxConcurrency(), profile.getResolvedWorkerCount());
    }

    // PRECEDENCE — task > workload > defaults per key, across aspects
    @Test
    public void testTaskOverridesWorkloadPerKey() {
        FakeConfiguration workloadConfig = new FakeConfiguration();
        workloadConfig.setConcurrency(concurrencyAspect(3, 0, 0));
        workloadConfig.setBatch(batchAspect(50, 0, null, true));
        workloadConfig.setData(dataAspect(DataStrategyType.SHARED_MUTABLE, "wl-source", fakeSource(), false, false, true));
        workloadConfig.setCycle(cycleAspect(50L, 100L, 0L, null));

        FakeConfiguration taskConfig = new FakeConfiguration();
        taskConfig.setConcurrency(concurrencyAspect(0, 2, 7));
        taskConfig.setBatch(batchAspect(0, 5, BatchDistributionMode.STATIC, false));
        taskConfig.setData(dataAspect(null, null, null, true, false, false));
        taskConfig.setCycle(cycleAspect(-1L, 0L, 0L, null));

        FakeWorkload workload = new FakeWorkload("wl-prec", workloadConfig);
        FakeTask task = new FakeTask("task-prec", taskConfig);

        ProcessingResult<LxExecutionProfileInt> result = this.resolver.resolve(workload, task, new ExecutionModule(), null);

        assertTrue(result.getSuccess());

        LxExecutionProfileInt profile = result.getData();

        // concurrency: task wins where specified (0 = unspecified falls through)
        assertEquals(2, profile.getMaxParallelSubtasks());
        assertEquals(7, profile.getPreferredWorkerCount());
        // batch: task aspect present -> its primitives win (batchSize 0 =
        // unbounded is a real value); enum falls through per-key on null
        assertEquals(0, profile.getBatchSize());
        assertEquals(5, profile.getMaxBatchesPerCycle());
        assertEquals(BatchDistributionMode.STATIC, profile.getBatchDistributionMode());
        assertFalse(profile.isDynamicRebalanceEnabled());
        // data: task dataStrategy null -> workload SHARED_MUTABLE stands;
        // booleans follow task aspect presence; source falls through
        assertEquals(DataStrategyType.SHARED_MUTABLE, profile.getEffectiveDataStrategy());
        assertEquals("wl-source", profile.getDataSourceId());
        assertTrue(profile.isReloadPerTask());
        assertFalse(profile.isReloadPerCycle());
        assertFalse(profile.isDataReusedAcrossTasks());
        // cycle: task aspect present -> its primitives win; -1 unbounded is
        // a real value (global MAX_CYCLES=-1 = unlimited -> stays -1)
        assertEquals(-1L, profile.getMaxCycles());
        assertEquals(0L, profile.getCycleIntervalMillis());
        // scheduling derived from resolved maxParallelTasks=3 -> PARALLEL,
        // strategy BATCH_DISTRIBUTION (maxParallelTasks > 1)
        assertEquals(TaskSchedulingMode.PARALLEL, profile.getEffectiveSchedulingMode());
        assertEquals(ExecutionStrategyType.BATCH_DISTRIBUTION, profile.getExecutionStrategy());
        // preferredWorkerCount hint capped by the composed ceiling
        assertEquals(Math.min(7, profile.getEffectiveMaxConcurrency()), profile.getResolvedWorkerCount());
    }

    // CLAMP — task request above the global ceiling resolves to the
    // ceiling (§4.4 step 3 min-clamp + §6.6 clamp logging path)
    @Test
    public void testTaskRequestAboveGlobalCeilingIsClamped() {
        FakeConfiguration taskConfig = new FakeConfiguration();
        taskConfig.setConcurrency(concurrencyAspect(64, 0, 0));

        ExecutionModule global = executionModule(8, 2, 5000L, true);

        ProcessingResult<LxExecutionProfileInt> result = this.resolver.resolve(new FakeWorkload("wl-clamp", null), new FakeTask("task-clamp", taskConfig), global, null);

        assertTrue(result.getSuccess());

        LxExecutionProfileInt profile = result.getData();

        assertEquals(2, profile.getMaxParallelTasks());
        // composed ceiling: min(64, MAX, 8, 2, MAX, proc) = 2
        assertEquals(2, profile.getEffectiveMaxConcurrency());
        // resolved maxParallelTasks=2 > 1 -> parallel scheduling + batch
        // distribution strategy per the §4.6 selection rule
        assertEquals(TaskSchedulingMode.PARALLEL, profile.getEffectiveSchedulingMode());
        assertEquals(ExecutionStrategyType.BATCH_DISTRIBUTION, profile.getExecutionStrategy());
    }

    // COMPOSED FORMULA — perfConstraints.getMaxWorkerThreads() participates
    // in the min with 0 -> MAX_VALUE normalization
    @Test
    public void testComposedCeilingIncludesPerfConstraints() {
        FakePerfConstraints perf = new FakePerfConstraints();
        perf.setMaxWorkerThreads(1);
        perf.setMaxRealCores(0);
        perf.setReservedCores(0);
        perf.setDefaultWorkerPriority(0);

        ProcessingResult<LxExecutionProfileInt> result = this.resolver.resolve(new FakeWorkload("wl-perf", null), new FakeTask("task-perf", null), new ExecutionModule(), perf);

        assertTrue(result.getSuccess());
        assertEquals(1, result.getData().getEffectiveMaxConcurrency());
        assertEquals(1, result.getData().getResolvedWorkerCount());
    }

    // 0 -> MAX_VALUE normalization — unconstrained perf ceilings never
    // tighten the execution-only result
    @Test
    public void testZeroPerfCeilingsNormalizeToUnconstrained() {
        FakePerfConstraints perf = new FakePerfConstraints(); // all zeros

        ProcessingResult<LxExecutionProfileInt> constrained = this.resolver.resolve(new FakeWorkload("wl-p0", null), new FakeTask("task-p0", null), new ExecutionModule(), perf);
        ProcessingResult<LxExecutionProfileInt> sentinel = this.resolver.resolve(new FakeWorkload("wl-p0", null), new FakeTask("task-p0", null), new ExecutionModule(), null);

        assertTrue(constrained.getSuccess());
        assertTrue(sentinel.getSuccess());
        assertEquals(constrained.getData(), sentinel.getData());
    }

    // CYCLE CAP — global EXECUTION_MODULE_MAX_CYCLES >= 0 caps even the
    // unbounded -1 consumer request
    @Test
    public void testGlobalMaxCyclesCapsUnboundedRequest() {
        FakeConfiguration taskConfig = new FakeConfiguration();
        taskConfig.setCycle(cycleAspect(-1L, 0L, 0L, null));

        ExecutionModule capped = executionModule(8, 4, 5000L, true, 10L);
        ExecutionModule unlimited = executionModule(8, 4, 5000L, true, -1L);

        ProcessingResult<LxExecutionProfileInt> cappedResult = this.resolver.resolve(new FakeWorkload("wl-cyc", null), new FakeTask("task-cyc", taskConfig), capped, null);
        ProcessingResult<LxExecutionProfileInt> unlimitedResult = this.resolver.resolve(new FakeWorkload("wl-cyc", null), new FakeTask("task-cyc", taskConfig), unlimited, null);

        assertTrue(cappedResult.getSuccess());
        assertTrue(unlimitedResult.getSuccess());
        assertEquals(10L, cappedResult.getData().getMaxCycles());
        assertEquals(-1L, unlimitedResult.getData().getMaxCycles());
    }

    // GLOBAL OVERRIDE — EXECUTION_MODULE_CANCELLATION_ENABLED=false wins
    // unconditionally over a consumer-enabled request
    @Test
    public void testGlobalCancellationKillSwitchWins() {
        FakeConfiguration taskConfig = new FakeConfiguration();
        taskConfig.setCancellation(cancellationAspect(0L, true, 99999L));

        ExecutionModule cancellationDisabled = executionModule(8, 4, 5000L, false);
        ExecutionModule cancellationEnabled = executionModule(8, 4, 5000L, true);

        ProcessingResult<LxExecutionProfileInt> disabled = this.resolver.resolve(new FakeWorkload("wl-cancel", null), new FakeTask("task-cancel", taskConfig), cancellationDisabled, null);
        ProcessingResult<LxExecutionProfileInt> enabled = this.resolver.resolve(new FakeWorkload("wl-cancel", null), new FakeTask("task-cancel", taskConfig), cancellationEnabled, null);

        assertTrue(disabled.getSuccess());
        assertTrue(enabled.getSuccess());
        assertFalse(disabled.getData().isCancellationEnabled());
        assertTrue(enabled.getData().isCancellationEnabled());
        // shutdown timeout clamped to EXECUTION_MODULE_SHUTDOWN_DRAIN_MS=5000
        assertEquals(5000L, disabled.getData().getShutdownTimeoutMillis());
        assertEquals(5000L, enabled.getData().getShutdownTimeoutMillis());
    }

    // DATA SOURCE — a consumer-specified data aspect without a source is a
    // resolution error, never a silent fallback (§4.5)
    @Test
    public void testDataAspectWithoutSourceFails() {
        FakeConfiguration taskConfig = new FakeConfiguration();
        taskConfig.setData(dataAspect(DataStrategyType.COPY_PER_TASK, null, null, false, false, true));

        ProcessingResult<LxExecutionProfileInt> result = this.resolver.resolve(new FakeWorkload("wl-data", null), new FakeTask("task-data", taskConfig), new ExecutionModule(), null);

        assertFalse(result.getSuccess());
    }

    // STRATEGY REQUEST — §4.6: an explicit PARTITIONING request on a
    // partitioning-capable data strategy (SHARED_READ_ONLY) selects
    // PARTITIONING even though auto-selection would pick
    // BATCH_DISTRIBUTION (maxParallelTasks > 1)
    @Test
    public void testExplicitPartitioningRequestSelectsPartitioning() {
        FakeConfiguration taskConfig = new FakeConfiguration();
        taskConfig.setConcurrency(concurrencyAspect(4, 0, 0));
        taskConfig.setData(dataAspect(DataStrategyType.SHARED_READ_ONLY, "part-source", fakeSource(), false, false, true));
        taskConfig.setRequestedExecutionStrategy(ExecutionStrategyType.PARTITIONING);

        ProcessingResult<LxExecutionProfileInt> result = this.resolver.resolve(new FakeWorkload("wl-part", null), new FakeTask("task-part", taskConfig), new ExecutionModule(), null);

        assertTrue(result.getSuccess());
        assertEquals(ExecutionStrategyType.PARTITIONING, result.getData().getExecutionStrategy());
        // scheduling mode stays derived from maxParallelTasks — strategy
        // and scheduler are orthogonal dimensions
        assertEquals(TaskSchedulingMode.PARALLEL, result.getData().getEffectiveSchedulingMode());
    }

    // STRATEGY REQUEST FALLBACK — §4.6: an explicit PARTITIONING request
    // on an unsupported data strategy (RELOAD_PER_TASK) is downgraded by
    // the selector with a WARNING to the auto-selection result
    // (BATCH_DISTRIBUTION here since maxParallelTasks > 1)
    @Test
    public void testIncompatiblePartitioningRequestFallsBack() {
        FakeConfiguration taskConfig = new FakeConfiguration();
        taskConfig.setConcurrency(concurrencyAspect(4, 0, 0));
        taskConfig.setData(dataAspect(DataStrategyType.RELOAD_PER_TASK, "reload-source", fakeSource(), true, false, true));
        taskConfig.setRequestedExecutionStrategy(ExecutionStrategyType.PARTITIONING);

        ProcessingResult<LxExecutionProfileInt> result = this.resolver.resolve(new FakeWorkload("wl-part-fb", null), new FakeTask("task-part-fb", taskConfig), new ExecutionModule(), null);

        assertTrue(result.getSuccess());
        assertNotEquals(ExecutionStrategyType.PARTITIONING, result.getData().getExecutionStrategy());
        assertEquals(ExecutionStrategyType.BATCH_DISTRIBUTION, result.getData().getExecutionStrategy());
    }

    // VALIDATION ORDERING — workload -> task -> per-config; first failure
    // aborts with an error result
    @Test
    public void testValidationFailuresAbortResolution() {
        FakeWorkload badWorkload = new FakeWorkload("wl-bad", null);
        badWorkload.setValidateResult(ProcessingResult.error(LogStatus.ERROR, "workload invalid"));

        assertFalse(this.resolver.resolve(badWorkload, new FakeTask("t1", null), new ExecutionModule(), null).getSuccess());

        FakeTask badTask = new FakeTask("t2", null);
        badTask.setValidateResult(ProcessingResult.error(LogStatus.ERROR, "task invalid"));

        assertFalse(this.resolver.resolve(new FakeWorkload("wl-ok", null), badTask, new ExecutionModule(), null).getSuccess());

        FakeConfiguration badConfig = new FakeConfiguration();
        badConfig.setValidateResult(ProcessingResult.error(LogStatus.ERROR, "config invalid"));

        assertFalse(this.resolver.resolve(new FakeWorkload("wl-ok2", badConfig), new FakeTask("t3", null), new ExecutionModule(), null).getSuccess());
        assertFalse(this.resolver.resolve(new FakeWorkload("wl-ok3", null), new FakeTask("t4", badConfig), new ExecutionModule(), null).getSuccess());

        FakeConfiguration badAspectConfig = new FakeConfiguration();
        FakeAspect badAspect = concurrencyAspect(0, 0, 0);
        badAspect.setValidateResult(ProcessingResult.error(LogStatus.ERROR, "aspect invalid"));
        badAspectConfig.setConcurrency(badAspect);

        assertFalse(this.resolver.resolve(new FakeWorkload("wl-ok4", null), new FakeTask("t5", badAspectConfig), new ExecutionModule(), null).getSuccess());
    }

    // ARG VALIDATION — null workload/task rejected before any resolution
    @Test
    public void testNullArgsRejected() {
        assertFalse(this.resolver.resolve(null, new FakeTask("t", null), new ExecutionModule(), null).getSuccess());
        assertFalse(this.resolver.resolve(new FakeWorkload("wl", null), null, new ExecutionModule(), null).getSuccess());
    }

    // ADAPTIVE BATCH_SIZE (s10) — configured==0 (unbounded / DEFAULT
    // 0) takes the applied directive value verbatim
    @Test
    public void testAdaptiveBatchSizeAppliesWhenConfiguredUnbounded() {
        FakeAdaptiveRuntimeState adaptive = new FakeAdaptiveRuntimeState();
        adaptive.setBatchSizeItems(64);
        ModuleManager.getModuleRegistry().storeModule(LxAdaptiveRuntimeStateInt.class, adaptive);

        // no batch aspect anywhere -> configured batchSize resolves to
        // ExecutionDefaults.DEFAULT_BATCH_SIZE == 0 (unbounded)
        ProcessingResult<LxExecutionProfileInt> result = this.resolver.resolve(new FakeWorkload("wl-adp0", null), new FakeTask("task-adp0", null), new ExecutionModule(), null);

        assertTrue(result.getSuccess());
        assertEquals(64, result.getData().getBatchSize());
    }

    // ADAPTIVE BATCH_SIZE (s10) — min-clamp: a REDUCE directive below
    // the configured bound shrinks the profile; a RELAX directive above
    // it can never raise the configured bound
    @Test
    public void testAdaptiveBatchSizeMinClampsConfiguredBound() {
        FakeAdaptiveRuntimeState adaptive = new FakeAdaptiveRuntimeState();
        ModuleManager.getModuleRegistry().storeModule(LxAdaptiveRuntimeStateInt.class, adaptive);

        FakeConfiguration taskConfig = new FakeConfiguration();
        taskConfig.setBatch(batchAspect(100, 0, null, true));
        FakeTask task = new FakeTask("task-adp-min", taskConfig);
        FakeWorkload workload = new FakeWorkload("wl-adp-min", null);

        // REDUCE: directive 25 < configured 100 -> effective 25
        adaptive.setBatchSizeItems(25);
        ProcessingResult<LxExecutionProfileInt> reduced = this.resolver.resolve(workload, task, new ExecutionModule(), null);
        assertTrue(reduced.getSuccess());
        assertEquals(25, reduced.getData().getBatchSize());

        // RELAX: directive 500 > configured 100 -> effective stays 100
        adaptive.setBatchSizeItems(500);
        ProcessingResult<LxExecutionProfileInt> relaxed = this.resolver.resolve(workload, task, new ExecutionModule(), null);
        assertTrue(relaxed.getSuccess());
        assertEquals(100, relaxed.getData().getBatchSize());

        // directive equal to the configured bound -> unchanged
        adaptive.setBatchSizeItems(100);
        ProcessingResult<LxExecutionProfileInt> equal = this.resolver.resolve(workload, task, new ExecutionModule(), null);
        assertTrue(equal.getSuccess());
        assertEquals(100, equal.getData().getBatchSize());
    }

    // ADAPTIVE BATCH_SIZE (s10) — <=0 sentinel and absent module leave
    // the configured value untouched, including configured==0 staying 0
    @Test
    public void testAdaptiveBatchSizeSentinelAndAbsentModuleAreNoops() {
        FakeConfiguration taskConfig = new FakeConfiguration();
        taskConfig.setBatch(batchAspect(42, 0, null, true));
        FakeTask boundedTask = new FakeTask("task-adp-noop", taskConfig);
        FakeTask unboundedTask = new FakeTask("task-adp-noop0", null);
        FakeWorkload workload = new FakeWorkload("wl-adp-noop", null);

        // absent module entirely -> configured values stand
        ModuleManager.removeModule(LxAdaptiveRuntimeStateInt.class);
        assertEquals(42, this.resolver.resolve(workload, boundedTask, new ExecutionModule(), null).getData().getBatchSize());
        assertEquals(0, this.resolver.resolve(workload, unboundedTask, new ExecutionModule(), null).getData().getBatchSize());

        // <=0 sentinels -> configured values stand
        FakeAdaptiveRuntimeState adaptive = new FakeAdaptiveRuntimeState();
        ModuleManager.getModuleRegistry().storeModule(LxAdaptiveRuntimeStateInt.class, adaptive);

        adaptive.setBatchSizeItems(0);
        assertEquals(42, this.resolver.resolve(workload, boundedTask, new ExecutionModule(), null).getData().getBatchSize());
        assertEquals(0, this.resolver.resolve(workload, unboundedTask, new ExecutionModule(), null).getData().getBatchSize());

        adaptive.setBatchSizeItems(-7);
        assertEquals(42, this.resolver.resolve(workload, boundedTask, new ExecutionModule(), null).getData().getBatchSize());
        assertEquals(0, this.resolver.resolve(workload, unboundedTask, new ExecutionModule(), null).getData().getBatchSize());
    }

    // ADAPTIVE BATCH_SIZE (s10) — subsequent-resolutions-only: the
    // directive is read at resolution time, so a changed directive
    // affects the NEXT resolve while the already-issued profile keeps
    // its immutable value
    @Test
    public void testAdaptiveBatchSizeAffectsSubsequentResolutionsOnly() {
        FakeAdaptiveRuntimeState adaptive = new FakeAdaptiveRuntimeState();
        adaptive.setBatchSizeItems(10);
        ModuleManager.getModuleRegistry().storeModule(LxAdaptiveRuntimeStateInt.class, adaptive);

        FakeWorkload workload = new FakeWorkload("wl-adp-seq", null);
        FakeTask task = new FakeTask("task-adp-seq", null);

        LxExecutionProfileInt first = this.resolver.resolve(workload, task, new ExecutionModule(), null).getData();
        assertEquals(10, first.getBatchSize());

        adaptive.setBatchSizeItems(33);
        LxExecutionProfileInt second = this.resolver.resolve(workload, task, new ExecutionModule(), null).getData();

        assertEquals(33, second.getBatchSize());
        // the first profile is immutable — it still carries 10
        assertEquals(10, first.getBatchSize());
        assertNotEquals(first, second);
    }

    // ADAPTIVE BATCH_SIZE (s10) — fail-safe: a throwing state getter
    // degrades to unconstrained instead of failing the resolution
    @Test
    public void testAdaptiveBatchSizeGetterFailureIsFailSafe() {
        FakeAdaptiveRuntimeState adaptive = new FakeAdaptiveRuntimeState();
        adaptive.setThrowOnBatchSizeRead(true);
        ModuleManager.getModuleRegistry().storeModule(LxAdaptiveRuntimeStateInt.class, adaptive);

        FakeConfiguration taskConfig = new FakeConfiguration();
        taskConfig.setBatch(batchAspect(42, 0, null, true));

        ProcessingResult<LxExecutionProfileInt> result = this.resolver.resolve(new FakeWorkload("wl-adp-fail", null), new FakeTask("task-adp-fail", taskConfig), new ExecutionModule(), null);

        assertTrue(result.getSuccess());
        assertEquals(42, result.getData().getBatchSize());
    }

    // TOOLS — fixtures
    private static ExecutionModule executionModule(
        int maxConcurrency,
        int maxParallelTasksPerWorkload,
        long shutdownDrainMs,
        boolean cancellationEnabled
    ) {
        return executionModule(maxConcurrency, maxParallelTasksPerWorkload, shutdownDrainMs, cancellationEnabled, -1L);
    }

    private static ExecutionModule executionModule(
        int maxConcurrency,
        int maxParallelTasksPerWorkload,
        long shutdownDrainMs,
        boolean cancellationEnabled,
        long maxCycles
    ) {
        return new ExecutionModule(
            true,
            maxConcurrency,
            8,
            maxParallelTasksPerWorkload,
            maxCycles,
            1024,
            shutdownDrainMs,
            ExecutionFailurePolicy.FAIL_FAST.ordinal(),
            cancellationEnabled,
            250L,
            true,
            60000L
        );
    }

    private static FakeConfiguration configurationWithConcurrency(
        int maxParallelTasks
    ) {
        FakeConfiguration configuration = new FakeConfiguration();
        configuration.setConcurrency(concurrencyAspect(maxParallelTasks, 0, 0));
        return configuration;
    }

    private static FakeAspect concurrencyAspect(
        int maxParallelTasks,
        int maxParallelSubtasks,
        int preferredWorkerCount
    ) {
        FakeAspect aspect = new FakeAspect();
        aspect.setMaxParallelTasks(maxParallelTasks);
        aspect.setMaxParallelSubtasks(maxParallelSubtasks);
        aspect.setPreferredWorkerCount(preferredWorkerCount);
        return aspect;
    }

    private static FakeAspect batchAspect(
        int batchSize,
        int maxBatchesPerCycle,
        BatchDistributionMode distributionMode,
        boolean dynamicRebalance
    ) {
        FakeAspect aspect = new FakeAspect();
        aspect.setBatchSize(batchSize);
        aspect.setMaxBatchesPerCycle(maxBatchesPerCycle);
        aspect.setBatchDistributionMode(distributionMode);
        aspect.setDynamicRebalanceEnabled(dynamicRebalance);
        return aspect;
    }

    private static FakeAspect dataAspect(
        DataStrategyType strategy,
        String sourceId,
        LxDataSourceInt source,
        boolean reloadPerTask,
        boolean reloadPerCycle,
        boolean dataReusedAcrossTasks
    ) {
        FakeAspect aspect = new FakeAspect();
        aspect.setDataStrategy(strategy);
        aspect.setSourceId(sourceId);
        aspect.setSource(source);
        aspect.setReloadPerTask(reloadPerTask);
        aspect.setReloadPerCycle(reloadPerCycle);
        aspect.setDataReusedAcrossTasks(dataReusedAcrossTasks);
        return aspect;
    }

    private static FakeAspect cycleAspect(
        long maxCycles,
        long cycleIntervalMillis,
        long maxDurationMillis,
        LxCycleTerminationConditionInt terminationCondition
    ) {
        FakeAspect aspect = new FakeAspect();
        aspect.setMaxCycles(maxCycles);
        aspect.setCycleIntervalMillis(cycleIntervalMillis);
        aspect.setMaxDurationMillis(maxDurationMillis);
        aspect.setTerminationCondition(terminationCondition);
        return aspect;
    }

    private static FakeAspect cancellationAspect(
        long checkpointIntervalMillis,
        boolean cancellationEnabled,
        long shutdownTimeoutMillis
    ) {
        FakeAspect aspect = new FakeAspect();
        aspect.setCheckpointIntervalMillis(checkpointIntervalMillis);
        aspect.setCancellationEnabled(cancellationEnabled);
        aspect.setShutdownTimeoutMillis(shutdownTimeoutMillis);
        return aspect;
    }

    private static LxDataSourceInt fakeSource() {
        return new FakeDataSource();
    }

    // FAKE WORKLOAD / TASK
    private static class FakeWorkload implements LxWorkloadInt {

        private final String workloadId;
        private final LxWorkloadConfigurationInt configuration;
        private ProcessingResult<Boolean> validateResult;

        private FakeWorkload(
            String workloadId,
            LxWorkloadConfigurationInt configuration
        ) {
            this.workloadId = workloadId;
            this.configuration = configuration;
            this.validateResult = ProcessingResult.success(true);
        }

        private void setValidateResult(
            ProcessingResult<Boolean> validateResult
        ) {
            this.validateResult = validateResult;
        }

        @Override
        public String getWorkloadId() { return this.workloadId; }
        @Override
        public String getWorkloadName() { return this.workloadId; }
        @Override
        public ProcessingResult<List<LxTaskInt>> fetchTasks() {
            return ProcessingResult.success(new ArrayList<>());
        }
        @Override
        public LxWorkloadConfigurationInt getConfiguration() { return this.configuration; }
        @Override
        public ProcessingResult<Boolean> validate() { return this.validateResult; }
    }

    private static class FakeTask implements LxTaskInt {

        private final String taskId;
        private final LxTaskConfigurationInt configuration;
        private ProcessingResult<Boolean> validateResult;

        private FakeTask(
            String taskId,
            LxTaskConfigurationInt configuration
        ) {
            this.taskId = taskId;
            this.configuration = configuration;
            this.validateResult = ProcessingResult.success(true);
        }

        private void setValidateResult(
            ProcessingResult<Boolean> validateResult
        ) {
            this.validateResult = validateResult;
        }

        @Override
        public String getTaskId() { return this.taskId; }
        @Override
        public LxTaskConfigurationInt getConfiguration() { return this.configuration; }
        @Override
        public ProcessingResult<Boolean> validate() { return this.validateResult; }
    }

    // FAKE CONFIGURATION — implements both level marker interfaces so one
    // fixture class serves workload and task slots; aspect slots are
    // nullable (null = level does not specify that aspect)
    private static class FakeConfiguration implements LxWorkloadConfigurationInt, LxTaskConfigurationInt {

        private LxBatchConfigurationInt batch;
        private LxConcurrencyConfigurationInt concurrency;
        private LxDataConfigurationInt data;
        private LxCycleConfigurationInt cycle;
        private LxResourceConfigurationInt resource;
        private LxCancellationConfigurationInt cancellation;
        private ExecutionStrategyType requestedExecutionStrategy;
        private ProcessingResult<Boolean> validateResult;

        private FakeConfiguration() {
            this.validateResult = ProcessingResult.success(true);
        }

        private void setBatch(LxBatchConfigurationInt batch) { this.batch = batch; }
        private void setConcurrency(LxConcurrencyConfigurationInt concurrency) { this.concurrency = concurrency; }
        private void setData(LxDataConfigurationInt data) { this.data = data; }
        private void setCycle(LxCycleConfigurationInt cycle) { this.cycle = cycle; }
        private void setResource(LxResourceConfigurationInt resource) { this.resource = resource; }
        private void setCancellation(LxCancellationConfigurationInt cancellation) { this.cancellation = cancellation; }
        private void setRequestedExecutionStrategy(ExecutionStrategyType requestedExecutionStrategy) { this.requestedExecutionStrategy = requestedExecutionStrategy; }
        private void setValidateResult(ProcessingResult<Boolean> validateResult) { this.validateResult = validateResult; }

        @Override
        public LxBatchConfigurationInt getBatch() { return this.batch; }
        @Override
        public LxConcurrencyConfigurationInt getConcurrency() { return this.concurrency; }
        @Override
        public LxDataConfigurationInt getData() { return this.data; }
        @Override
        public LxCycleConfigurationInt getCycle() { return this.cycle; }
        @Override
        public LxResourceConfigurationInt getResource() { return this.resource; }
        @Override
        public LxCancellationConfigurationInt getCancellation() { return this.cancellation; }
        @Override
        public ExecutionStrategyType getRequestedExecutionStrategy() { return this.requestedExecutionStrategy; }
        @Override
        public ProcessingResult<Boolean> validate() { return this.validateResult; }
    }

    // FAKE ASPECT — one fixture implementing all six aspect interfaces;
    // tests place a fresh instance into exactly one aspect slot, so the
    // shared validate() and the union of getters cover every key
    private static class FakeAspect implements LxBatchConfigurationInt, LxConcurrencyConfigurationInt, LxDataConfigurationInt, LxCycleConfigurationInt, LxResourceConfigurationInt, LxCancellationConfigurationInt {

        private int batchSize;
        private int maxBatchesPerCycle;
        private BatchDistributionMode batchDistributionMode;
        private boolean dynamicRebalanceEnabled;
        private int maxParallelTasks;
        private int maxParallelSubtasks;
        private int preferredWorkerCount;
        private DataStrategyType dataStrategy;
        private String sourceId;
        private LxDataSourceInt source;
        private boolean reloadPerTask;
        private boolean reloadPerCycle;
        private boolean dataReusedAcrossTasks;
        private long maxCycles;
        private long cycleIntervalMillis;
        private long maxDurationMillis;
        private LxCycleTerminationConditionInt terminationCondition;
        private int maxHeapPercent;
        private long maxDirectMemoryMb;
        private double cpuShare;
        private boolean gcPressureAdaptive;
        private long checkpointIntervalMillis;
        private boolean cancellationEnabled;
        private long shutdownTimeoutMillis;
        private ProcessingResult<Boolean> validateResult;

        private FakeAspect() {
            this.validateResult = ProcessingResult.success(true);
        }

        private void setBatchSize(int batchSize) { this.batchSize = batchSize; }
        private void setMaxBatchesPerCycle(int maxBatchesPerCycle) { this.maxBatchesPerCycle = maxBatchesPerCycle; }
        private void setBatchDistributionMode(BatchDistributionMode batchDistributionMode) { this.batchDistributionMode = batchDistributionMode; }
        private void setDynamicRebalanceEnabled(boolean dynamicRebalanceEnabled) { this.dynamicRebalanceEnabled = dynamicRebalanceEnabled; }
        private void setMaxParallelTasks(int maxParallelTasks) { this.maxParallelTasks = maxParallelTasks; }
        private void setMaxParallelSubtasks(int maxParallelSubtasks) { this.maxParallelSubtasks = maxParallelSubtasks; }
        private void setPreferredWorkerCount(int preferredWorkerCount) { this.preferredWorkerCount = preferredWorkerCount; }
        private void setDataStrategy(DataStrategyType dataStrategy) { this.dataStrategy = dataStrategy; }
        private void setSourceId(String sourceId) { this.sourceId = sourceId; }
        private void setSource(LxDataSourceInt source) { this.source = source; }
        private void setReloadPerTask(boolean reloadPerTask) { this.reloadPerTask = reloadPerTask; }
        private void setReloadPerCycle(boolean reloadPerCycle) { this.reloadPerCycle = reloadPerCycle; }
        private void setDataReusedAcrossTasks(boolean dataReusedAcrossTasks) { this.dataReusedAcrossTasks = dataReusedAcrossTasks; }
        private void setMaxCycles(long maxCycles) { this.maxCycles = maxCycles; }
        private void setCycleIntervalMillis(long cycleIntervalMillis) { this.cycleIntervalMillis = cycleIntervalMillis; }
        private void setMaxDurationMillis(long maxDurationMillis) { this.maxDurationMillis = maxDurationMillis; }
        private void setTerminationCondition(LxCycleTerminationConditionInt terminationCondition) { this.terminationCondition = terminationCondition; }
        private void setMaxHeapPercent(int maxHeapPercent) { this.maxHeapPercent = maxHeapPercent; }
        private void setMaxDirectMemoryMb(long maxDirectMemoryMb) { this.maxDirectMemoryMb = maxDirectMemoryMb; }
        private void setCpuShare(double cpuShare) { this.cpuShare = cpuShare; }
        private void setGcPressureAdaptive(boolean gcPressureAdaptive) { this.gcPressureAdaptive = gcPressureAdaptive; }
        private void setCheckpointIntervalMillis(long checkpointIntervalMillis) { this.checkpointIntervalMillis = checkpointIntervalMillis; }
        private void setCancellationEnabled(boolean cancellationEnabled) { this.cancellationEnabled = cancellationEnabled; }
        private void setShutdownTimeoutMillis(long shutdownTimeoutMillis) { this.shutdownTimeoutMillis = shutdownTimeoutMillis; }
        private void setValidateResult(ProcessingResult<Boolean> validateResult) { this.validateResult = validateResult; }

        @Override
        public int getBatchSize() { return this.batchSize; }
        @Override
        public int getMaxBatchesPerCycle() { return this.maxBatchesPerCycle; }
        @Override
        public BatchDistributionMode getBatchDistributionMode() { return this.batchDistributionMode; }
        @Override
        public boolean isDynamicRebalanceEnabled() { return this.dynamicRebalanceEnabled; }
        @Override
        public int getMaxParallelTasks() { return this.maxParallelTasks; }
        @Override
        public int getMaxParallelSubtasks() { return this.maxParallelSubtasks; }
        @Override
        public int getPreferredWorkerCount() { return this.preferredWorkerCount; }
        @Override
        public DataStrategyType getDataStrategy() { return this.dataStrategy; }
        @Override
        public String getSourceId() { return this.sourceId; }
        @Override
        public LxDataSourceInt getSource() { return this.source; }
        @Override
        public boolean isReloadPerTask() { return this.reloadPerTask; }
        @Override
        public boolean isReloadPerCycle() { return this.reloadPerCycle; }
        @Override
        public boolean isDataReusedAcrossTasks() { return this.dataReusedAcrossTasks; }
        @Override
        public long getMaxCycles() { return this.maxCycles; }
        @Override
        public long getCycleIntervalMillis() { return this.cycleIntervalMillis; }
        @Override
        public long getMaxDurationMillis() { return this.maxDurationMillis; }
        @Override
        public LxCycleTerminationConditionInt getTerminationCondition() { return this.terminationCondition; }
        @Override
        public int getMaxHeapPercent() { return this.maxHeapPercent; }
        @Override
        public long getMaxDirectMemoryMb() { return this.maxDirectMemoryMb; }
        @Override
        public double getCpuShare() { return this.cpuShare; }
        @Override
        public boolean isGcPressureAdaptive() { return this.gcPressureAdaptive; }
        @Override
        public long getCheckpointIntervalMillis() { return this.checkpointIntervalMillis; }
        @Override
        public boolean isCancellationEnabled() { return this.cancellationEnabled; }
        @Override
        public long getShutdownTimeoutMillis() { return this.shutdownTimeoutMillis; }
        @Override
        public ProcessingResult<Boolean> validate() { return this.validateResult; }
    }

    // FAKE PERF CONSTRAINTS — explicit-param contract double; all zeros =
    // unconstrained per LxPerformanceConstraintsInt
    private static class FakePerfConstraints implements LxPerformanceConstraintsInt {

        private int maxWorkerThreads;
        private int maxRealCores;
        private int reservedCores;
        private int defaultWorkerPriority;

        private void setMaxWorkerThreads(int maxWorkerThreads) { this.maxWorkerThreads = maxWorkerThreads; }
        private void setMaxRealCores(int maxRealCores) { this.maxRealCores = maxRealCores; }
        private void setReservedCores(int reservedCores) { this.reservedCores = reservedCores; }
        private void setDefaultWorkerPriority(int defaultWorkerPriority) { this.defaultWorkerPriority = defaultWorkerPriority; }

        @Override
        public int getMaxWorkerThreads() { return this.maxWorkerThreads; }
        @Override
        public int getMaxRealCores() { return this.maxRealCores; }
        @Override
        public int getReservedCores() { return this.reservedCores; }
        @Override
        public int getDefaultWorkerPriority() { return this.defaultWorkerPriority; }
    }

    // FAKE ADAPTIVE RUNTIME STATE — only getBatchSizeItems is meaningful;
    // every other getter returns the unconstrained sentinel; the throw
    // flag exercises the resolver's fail-safe lookup path
    private static class FakeAdaptiveRuntimeState implements LxAdaptiveRuntimeStateInt {

        private volatile int batchSizeItems;
        private volatile boolean throwOnBatchSizeRead;

        private void setBatchSizeItems(int batchSizeItems) { this.batchSizeItems = batchSizeItems; }
        private void setThrowOnBatchSizeRead(boolean throwOnBatchSizeRead) { this.throwOnBatchSizeRead = throwOnBatchSizeRead; }

        @Override
        public int getConcurrencyCeiling() { return 0; }
        @Override
        public int getWorkerPriorityLevel() { return 0; }
        @Override
        public int getSchedulingDelayMillis() { return 0; }
        @Override
        public int getMemoryThresholdHeapPercent() { return 0; }
        @Override
        public int getBatchSizeItems() {
            if (this.throwOnBatchSizeRead)
                throw new IllegalStateException("simulated consumer getter failure");
            return this.batchSizeItems;
        }
        @Override
        public long getAppliedDirectiveVersion() { return 0L; }
    }

    // FAKE DATA SOURCE — opaque consumer dataset
    private static class FakeDataSource implements LxDataSourceInt {

        @Override
        public String getSourceId() { return "fake-source"; }
        @Override
        public ProcessingResult<Object> load() { return ProcessingResult.success(new Object()); }
        @Override
        public ProcessingResult<Object> copyData(Object source) { return ProcessingResult.success(source); }
        @Override
        public ProcessingResult<Object> reload() { return ProcessingResult.success(new Object()); }
        @Override
        public ProcessingResult<Boolean> validateSource(Object data) { return ProcessingResult.success(true); }
    }
}
