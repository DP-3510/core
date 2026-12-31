package io.github.dp3510.core.modules.perf;
// java
import java.util.HashMap;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.builders.variables.modules.PerformanceTuningModuleBuilder;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.performance.LxPerfMetricsInt;
import io.github.dp3510.core.modules.PerformanceTuningModule;
import io.github.dp3510.core.modules.perf.models.WorkloadMetricSnapshot;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// mat-09e — SERIES-leak regression churn: N unique per-taskRun scope
// keys driven through the engine-facing PerfMetricsFacade record/close
// path into a real PerfMetricsRegistryModule; after every close the
// series map must return to the open-scope baseline (the fix-07/D18
// evict-on-close contract — the unbounded-growth defect from
// research/memory-gc-oom.md §6.2). Bounded: 250 iterations, no sleeps,
// no scheduler started. MemoryScopeRegistry growth is deliberately NOT
// asserted — it is documented dormant (no production beginScope callers)
public class PerfMetricsSeriesChurnTest {

    // VARIABLES
    private LxPerfMetricsInt originalPerfMetrics;
    private PerfMetricsRegistryModule registry;

    @BeforeEach
    public void installRegistry() {
        this.originalPerfMetrics = ModuleManager.getModule(LxPerfMetricsInt.class);
        ModuleManager.resetOutOfMemoryDetectedForTests();

        PerformanceTuningModule tuningModule = new PerformanceTuningModuleBuilder(VariablesModule.of(new HashMap<>())).build().getData();
        this.registry = new PerfMetricsRegistryModule(tuningModule);
        ModuleManager.getModuleRegistry().storeModule(LxPerfMetricsInt.class, this.registry);
    }

    @AfterEach
    public void restoreRegistry() {
        ModuleManager.resetOutOfMemoryDetectedForTests();

        if (this.originalPerfMetrics == null)
            ModuleManager.removeModule(LxPerfMetricsInt.class);
        else
            ModuleManager.getModuleRegistry().storeModule(LxPerfMetricsInt.class, this.originalPerfMetrics);
    }

    // TESTS
    @Test
    public void testChurnedScopeKeysReturnSeriesCountToBaseline() {
        PerfMetricsFacade facade = new PerfMetricsFacade();

        // two workload-level scopes stay open for the whole churn —
        // the baseline the closed task scopes must return to
        assertTrue(facade.recordTaskStarted("wl-baseline-a").getSuccess());
        assertTrue(facade.recordTaskStarted("wl-baseline-b").getSuccess());
        assertEquals(2, this.registry.seriesCount());

        int churnedScopes = 250;

        for (int i = 0; i < churnedScopes; i++) {
            // the exact key shape ExecutionTaskLogSupport.taskScopeKey
            // produces: workloadRunId/taskRunId — unique per task run
            String scopeKey = "wl-churn-" + i + "/task-run-" + i;

            assertTrue(facade.recordTaskStarted(scopeKey).getSuccess());
            assertTrue(facade.recordElements(scopeKey, 7L).getSuccess());
            assertTrue(facade.recordTaskFinished(scopeKey, "completed").getSuccess());
            assertTrue(facade.closeScope(scopeKey).getSuccess());
        }

        // every churned series was evicted on close — the map holds ONLY
        // the two baseline scopes, never the 250 closed ones
        assertEquals(2, this.registry.seriesCount(), "closed scope series must not accumulate in SERIES");
        assertEquals(2, this.registry.fetchAllSeriesSnapshots().getData().size());

        // closed keys are non-queryable and a repeated close is an
        // error, not a silent re-close
        assertFalse(this.registry.fetchSeriesSnapshot("wl-churn-0/task-run-0").getSuccess());
        assertFalse(this.registry.closeScope("wl-churn-0/task-run-0").getSuccess());
        assertFalse(this.registry.closeScope("wl-churn-249/task-run-249").getSuccess());

        // the still-open baseline scopes remain queryable
        ProcessingResult<WorkloadMetricSnapshot> snapshotResult = this.registry.fetchSeriesSnapshot("wl-baseline-a");
        assertTrue(snapshotResult.getSuccess());
        assertFalse(snapshotResult.getData().isClosed());
    }
}
