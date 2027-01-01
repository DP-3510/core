package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.TestSupport;
// sdk
// own
import io.github.dp3510.core.interfaces.performance.LxAdaptivePolicyInt;
import io.github.dp3510.core.interfaces.performance.LxGcMonitoringInt;
import io.github.dp3510.core.interfaces.performance.LxMemoryManagementInt;
import io.github.dp3510.core.interfaces.performance.LxPerfMetricsInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceMonitorInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.modules.perf.PerfMetricsRegistryModule;
import io.github.dp3510.core.modules.perf.models.AdaptiveDirective;
import io.github.dp3510.core.modules.perf.models.AdaptiveDirectiveTarget;
import io.github.dp3510.core.modules.perf.models.BufferPoolSample;
import io.github.dp3510.core.modules.perf.models.CleanupPoint;
import io.github.dp3510.core.modules.perf.models.GcPauseKind;
import io.github.dp3510.core.modules.perf.models.GcRequestContext;
import io.github.dp3510.core.modules.perf.models.GcRequestDecision;
import io.github.dp3510.core.modules.perf.models.GcStatsSnapshot;
import io.github.dp3510.core.modules.perf.models.MemoryPoolSample;
import io.github.dp3510.core.modules.perf.models.MemoryPressureState;
import io.github.dp3510.core.modules.perf.models.MemorySample;
import io.github.dp3510.core.modules.perf.models.PerfSample;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.tools.ConsoleControllerModule;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class PerfStatsCommandTest {

    private final TerminalModule originalTerminal = ModuleManager.fetchTerminal();
    private final LxPerformanceMonitorInt originalPerformanceMonitor = ModuleManager.getPerformanceMonitor();
    private final LxPerfMetricsInt originalPerfMetrics = ModuleManager.getModule(LxPerfMetricsInt.class);
    private final LxMemoryManagementInt originalMemoryManagement = ModuleManager.getModule(LxMemoryManagementInt.class);
    private final LxGcMonitoringInt originalGcMonitoring = ModuleManager.getModule(LxGcMonitoringInt.class);
    private final LxAdaptivePolicyInt originalAdaptivePolicy = ModuleManager.getModule(LxAdaptivePolicyInt.class);
    private final TerminalConfigurationsModule originalTerminalConfigurations =
        ModuleManager.getModule(TerminalConfigurationsModule.class);

    private PerfMetricsRegistryModule startedRegistry;

    @AfterEach
    public void restoreRuntimeState() {
        // never leak a live monitor scheduler or the static metrics lease
        LxPerformanceMonitorInt performanceMonitor = ModuleManager.getPerformanceMonitor();
        if (performanceMonitor != null && performanceMonitor.isActive())
            performanceMonitor.stop();

        if (performanceMonitor != null) {
            ConsoleControllerModule cleanupController = new ConsoleControllerModule(
                new PrintStream(new ByteArrayOutputStream()),
                new PrintStream(new ByteArrayOutputStream()),
                new ByteArrayInputStream(new byte[0])
            );
            cleanupController.releaseMetricsLease(performanceMonitor);
        }

        // never leak a live registry sampler thread
        if (this.startedRegistry != null) {
            this.startedRegistry.stop();
            this.startedRegistry = null;
        }

        ModuleManager.setPerformanceMonitor(this.originalPerformanceMonitor);
        if (this.originalTerminal != null)
            ModuleManager.setTerminal(this.originalTerminal);
        else
            TestSupport.uninstallFixedRootModule(TerminalModule.class, ModuleManagerModule.TERMINAL_KEY);
        restoreTyped(LxPerfMetricsInt.class, this.originalPerfMetrics);
        restoreTyped(LxMemoryManagementInt.class, this.originalMemoryManagement);
        restoreTyped(LxGcMonitoringInt.class, this.originalGcMonitoring);
        restoreTyped(LxAdaptivePolicyInt.class, this.originalAdaptivePolicy);
        restoreModule(TerminalConfigurationsModule.class, this.originalTerminalConfigurations);
    }

    private <T> void restoreModule(
        Class<T> type,
        T module
    ) {
        // typed addModule is putIfAbsent and typed replaceModule is
        // update-only, so a faithful restore is remove-then-add
        ModuleManager.removeModule(type);

        if (module != null)
            ModuleManager.addModule(type, module);
    }

    private <T> void installModule(
        Class<T> type,
        T module
    ) {
        ModuleManager.removeModule(type);

        if (module != null)
            ModuleManager.addModule(type, module);
    }

    // the expected decorated header for a section/table title — the
    // layer overload styles the title through LayerOutput.applyStyle,
    // which stays honest under any TERMINAL_OUTPUT_* config (plain
    // text when styling is disabled)
    private String styledHeader(
        String title
    ) {
        return "=== " + LayerOutput.applyStyle(
            LayerOutput.resolveCommand(new PerfStatsCommand()), title);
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

    // SUPPORT
    private String runWithCapturedOutput(
        Runnable commandRun
    ) {
        PrintStream realOut = System.out;
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();

        try {
            System.setOut(new PrintStream(outputCapture));
            commandRun.run();
        }
        finally {
            System.setOut(realOut);
        }

        return outputCapture.toString(StandardCharsets.UTF_8);
    }

    // TESTS
    @Test
    public void testCommandContractDeclaresNonInteractiveDocs() {
        PerfStatsCommand command = new PerfStatsCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("toggles the live performance metrics row.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Status", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    @Test
    public void testPrintStatsSectionRunsWithoutExceptionAndPrintsMetrics() {
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new PerfStatsCommand().printStatsSection();
            }
        });

        assertTrue(output.contains(styledHeader("Performance")));
        assertTrue(output.contains("HEAP_USED_BYTES"));
        assertTrue(output.contains("GC_COLLECTION_COUNT"));
        assertTrue(output.contains("THREAD_COUNT"));
        assertTrue(output.contains("UPTIME_MS"));
        assertTrue(output.contains("AVAILABLE_PROCESSORS"));
        assertTrue(output.contains("PROCESS_RSS_BYTES"));

        // s6 — the effective PERF_* tuning dump (absent module -> defaults)
        assertTrue(output.contains(styledHeader("Performance tuning (effective)")));
        assertTrue(output.contains("PERF_MODULE_ARE_SET"));
        assertTrue(output.contains("PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS"));
        assertTrue(output.contains("PERF_HEAP_CRITICAL_PERCENT"));
    }

    @Test
    public void testProcessingFallsBackToOneShotSectionWithoutTerminal() {
        TestSupport.uninstallFixedRootModule(TerminalModule.class, ModuleManagerModule.TERMINAL_KEY);
        ModuleManager.setPerformanceMonitor(null);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new PerfStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // without an interactive console the command prints the one-shot
        // section and never starts the live monitor
        assertTrue(output.contains(styledHeader("Performance")));

        LxPerformanceMonitorInt performanceMonitor = ModuleManager.getPerformanceMonitor();
        assertTrue(performanceMonitor == null || !performanceMonitor.isActive());
    }

    @Test
    public void testProcessingFallsBackWhenConsoleStreamsAreNotInstalled() {
        ModuleManager.setTerminal(new TerminalModule(true));
        ModuleManager.setPerformanceMonitor(null);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new PerfStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains(styledHeader("Performance")));

        LxPerformanceMonitorInt performanceMonitor = ModuleManager.getPerformanceMonitor();
        assertTrue(performanceMonitor == null || !performanceMonitor.isActive());
    }

    @Test
    public void testProcessingTogglesMonitorWhenInteractiveConsoleIsInstalled() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        ConsoleControllerModule consoleController = new ConsoleControllerModule(
            new PrintStream(outputCapture),
            new PrintStream(new ByteArrayOutputStream()),
            new ByteArrayInputStream(new byte[0])
        );
        TestSupport.markConsoleStreamsInstalled(consoleController);

        TerminalModule terminal = new TerminalModule(true);
        TestSupport.installConsoleController(terminal, consoleController);
        ModuleManager.setTerminal(terminal);
        ModuleManager.setPerformanceMonitor(null);

        // first invocation enables the live metrics row
        new PerfStatsCommand().processing(TerminalCommandInvocation.EMPTY);

        LxPerformanceMonitorInt performanceMonitor = ModuleManager.getPerformanceMonitor();
        assertNotNull(performanceMonitor);
        assertTrue(performanceMonitor.isActive());

        // second invocation disables it again
        new PerfStatsCommand().processing(TerminalCommandInvocation.EMPTY);

        assertFalse(performanceMonitor.isActive());
        assertFalse(consoleController.fetchMetricsLineActive());
    }

    // PERF-09 SUPPORT — sibling-engine fakes for the display section
    private static final class FakeMemoryManagement implements LxMemoryManagementInt {

        private final MemorySample SAMPLE;

        private FakeMemoryManagement(
            MemorySample sample
        ) {
            this.SAMPLE = sample;
        }

        public ProcessingResult<MemoryPressureState> fetchPressureState() {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok", MemoryPressureState.WARNING);
        }

        public ProcessingResult<MemorySample> fetchLatestSample() {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok", this.SAMPLE);
        }

        public boolean isExplicitGcDisabled() { return false; }

        public ProcessingResult<Boolean> beginScope(String scopeId, long threadId) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok", true);
        }

        public ProcessingResult<Boolean> endScope(String scopeId) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok", true);
        }

        public ProcessingResult<Boolean> requestCleanup(CleanupPoint cleanupPoint, String scopeId) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok", true);
        }

        public ProcessingResult<Boolean> registerTempResource(
            String resourceId, String ownerScopeId, long estimatedBytes, Runnable releasableAction
        ) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok", true);
        }

        public ProcessingResult<Boolean> releaseTempResource(String resourceId) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok", true);
        }

        public ProcessingResult<Boolean> sweepTempResources() {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok", true);
        }

        public ProcessingResult<Boolean> sweepTempResources(String scopeId) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok", true);
        }

        public boolean isActive() { return true; }
    }

    private static final class FakeGcMonitoring implements LxGcMonitoringInt {

        private final GcStatsSnapshot SNAPSHOT;

        private FakeGcMonitoring(
            GcStatsSnapshot snapshot
        ) {
            this.SNAPSHOT = snapshot;
        }

        public ProcessingResult<GcStatsSnapshot> fetchGcStatsSnapshot() {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok", this.SNAPSHOT);
        }

        public ProcessingResult<GcRequestDecision> evaluateGcRequest(GcRequestContext context) {
            return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "not supported");
        }

        public boolean isExplicitGcDisabled() { return false; }
        public boolean isActive() { return true; }
    }

    private static final class FakeAdaptivePolicy implements LxAdaptivePolicyInt {

        private final List<AdaptiveDirective> DIRECTIVES;

        private FakeAdaptivePolicy(
            List<AdaptiveDirective> directives
        ) {
            this.DIRECTIVES = directives;
        }

        public ProcessingResult<List<AdaptiveDirective>> fetchActiveDirectives(String scopeId) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok", new ArrayList<>(this.DIRECTIVES));
        }

        public ProcessingResult<Boolean> registerDirectiveConsumer(
            io.github.dp3510.core.interfaces.performance.LxAdaptiveDirectiveConsumerInt consumer
        ) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok", true);
        }

        public boolean isActive() { return true; }
    }

    private MemorySample buildMemorySample() {
        List<BufferPoolSample> bufferPools = new ArrayList<>();
        bufferPools.add(new BufferPoolSample("direct", 2L, 3L * 1048576L, 2L * 1048576L));

        List<MemoryPoolSample> memoryPools = new ArrayList<>();
        memoryPools.add(new MemoryPoolSample("G1 Eden Space", "HEAP", 400L * 1048576L, 500L * 1048576L, 800L * 1048576L));

        return new MemorySample(
            System.currentTimeMillis(),
            400L * 1048576L,
            500L * 1048576L,
            800L * 1048576L,
            50.0,
            10L * 1048576L,
            20L * 1048576L,
            2L,
            3L * 1048576L,
            2L * 1048576L,
            4096L * 1048576L,
            5.5 * 1048576L,
            bufferPools,
            memoryPools
        );
    }

    private boolean awaitRegistrySample(
        PerfMetricsRegistryModule registry,
        long timeoutMillis
    ) {
        long deadline = System.currentTimeMillis() + timeoutMillis;

        while (System.currentTimeMillis() < deadline) {
            ProcessingResult<PerfSample> sampleResult = registry.fetchLatestSample();
            if (sampleResult != null && sampleResult.getSuccess() && sampleResult.getData() != null)
                return true;

            try {
                Thread.sleep(25L);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        return false;
    }

    // PERF-09 TESTS
    @Test
    public void testPrintStatsSectionDegradesToMissingRowsWithoutPerfEngines() {
        ModuleManager.removeModule(LxPerfMetricsInt.class);
        ModuleManager.removeModule(LxMemoryManagementInt.class);
        ModuleManager.removeModule(LxGcMonitoringInt.class);
        ModuleManager.removeModule(LxAdaptivePolicyInt.class);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new PerfStatsCommand().printStatsSection();
            }
        });

        // the perf-module block still renders with graceful MISSING rows
        assertTrue(output.contains(styledHeader("Performance")));
        assertTrue(output.contains("Perf module"));
        assertTrue(output.contains("MISSING"));
        assertTrue(output.contains("Workload metrics"));
        assertTrue(output.contains("UNAVAILABLE"));
    }

    @Test
    public void testPrintStatsSectionShowsRegistryGcAdaptiveAndWorkloadRows() throws Exception {
        ModuleManager.getModuleRegistry().storeModule(
            LxMemoryManagementInt.class, new FakeMemoryManagement(buildMemorySample())
        );

        Map<String, Long> collectionsByCollector = new HashMap<>();
        collectionsByCollector.put("G1 Young", 3L);
        Map<String, Long> timeByCollector = new HashMap<>();
        timeByCollector.put("G1 Young", 30L);

        GcStatsSnapshot gcSnapshot = new GcStatsSnapshot(
            9L, 90L, 42.5, 1.5, 30L, 1048576L, 0.07,
            collectionsByCollector, timeByCollector, new ArrayList<>()
        );
        ModuleManager.getModuleRegistry().storeModule(
            LxGcMonitoringInt.class, new FakeGcMonitoring(gcSnapshot)
        );

        List<AdaptiveDirective> directives = new ArrayList<>();
        directives.add(new AdaptiveDirective(
            AdaptiveDirectiveTarget.CONCURRENCY, "global", 4L, "heap-pressure", 0L, 10
        ));
        ModuleManager.getModuleRegistry().storeModule(
            LxAdaptivePolicyInt.class, new FakeAdaptivePolicy(directives)
        );

        PerfMetricsRegistryModule registry = new PerfMetricsRegistryModule();
        ModuleManager.getModuleRegistry().storeModule(LxPerfMetricsInt.class, registry);
        assertTrue(registry.start().getSuccess());
        this.startedRegistry = registry;
        assertTrue(awaitRegistrySample(registry, 5000));

        registry.recordElements("wl-alpha", 2048L);
        registry.recordTaskLifecycle("wl-alpha", "processing", "completed");
        registry.recordWorkerAllocation("wl-alpha", 4, 3);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new PerfStatsCommand().printStatsSection();
            }
        });

        // registry state + embedded memory/GC/adaptive readings
        assertTrue(output.contains("Perf module"));
        assertTrue(output.contains("ACTIVE"));
        assertTrue(output.contains("MEMORY_POOLS"));
        assertTrue(output.contains("G1 Eden Space"));
        assertTrue(output.contains("DIRECT_BUFFER_USED"));
        assertTrue(output.contains("ALLOCATION_RATE"));
        assertTrue(output.contains("GC_WINDOW_COLLECTIONS"));
        // the registry sample row key is "PROCESS_RSS" (the one-shot
        // System section carries "PROCESS_RSS_BYTES") — the trailing
        // space keeps the assertion off the longer key
        assertTrue(output.contains("PROCESS_RSS "));
        assertTrue(output.contains("HISTORY_SAMPLES"));

        // sibling GC engine rows
        assertTrue(output.contains("COLLECTIONS_PER_MINUTE"));
        assertTrue(output.contains("42.5"));
        assertTrue(output.contains("G1 Young"));

        // sibling adaptive engine rows
        assertTrue(output.contains("DIRECTIVE_COUNT"));
        assertTrue(output.contains("heap-pressure"));

        // workload metric table row
        assertTrue(output.contains("Workload metrics"));
        assertTrue(output.contains("wl-alpha"));
        assertTrue(output.contains("2048"));
    }

    // TESTS — layer-colored-output s10: every section/table title goes
    // through the layer overload with LayerOutput.resolveCommand
    // ("core" -> cyan under the default style map);
    // TERMINAL_OUTPUT_STYLING_ENABLED=false is the plain fallback
    @Test
    public void testSectionAndTableTitlesCarryCoreLayerStyle() {
        // explicit default module: styling enabled, "core=cyan" —
        // deterministic regardless of what other test classes latched
        installModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule());

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new PerfStatsCommand().printStatsSection();
            }
        });

        // the command lives in io.github.dp3510.core.* so the expected
        // layer is "core"
        assertEquals("core",
            LayerOutput.resolveCommand(new PerfStatsCommand()));
        assertTrue(output.contains(styledHeader("Performance")), output);
        assertTrue(output.contains(styledHeader("Perf module")), output);
        assertTrue(output.contains(styledHeader("Performance tuning (effective)")), output);
        assertTrue(output.contains(styledHeader("Workload metrics")), output);
    }

    @Test
    public void testSectionAndTableTitlesPlainWhenStylingDisabled() {
        installModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule(
                100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
                false, 2000,
                false, "core=cyan", "gray"));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new PerfStatsCommand().printStatsSection();
            }
        });

        // plain fallback intact: the titles render without any layer
        // SGR — OutputStatus row colors are a separate, unchanged path
        assertTrue(output.contains("=== Performance"), output);
        assertTrue(output.contains("=== Perf module"), output);
        assertTrue(output.contains("=== Performance tuning (effective)"), output);
        assertTrue(output.contains("=== Workload metrics"), output);
        assertFalse(output.contains("\u001B[36mPerformance"), output);
    }
}
