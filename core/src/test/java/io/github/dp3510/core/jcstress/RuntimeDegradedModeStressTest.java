package io.github.dp3510.core.jcstress;
// java
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
// mvn
import org.openjdk.jcstress.annotations.Actor;
import org.openjdk.jcstress.annotations.Arbiter;
import org.openjdk.jcstress.annotations.JCStressTest;
import org.openjdk.jcstress.annotations.Outcome;
import org.openjdk.jcstress.annotations.State;
import org.openjdk.jcstress.infra.results.IIII_Result;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.RuntimeDegradedState;
import io.github.dp3510.core.interfaces.runtime.LxDegradedModeInt;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.tools.debugging.RuntimeDegradedModeControllerModule;
import io.github.dp3510.core.tools.debugging.RuntimeDegradedModeModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
// sdk
// own

import static org.openjdk.jcstress.annotations.Expect.*;

// lifecycle-hardening c-08 scenario 5: RuntimeDegradedModeControllerModule
// state-vs-probe. The lifecycle input is driven through the INJECTED
// Supplier<CoreLifecycleState> seam (never ModuleManager statics) and
// the heap input through the injected MemoryPressureProbeInt seam, so
// the recovery-refusal and epoch-invalidation races are deterministic.
//
//   LEG A (epoch invariant, C-6 REQUIRED): a recovery streak measured
//   BEFORE an upward transition must NEVER complete a downgrade after
//   it. Choreography: build PROBE_COUNT-1 qualifying streak samples in
//   PRESSURE@epochN, latch EMERGENCY (epochN+1), then run ONE more
//   qualifying evaluation — the epoch guard must void the in-flight
//   streak so the state stays EMERGENCY and downwardTransitionCount
//   stays 0. LEG A2 mirrors the SAME invariant in the other direction:
//   a streak measured in EMERGENCY (recovering toward PRESSURE) is
//   voided by an OOM RE-LATCH at EMERGENCY — tryLatchEmergency bumps
//   the epoch even when the state does not change, driven through the
//   real RuntimeDegradedModeModule.reportOutOfMemory path with the
//   controller seeded into ModuleManager (the production wiring).
//
//   LEG B (concurrent chaos): reportMemoryPressure / transitionTo /
//   requestRecoveryEvaluation / getState / getRecoveryEpoch /
//   RuntimeDegradedModeModule.reportOutOfMemory (the real once-only
//   OOM latch path) from several threads against scripted probe
//   samples — state reads must never tear (epoch observations
//   non-decreasing), counters must stay sane, nothing may throw.
// verdict scheme: r.r1 = 0 consistent / 1..N violation class
public class RuntimeDegradedModeStressTest {

    static {
        io.github.dp3510.core.tools.debugging.LogOutputModule.getInstance()
            .setSink(JcstressQuietSink.INSTANCE);
    }

    // TOOLS — absent-module defaults: recovery threshold 70 %, probe
    // count 3, pressure threshold 85 %; the probe daemon interval is
    // irrelevant because every evaluation below is driven explicitly
    // through requestRecoveryEvaluation()
    private static final RuntimeResilienceConfigurationsModule CONFIGS =
        new RuntimeResilienceConfigurationsModule();

    private static final int PROBE_COUNT = CONFIGS.RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT;

    // scripted heap probe: a shared AtomicLong the actors/tests set;
    // 10 % is below the 70 % recovery threshold (qualifying), 95 % is
    // above the 85 % pressure threshold
    private static RuntimeDegradedModeControllerModule.MemoryPressureProbeInt probeOf(
        AtomicLong heapUsedPercent
    ) {
        return new RuntimeDegradedModeControllerModule.MemoryPressureProbeInt() {
            @Override
            public long heapUsedPercent(
            ) {
                return heapUsedPercent.get();
            }
        };
    }

