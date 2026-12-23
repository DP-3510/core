package io.github.dp3510.core.tools.debugging;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.RuntimeDegradedState;
import io.github.dp3510.core.execution.ExecutionTaskLogSupport;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.execution.models.WorkloadRunResult;
import io.github.dp3510.core.execution.models.WorkloadOutcome;
import io.github.dp3510.core.interfaces.configuration.LxTaskConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.interfaces.performance.LxPerfMetricsInt;
import io.github.dp3510.core.interfaces.performance.LxWorkloadPerformanceProfileInt;
import io.github.dp3510.core.modules.perf.PerfMetricsFacade;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// ki-10 / D4 — emergency OOM reporter contract: the first caught
// OutOfMemoryError flips the ModuleManager degraded flag and produces
// exactly one bounded report; repeat OOMs return the preallocated
// fallback without re-reporting; a secondary failure inside the report
// path falls back to the constant System.err line; and the observability
// shed guards skip all emit/record work while the flag is set
public class RuntimeDegradedModeModuleTest {

    // SUPPORT
    private RuntimeDegradedModeModule.EmergencyReporterInt originalReporter;
    private LxPerfMetricsInt originalPerfMetrics;
    private PrintStream originalErr;

    @BeforeEach
    public void backupRuntimeState() {
        this.originalReporter = RuntimeDegradedModeModule.emergencyReporter;
        this.originalPerfMetrics = ModuleManager.getModule(LxPerfMetricsInt.class);
        this.originalErr = System.err;
        MemoryReserveModule.resetForTests();
        ModuleManager.resetOutOfMemoryDetectedForTests();
    }

    @AfterEach
    public void restoreRuntimeState() {
        RuntimeDegradedModeModule.emergencyReporter = this.originalReporter;
        MemoryReserveModule.resetForTests();
        ModuleManager.resetOutOfMemoryDetectedForTests();

        if (this.originalPerfMetrics != null)
            ModuleManager.getModuleRegistry().storeModule(LxPerfMetricsInt.class, this.originalPerfMetrics);
        else
            ModuleManager.removeModule(LxPerfMetricsInt.class);

        System.setErr(this.originalErr);
    }

    // TESTS
    @Test
    public void testFirstReportSetsDegradedFlagAndReturnsExceptionResult() {
        ProcessingResult<Boolean> result = RuntimeDegradedModeModule.reportOutOfMemory("unit-test context", new OutOfMemoryError("injected-oom"));

        assertTrue(ModuleManager.isOutOfMemoryDetected(), "the first OOM must flip the degraded flag");
        assertNotNull(result);
        assertFalse(result.getSuccess());
        assertEquals(LogStatus.EXCEPTION, result.getLogStatus());
        assertTrue(result.getMessage().contains("unit-test context"), "the report message must carry the context: " + result.getMessage());
        assertNotNull(result.getStackTrace(), "the quiet throwable variant must still capture the stack trace");
    }

    @Test
    public void testRepeatReportsAreBoundedToTheFirstDetection() {
        AtomicInteger reportCalls = new AtomicInteger(0);

        RuntimeDegradedModeModule.emergencyReporter = new RuntimeDegradedModeModule.EmergencyReporterInt() {
            @Override
            public ProcessingResult<Boolean> report(
                String context,
                OutOfMemoryError error
            ) {
                reportCalls.incrementAndGet();
                return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "counted emergency report.", error);
            }
        };

        RuntimeDegradedModeModule.reportOutOfMemory("first-context", new OutOfMemoryError("oom-1"));
        ProcessingResult<Boolean> second = RuntimeDegradedModeModule.reportOutOfMemory("second-context", new OutOfMemoryError("oom-2"));
        RuntimeDegradedModeModule.reportOutOfMemory("third-context", new OutOfMemoryError("oom-3"));

