package io.github.dp3510.core.core;
// java
import java.util.HashMap;
import java.util.Set;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.builders.ModuleBuilderControllerModule;
import io.github.dp3510.core.execution.ExecutionCancellationTokenModule;
import io.github.dp3510.core.execution.ExecutionMetricsRegistryModule;
import io.github.dp3510.core.execution.models.ExecutionFailurePolicy;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// EXE-17 wiring coverage (sections/06 §6.4–6.5): ExecutionModule bootstrap
// block + ModuleManager typed slot + lazy engine-module registration. The
// engine modules that do not exist yet (ExecutionManagerModule EXE-11,
// ExecutionWorkerPoolModule EXE-07) have no init methods here — see the
// deviation log in STATUS.md.
public class ExecutionModuleWiringTest {

    private final ExecutionModule originalExecutionModule = ModuleManager.getExecutionModule();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setExecutionModule(this.originalExecutionModule);
        // drop the lazily initialized registry/token so the next access
        // re-reads the restored ExecutionModule configuration
        ModuleManager.removeModule(LxExecutionMetricsInt.class);
        ModuleManager.removeModule(LxCancellationTokenInt.class);
        ModuleManager.removeModule(ExecutionCancellationTokenModule.class);
    }

    // TESTS
    @Test
    public void testExecutionModuleSlotDefaultsAndAccessors() {
        // earlier tests in the same JVM may have replaced the seeded slot
        // with a bootstrap-built module; pin a fresh no-arg default first
        ModuleManager.setExecutionModule(new ExecutionModule());

        ExecutionModule executionModule = ModuleManager.getExecutionModule();

        assertNotNull(executionModule, "The EXECUTION_MODULE slot must return a module.");
        assertFalse(executionModule.ARE_SET);
        assertTrue(executionModule.EXECUTION_MODULE_ENABLED);

        ExecutionModule customModule = new ExecutionModule(
            true,
            2,
            1,
            1,
            -1L,
            16,
            1000L,
            ExecutionFailurePolicy.FAIL_FAST.ordinal(),

            true,
            100L,
            false,
            0L
        );

        ModuleManager.setExecutionModule(customModule);
        assertSame(customModule, ModuleManager.getExecutionModule());

        ProcessingResult<ExecutionModule> requireResult = ModuleManager.requireModule(ExecutionModule.class);
        assertTrue(requireResult.getSuccess());
        assertSame(customModule, requireResult.getData());
    }

    @Test
    public void testBasicModulesBuildRegistersAndStoresExecutionModule() {
        LxEnvironmentInt environment = EnvironmentModule.of(new HashMap<String, String>());

        ProcessingResult<Boolean> buildResult = new ModuleBuilderControllerModule().buildBasicModules(environment);

        assertTrue(buildResult.getSuccess());

        BuilderRegistry builderRegistry = ModuleManager.getBuilderRegistry();
        ModuleFactoryRegistry moduleFactoryRegistry = ModuleManager.getModuleFactoryRegistry();

        assertTrue(builderRegistry.existBuilder(ModuleBuilderControllerModule.EXECUTION_MODULE_KEY));
        assertTrue(moduleFactoryRegistry.existFactory(ModuleBuilderControllerModule.EXECUTION_MODULE_KEY));

        ExecutionModule executionModule = ModuleManager.getExecutionModule();

        assertNotNull(executionModule);
        assertTrue(executionModule.ARE_SET, "The built EXECUTION_MODULE must replace the seeded defaults.");
        assertTrue(executionModule.EXECUTION_MODULE_ENABLED);
        assertEquals(Runtime.getRuntime().availableProcessors(), executionModule.EXECUTION_MODULE_MAX_CONCURRENCY);
    }

    @Test
    public void testExecutionMetricsLazyInitRegistersContractAndPushesModuleConfig() {
        ModuleManager.removeModule(LxExecutionMetricsInt.class);

        ProcessingResult<LxExecutionMetricsInt> beforeInitResult = ModuleManager.requireModule(LxExecutionMetricsInt.class);
        assertFalse(beforeInitResult.getSuccess(), "requireModule must error cleanly before the lazy init runs.");

        ExecutionModule customModule = new ExecutionModule(
            true,
            4,
            8,
            4,
            -1L,
            1024,
            5000L,
            ExecutionFailurePolicy.FAIL_FAST.ordinal(),

            true,
            250L,
            false,
            0L
        );
        ModuleManager.setExecutionModule(customModule);

        LxExecutionMetricsInt executionMetrics = ModuleManager.getExecutionMetrics();

        assertNotNull(executionMetrics);
        assertTrue(ModuleManager.existModule(LxExecutionMetricsInt.class));

        ProcessingResult<LxExecutionMetricsInt> requireResult = ModuleManager.requireModule(LxExecutionMetricsInt.class);
        assertTrue(requireResult.getSuccess());
        assertSame(executionMetrics, requireResult.getData());

        assertTrue(executionMetrics instanceof ExecutionMetricsRegistryModule);
        ExecutionMetricsRegistryModule registry = (ExecutionMetricsRegistryModule) executionMetrics;

        assertFalse(registry.isMetricsEnabled(), "EXECUTION_MODULE_METRICS_ENABLED=false must reach the registry.");
        assertEquals(0L, registry.getMetricsLogIntervalMs(), "EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS=0 must reach the registry.");

        // idempotent: a second init call must not replace the registered instance
        ModuleManager.initExecutionMetrics();
        assertSame(executionMetrics, ModuleManager.getExecutionMetrics());
    }

    @Test
    public void testExecutionCancellationTokenLazyInitRegistersGlobalRoot() {
        ModuleManager.removeModule(LxCancellationTokenInt.class);
        ModuleManager.removeModule(ExecutionCancellationTokenModule.class);

        ProcessingResult<LxCancellationTokenInt> beforeInitResult = ModuleManager.requireModule(LxCancellationTokenInt.class);
        assertFalse(beforeInitResult.getSuccess(), "requireModule must error cleanly before the lazy init runs.");

        LxCancellationTokenInt cancellationToken = ModuleManager.getExecutionCancellationToken();

        assertNotNull(cancellationToken);
        assertTrue(ModuleManager.existModule(LxCancellationTokenInt.class));
        assertTrue(cancellationToken instanceof ExecutionCancellationTokenModule);
        assertSame(cancellationToken, ModuleManager.getModule(ExecutionCancellationTokenModule.class));

        // idempotent: a second init call must not replace the registered instance
        ModuleManager.initExecutionCancellationToken();
        assertSame(cancellationToken, ModuleManager.getExecutionCancellationToken());
    }

    @Test
    public void testNoExecutionWorkerThreadsBeforeFirstRun() {
        Set<Thread> threads = Thread.getAllStackTraces().keySet();

        for (Thread thread : threads) {
            String name = thread.getName();
            assertFalse(name.startsWith("execution-worker"), "No execution worker threads may exist before the first run; found [" + name + "].");
        }
    }

}
