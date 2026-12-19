package io.github.dp3510.core.builders;
// java
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.modules.PerformanceModule;
import io.github.dp3510.core.modules.VaultModule;
import io.github.dp3510.core.core.BuilderRegistry;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleFactoryRegistry;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.interfaces.modules.LxModuleFactoryInt;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.builders.env.modules.NetworkModuleBuilder;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class ModuleBuilderControllerModuleTest {

    private final LxEnvironmentInt originalEnvironment = ModuleManager.getEnvironment();
    private final MainModule originalMainModule = ModuleManager.getMainModule();
    private final DebuggingModule originalDebuggingModule = ModuleManager.getDebuggingModule();
    private final FileLoggingModule originalFileLoggingModule = ModuleManager.getFileLoggingModule();
    private final PerformanceModule originalPerformanceModule = ModuleManager.getPerformanceModule();
    private final ExecutionModule originalExecutionModule = ModuleManager.getExecutionModule();
    private final VaultModule originalVaultModule = ModuleManager.getVaultModule();
    private final NetworkModule originalNetworkModule = ModuleManager.getNetworkModule();
    private final ClientsModule originalClientsModule = ModuleManager.getClientsModule();

    @AfterEach
    public void restoreRuntimeState() {
        LogOutputModule.getInstance().resetSink();
        LogOutputModule.getInstance().setFileSink(null);

        ModuleManager.setEnvironment(this.originalEnvironment);
        ModuleManager.setMainModule(this.originalMainModule);
        ModuleManager.setDebuggingModule(this.originalDebuggingModule);
        ModuleManager.setFileLoggingModule(this.originalFileLoggingModule);
        ModuleManager.setPerformanceModule(this.originalPerformanceModule);
        ModuleManager.setExecutionModule(this.originalExecutionModule);
        ModuleManager.setVaultModule(this.originalVaultModule);
        ModuleManager.setNetworkModule(this.originalNetworkModule);
        ModuleManager.setClientsModule(this.originalClientsModule);

        BuilderRegistry builderRegistry = ModuleManager.getBuilderRegistry();
        builderRegistry.removeBuilder("test-fnd-03-fake-builder");
        builderRegistry.removeBuilder(ModuleBuilderControllerModule.PERFORMANCE_MODULE_KEY);
        builderRegistry.removeBuilder(ModuleBuilderControllerModule.NETWORK_MODULE_KEY);
    }

    // SUPPORT
    private LxEnvironmentInt fetchEmptyEnvironment() {
        return EnvironmentModule.of(new HashMap<String, String>());
    }

    private LxEnvironmentInt fetchDefaultPresetFallbackEnvironment() {
        HashMap<String, String> values = new HashMap<>();
        values.put("CORE_DEFAULT_PRESET_FALLBACK", "true");

        return EnvironmentModule.of(values);
    }

    private RecordingSink attachRecordingSink() {
        ModuleManager.setDebuggingModule(new DebuggingModule());
        ModuleManager.setFileLoggingModule(new FileLoggingModule());

        LogOutputModule logOutput = LogOutputModule.getInstance();
        RecordingSink sink = new RecordingSink();
        logOutput.setSink(sink);
        logOutput.setFileSink(null);

        return sink;
    }

    private void assertModuleBuilderRegistered(
        String moduleKey,
        Class<?> moduleType
    ) {
        BuilderRegistry builderRegistry = ModuleManager.getBuilderRegistry();
        ModuleFactoryRegistry moduleFactoryRegistry = ModuleManager.getModuleFactoryRegistry();

        assertTrue(builderRegistry.existBuilder(moduleKey), "Builder [" + moduleKey + "] is not registered.");
        assertNotNull(builderRegistry.getBuilder(moduleKey));

        ProcessingResult<Object> requireBuilderResult = builderRegistry.requireBuilder(moduleKey, Object.class);
        assertTrue(requireBuilderResult.getSuccess());
        assertNotNull(requireBuilderResult.getData());

        assertTrue(moduleFactoryRegistry.existFactory(moduleKey), "Module factory [" + moduleKey + "] is not registered.");

        ProcessingResult<Object> requireFactoryResult = moduleFactoryRegistry.requireFactory(moduleKey, Object.class);
        assertTrue(requireFactoryResult.getSuccess());
        assertTrue(requireFactoryResult.getData() instanceof LxModuleFactoryInt);

        ProcessingResult<?> createResult = ((LxModuleFactoryInt<?>) requireFactoryResult.getData()).create();
        assertTrue(createResult.getSuccess());
        assertTrue(moduleType.isInstance(createResult.getData()), "Module factory [" + moduleKey + "] produced an unexpected type.");
    }

    // TESTS
    @Test
    public void testBasicModulesBuildRegistersBuildersAndFactories() {
        LxEnvironmentInt environment = fetchEmptyEnvironment();

        ProcessingResult<Boolean> buildResult = new ModuleBuilderControllerModule().buildBasicModules(environment);

        assertTrue(buildResult.getSuccess());
        assertModuleBuilderRegistered(ModuleBuilderControllerModule.DEBUGGING_MODULE_KEY, DebuggingModule.class);
        assertModuleBuilderRegistered(ModuleBuilderControllerModule.FILE_LOGGING_MODULE_KEY, FileLoggingModule.class);
        assertModuleBuilderRegistered(ModuleBuilderControllerModule.MAIN_MODULE_KEY, MainModule.class);
        assertModuleBuilderRegistered(ModuleBuilderControllerModule.PERFORMANCE_MODULE_KEY, PerformanceModule.class);
        assertModuleBuilderRegistered(ModuleBuilderControllerModule.EXECUTION_MODULE_KEY, ExecutionModule.class);
    }

    @Test
    public void testAdditionalModulesBuildRegistersBuildersAndFactories() {
        LxEnvironmentInt environment = fetchEmptyEnvironment();

        ProcessingResult<Boolean> buildResult = new ModuleBuilderControllerModule().buildAdditionalModules(environment);

        assertTrue(buildResult.getSuccess());
        assertModuleBuilderRegistered(ModuleBuilderControllerModule.VAULT_MODULE_KEY, VaultModule.class);
        assertModuleBuilderRegistered(ModuleBuilderControllerModule.NETWORK_MODULE_KEY, NetworkModule.class);
        assertModuleBuilderRegistered(ModuleBuilderControllerModule.CLIENTS_MODULE_KEY, ClientsModule.class);
    }

    @Test
    public void testRebuildUsesBuilderFromRegistry() {
        LxEnvironmentInt environment = fetchEmptyEnvironment();
        BuilderRegistry builderRegistry = ModuleManager.getBuilderRegistry();

        ProcessingResult<Boolean> registrationResult = new ModuleBuilderControllerModule().buildBasicModules(environment);
        assertTrue(registrationResult.getSuccess());

        PerformanceModule markerModule = new PerformanceModule();
        FakeModuleBuilder fakeBuilder = new FakeModuleBuilder(markerModule);

        assertTrue(builderRegistry.replaceBuilder(ModuleBuilderControllerModule.PERFORMANCE_MODULE_KEY, fakeBuilder));

        ProcessingResult<Boolean> rebuildResult = new ModuleBuilderControllerModule().buildBasicModules(environment);

        assertTrue(rebuildResult.getSuccess());
        assertSame(markerModule, ModuleManager.getPerformanceModule());
    }

    @Test
    public void testFakeBuilderIsDiscoverable() {
        BuilderRegistry builderRegistry = ModuleManager.getBuilderRegistry();
        String fakeBuilderKey = "test-fnd-03-fake-builder";

        builderRegistry.removeBuilder(fakeBuilderKey);

        FakeModuleBuilder fakeBuilder = new FakeModuleBuilder(new Object());

        assertTrue(builderRegistry.addBuilder(fakeBuilderKey, fakeBuilder));
        assertFalse(builderRegistry.addBuilder(fakeBuilderKey, fakeBuilder));
        assertTrue(builderRegistry.getBuilderKeys().contains(fakeBuilderKey));
        assertSame(fakeBuilder, builderRegistry.getBuilder(fakeBuilderKey));

        ProcessingResult<FakeModuleBuilder> requireBuilderResult = builderRegistry.requireBuilder(fakeBuilderKey, FakeModuleBuilder.class);
        assertTrue(requireBuilderResult.getSuccess());
        assertSame(fakeBuilder, requireBuilderResult.getData());

        builderRegistry.removeBuilder(fakeBuilderKey);
        assertFalse(builderRegistry.existBuilder(fakeBuilderKey));
    }

    // DEFAULT PRESET FALLBACK (CORE_DEFAULT_PRESET_FALLBACK)
    @Test
    public void testDefaultPresetFallbackPlacesModuleAndWarns() {
        LxEnvironmentInt environment = fetchDefaultPresetFallbackEnvironment();
        BuilderRegistry builderRegistry = ModuleManager.getBuilderRegistry();

        PerformanceModule fallbackModule = new PerformanceModule();
        FailingModuleBuilder failingBuilder = new FailingModuleBuilder(fallbackModule, false);

        assertTrue(builderRegistry.addBuilder(ModuleBuilderControllerModule.PERFORMANCE_MODULE_KEY, failingBuilder));

        RecordingSink sink = attachRecordingSink();

        ProcessingResult<Boolean> buildResult = new ModuleBuilderControllerModule().buildBasicModules(environment);

        assertTrue(buildResult.getSuccess());
        assertSame(fallbackModule, ModuleManager.getPerformanceModule());

        // the original build failure keeps its ERROR log and the fallback
        // is announced with a WARNING — never silent
        assertEquals(1, sink.countMarkerLines("mat-fallback-original-error", "[ERROR]"));
        assertEquals(1, sink.countMarkerLines("failed to build; fell back to the default preset", "[WARNING]"));
    }

    @Test
    public void testDefaultPresetFallbackFailureKeepsGroupFailure() {
        LxEnvironmentInt environment = fetchDefaultPresetFallbackEnvironment();
        BuilderRegistry builderRegistry = ModuleManager.getBuilderRegistry();

        FailingModuleBuilder failingBuilder = new FailingModuleBuilder(new PerformanceModule(), true);

        assertTrue(builderRegistry.addBuilder(ModuleBuilderControllerModule.PERFORMANCE_MODULE_KEY, failingBuilder));

        RecordingSink sink = attachRecordingSink();

        ProcessingResult<Boolean> buildResult = new ModuleBuilderControllerModule().buildBasicModules(environment);

        assertFalse(buildResult.getSuccess());
        assertEquals(1, sink.countMarkerLines("default preset is not available", "[WARNING]"));
    }

    @Test
    public void testDefaultPresetFallbackDisabledKeepsOriginalFailure() {
        LxEnvironmentInt environment = fetchEmptyEnvironment();
        BuilderRegistry builderRegistry = ModuleManager.getBuilderRegistry();

        PerformanceModule fallbackModule = new PerformanceModule();
        FailingModuleBuilder failingBuilder = new FailingModuleBuilder(fallbackModule, false);

        assertTrue(builderRegistry.addBuilder(ModuleBuilderControllerModule.PERFORMANCE_MODULE_KEY, failingBuilder));

        RecordingSink sink = attachRecordingSink();

        ProcessingResult<Boolean> buildResult = new ModuleBuilderControllerModule().buildBasicModules(environment);

        assertFalse(buildResult.getSuccess());
        assertNotSame(fallbackModule, ModuleManager.getPerformanceModule());
        assertEquals(0, sink.countMarkerLines("fell back to the default preset", "[WARNING]"));
    }

    @Test
    public void testDefaultPresetFallbackAppliesToAdditionalModules() {
        LxEnvironmentInt environment = fetchDefaultPresetFallbackEnvironment();
        BuilderRegistry builderRegistry = ModuleManager.getBuilderRegistry();

        // NETWORK_MODULE_KEY builder fails; its default preset must place a
        // NetworkModule so the additional group still succeeds
        FailingNetworkModuleBuilder failingBuilder = new FailingNetworkModuleBuilder();

        builderRegistry.removeBuilder(ModuleBuilderControllerModule.NETWORK_MODULE_KEY);
        assertTrue(builderRegistry.addBuilder(ModuleBuilderControllerModule.NETWORK_MODULE_KEY, failingBuilder));

        ProcessingResult<Boolean> buildResult = new ModuleBuilderControllerModule().buildAdditionalModules(environment);

        assertTrue(buildResult.getSuccess());
        assertNotNull(ModuleManager.getNetworkModule());
        assertTrue(ModuleManager.getNetworkModule().ARE_SET);
    }

    private static final class FakeModuleBuilder implements LxBuildableInt<Object> {

        private final Object module;

        public FakeModuleBuilder(
            Object module
        ) {
            this.module = module;
        }

        public ProcessingResult<Object> build() {
            return ProcessingResult.success(LogStatus.INFO, "Fake builder was invoked.", this.module);
        }

    }

    private static final class FailingModuleBuilder implements LxBuildableInt<PerformanceModule> {

        private final PerformanceModule defaultPresetModule;
        private final boolean defaultPresetFails;

        public FailingModuleBuilder(
            PerformanceModule defaultPresetModule,
            boolean defaultPresetFails
        ) {
            this.defaultPresetModule = defaultPresetModule;
            this.defaultPresetFails = defaultPresetFails;
        }

        public ProcessingResult<PerformanceModule> build() {
            return ProcessingResult.error(LogStatus.ERROR, "Fake builder failed to build the performance module [mat-fallback-original-error].");
        }

        public ProcessingResult<PerformanceModule> buildDefaultPreset() {
            if (this.defaultPresetFails)
                return ProcessingResult.error(LogStatus.ERROR, "Fake builder failed to build the default preset.");

            return ProcessingResult.success(LogStatus.INFO, "Fake builder built the default preset.", this.defaultPresetModule);
        }

    }

    private static final class FailingNetworkModuleBuilder implements LxBuildableInt<NetworkModule> {

        public ProcessingResult<NetworkModule> build() {
            return ProcessingResult.error(LogStatus.ERROR, "Fake builder failed to build the network module.");
        }

        public ProcessingResult<NetworkModule> buildDefaultPreset() {
            return new NetworkModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).build();
        }

    }

    private static final class RecordedLine {

        private final String text;

        private RecordedLine(
            String text
        ) {
            this.text = text;
        }

    }

    private static final class RecordingSink implements LxLogSinkInt {

        private final List<RecordedLine> LINES;

        public RecordingSink() {
            this.LINES = new CopyOnWriteArrayList<>();
        }

        @Override
        public void print(
            String output,
            boolean errorStream
        ) {
            this.LINES.add(new RecordedLine(output));
        }

        @Override
        public void print(
            String output,
            boolean errorStream,
            LogStatus logStatus
        ) {
            this.LINES.add(new RecordedLine(output));
        }

        // the sink observes the shared LogOutputModule singleton, so ambient
        // log traffic may be recorded alongside this test's lines —
        // assertions count only their own message markers; the console sink
        // receives the 2-arg print, so the status is matched through the
        // formatted "[STATUS]" prefix embedded in the line text
        public int countMarkerLines(
            String marker,
            String statusPrefix
        ) {
            int count = 0;
            for (int i = 0; i < this.LINES.size(); i++) {
                RecordedLine line = this.LINES.get(i);
                if (line.text != null &&
                    line.text.contains(marker) &&
                    line.text.contains(statusPrefix))
                    count++;
            }

            return count;
        }

    }
}