        assertEquals(1, reportCalls.get(), "only the first OOM may reach the reporter — reporting must stay bounded");
        assertNotNull(second);
        assertFalse(second.getSuccess());
        assertTrue(ModuleManager.isOutOfMemoryDetected());
    }

    @Test
    public void testSecondaryReportFailureFallsBackToConstantStderrLine() {
        RuntimeDegradedModeModule.emergencyReporter = new RuntimeDegradedModeModule.EmergencyReporterInt() {
            @Override
            public ProcessingResult<Boolean> report(
                String context,
                OutOfMemoryError error
            ) {
                throw new OutOfMemoryError("secondary-oom-inside-report");
            }
        };

        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        System.setErr(new PrintStream(captured, true, StandardCharsets.UTF_8));

        ProcessingResult<Boolean> result = RuntimeDegradedModeModule.reportOutOfMemory("stderr-context", new OutOfMemoryError("primary-oom"));

        assertNotNull(result);
        assertFalse(result.getSuccess());
        assertTrue(ModuleManager.isOutOfMemoryDetected());
        assertTrue(captured.toString(StandardCharsets.UTF_8).contains("OutOfMemoryError detected"),
            "the secondary failure must emit the preallocated emergency line, got: " + captured.toString(StandardCharsets.UTF_8));
    }

    // lifecycle-hardening c-01 — the check-and-set now latches the
    // degraded-state controller's EMERGENCY; an OOM arriving while the
    // probe/manual path already raised PRESSURE is still a FIRST
    // detection (EMERGENCY entry) and reports exactly once
    @Test
    public void testOutOfMemoryDuringPressureStillReportsOnce() {
        AtomicInteger reportCalls = new AtomicInteger(0);

        RuntimeDegradedModeModule.emergencyReporter = new RuntimeDegradedModeModule.EmergencyReporterInt() {
            @Override
            public ProcessingResult<Boolean> report(
                String context,
                OutOfMemoryError error
            ) {
                reportCalls.incrementAndGet();
                return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "counted emergency report.", error);
            }
        };

        // raise PRESSURE through the registered controller — the state
        // machine (not the legacy boolean) is authoritative now
        io.github.dp3510.core.interfaces.runtime.LxDegradedModeInt degradedMode = ModuleManager.getDegradedMode();
        assertNotNull(degradedMode);
        assertTrue(degradedMode.transitionTo(RuntimeDegradedState.PRESSURE, "test").getSuccess());
        assertTrue(ModuleManager.isOutOfMemoryDetected(), "PRESSURE must already shed via isOutOfMemoryDetected");

        ProcessingResult<Boolean> result = RuntimeDegradedModeModule.reportOutOfMemory("pressure-context", new OutOfMemoryError("oom-under-pressure"));

        assertEquals(1, reportCalls.get(), "the EMERGENCY entry must fire the one-time report even from PRESSURE");
        assertEquals(RuntimeDegradedState.EMERGENCY, degradedMode.getState());
        assertNotNull(result);
        assertFalse(result.getSuccess());
    }

    // c-01 — isOutOfMemoryDetected() is derived: true for PRESSURE and
    // EMERGENCY alike while the controller is registered
    @Test
    public void testIsOutOfMemoryDetectedTrueInPressureAndEmergency() {
        io.github.dp3510.core.interfaces.runtime.LxDegradedModeInt degradedMode = ModuleManager.getDegradedMode();
        assertNotNull(degradedMode);

        ModuleManager.resetOutOfMemoryDetectedForTests();
        assertFalse(ModuleManager.isOutOfMemoryDetected());

        degradedMode.transitionTo(RuntimeDegradedState.PRESSURE, "test");
        assertTrue(ModuleManager.isOutOfMemoryDetected(), "PRESSURE must shed like the old boolean");

        degradedMode.transitionTo(RuntimeDegradedState.EMERGENCY, "test");
        assertTrue(ModuleManager.isOutOfMemoryDetected(), "EMERGENCY must shed like the old boolean");
    }

    // c-01 — the test reset restores the controller to NORMAL so tests
    // can simulate a recovered runtime mid-test
    @Test
    public void testResetRestoresNormalDegradedState() {
        io.github.dp3510.core.interfaces.runtime.LxDegradedModeInt degradedMode = ModuleManager.getDegradedMode();
        assertNotNull(degradedMode);

        degradedMode.transitionTo(RuntimeDegradedState.EMERGENCY, "test");
        assertTrue(ModuleManager.isOutOfMemoryDetected());

        ModuleManager.resetOutOfMemoryDetectedForTests();

        assertFalse(ModuleManager.isOutOfMemoryDetected());
        assertEquals(RuntimeDegradedState.NORMAL, degradedMode.getState());
    }

    @Test
    public void testShedGuardsSkipObservabilityWorkWhileDegraded() {
        CountingPerfMetrics countingMetrics = new CountingPerfMetrics();
        ModuleManager.getModuleRegistry().storeModule(LxPerfMetricsInt.class, countingMetrics);

        WorkloadRun run = new WorkloadRun("run-shed", new ShedWorkload());
        TaskRun taskRun = new TaskRun("task-run-shed", 0, new ShedTask(), run);

        ModuleManager.setOutOfMemoryDetected(true);

        // facade record methods — the hot shed surface
        PerfMetricsFacade facade = new PerfMetricsFacade();
        assertTrue(facade.recordTaskStarted("run-shed/task-run-shed").getSuccess());
        assertTrue(facade.recordTaskFinished("run-shed/task-run-shed", "completed").getSuccess());
        assertTrue(facade.recordElements("run-shed/task-run-shed", 5L).getSuccess());
        assertTrue(facade.closeScope("run-shed/task-run-shed").getSuccess());

        // engine emit methods — same flag, plain early return
        ExecutionTaskLogSupport.emitTaskStarted(taskRun);
        ExecutionTaskLogSupport.emitTaskFinished(taskRun, null, 1000L, 3L, null);
        ExecutionTaskLogSupport.emitWorkloadStarted("run-shed");
        ExecutionTaskLogSupport.emitWorkloadFinished(new WorkloadRunResult(
            "run-shed", "shed-workload", WorkloadOutcome.COMPLETED, 1000L,
            1, 1, 0, 0, 3L, null
        ));

        assertEquals(0, countingMetrics.recordCalls.get(), "no metric record may reach the engine while degraded");
    }

    // FAKES
    private static final class CountingPerfMetrics implements LxPerfMetricsInt {

        private final AtomicInteger recordCalls;

        private CountingPerfMetrics(

        ) {
            this.recordCalls = new AtomicInteger(0);
        }

        @Override
        public ProcessingResult<Boolean> registerWorkloadProfile(
            LxWorkloadPerformanceProfileInt profile
        ) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok", true);
        }

        @Override
        public ProcessingResult<Boolean> unregisterWorkloadProfile(
            String workloadId
        ) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok", true);
        }

        @Override
        public ProcessingResult<Boolean> recordTaskLifecycle(
            String scopeKey,
            String phase,
            String outcome
        ) {
            this.recordCalls.incrementAndGet();
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok", true);
        }

        @Override
        public ProcessingResult<Boolean> recordElements(
            String scopeKey,
            long count
        ) {
            this.recordCalls.incrementAndGet();
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok", true);
        }

        @Override
        public ProcessingResult<Boolean> recordWorkerAllocation(
            String scopeKey,
            int allocatedWorkers,
            int activeWorkers
        ) {
            this.recordCalls.incrementAndGet();
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok", true);
        }

        @Override
        public ProcessingResult<Boolean> closeScope(
            String scopeKey
        ) {
            this.recordCalls.incrementAndGet();
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok", true);
        }

        @Override
        public boolean isActive() {
            return true;
        }
    }

    private static class ShedWorkload implements LxWorkloadInt {

        @Override
        public String getWorkloadId() { return "shed-workload"; }
        @Override
        public String getWorkloadName() { return "Shed Workload"; }
        @Override
        public ProcessingResult<List<LxTaskInt>> fetchTasks() {
            return ProcessingResult.success(new ArrayList<>());
        }
        @Override
        public LxWorkloadConfigurationInt getConfiguration() { return null; }
        @Override
        public ProcessingResult<Boolean> validate() {
            return ProcessingResult.success(true);
        }
    }

    private static class ShedTask implements LxTaskInt {

        @Override
        public String getTaskId() { return "shed-task"; }
        @Override
        public LxTaskConfigurationInt getConfiguration() { return null; }
        @Override
        public ProcessingResult<Boolean> validate() {
            return ProcessingResult.success(true);
        }
    }
}
