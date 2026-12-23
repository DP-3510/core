package io.github.dp3510.core.execution;
// java
import java.util.concurrent.atomic.AtomicReference;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.RuntimeDegradedState;
import io.github.dp3510.core.execution.spi.WorkerPoolInt;
import io.github.dp3510.core.execution.models.ExecutionTask;
import io.github.dp3510.core.interfaces.runtime.LxDegradedModeInt;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.terminal.ControlPlaneCommandIds;
import io.github.dp3510.core.terminal.TerminalCommandControllerModule;
import io.github.dp3510.core.terminal.engine.EngineTestFixtures;
import io.github.dp3510.core.terminal.tools.CommandInputStreamModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// lifecycle-hardening c-03 — gate-level coverage: the admission
// policy is consulted at ExecutionWorkerPoolModule.submit (BEFORE
// queue acceptance, AUD-001 preserved), ExecutionManagerModule
// runWorkload (before task-run slot allocation),
// TerminalCommandControllerModule.startCommand (control-plane
// allowlist classification) and CommandInputStreamModule.writeLine
// (pending-command-aware). Degraded state is driven through a fake
// LxDegradedModeInt swapped into the typed registry; lifecycle
// through the a-01 mirror's test setter.
public class AdmissionControlGateTest {

    private LxDegradedModeInt previousDegradedMode;
    private RuntimeResilienceConfigurationsModule previousConfigurations;
    private CoreLifecycleState previousLifecycle;
    private final FakeDegradedMode DEGRADED = new FakeDegradedMode();

    // HELPERS
    private static final class FakeDegradedMode implements LxDegradedModeInt {
        private final AtomicReference<RuntimeDegradedState> STATE =
            new AtomicReference<>(RuntimeDegradedState.NORMAL);

        @Override
        public RuntimeDegradedState getState() { return this.STATE.get(); }

        @Override
        public boolean isDegraded() { return getState() != RuntimeDegradedState.NORMAL; }

