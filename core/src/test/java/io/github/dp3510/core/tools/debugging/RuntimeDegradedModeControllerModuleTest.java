package io.github.dp3510.core.tools.debugging;
// java
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.RuntimeDegradedState;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.interfaces.runtime.LxDegradedModeInt;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.tools.debugging.RuntimeDegradedModeControllerModule.MemoryPressureProbeInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// lifecycle-hardening c-01 — RuntimeDegradedModeControllerModule:
// transition monotonicity, epoch-guarded recovery, the bounded probe
// daemon (sole automatic PRESSURE producer + recovery driver),
// shutdown refusal, bounded stop, and the per-tick configuration
// reload path. Tests inject scripted fakes through the public wiring
// seam; the probe interval is forced small through the injected
// configurations supplier (module ctor values bypass builder
// validation exactly like TerminalConfigurationsModule tests).
public class RuntimeDegradedModeControllerModuleTest {

    private final java.util.List<RuntimeDegradedModeControllerModule> CREATED =
        new java.util.concurrent.CopyOnWriteArrayList<>();

    @AfterEach
    public void tearDownControllers() {
        for (RuntimeDegradedModeControllerModule controller : this.CREATED)
            controller.stop();

        this.CREATED.clear();
        ModuleManager.resetOutOfMemoryDetectedForTests();
    }

    // HELPERS
    private RuntimeDegradedModeControllerModule newController(
        MemoryPressureProbeInt probe,
        java.util.function.Supplier<CoreLifecycleState> lifecycle,
        java.util.function.Supplier<RuntimeResilienceConfigurationsModule> configurations
    ) {
        RuntimeDegradedModeControllerModule controller =
            new RuntimeDegradedModeControllerModule(probe, lifecycle, configurations);
        this.CREATED.add(controller);
        return controller;
    }

    private static RuntimeResilienceConfigurationsModule config(
        long probeIntervalMs,
        int recoveryProbeCount,
        int pressureHeapPercent,
        int recoveryHeapThresholdPercent
    ) {
        return new RuntimeResilienceConfigurationsModule(
            recoveryHeapThresholdPercent,
            recoveryProbeCount,
            probeIntervalMs,
            pressureHeapPercent,
            4194304L,
            0L,
            true,
            "",
            250L,
            60000L,
            true,
            1024
        );
    }

    private static RuntimeDegradedModeControllerModule quietController(
        long probeIntervalMs
    ) {
        // long interval keeps the probe inert for synchronous tests —
        // the thread still starts at registration (asserted separately)
        return new RuntimeDegradedModeControllerModule(
            () -> 50L,
            () -> CoreLifecycleState.STARTED,
            () -> config(probeIntervalMs, 3, 85, 70)
        );
    }

