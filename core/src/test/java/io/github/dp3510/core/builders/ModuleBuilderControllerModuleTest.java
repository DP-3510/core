package io.github.dp3510.core.builders;
// java
import java.util.HashMap;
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
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.interfaces.modules.LxModuleFactoryInt;
import io.github.dp3510.core.tools.EnvironmentModule;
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
    }

    // SUPPORT
    private LxEnvironmentInt fetchEmptyEnvironment() {
        return EnvironmentModule.of(new HashMap<String, String>());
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
}
