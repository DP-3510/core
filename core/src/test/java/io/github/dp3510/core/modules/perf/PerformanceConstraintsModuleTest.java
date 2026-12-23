package io.github.dp3510.core.modules.perf;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.PerformanceTuningModule;

// adaptive-policy-targets s6 — LxPerformanceConstraintsInt.
// getAdaptiveMaxSchedulingDelayMillis coverage: live read of the
// REGISTERED PerformanceTuningModule (a $ rb-modules rebuild is picked
// up without rebuilding the constraints module), ctor-injected fallback
// when nothing is registered, and 0 = unconstrained when both are
// absent. The module's other getters keep their existing
// ctor-latched/live-fallback semantics and are not re-tested here.
public class PerformanceConstraintsModuleTest {

    private final PerformanceTuningModule originalTuningModule =
        ModuleManager.getPerformanceTuningModule();

    @AfterEach
    public void restoreRuntimeState() {
        if (this.originalTuningModule == null)
            ModuleManager.removeModule(PerformanceTuningModule.class);
        else
            ModuleManager.getModuleRegistry().storeModule(PerformanceTuningModule.class, this.originalTuningModule);
    }

    private static PerformanceTuningModule tuningModuleWithDelayCeiling(
        long ceilingMillis
    ) {
        // the fullest ctor keeps every other field at the no-arg
        // defaults; only K2 differs per case
        return new PerformanceTuningModule(
            0, 0, 0, 0,
            75, 90, 0L, 0L, 5000L, 0L,
            false, false, false, 80, false, true,
            true, true, false, 85, 60000L, 3, 0L,
            false, 10000L, 85, 60, 25, 30000L, 3, ceilingMillis,
            1000L, 300, true, false, 60000L
        );
    }

    @Test
    public void testGetterReturnsZeroWhenNothingIsAvailable() {
        ModuleManager.removeModule(PerformanceTuningModule.class);

        PerformanceConstraintsModule constraints = new PerformanceConstraintsModule();

        assertEquals(0L, constraints.getAdaptiveMaxSchedulingDelayMillis());
    }

    @Test
    public void testGetterFallsBackToCtorInjectedModule() {
        ModuleManager.removeModule(PerformanceTuningModule.class);

        PerformanceConstraintsModule constraints =
            new PerformanceConstraintsModule(tuningModuleWithDelayCeiling(7_500L));

        assertEquals(7_500L, constraints.getAdaptiveMaxSchedulingDelayMillis());
    }

    @Test
    public void testGetterReadsRegisteredModuleLive() {
        // production shape: the constraints module is assembled with the
        // then-current tuning module, but the getter must follow the
        // REGISTERED module so a rebuild is picked up per call
        PerformanceConstraintsModule constraints =
            new PerformanceConstraintsModule(tuningModuleWithDelayCeiling(30_000L));

        ModuleManager.getModuleRegistry().storeModule(
            PerformanceTuningModule.class, tuningModuleWithDelayCeiling(4_000L)
        );
        assertEquals(4_000L, constraints.getAdaptiveMaxSchedulingDelayMillis());

        // swap the registered module — the next call sees the new value
        // without any constraints-module rebuild (the $ rb-modules path)
        ModuleManager.getModuleRegistry().storeModule(
            PerformanceTuningModule.class, tuningModuleWithDelayCeiling(12_000L)
        );
        assertEquals(12_000L, constraints.getAdaptiveMaxSchedulingDelayMillis());
    }
}