        @Override
        public ProcessingResult<Boolean> reportMemoryPressure(String context) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "fake", true);
        }

        @Override
        public ProcessingResult<Boolean> reportOutOfMemory(String context, OutOfMemoryError error) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "fake", true);
        }

        @Override
        public ProcessingResult<Boolean> requestRecoveryEvaluation() {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "fake", true);
        }

        @Override
        public ProcessingResult<RuntimeDegradedState> transitionTo(
            RuntimeDegradedState target,
            String reason
        ) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "fake", target);
        }
    }

    @BeforeEach
    public void saveModuleState() {
        this.previousDegradedMode = ModuleManager.getDegradedMode();
        this.previousConfigurations =
            ModuleManager.getModule(RuntimeResilienceConfigurationsModule.class);
        this.previousLifecycle = ModuleManager.getCoreLifecycleState();

        this.DEGRADED.STATE.set(RuntimeDegradedState.NORMAL);

        // the seeded default policy resolves degraded state live
        // through ModuleManager.getDegradedMode() — swap in the fake
        ModuleManager.replaceModule(LxDegradedModeInt.class, this.DEGRADED);
    }

    @AfterEach
    public void restoreModuleState() {
        // restore the lifecycle mirror FIRST — terminal states deny
        // module-store mutations at the store gate
        ModuleManager.setCoreLifecycleStatusForTests(
            this.previousLifecycle != null ? this.previousLifecycle : CoreLifecycleState.NOT_STARTED,
            "test restore"
        );

        if (this.previousDegradedMode != null)
            ModuleManager.replaceModule(LxDegradedModeInt.class, this.previousDegradedMode);
        else
            ModuleManager.removeModule(LxDegradedModeInt.class);

        if (this.previousConfigurations != null)
            ModuleManager.replaceModule(RuntimeResilienceConfigurationsModule.class, this.previousConfigurations);
        else
            ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
    }

    private static ExecutionTask task(
        String description
    ) {
        return new ExecutionTask("gate-test", description, new Runnable() {
            @Override
            public void run() {
            }
        });
    }

    // POOL GATE — EMERGENCY rejects submit with an error result and
    // the queue stays empty (acceptance never reached)
    @Test
    public void poolSubmitRejectedUnderEmergency() {
        ExecutionWorkerPoolModule pool = new ExecutionWorkerPoolModule();

        try {
            this.DEGRADED.STATE.set(RuntimeDegradedState.EMERGENCY);

            ProcessingResult<Boolean> rejected = pool.submit(task("emergency-task"));
            assertFalse(rejected.getSuccess(), "EMERGENCY must reject pool submissions");
            assertTrue(rejected.getMessage() != null
                && rejected.getMessage().contains("admission rejected"),
                "rejection must carry the admission reason, got [" + rejected.getMessage() + "]");

            assertEquals(0, pool.getQueuedCount().getData(),
                "a rejected submit must never reach the queue (AUD-001)");
        }
        finally {
            pool.shutdown(2000L);
        }
    }

    @Test
    public void poolSubmitAdmittedUnderNormal() {
        ExecutionWorkerPoolModule pool = new ExecutionWorkerPoolModule();

        try {
            ProcessingResult<Boolean> admitted = pool.submit(task("normal-task"));
            assertTrue(admitted.getSuccess(), "NORMAL must admit pool submissions");
        }
        finally {
            pool.shutdown(2000L);
        }
    }

    // POOL GATE — SHUTTING_DOWN lifecycle rejects even control-plane-
    // exempt kinds (pool submissions are never control-plane)
    @Test
    public void poolSubmitRejectedUnderShuttingDown() {
        ExecutionWorkerPoolModule pool = new ExecutionWorkerPoolModule();

        try {
            ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.SHUTTING_DOWN, "test");

            ProcessingResult<Boolean> rejected = pool.submit(task("shutdown-task"));
            assertFalse(rejected.getSuccess(), "SHUTTING_DOWN must reject pool submissions");
            assertEquals(0, pool.getQueuedCount().getData());
        }
        finally {
            pool.shutdown(2000L);
        }
    }

    // RUN-ENTRY GATE — rejection surfaces as a normal error result
    // BEFORE the workload registry lookup ("not registered" must NOT
    // be the failure reason)
    @Test
    public void runWorkloadRejectedUnderEmergency() {
        WorkerPoolInt workerPool = new ExecutionWorkerPoolModule();
        ExecutionManagerModule manager = new ExecutionManagerModule(
            workerPool, null, null, null);

        try {
            this.DEGRADED.STATE.set(RuntimeDegradedState.EMERGENCY);

            ProcessingResult<String> result = manager.runWorkload("wl-does-not-exist");
            assertFalse(result.getSuccess(), "EMERGENCY must reject runWorkload");
            assertTrue(result.getMessage() != null
                && result.getMessage().contains("admission rejected"),
                "rejection must come from the admission gate, got [" + result.getMessage() + "]");
            assertFalse(result.getMessage().contains("not registered"),
                "the admission gate must fire before the registry lookup");
        }
        finally {
            workerPool.shutdown(2000L);
        }
    }

    // COMMAND GATE — a normal command is rejected under EMERGENCY
    // while control-plane commands (gc, *-stats) stay admissible
    @Test
    public void startCommandAdmissionClassification() throws Exception {
        TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);

        // daemon command threads + instantly-completing FakeCommands —
        // no stop hook exists on the controller
        this.DEGRADED.STATE.set(RuntimeDegradedState.EMERGENCY);

            EngineTestFixtures.FakeCommand worker = new EngineTestFixtures.FakeCommand();
            ProcessingResult<Boolean> rejected = controller.startCommand(
                EngineTestFixtures.invocation("id-worker", "worker-cmd"), worker);
            assertFalse(rejected.getSuccess(), "EMERGENCY must reject non-control-plane commands");
            assertTrue(rejected.getMessage() != null
                && rejected.getMessage().contains("admission rejected"),
                "rejection must carry the admission reason, got [" + rejected.getMessage() + "]");

            // control-plane classification is caller-side: gc and a
            // *-stats id admit under EMERGENCY
            assertTrue(ControlPlaneCommandIds.isControlPlane("gc"));
            assertTrue(ControlPlaneCommandIds.isControlPlane("res-stats"));
            assertTrue(ControlPlaneCommandIds.isControlPlane("help"));
            assertTrue(ControlPlaneCommandIds.isControlPlane("stop"));
            assertFalse(ControlPlaneCommandIds.isControlPlane("worker-cmd"));
            assertFalse(ControlPlaneCommandIds.isControlPlane("exe-status"),
                "*-status ids are NOT on the pinned *-stats allowlist");

            EngineTestFixtures.FakeCommand gc = new EngineTestFixtures.FakeCommand();
            ProcessingResult<Boolean> gcResult = controller.startCommand(
                EngineTestFixtures.invocation("id-gc", "gc"), gc);
            assertTrue(gcResult.getSuccess(), "gc must stay admissible under EMERGENCY");

            EngineTestFixtures.FakeCommand stats = new EngineTestFixtures.FakeCommand();
            ProcessingResult<Boolean> statsResult = controller.startCommand(
                EngineTestFixtures.invocation("id-stats", "res-stats"), stats);
            assertTrue(statsResult.getSuccess(), "*-stats must stay admissible under EMERGENCY");

            // NORMAL admits the ordinary command again
            this.DEGRADED.STATE.set(RuntimeDegradedState.NORMAL);
            EngineTestFixtures.FakeCommand worker2 = new EngineTestFixtures.FakeCommand();
            assertTrue(controller.startCommand(
                EngineTestFixtures.invocation("id-worker2", "worker-cmd"), worker2).getSuccess());
    }

    // INPUT-LANE GATE — writeLine rejects non-control-plane input
    // under EMERGENCY but admits pending-command-aware control-plane
    // lines under EVERY state; PRESSURE admits ordinary lines
    @Test
    public void writeLineAdmissionPendingCommandAware() {
        CommandInputStreamModule stream = new CommandInputStreamModule();

        try {
            this.DEGRADED.STATE.set(RuntimeDegradedState.EMERGENCY);

            assertFalse(stream.writeLine("ordinary").getSuccess(),
                "EMERGENCY must reject ordinary input lines");
            assertTrue(stream.writeLine("control-plane", true).getSuccess(),
                "control-plane pending-command lines admit under EMERGENCY");

            this.DEGRADED.STATE.set(RuntimeDegradedState.PRESSURE);
            assertTrue(stream.writeLine("ordinary-pressure").getSuccess(),
                "PRESSURE admits ordinary input lines (bounded queue caps them)");

            ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.TERMINATED, "test");
            assertFalse(stream.writeLine("after-terminal").getSuccess(),
                "TERMINATED lifecycle must reject ordinary input lines");
            assertTrue(stream.writeLine("control-plane-terminal", true).getSuccess(),
                "admitted control-plane pending lines admit under every state");
        }
        finally {
            stream.close();
        }
    }

    // EXTRA IDS — the RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS
    // knob extends the allowlist live; malformed segments are ignored
    // and counted, never fatal
    @Test
    public void controlPlaneExtraCommandIds() {
        RuntimeResilienceConfigurationsModule extended =
            new RuntimeResilienceConfigurationsModule(
                70, 3, 30000L, 85, 4194304L,
                0L, true, "my-cmd, bad id!",
                250L, 60000L, true, 1024
            );

        // typed replaceModule is update-only — register when absent
        if (!ModuleManager.replaceModule(RuntimeResilienceConfigurationsModule.class, extended))
            ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, extended);

        try {
            assertTrue(ControlPlaneCommandIds.isControlPlane("my-cmd"),
                "extra id must classify as control-plane");
            assertTrue(ControlPlaneCommandIds.isControlPlane("$ my-cmd"),
                "extra id normalization must strip the $ alias");
            assertFalse(ControlPlaneCommandIds.isControlPlane("other-cmd"));
            assertTrue(ControlPlaneCommandIds.getUnknownExtraIdCount() >= 1,
                "malformed extra id segments must be counted");
        }
        finally {
            if (this.previousConfigurations != null)
                ModuleManager.replaceModule(RuntimeResilienceConfigurationsModule.class, this.previousConfigurations);
            else
                ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
        }
    }
}
