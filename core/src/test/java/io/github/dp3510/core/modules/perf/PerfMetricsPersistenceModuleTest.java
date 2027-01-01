package io.github.dp3510.core.modules.perf;
// java
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
// own
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.builders.variables.modules.PerformanceTuningModuleBuilder;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.performance.LxMemoryManagementInt;
import io.github.dp3510.core.interfaces.performance.LxPerfMetricsInt;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.PerformanceTuningModule;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class PerfMetricsPersistenceModuleTest {

    // SUPPORT
    @TempDir
    Path tempDir;

    private PerformanceTuningModule originalTuningModule;
    private DebuggingModule originalDebuggingModule;
    private FileLoggingModule originalFileLoggingModule;
    private FileLoggingControllerModule originalFileLoggingController;
    private LxPerfMetricsInt originalPerfMetrics;
    private LxMemoryManagementInt originalMemoryManagement;

    private FileLoggingControllerModule fileLoggingController;

    @BeforeEach
    public void backupRuntimeState() {
        this.originalTuningModule = ModuleManager.getPerformanceTuningModule();
        this.originalDebuggingModule = ModuleManager.getDebuggingModule();
        this.originalFileLoggingModule = ModuleManager.getFileLoggingModule();
        this.originalFileLoggingController = ModuleManager.getFileLoggingControllerModule();
        this.originalPerfMetrics = ModuleManager.getModule(LxPerfMetricsInt.class);
        this.originalMemoryManagement = ModuleManager.getModule(LxMemoryManagementInt.class);
    }

    @AfterEach
    public void restoreRuntimeState() {
        if (this.fileLoggingController != null) {
            try {
                this.fileLoggingController.stop();
            }
            catch (Exception ignored) {

            }

            this.fileLoggingController = null;
        }

        restoreTyped(LxPerfMetricsInt.class, this.originalPerfMetrics);
        restoreTyped(LxMemoryManagementInt.class, this.originalMemoryManagement);

        ModuleManager.setPerformanceTuningModule(this.originalTuningModule);
        ModuleManager.setDebuggingModule(this.originalDebuggingModule);
        ModuleManager.setFileLoggingModule(this.originalFileLoggingModule);
        ModuleManager.setFileLoggingControllerModule(this.originalFileLoggingController);
        LogOutputModule.getInstance().resetSink();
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

    private PerformanceTuningModule buildTuningModule(
        Map<String, String> overrides
    ) {
        return new PerformanceTuningModuleBuilder(VariablesModule.of(overrides)).build().getData();
    }

    private PerformanceTuningModule buildPersistenceTuning(
        boolean fileLogEnabled
    ) {
        Map<String, String> values = new HashMap<>();
        values.put("PERF_WORKLOAD_METRICS_ENABLED", "true");
        values.put("PERF_MONITOR_INTERVAL_MS", "60000");
        values.put("PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED", String.valueOf(fileLogEnabled));
        values.put("PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS", "50");

        return buildTuningModule(values);
    }

    private void startFileLogging() {
        FileLoggingModule fileLoggingModule = new FileLoggingModule(
            true,
            this.tempDir.toString(),
            FileLoggingModule.MODE_ALL_IN_ONE,
            "core.log",
            true,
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

        this.fileLoggingController = new FileLoggingControllerModule(fileLoggingModule);
        assertTrue(this.fileLoggingController.start().getSuccess());
        ModuleManager.setFileLoggingControllerModule(this.fileLoggingController);
    }

    private void recordTaskSeries(
        PerfMetricsRegistryModule registry
    ) {
        registry.recordTaskLifecycle("wl-a/task-1", "started", null);
        registry.recordElements("wl-a/task-1", 2048L);
        registry.recordWorkerAllocation("wl-a/task-1", 4, 2);
        registry.recordTaskLifecycle("wl-a/task-1", "finished", "completed");
        registry.recordTaskLifecycle("wl-a", "started", null);
        registry.recordElements("wl-a", 4096L);
        registry.recordTaskLifecycle("wl-a", "finished", "completed");
    }

    private String readFile(
        Path path
    ) throws Exception {
        if (!Files.exists(path))
            return "";

        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    // TESTS
    @Test
    public void testFlushWritesSampleAndWorkloadLinesToFileSessionAndConsole() throws Exception {
        PerformanceTuningModule tuningModule = buildPersistenceTuning(true);
        ModuleManager.setPerformanceTuningModule(tuningModule);
        ModuleManager.setDebuggingModule(TestSupport.allOutputEnabledModule());
        startFileLogging();

        StringBuilder captured = new StringBuilder();
        TestSupport.installCaptureSink(captured);

        // a real memory engine so the per-workload allocMB field resolves
        // to a real scope reading instead of -1
        MemoryManagerModule memoryManager = new MemoryManagerModule(tuningModule);
        ModuleManager.getModuleRegistry().storeModule(LxMemoryManagementInt.class, memoryManager);
        memoryManager.beginScope("wl-a/task-1", Thread.currentThread().threadId());
        byte[] allocationProbe = new byte[2_000_000];
        memoryManager.endScope("wl-a/task-1");
        memoryManager.beginScope("wl-a", Thread.currentThread().threadId());
        memoryManager.endScope("wl-a");
        assertNotNull(allocationProbe);

        PerfMetricsRegistryModule registry = new PerfMetricsRegistryModule(tuningModule);
        assertTrue(registry.start().getSuccess());

        recordTaskSeries(registry);

        // guarantee one completed PerfSample exists — the scheduler's
        // initial tick is asynchronous and may not have landed yet
        registry.sampleTick();

        ProcessingResult<Boolean> flushResult = registry.fetchPersistence().flushNow(registry);
        assertTrue(flushResult.getSuccess());
        assertTrue(flushResult.getData());

        // workload scope close must NOT produce a task perf record (no
        // '/' in the scope key)
        assertTrue(registry.closeScope("wl-a").getSuccess());
        // task scope close emits the aggregated scope-summary into
        // tasks/task-1.perf.log through the LOG-04 registry
        assertTrue(registry.closeScope("wl-a/task-1").getSuccess());

        ProcessingResult<Long> allocatedResult = memoryManager.fetchScopeAllocatedBytes("wl-a/task-1");
        assertTrue(allocatedResult.getSuccess());
        assertTrue(allocatedResult.getData() >= 0L);
        assertFalse(memoryManager.fetchScopeAllocatedBytes("missing-scope").getSuccess());

        registry.stop();
        this.fileLoggingController.stop();

        Path runDirectory = this.fileLoggingController.getRunDirectory();
        String coreLog = readFile(runDirectory.resolve("core.log"));
        String sessionLog = readFile(runDirectory.resolve("terminal-session.log"));
        String taskPerfLog = readFile(runDirectory.resolve("tasks").resolve("task-1.perf.log"));

        // session-level sample line + per-workload summary lines landed
        // in the file sink (INFO level mode enabled) and the console
        // capture sink
        assertTrue(coreLog.contains("[perf-metrics]"), "core.log misses the perf sample line.\n" + coreLog);
        assertTrue(coreLog.contains("processRssMB="), "perf sample line misses the process RSS field.\n" + coreLog);
        assertTrue(coreLog.contains("[perf-workload]"), "core.log misses the workload summary line.\n" + coreLog);
        assertTrue(coreLog.contains("scope=wl-a/task-1"), "workload line misses the scope key.\n" + coreLog);
        assertTrue(coreLog.contains("tasks=1"), "workload line misses the tasks counter.\n" + coreLog);
        assertTrue(coreLog.contains("elements=2048"), "workload line misses the elements counter.\n" + coreLog);
        assertTrue(coreLog.contains("avgTaskMs="), "workload line misses the average task duration.\n" + coreLog);
        assertTrue(coreLog.contains("allocMB="), "workload line misses the allocation MB field.\n" + coreLog);
        assertFalse(coreLog.contains("allocMB=-1"), "allocMB must resolve through the memory scope registry.\n" + coreLog);
        assertTrue(sessionLog.contains("[perf-metrics]"), "terminal session misses the perf sample entry.\n" + sessionLog);
        assertTrue(sessionLog.contains("[perf-workload]"), "terminal session misses the workload entry.\n" + sessionLog);
        assertTrue(TestSupport.fetchCapturedText(captured).contains("[perf-workload]"), "console capture misses the workload line.");

        // per-task aggregated record landed under tasks/<slug>.perf.log
        // via the LOG-04 registry — and the workload-scope close wrote
        // no sibling perf file
        assertTrue(taskPerfLog.contains("event=scope-summary"), "task perf log misses the scope summary.\n" + taskPerfLog);
        assertTrue(taskPerfLog.contains("scope=wl-a/task-1"), "scope summary misses the scope key.\n" + taskPerfLog);
        assertTrue(taskPerfLog.contains("tasks=1"), "scope summary misses the tasks counter.\n" + taskPerfLog);
        assertTrue(taskPerfLog.contains("elements=2048"), "scope summary misses the elements counter.\n" + taskPerfLog);
        assertTrue(taskPerfLog.contains("durationAvgNanos="), "scope summary misses the average duration.\n" + taskPerfLog);
        assertTrue(taskPerfLog.contains("allocBytes="), "scope summary misses the allocation bytes.\n" + taskPerfLog);
        assertFalse(Files.exists(runDirectory.resolve("tasks").resolve("wl-a.perf.log")), "a workload-scope close must not create a task perf file.");
    }

    @Test
    public void testThrottleSkipsFlushInsideIntervalAndFiresAfter() throws Exception {
        PerformanceTuningModule tuningModule = buildPersistenceTuning(true);
        ModuleManager.setPerformanceTuningModule(tuningModule);
        ModuleManager.setDebuggingModule(TestSupport.allOutputEnabledModule());
        startFileLogging();

        StringBuilder captured = new StringBuilder();
        TestSupport.installCaptureSink(captured);

        PerfMetricsRegistryModule registry = new PerfMetricsRegistryModule(tuningModule);
        assertTrue(registry.start().getSuccess());

        recordTaskSeries(registry);

        PerfMetricsPersistenceModule persistence = registry.fetchPersistence();

        // let the scheduler's initial delay-0 tick settle so it cannot
        // race the throttle assertions below
        Thread.sleep(150L);

        // first flush writes; an immediate second flushIfDue inside the
        // 50 ms interval must be throttled away
        assertTrue(persistence.flushNow(registry).getData());
        int linesAfterFirstFlush = TestSupport.countOccurrences(TestSupport.fetchCapturedText(captured), "[perf-workload]");
        assertTrue(linesAfterFirstFlush >= 2, "expected workload lines for both scopes, got [" + linesAfterFirstFlush + "]");

        persistence.flushIfDue(registry);
        assertEquals(linesAfterFirstFlush, TestSupport.countOccurrences(TestSupport.fetchCapturedText(captured), "[perf-workload]"), "flushIfDue inside the interval must not write.");

        Thread.sleep(60L);
        persistence.flushIfDue(registry);
        assertTrue(TestSupport.countOccurrences(TestSupport.fetchCapturedText(captured), "[perf-workload]") > linesAfterFirstFlush, "flushIfDue after the interval must write again.");

        registry.stop();
    }

    @Test
    public void testDisabledFileLogConfigProducesZeroWrites() throws Exception {
        PerformanceTuningModule tuningModule = buildPersistenceTuning(false);
        ModuleManager.setPerformanceTuningModule(tuningModule);
        ModuleManager.setDebuggingModule(TestSupport.allOutputEnabledModule());
        startFileLogging();

        StringBuilder captured = new StringBuilder();
        TestSupport.installCaptureSink(captured);

        PerfMetricsRegistryModule registry = new PerfMetricsRegistryModule(tuningModule);
        assertTrue(registry.start().getSuccess());

        recordTaskSeries(registry);

        PerfMetricsPersistenceModule persistence = registry.fetchPersistence();

        // let the scheduler's initial delay-0 tick settle before driving
        // the disabled-path assertions manually
        Thread.sleep(150L);

        ProcessingResult<Boolean> flushResult = persistence.flushNow(registry);
        assertTrue(flushResult.getSuccess());
        assertFalse(flushResult.getData(), "disabled file logging must report a skipped flush.");

        // scope close is gated by the same flag — no perf.log record
        assertTrue(registry.closeScope("wl-a/task-1").getSuccess());

        // let any stray sampler tick settle, then drive one manual tick
        registry.sampleTick();
        persistence.flushIfDue(registry);

        registry.stop();
        this.fileLoggingController.stop();

        Path runDirectory = this.fileLoggingController.getRunDirectory();
        String coreLog = readFile(runDirectory.resolve("core.log"));
        String sessionLog = readFile(runDirectory.resolve("terminal-session.log"));
        String capturedText = TestSupport.fetchCapturedText(captured);

        assertFalse(coreLog.contains("[perf-metrics]"), "disabled config wrote a sample line to core.log.\n" + coreLog);
        assertFalse(coreLog.contains("[perf-workload]"), "disabled config wrote a workload line to core.log.\n" + coreLog);
        assertFalse(sessionLog.contains("[perf-metrics]"), "disabled config wrote a session entry.\n" + sessionLog);
        assertFalse(sessionLog.contains("[perf-workload]"), "disabled config wrote a workload session entry.\n" + sessionLog);
        assertFalse(capturedText.contains("[perf-workload]"), "disabled config wrote a workload line to the console.");
        assertFalse(Files.exists(runDirectory.resolve("tasks").resolve("task-1.perf.log")), "disabled config wrote a task perf record.");
    }

    @Test
    public void testFlushNowDegradesWhenRegistryInactiveOrNull() {
        PerformanceTuningModule tuningModule = buildPersistenceTuning(true);
        PerfMetricsPersistenceModule persistence = new PerfMetricsPersistenceModule(tuningModule);
        assertTrue(persistence.start().getSuccess());

        PerfMetricsRegistryModule inactiveRegistry = new PerfMetricsRegistryModule(tuningModule);

        assertFalse(persistence.flushNow(inactiveRegistry).getData(), "an inactive registry must skip the flush.");
        assertFalse(persistence.flushNow(null).getData(), "a null registry must skip the flush.");

        assertTrue(persistence.stop().getSuccess());
        assertFalse(persistence.isActive());
    }
}