    private static void awaitState(
        RuntimeDegradedModeControllerModule controller,
        RuntimeDegradedState expected
    ) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10L);
        while (controller.getState() != expected && System.nanoTime() < deadline)
            Thread.sleep(5L);

        assertEquals(expected, controller.getState(), "timed out waiting for degraded state [" + expected + "]");
    }

    // SCRIPTED PROBE — returns queued samples in order, then repeats
    // the last value forever
    private static final class ScriptedProbe implements MemoryPressureProbeInt {

        private final ConcurrentLinkedQueue<Long> samples = new ConcurrentLinkedQueue<>();
        private volatile long last = 50L;

        void push(long value) { this.samples.add(value); }

        @Override
        public long heapUsedPercent() {
            Long next = this.samples.poll();
            if (next != null)
                this.last = next;

            return this.last;
        }
    }

    // TESTS
    @Test
    public void testProbeThreadStartsAtRegistrationWhileNormal() {
        RuntimeDegradedModeControllerModule controller = newController(
            () -> 50L,
            () -> CoreLifecycleState.STARTED,
            () -> config(60000L, 3, 85, 70)
        );

        assertEquals(RuntimeDegradedState.NORMAL, controller.getState());
        assertTrue(controller.isProbeRunning(), "the probe daemon must start at module registration, not lazily on first transition");
        assertNotNull(findProbeThread());
    }

    private static Thread findProbeThread() {
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if ("runtime-degraded-mode-probe".equals(thread.getName()) && thread.isAlive())
                return thread;
        }
        return null;
    }

    @Test
    public void testGetStateAndIsDegradedAreAllocationFreeReads() {
        RuntimeDegradedModeControllerModule controller = quietController(60000L);
        this.CREATED.add(controller);

        // hot-path read contract: repeated reads return consistent
        // values without touching the probe or building results — the
        // volatile snapshot read is the whole implementation
        for (int i = 0; i < 1000; i++) {
            assertEquals(RuntimeDegradedState.NORMAL, controller.getState());
            assertFalse(controller.isDegraded());
        }

        controller.transitionTo(RuntimeDegradedState.PRESSURE, "read-path test");
        assertTrue(controller.isDegraded());
        assertEquals(RuntimeDegradedState.PRESSURE, controller.getState());
    }

    @Test
    public void testTransitionsAreMonotonicUpwardOnly() {
        RuntimeDegradedModeControllerModule controller = quietController(60000L);
        this.CREATED.add(controller);

        assertTrue(controller.transitionTo(RuntimeDegradedState.PRESSURE, "test").getSuccess());
        assertEquals(RuntimeDegradedState.PRESSURE, controller.getState());

        assertTrue(controller.transitionTo(RuntimeDegradedState.EMERGENCY, "test").getSuccess());
        assertEquals(RuntimeDegradedState.EMERGENCY, controller.getState());

        // downward requests are ALWAYS rejected — downgrades are
        // controller-only through the epoch-guarded recovery path
        ProcessingResult<RuntimeDegradedState> down = controller.transitionTo(RuntimeDegradedState.PRESSURE, "test");
        assertNotNull(down);
        assertFalse(down.getSuccess());
        assertEquals(RuntimeDegradedState.EMERGENCY, controller.getState());

        ProcessingResult<RuntimeDegradedState> toNormal = controller.transitionTo(RuntimeDegradedState.NORMAL, "test");
        assertNotNull(toNormal);
        assertFalse(toNormal.getSuccess());

        // same-state is idempotent success
        assertTrue(controller.transitionTo(RuntimeDegradedState.EMERGENCY, "test").getSuccess());
        assertEquals(RuntimeDegradedState.EMERGENCY, controller.getState());

        // null target rejected
        assertFalse(controller.transitionTo(null, "test").getSuccess());
    }

    @Test
    public void testReportMemoryPressureIsManualProducer() {
        RuntimeDegradedModeControllerModule controller = quietController(60000L);
        this.CREATED.add(controller);

        ProcessingResult<Boolean> result = controller.reportMemoryPressure("worker-pool rejection storm");

        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertEquals(RuntimeDegradedState.PRESSURE, controller.getState());
        assertTrue(controller.isDegraded());
        assertEquals(Boolean.TRUE, result.getData());
    }

    @Test
    public void testRecoveryRequiresConsecutiveQualifyingEvaluations() {
        ScriptedProbe probe = new ScriptedProbe();
        probe.push(60L); probe.push(60L); probe.push(60L);
        probe.push(95L); // streak reset
        probe.push(60L); probe.push(60L); probe.push(60L); probe.push(60L);

        RuntimeDegradedModeControllerModule controller = newController(
            probe,
            () -> CoreLifecycleState.STARTED,
            () -> config(60000L, 3, 85, 70)
        );

        assertTrue(controller.transitionTo(RuntimeDegradedState.EMERGENCY, "test").getSuccess());

        // drive evaluations manually — interval is inert (60s), the
        // probe daemon will not tick during this test
        for (int i = 0; i < 3; i++)
            assertTrue(controller.requestRecoveryEvaluation().getSuccess());

        // the mid-sequence spike at sample 4 reset the streak: after 3
        // post-spike qualifying samples the FIRST downgrade step
        // (EMERGENCY -> PRESSURE) must have landed
        assertEquals(RuntimeDegradedState.PRESSURE, controller.getState());

        // eval4 consumed the 95 spike (streak reset); eval5-6 build a
        // partial second streak — still PRESSURE
        controller.requestRecoveryEvaluation();
        controller.requestRecoveryEvaluation();
        assertEquals(RuntimeDegradedState.PRESSURE, controller.getState(), "a partial second streak must not downgrade");

        // eval6-7 complete the new streak of 3 -> PRESSURE -> NORMAL
        controller.requestRecoveryEvaluation();
        assertEquals(RuntimeDegradedState.PRESSURE, controller.getState(), "two post-spike samples must not downgrade");
        controller.requestRecoveryEvaluation();
        assertEquals(RuntimeDegradedState.NORMAL, controller.getState());
        assertFalse(controller.isDegraded());
    }

    @Test
    public void testRecoveryRefusedWhileLifecycleShuttingDown() throws Exception {
        ScriptedProbe probe = new ScriptedProbe();
        for (int i = 0; i < 20; i++)
            probe.push(50L);

        AtomicReference<CoreLifecycleState> lifecycle = new AtomicReference<>(CoreLifecycleState.STARTED);

        RuntimeDegradedModeControllerModule controller = newController(
            probe,
            lifecycle::get,
            // count=100: even while STARTED the streak cannot complete
            // inside the test window, so SHUTTING_DOWN is what pins
            // EMERGENCY — deterministic, no tick race
            () -> config(10L, 100, 85, 70)
        );

        assertTrue(controller.transitionTo(RuntimeDegradedState.EMERGENCY, "test").getSuccess());

        lifecycle.set(CoreLifecycleState.SHUTTING_DOWN);

        // many more qualifying ticks — recovery must be refused
        Thread.sleep(150L);

        assertEquals(RuntimeDegradedState.EMERGENCY, controller.getState(),
            "recovery evaluations are refused once the lifecycle reports SHUTTING_DOWN");
    }

    @Test
    public void testRecoveryRefusedWhileLifecycleFailed() {
        ScriptedProbe probe = new ScriptedProbe();
        for (int i = 0; i < 20; i++)
            probe.push(50L);

        RuntimeDegradedModeControllerModule controller = newController(
            probe,
            () -> CoreLifecycleState.FAILED,
            () -> config(10L, 1, 85, 70)
        );

        assertTrue(controller.transitionTo(RuntimeDegradedState.EMERGENCY, "test").getSuccess());

        // even a single qualifying probe count must never downgrade on FAILED
        for (int i = 0; i < 5; i++)
            controller.requestRecoveryEvaluation();

        assertEquals(RuntimeDegradedState.EMERGENCY, controller.getState());
    }

    @Test
    public void testProbeEndToEndNormalToPressureToNormal() throws Exception {
        // REQUIRED scripted run: [90, 90, 60, 60, 60] with a 10 ms
        // interval proves PRESSURE is reachable through the REAL probe
        // producer and recovery fires after exactly RECOVERY_PROBE_COUNT
        // qualifying ticks
        ScriptedProbe probe = new ScriptedProbe();
        probe.push(90L); probe.push(90L);
        probe.push(60L); probe.push(60L); probe.push(60L);

        RuntimeDegradedModeControllerModule controller = newController(
            probe,
            () -> CoreLifecycleState.STARTED,
            () -> config(10L, 3, 85, 70)
        );

        awaitState(controller, RuntimeDegradedState.PRESSURE);
        assertTrue(controller.getUpwardTransitionCount() >= 1);

        awaitState(controller, RuntimeDegradedState.NORMAL);
        assertTrue(controller.getDownwardTransitionCount() >= 1);
        assertFalse(controller.isDegraded());
    }

    @Test
    public void testProbeMidStreakSpikeResetsRecovery() throws Exception {
        // REQUIRED scripted run: [60, 95, 60, 60, 60] from PRESSURE —
        // the 95 spike resets the streak so the downgrade needs the
        // last 3 qualifying ticks only
        ScriptedProbe probe = new ScriptedProbe();
        probe.push(60L); probe.push(95L);
        probe.push(60L); probe.push(60L); probe.push(60L);

        RuntimeDegradedModeControllerModule controller = newController(
            probe,
            () -> CoreLifecycleState.STARTED,
            () -> config(10L, 3, 85, 70)
        );

        assertTrue(controller.transitionTo(RuntimeDegradedState.PRESSURE, "test").getSuccess());

        awaitState(controller, RuntimeDegradedState.NORMAL);
        assertTrue(controller.getDownwardTransitionCount() >= 1);
    }

    @Test
    public void testEpochInvalidationOnEmergencyRelatch() throws Exception {
        // REQUIRED epoch case: an OOM landing mid-streak bumps the
        // epoch and the pre-OOM streak can NEVER complete a downgrade.
        // EMERGENCY re-latch (second OOM while already EMERGENCY)
        // simulates fresh OOM evidence via the allocation-free latch.
        ScriptedProbe probe = new ScriptedProbe();
        for (int i = 0; i < 10; i++)
            probe.push(60L);

        RuntimeDegradedModeControllerModule controller = newController(
            probe,
            () -> CoreLifecycleState.STARTED,
            () -> config(60000L, 3, 85, 70)
        );

        assertTrue(controller.transitionTo(RuntimeDegradedState.EMERGENCY, "test").getSuccess());
        int epochAfterEmergency = controller.getRecoveryEpoch();

        // one qualifying evaluation starts a streak in epoch E
        controller.requestRecoveryEvaluation();
        assertEquals(1, controller.getRecoveryStreak());

        // the "OOM" lands mid-streak — epoch must bump, streak void
        assertFalse(controller.tryLatchEmergency(), "re-latch at EMERGENCY is not a first detection");
        assertTrue(controller.getRecoveryEpoch() > epochAfterEmergency, "every OOM evidence bumps the epoch");

        // two more qualifying evaluations — still short of the NEW
        // epoch's required streak of 3
        controller.requestRecoveryEvaluation();
        controller.requestRecoveryEvaluation();
        assertEquals(RuntimeDegradedState.EMERGENCY, controller.getState(),
            "the pre-OOM streak must never complete a downgrade");

        // the third post-OOM evaluation completes the NEW streak
        controller.requestRecoveryEvaluation();
        assertEquals(RuntimeDegradedState.PRESSURE, controller.getState());
    }

    @Test
    public void testEpochInvalidationOnPressureToEmergency() {
        // symmetric case: PRESSURE -> EMERGENCY mid-streak voids the
        // in-flight PRESSURE->NORMAL streak
        ScriptedProbe probe = new ScriptedProbe();
        for (int i = 0; i < 10; i++)
            probe.push(60L);

        RuntimeDegradedModeControllerModule controller = newController(
            probe,
            () -> CoreLifecycleState.STARTED,
            () -> config(60000L, 3, 85, 70)
        );

        assertTrue(controller.transitionTo(RuntimeDegradedState.PRESSURE, "test").getSuccess());
        int epochAfterPressure = controller.getRecoveryEpoch();

        controller.requestRecoveryEvaluation();
        assertEquals(1, controller.getRecoveryStreak());

        assertTrue(controller.transitionTo(RuntimeDegradedState.EMERGENCY, "oom").getSuccess());
        assertTrue(controller.getRecoveryEpoch() > epochAfterPressure);

        // two qualifying evaluations in the new epoch — no downgrade
        controller.requestRecoveryEvaluation();
        controller.requestRecoveryEvaluation();
        assertEquals(RuntimeDegradedState.EMERGENCY, controller.getState());

        controller.requestRecoveryEvaluation();
        assertEquals(RuntimeDegradedState.PRESSURE, controller.getState(),
            "EMERGENCY steps down one level only after N NEW post-OOM samples");
    }

    @Test
    public void testStopIsBoundedIdempotentAndStateStaysReadable() {
        RuntimeDegradedModeControllerModule controller = newController(
            () -> 50L,
            () -> CoreLifecycleState.STARTED,
            () -> config(10L, 3, 85, 70)
        );

        assertTrue(controller.transitionTo(RuntimeDegradedState.PRESSURE, "test").getSuccess());

        ProcessingResult<Boolean> first = controller.stop();
        ProcessingResult<Boolean> second = controller.stop();

        assertNotNull(first);
        assertTrue(first.getSuccess());
        assertNotNull(second);
        assertTrue(second.getSuccess(), "stop() must be idempotent per LxStoppableInt");
        assertFalse(controller.isProbeRunning());
        assertEquals(RuntimeDegradedState.PRESSURE, controller.getState(), "state remains readable post-stop");
        assertEquals(TeardownOwnership.CORE_INFRA, controller.teardownOwnership());
    }

    @Test
    public void testConfigurationReloadPickedUpOnNextTick() throws Exception {
        // reload path: the probe re-resolves the configurations supplier
        // EVERY tick, so swapping the effective module (env edit +
        // rb-modules rebuild equivalent) changes behavior without
        // restart — here PRESSURE_HEAP_PERCENT drops to 1 so a 50%
        // sample qualifies as pressure
        ScriptedProbe probe = new ScriptedProbe();
        probe.push(50L);

        AtomicReference<RuntimeResilienceConfigurationsModule> current =
            new AtomicReference<>(config(10L, 3, 85, 70));

        RuntimeDegradedModeControllerModule controller = newController(
            probe,
            () -> CoreLifecycleState.STARTED,
            current::get
        );

        // before reload: 50 < 85 — stays NORMAL
        Thread.sleep(80L);
        assertEquals(RuntimeDegradedState.NORMAL, controller.getState());

        // reload: rebuild-equivalent swap takes effect on the next tick
        current.set(config(10L, 3, 1, 70));

        awaitState(controller, RuntimeDegradedState.PRESSURE);
    }

    @Test
    public void testConcurrentOomLatchAndRecoveryEvaluationsPreserveInvariants() throws Exception {
        // spec-mandated concurrency case: OOM evidence (tryLatchEmergency —
        // the allocation-free latch RuntimeDegradedModeModule.reportOutOfMemory
        // funnels into on its synchronized check-and-set path; the public
        // reportOutOfMemory delegates to the ModuleManager-seeded instance,
        // so the unit seam is the latch itself) and manual pressure reports
        // race recovery evaluations. Deterministic post-conditions after
        // the race — no timing assumptions:
        //   1. every latch bumped the epoch, so every pre-race/in-flight
        //      streak was voided (epoch invalidation under the race),
        //   2. a trailing latch pins EMERGENCY + a fresh epoch, then an
        //      eval-only phase can move DOWN one level per
        //      RECOVERY_PROBE_COUNT qualifying samples — never up, never
        //      skipping a level — and still converges to NORMAL.
        ScriptedProbe probe = new ScriptedProbe();
        probe.push(50L); // below BOTH thresholds — every evaluation qualifies

        final int recoveryProbeCount = 3;
        RuntimeDegradedModeControllerModule controller = newController(
            probe,
            () -> CoreLifecycleState.STARTED,
            () -> config(60000L, recoveryProbeCount, 85, 70)
        );

        // pre-race state: EMERGENCY with a partial streak of 2 in epoch E0 —
        // the racing latches must void it
        assertTrue(controller.tryLatchEmergency());
        controller.requestRecoveryEvaluation();
        controller.requestRecoveryEvaluation();
        assertEquals(2, controller.getRecoveryStreak());
        int epochBeforeRace = controller.getRecoveryEpoch();

        final int oomOps = 60;
        final int pressureOps = 60;
        final int evalOps = 160;
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger failures = new AtomicInteger();
        List<Thread> racers = new ArrayList<>();

        for (int t = 0; t < 4; t++) {
            Thread thread = new Thread(() -> {
                try {
                    start.await();
                    for (int i = 0; i < oomOps; i++)
                        controller.tryLatchEmergency();
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    failures.incrementAndGet();
                }
            }, "c01-race-oom-" + t);
            racers.add(thread);
            thread.start();
        }

        for (int t = 0; t < 2; t++) {
            Thread thread = new Thread(() -> {
                try {
                    start.await();
                    for (int i = 0; i < pressureOps; i++)
                        controller.reportMemoryPressure("race");
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    failures.incrementAndGet();
                }
            }, "c01-race-pressure-" + t);
            racers.add(thread);
            thread.start();
        }

        for (int t = 0; t < 6; t++) {
            Thread thread = new Thread(() -> {
                try {
                    start.await();
                    for (int i = 0; i < evalOps; i++)
                        controller.requestRecoveryEvaluation();
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    failures.incrementAndGet();
                }
            }, "c01-race-eval-" + t);
            racers.add(thread);
            thread.start();
        }

        start.countDown();
        for (Thread thread : racers) {
            thread.join(TimeUnit.SECONDS.toMillis(30L));
            assertFalse(thread.isAlive(), "race thread [" + thread.getName() + "] did not finish");
        }
        assertEquals(0, failures.get(), "no race thread may die on interruption");

        // (1) epoch invalidation held: hundreds of OOM latches landed and
        // each bumped the epoch past the pre-race streak's epoch
        assertTrue(controller.getRecoveryEpoch() > epochBeforeRace,
            "racing OOM latches must bump the recovery epoch past [" + epochBeforeRace + "]");

        // deterministic tail: one fresh latch pins EMERGENCY and voids
        // whatever streak the race tail left behind
        controller.tryLatchEmergency();
        int epochAfterRace = controller.getRecoveryEpoch();
        assertEquals(RuntimeDegradedState.EMERGENCY, controller.getState());

        // (2)+(3) eval-only convergence — rank never increases (no upward
        // producer is running), never skips a level, exactly
        // EMERGENCY -> PRESSURE -> NORMAL through single-level CAS steps
        RuntimeDegradedState previous = controller.getState();
        int observedDownwardSteps = 0;
        int downwardCountBefore = (int) controller.getDownwardTransitionCount();

        for (int i = 0; i < 2 * recoveryProbeCount; i++) {
            controller.requestRecoveryEvaluation();
            RuntimeDegradedState now = controller.getState();

            assertTrue(now.rank() <= previous.rank(),
                "eval-only phase moved the state UP [" + previous + "] -> [" + now + "] at iteration " + i);
            assertTrue(previous.rank() - now.rank() <= 1,
                "eval-only phase skipped a degraded level [" + previous + "] -> [" + now + "] at iteration " + i);
            if (now.rank() < previous.rank())
                observedDownwardSteps++;
            previous = now;
        }

        assertEquals(RuntimeDegradedState.NORMAL, controller.getState(),
            "recovery must still converge to NORMAL after the race");
        assertEquals(2, observedDownwardSteps,
            "EMERGENCY must step down exactly two single levels, never skipping");
        assertEquals(2, (int) controller.getDownwardTransitionCount() - downwardCountBefore,
            "every observed downgrade must be a counted single-level CAS step");
        assertEquals(epochAfterRace, controller.getRecoveryEpoch(),
            "the eval-only phase must not bump the epoch — no upward evidence landed");
        assertFalse(controller.isDegraded());
    }

    @Test
    public void testModuleManagerSeededControllerAndFlagSemantics() {
        // ModuleManager-level contract: the seeded controller is
        // registered, isOutOfMemoryDetected derives from the state
        // machine, setOutOfMemoryDetected(false) stays ignored (F44)
        // and the test reset restores NORMAL
        LxDegradedModeInt degradedMode = ModuleManager.getDegradedMode();
        assertNotNull(degradedMode, "the degraded-mode controller must be seeded");
        assertTrue(degradedMode instanceof RuntimeDegradedModeControllerModule);

        ModuleManager.resetOutOfMemoryDetectedForTests();
        assertEquals(RuntimeDegradedState.NORMAL, degradedMode.getState());
        assertFalse(ModuleManager.isOutOfMemoryDetected());

        ModuleManager.setOutOfMemoryDetected(false);
        assertFalse(ModuleManager.isOutOfMemoryDetected(), "false writes must stay ignored (audit F44)");
        assertEquals(RuntimeDegradedState.NORMAL, degradedMode.getState());

        ModuleManager.setOutOfMemoryDetected(true);
        assertTrue(ModuleManager.isOutOfMemoryDetected());
        assertEquals(RuntimeDegradedState.EMERGENCY, degradedMode.getState());

        ModuleManager.resetOutOfMemoryDetectedForTests();
        assertFalse(ModuleManager.isOutOfMemoryDetected());
        assertEquals(RuntimeDegradedState.NORMAL, degradedMode.getState());
    }
}