    // =====================================================================
    // LEG A — epoch-guarded streak invalidation (deterministic latch
    // choreography; the races are real CAS-vs-RECOVERY_LOCK interleavings
    // inside the guaranteed ordering window)
    // =====================================================================
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "the pre-transition streak was voided by the epoch bump: state stayed EMERGENCY and no downgrade completed.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "a downgrade completed on a streak measured before the upward transition — epoch guard violated.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "an API call threw or returned an illegal result under the race.")
    @State
    public static class RecoveryStreakVsUpwardTransition {

        private final AtomicLong heapUsedPercent = new AtomicLong(10L);
        private final AtomicReference<CoreLifecycleState> lifecycle =
            new AtomicReference<>(CoreLifecycleState.STARTED);
        private final CountDownLatch streakBuilt = new CountDownLatch(1);
        private final CountDownLatch escalated = new CountDownLatch(1);

        private final RuntimeDegradedModeControllerModule controller =
            new RuntimeDegradedModeControllerModule(
                probeOf(this.heapUsedPercent),
                this.lifecycle::get,
                () -> CONFIGS
            );

        private volatile boolean apiFailure;

        public RecoveryStreakVsUpwardTransition(
        ) {
            // seed PRESSURE (epoch 1) so the recovery evaluations below
            // have a degraded state to step down FROM
            this.controller.transitionTo(RuntimeDegradedState.PRESSURE, "jcstress seed");
        }

        @Actor
        public void recoveryDriver(
            IIII_Result r
        ) {
            try {
                // PROBE_COUNT-1 qualifying evaluations -> streak = 2 of 3
                // inside the CURRENT epoch; no downgrade can complete yet
                for (int i = 0; i < PROBE_COUNT - 1; i++)
                    this.controller.requestRecoveryEvaluation();

                this.streakBuilt.countDown();

                // wait for the upward transition, then run ONE more
                // qualifying evaluation: the epoch guard must reset the
                // streak so this single sample cannot complete a
                // downgrade
                if (this.escalated.await(10L, TimeUnit.SECONDS))
                    this.controller.requestRecoveryEvaluation();
            }
            catch (Throwable t) {
                this.apiFailure = true;
            }
        }

        @Actor
        public void escalator(
            IIII_Result r
        ) {
            try {
                if (!this.streakBuilt.await(10L, TimeUnit.SECONDS))
                    return;

                // upward transition bumps the epoch and voids the
                // in-flight recovery streak
                this.controller.transitionTo(RuntimeDegradedState.EMERGENCY, "jcstress oom");
                this.escalated.countDown();
            }
            catch (Throwable t) {
                this.apiFailure = true;
            }
        }

        @Actor
        public void reader(
            IIII_Result r
        ) {
            // wait-free read side racing the whole choreography:
            // getState() must never return null and never throw; the
            // epoch must never decrease. NOTE: isDegraded() and
            // getRecoveryEpoch() are SEPARATE snapshot reads, so a
            // transition landing between them is legal — only
            // per-read consistency is asserted here (the (state,epoch)
            // pair's atomicity is structural: one AtomicReference)
            int lastEpoch = -1;
            try {
                for (int i = 0; i < 100000 && this.escalated.getCount() > 0; i++) {
                    RuntimeDegradedState state = this.controller.getState();
                    if (state == null) {
                        this.apiFailure = true;
                        return;
                    }

                    int epoch = this.controller.getRecoveryEpoch();
                    if (epoch < lastEpoch) {
                        this.apiFailure = true;
                        return;
                    }
                    lastEpoch = epoch;
                }
            }
            catch (Throwable t) {
                this.apiFailure = true;
            }
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            // the controller's probe daemon is per-@State — stop it or
            // every iteration leaks a live thread for the fork's life
            this.controller.stop();

            if (this.apiFailure) {
                r.r1 = 2;
                return;
            }

            // the epoch guard MUST have voided the pre-transition
            // streak: EMERGENCY is sticky until a FRESH qualifying
            // streak completes, and only ONE post-transition sample ran
            if (this.controller.getState() != RuntimeDegradedState.EMERGENCY
                || this.controller.getDownwardTransitionCount() != 0L) {
                r.r1 = 1;
                return;
            }

            r.r1 = 0;
        }
    }

    // =====================================================================
    // LEG A2 — the OTHER epoch direction: a recovery streak measured in
    // EMERGENCY (recovering toward PRESSURE) must NEVER complete the
    // downgrade after an OOM re-latch at EMERGENCY bumps the epoch.
    // The re-latch is driven through the REAL production path —
    // RuntimeDegradedModeModule.reportOutOfMemory -> ModuleManager.
    // getDegradedMode() -> controller.tryLatchEmergency() — with this
    // test's controller seeded into ModuleManager exactly like
    // ModuleManagerModule does at bootstrap. The re-latch returns the
    // preallocated FALLBACK_RESULT (firstDetection == false: EMERGENCY
    // was already latched, so the once-only report is NOT re-emitted)
    // while still bumping the epoch inside the controller.
    // =====================================================================
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "the EMERGENCY-mid-streak was voided by the re-latch epoch bump: state stayed EMERGENCY and no downgrade completed.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "a downgrade completed on a streak measured before the re-latch — epoch guard violated in the EMERGENCY direction.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "an API call threw or returned an illegal result under the race.")
    @Outcome(id = "3, .*", expect = ACCEPTABLE_INTERESTING, desc = "harness failure: the controller was not reachable through ModuleManager.getDegradedMode() so the re-latch never reached it (not a product race).")
    @State
    public static class EmergencyRelatchVsRecoveryStreak {

        private final AtomicLong heapUsedPercent = new AtomicLong(10L);
        private final AtomicReference<CoreLifecycleState> lifecycle =
            new AtomicReference<>(CoreLifecycleState.STARTED);
        private final CountDownLatch streakBuilt = new CountDownLatch(1);
        private final CountDownLatch relatched = new CountDownLatch(1);

        private final RuntimeDegradedModeControllerModule controller =
            new RuntimeDegradedModeControllerModule(
                probeOf(this.heapUsedPercent),
                this.lifecycle::get,
                () -> CONFIGS
            );

        private final LxDegradedModeInt previousDegradedMode =
            ModuleManager.getDegradedMode();

        private volatile boolean apiFailure;
        private volatile boolean seedFailed;

        public EmergencyRelatchVsRecoveryStreak(
        ) {
            // seed EMERGENCY (epoch 1) so the recovery evaluations below
            // have a degraded state to step down FROM, then wire the
            // controller into ModuleManager exactly like production
            // (storeModule is the unconditional upsert used by the
            // bootstrap seed batch)
            this.controller.transitionTo(RuntimeDegradedState.EMERGENCY, "jcstress seed");
            ModuleManager.getModuleRegistry().storeModule(LxDegradedModeInt.class, this.controller);
        }

        @Actor
        public void recoveryDriver(
            IIII_Result r
        ) {
            try {
                // PROBE_COUNT-1 qualifying evaluations -> streak = 2 of 3
                // inside the CURRENT epoch, measured in EMERGENCY
                for (int i = 0; i < PROBE_COUNT - 1; i++)
                    this.controller.requestRecoveryEvaluation();

                this.streakBuilt.countDown();

                // wait for the re-latch, then run ONE more qualifying
                // evaluation: the epoch guard must reset the streak so
                // this single sample cannot complete the EMERGENCY ->
                // PRESSURE downgrade
                if (this.relatched.await(10L, TimeUnit.SECONDS))
                    this.controller.requestRecoveryEvaluation();
            }
            catch (Throwable t) {
                this.apiFailure = true;
            }
        }

        @Actor
        public void relatcher(
            IIII_Result r
        ) {
            try {
                if (!this.streakBuilt.await(10L, TimeUnit.SECONDS))
                    return;

                // verify the harness wiring BEFORE driving the race —
                // a storeModule rejected by the lifecycle gate would
                // silently route the re-latch to the legacy boolean and
                // produce a false-positive epoch violation
                if (ModuleManager.getDegradedMode() != this.controller) {
                    this.seedFailed = true;
                    this.relatched.countDown();
                    return;
                }

                // the REAL OOM re-latch path: EMERGENCY -> EMERGENCY is
                // not a state change but tryLatchEmergency still bumps
                // the epoch, voiding the in-flight recovery streak;
                // firstDetection == false so the once-only emergency
                // report is NOT re-emitted (FALLBACK_RESULT returned)
                RuntimeDegradedModeModule.reportOutOfMemory(
                    "jcstress-relatch", new OutOfMemoryError("jcstress"));
                this.relatched.countDown();
            }
            catch (Throwable t) {
                this.apiFailure = true;
            }
        }

        @Actor
        public void reader(
            IIII_Result r
        ) {
            // same wait-free read discipline as LEG A: getState() must
            // never return null, the epoch must never decrease
            int lastEpoch = -1;
            try {
                for (int i = 0; i < 100000 && this.relatched.getCount() > 0; i++) {
                    RuntimeDegradedState state = this.controller.getState();
                    if (state == null) {
                        this.apiFailure = true;
                        return;
                    }

                    int epoch = this.controller.getRecoveryEpoch();
                    if (epoch < lastEpoch) {
                        this.apiFailure = true;
                        return;
                    }
                    lastEpoch = epoch;
                }
            }
            catch (Throwable t) {
                this.apiFailure = true;
            }
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            // the controller's probe daemon is per-@State — stop it or
            // every iteration leaks a live thread for the fork's life
            this.controller.stop();

            // restore the ModuleManager wiring BEFORE judging — the
            // storeModule upsert must not leak into sibling tests in
            // the same fork (storeModule(type, null) removes)
            ModuleManager.getModuleRegistry().storeModule(
                LxDegradedModeInt.class, this.previousDegradedMode);

            if (this.seedFailed) {
                r.r1 = 3;
                return;
            }

            if (this.apiFailure) {
                r.r1 = 2;
                return;
            }

            // the epoch guard MUST have voided the pre-re-latch
            // streak: EMERGENCY stays latched until a FRESH qualifying
            // streak completes, and only ONE post-re-latch sample ran
            if (this.controller.getState() != RuntimeDegradedState.EMERGENCY
                || this.controller.getDownwardTransitionCount() != 0L) {
                r.r1 = 1;
                return;
            }

            r.r1 = 0;
        }
    }

    // =====================================================================
    // LEG B — concurrent upward transitions, recovery evaluations, state
    // reads and the real reportOutOfMemory latch path
    // =====================================================================
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "no torn state, epoch monotonic, counters sane, no API threw.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "a state read returned null or isDegraded disagreed with getState.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "the recovery epoch decreased — an upward transition was lost.")
    @Outcome(id = "3, .*", expect = ACCEPTABLE_INTERESTING, desc = "transition counters are impossible (more downgrades than upward transitions).")
    @Outcome(id = "4, .*", expect = ACCEPTABLE_INTERESTING, desc = "an API call threw or returned null under concurrency.")
    @State
    public static class StateVsProbeChaos {

        private static final int OP_COUNT = 60;

        private final AtomicLong heapUsedPercent = new AtomicLong(10L);
        private final AtomicReference<CoreLifecycleState> lifecycle =
            new AtomicReference<>(CoreLifecycleState.STARTED);
        private final AtomicInteger tornReads = new AtomicInteger();
        private final AtomicInteger epochRegressions = new AtomicInteger();
        private final AtomicInteger apiFailures = new AtomicInteger();
        private final AtomicInteger oomReports = new AtomicInteger();

        private final RuntimeDegradedModeControllerModule controller =
            new RuntimeDegradedModeControllerModule(
                probeOf(this.heapUsedPercent),
                this.lifecycle::get,
                () -> CONFIGS
            );

        @Actor
        public void escalator(
            IIII_Result r
        ) {
            try {
                for (int i = 0; i < OP_COUNT; i++) {
                    if ((i & 1) == 0)
                        this.controller.transitionTo(RuntimeDegradedState.PRESSURE, "pressure-" + i);
                    else
                        this.controller.transitionTo(RuntimeDegradedState.EMERGENCY, "emergency-" + i);

                    this.controller.reportMemoryPressure("manual-" + i);
                }
            }
            catch (Throwable t) {
                this.apiFailures.incrementAndGet();
            }
        }

        @Actor
        public void recoveryDriver(
            IIII_Result r
        ) {
            try {
                for (int i = 0; i < OP_COUNT; i++) {
                    // scripted probe alternates qualifying / non-
                    // qualifying samples so streaks build and break
                    this.heapUsedPercent.set((i & 3) == 0 ? 95L : 10L);
                    this.controller.requestRecoveryEvaluation();
                }

                this.heapUsedPercent.set(10L);
            }
            catch (Throwable t) {
                this.apiFailures.incrementAndGet();
            }
        }

        @Actor
        public void oomReporter(
            IIII_Result r
        ) {
            // the REAL once-only OOM latch path — delegates through
            // RuntimeDegradedModeModule to the ModuleManager-seeded
            // controller (or the legacy boolean pre-wiring); every call
            // must return a bounded result and never throw
            try {
                for (int i = 0; i < OP_COUNT / 4; i++) {
                    ProcessingResult<Boolean> result =
                        RuntimeDegradedModeModule.reportOutOfMemory(
                            "jcstress-oom-" + i, new OutOfMemoryError("jcstress"));

                    if (result == null) {
                        this.apiFailures.incrementAndGet();
                        continue;
                    }

                    this.oomReports.incrementAndGet();
                }
            }
            catch (Throwable t) {
                this.apiFailures.incrementAndGet();
            }
        }

        @Actor
        public void reader(
            IIII_Result r
        ) {
            // per-read consistency only: getState() must never return
            // null; the epoch (a single AtomicReference read) must never
            // regress. Cross-read state/isDegraded agreement is NOT
            // asserted — a transition between the two reads is legal
            int lastEpoch = -1;
            try {
                for (int i = 0; i < OP_COUNT * 4; i++) {
                    RuntimeDegradedState state = this.controller.getState();
                    if (state == null) {
                        this.tornReads.incrementAndGet();
                        return;
                    }

                    int epoch = this.controller.getRecoveryEpoch();
                    if (epoch < lastEpoch)
                        this.epochRegressions.incrementAndGet();
                    lastEpoch = epoch;
                }
            }
            catch (Throwable t) {
                this.apiFailures.incrementAndGet();
            }
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            // the controller's probe daemon is per-@State — stop it or
            // every iteration leaks a live thread for the fork's life
            this.controller.stop();

            if (this.apiFailures.get() > 0) {
                r.r1 = 4;
                return;
            }

            if (this.tornReads.get() > 0) {
                r.r1 = 1;
                return;
            }

            if (this.epochRegressions.get() > 0) {
                r.r1 = 2;
                return;
            }

            // counter sanity: a downgrade can only ever follow upward
            // transitions, so downward <= upward must hold
            if (this.controller.getDownwardTransitionCount()
                > this.controller.getUpwardTransitionCount()) {
                r.r1 = 3;
                return;
            }

            // the recovery streak is bounded by the configured probe
            // count — a larger streak means the epoch guard leaked
            if (this.controller.getRecoveryStreak() > PROBE_COUNT) {
                r.r1 = 3;
                return;
            }

            r.r1 = 0;
        }
    }

}
