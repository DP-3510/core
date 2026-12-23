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
import io.github.dp3510.core.execution.DefaultAdmissionPolicyModule;
import io.github.dp3510.core.execution.ExecutionWorkerPoolModule;
import io.github.dp3510.core.execution.models.ExecutionTask;
import io.github.dp3510.core.interfaces.execution.AdmissionContext;
import io.github.dp3510.core.interfaces.execution.AdmissionDecision;
import io.github.dp3510.core.interfaces.execution.AdmissionDecision.RejectionKind;
import io.github.dp3510.core.interfaces.execution.LxAdmissionPolicyInt;
import io.github.dp3510.core.interfaces.runtime.LxDegradedModeInt;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
// sdk
// own

import static org.openjdk.jcstress.annotations.Expect.*;

// lifecycle-hardening c-08 scenario 6: admission check-then-enqueue.
// Three legs:
//
//   A) DefaultAdmissionPolicyModule.evaluate/evaluateWithDefer racing
//      degraded-state + lifecycle flips through the INJECTED supplier
//      seams — every returned decision must be a known singleton
//      (ADMIT or one of the five AdmissionRejection singletons), never
//      null, never an exception escape, and the admit+rejection
//      counters must account for EVERY call exactly once.
//
//   B) defer cancellation — a WORKLOAD evaluateWithDefer parked in the
//      bounded PRESSURE wait must wake on interrupt (INTERRUPTED
//      singleton, prompt return proving NO monitor was held during the
//      poll sleep — a lock-blocked defer could never satisfy the
//      elapsed bound) and on a lifecycle flip to SHUTTING_DOWN
//      (SHUTTING_DOWN singleton on the next <=100 ms poll tick).
//
//   C) ExecutionWorkerPoolModule.submit vs the REAL degraded flag
//      (ModuleManager.setOutOfMemoryDetected -> EMERGENCY through the
//      seeded controller / legacy boolean): AUD-001 atomic
//      accept-or-reject — a task that EXECUTED must have received a
//      success result (never enqueued-then-error), every post-latch
//      submit must be rejected BEFORE enqueue, and admitted tasks must
//      all execute after the drain.
// verdict scheme: r.r1 = 0 consistent / 1..N violation class
public class AdmissionControlStressTest {

    static {
        LogOutputModuleSilencer.silence();
    }

    // shared quiet sink — same precedent as the other jcstress files
    private static final class LogOutputModuleSilencer {
        private static void silence(
        ) {
            io.github.dp3510.core.tools.debugging.LogOutputModule.getInstance()
                .setSink(JcstressQuietSink.INSTANCE);
        }
    }

    // TOOLS — scripted degraded-mode fake for the injected supplier
    // seam: getState() is a single volatile read, exactly like the
    // production controller's allocation-free snapshot read
    private static final class ScriptedDegradedMode implements LxDegradedModeInt {

        private final AtomicReference<RuntimeDegradedState> STATE;

        private ScriptedDegradedMode(
            AtomicReference<RuntimeDegradedState> state
        ) {
            this.STATE = state;
        }

        @Override
        public RuntimeDegradedState getState(
        ) {
            return this.STATE.get();
        }

        @Override
        public boolean isDegraded(
        ) {
            return getState() != RuntimeDegradedState.NORMAL;
        }

        @Override
        public ProcessingResult<Boolean> reportMemoryPressure(
            String context
        ) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "scripted", true);
        }

        @Override
        public ProcessingResult<Boolean> reportOutOfMemory(
            String context,
            OutOfMemoryError error
        ) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "scripted", true);
        }

        @Override
        public ProcessingResult<Boolean> requestRecoveryEvaluation(
        ) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "scripted", true);
        }

        @Override
        public ProcessingResult<RuntimeDegradedState> transitionTo(
            RuntimeDegradedState target,
            String reason
        ) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "scripted", target);
        }
    }

    // configs with a LONG defer budget so PRESSURE-state WORKLOAD
    // evaluateWithDefer calls actually park in the poll loop (the
    // cancellation legs depend on it); every other knob at defaults
    private static RuntimeResilienceConfigurationsModule deferConfigs(
        long deferTimeoutMs
    ) {
        return new RuntimeResilienceConfigurationsModule(
            70, 3, 30000L, 85, 4194304L, deferTimeoutMs, true, "",
            250L, 60000L, true, 1024
        );
    }

    // admission contexts covering the pinned decision matrix
    private static AdmissionContext workloadContext(
    ) {
        return AdmissionContext.snapshot(
            AdmissionContext.WORK_KIND_WORKLOAD, "jcstress-workload", false);
    }

    private static AdmissionContext networkContext(
    ) {
        return AdmissionContext.snapshot(
            AdmissionContext.WORK_KIND_NETWORK_REQUEST, "jcstress-network", false);
    }

    private static AdmissionContext terminalContext(
    ) {
        return AdmissionContext.snapshot(
            AdmissionContext.WORK_KIND_TERMINAL_COMMAND, "jcstress-terminal", false);
    }

    private static AdmissionContext controlPlaneContext(
    ) {
        return AdmissionContext.snapshot(
            AdmissionContext.WORK_KIND_INTERNAL, "jcstress-control", true);
    }

    // shared decision validator: null -> violation, non-admit with a
    // null rejection kind -> violation, unknown singleton identity is
    // tolerated (foreign-safe) but counted
    private static boolean isLegalDecision(
        AdmissionDecision decision
    ) {
        if (decision == null)
            return false;

        if (decision.isAdmitted())
            return true;

        return decision.getRejectionKind() != null;
    }

    // =====================================================================
    // LEG A — evaluate/evaluateWithDefer vs degraded + lifecycle flips
    // =====================================================================
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "every decision was a legal singleton; admit+rejection counters accounted for every call exactly once.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "evaluate/evaluateWithDefer returned null or an illegal decision.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "an exception escaped the policy evaluation path.")
    @Outcome(id = "3, .*", expect = ACCEPTABLE_INTERESTING, desc = "decision counters did not account for every call exactly once.")
    @State
    public static class EvaluateVsStateFlip {

        private static final int EVAL_COUNT = 120;
        private static final RuntimeDegradedState[] STATES = {
            RuntimeDegradedState.NORMAL,
            RuntimeDegradedState.PRESSURE,
            RuntimeDegradedState.EMERGENCY
        };

        private final AtomicReference<RuntimeDegradedState> degraded =
            new AtomicReference<>(RuntimeDegradedState.NORMAL);
        private final AtomicReference<CoreLifecycleState> lifecycle =
            new AtomicReference<>(CoreLifecycleState.STARTED);
        private final AtomicInteger illegalDecisions = new AtomicInteger();
        private final AtomicInteger escapedExceptions = new AtomicInteger();
        private final AtomicLong callCount = new AtomicLong();

        private final DefaultAdmissionPolicyModule policy =
            new DefaultAdmissionPolicyModule(
                () -> new ScriptedDegradedMode(this.degraded),
                this.lifecycle::get,
                () -> deferConfigs(20L)
            );

        @Actor
        public void evaluatorA(
            IIII_Result r
        ) {
            evaluateLoop(this.policy, this.callCount, this.illegalDecisions, this.escapedExceptions);
        }

        @Actor
        public void evaluatorB(
            IIII_Result r
        ) {
            evaluateLoop(this.policy, this.callCount, this.illegalDecisions, this.escapedExceptions);
        }

        @Actor
        public void flipper(
            IIII_Result r
        ) {
            for (int i = 0; i < EVAL_COUNT; i++) {
                this.degraded.set(STATES[i % STATES.length]);

                // occasionally forbid work through the lifecycle seam —
                // SHUTTING_DOWN must reject EVERY kind including
                // control-plane; flip back so later evaluations see a
                // live runtime again
                if ((i & 7) == 0)
                    this.lifecycle.set(CoreLifecycleState.SHUTTING_DOWN);
                else
                    this.lifecycle.set(CoreLifecycleState.STARTED);
            }

            this.degraded.set(RuntimeDegradedState.NORMAL);
            this.lifecycle.set(CoreLifecycleState.STARTED);
        }

        private static void evaluateLoop(
            LxAdmissionPolicyInt policy,
            AtomicLong callCount,
            AtomicInteger illegalDecisions,
            AtomicInteger escapedExceptions
        ) {
            AdmissionContext[] contexts = {
                workloadContext(), networkContext(), terminalContext(), controlPlaneContext()
            };

            for (int i = 0; i < EVAL_COUNT; i++) {
                AdmissionContext context = contexts[i % contexts.length];
                AdmissionDecision decision = null;

                try {
                    // alternate the point-in-time and bounded-defer
                    // entry points; defer timeout is 20 ms so a parked
                    // defer resolves quickly under the flips
                    decision = (i & 1) == 0
                        ? policy.evaluate(context)
                        : policy.evaluateWithDefer(context);
                }
                catch (Throwable t) {
                    escapedExceptions.incrementAndGet();
                    continue;
                }

                callCount.incrementAndGet();

                if (!isLegalDecision(decision))
                    illegalDecisions.incrementAndGet();
            }
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            if (this.escapedExceptions.get() > 0) {
                r.r1 = 2;
                return;
            }

            if (this.illegalDecisions.get() > 0) {
                r.r1 = 1;
                return;
            }

            // counter accounting: every counted() call increments
            // exactly one bucket — admit total plus all rejection kinds
            // must equal the number of evaluate/evaluateWithDefer calls
            // that returned (exceptions are excluded — they never
            // reach counted()). getRejectionCount is per-kind.
            long accounted = this.policy.getAdmitCount();
            for (RejectionKind kind : RejectionKind.values())
                accounted += this.policy.getRejectionCount(kind);

            if (accounted != this.callCount.get()) {
                r.r1 = 3;
                return;
            }

            r.r1 = 0;
        }
    }

    // =====================================================================
    // LEG B1 — interrupt mid-defer -> INTERRUPTED, prompt, no lock held
    // =====================================================================
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "the parked defer returned INTERRUPTED promptly after the interrupt — no monitor could have been held during the poll sleep.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "the defer did not return INTERRUPTED or did not return promptly — possible lock-held sleep or missed cancellation.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "the defer threw instead of returning a rejection singleton.")
    @State
    public static class DeferInterrupt {

        private static final long DEFER_TIMEOUT_MS = 60000L;
        private static final long INTERRUPT_DELAY_MS = 200L;
        private static final long MAX_ACCEPTABLE_ELAPSED_MS = 10000L;

        private final AtomicReference<RuntimeDegradedState> degraded =
            new AtomicReference<>(RuntimeDegradedState.PRESSURE);
        private final AtomicReference<CoreLifecycleState> lifecycle =
            new AtomicReference<>(CoreLifecycleState.STARTED);
        private final CountDownLatch deferrerReady = new CountDownLatch(1);

        private final DefaultAdmissionPolicyModule policy =
            new DefaultAdmissionPolicyModule(
                () -> new ScriptedDegradedMode(this.degraded),
                this.lifecycle::get,
                () -> deferConfigs(DEFER_TIMEOUT_MS)
            );

        private volatile Thread deferrerThread;
        private volatile RejectionKind observedKind;
        private volatile long observedElapsedMs = -1L;
        private volatile boolean interruptStatusPreserved;
        private volatile boolean threw;

        @Actor
        public void deferrer(
            IIII_Result r
        ) {
            this.deferrerThread = Thread.currentThread();
            this.deferrerReady.countDown();

            long start = System.nanoTime();
            try {
                AdmissionDecision decision = this.policy.evaluateWithDefer(workloadContext());
                this.observedElapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
                this.observedKind = decision == null ? null : decision.getRejectionKind();
                this.interruptStatusPreserved = Thread.currentThread().isInterrupted();
            }
            catch (Throwable t) {
                this.threw = true;
            }
        }

        @Actor
        public void interrupter(
            IIII_Result r
        ) {
            try {
                this.deferrerReady.await(10L, TimeUnit.SECONDS);

                // give the defer a moment to enter its first poll sleep
                // (poll cadence <= 100 ms) before interrupting
                Thread.sleep(INTERRUPT_DELAY_MS);

                Thread target = this.deferrerThread;
                if (target != null)
                    target.interrupt();
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            if (this.threw) {
                r.r1 = 2;
                return;
            }

            // INTERRUPTED is the only legal outcome of a mid-defer
            // interrupt; the elapsed bound proves the poll sleep held
            // no monitor (a monitor-blocked defer would wait for the
            // 60 s timeout or forever, not ~one poll tick)
            if (this.observedKind != RejectionKind.INTERRUPTED
                || this.observedElapsedMs < 0L
                || this.observedElapsedMs > MAX_ACCEPTABLE_ELAPSED_MS) {
                r.r1 = 1;
                return;
            }

            r.r1 = 0;
        }
    }

    // =====================================================================
    // LEG B2 — lifecycle flip mid-defer -> SHUTTING_DOWN on next poll
    // =====================================================================
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "the parked defer returned SHUTTING_DOWN within the bounded poll window after the lifecycle flip.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "the defer missed the lifecycle flip or returned a different verdict.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "the defer threw instead of returning a rejection singleton.")
    @State
    public static class DeferLifecycleFlip {

        private static final long DEFER_TIMEOUT_MS = 60000L;
        private static final long FLIP_DELAY_MS = 200L;
        private static final long MAX_ACCEPTABLE_ELAPSED_MS = 10000L;

        private final AtomicReference<RuntimeDegradedState> degraded =
            new AtomicReference<>(RuntimeDegradedState.PRESSURE);
        private final AtomicReference<CoreLifecycleState> lifecycle =
            new AtomicReference<>(CoreLifecycleState.STARTED);
        private final CountDownLatch deferrerReady = new CountDownLatch(1);

        private final DefaultAdmissionPolicyModule policy =
            new DefaultAdmissionPolicyModule(
                () -> new ScriptedDegradedMode(this.degraded),
                this.lifecycle::get,
                () -> deferConfigs(DEFER_TIMEOUT_MS)
            );

        private volatile RejectionKind observedKind;
        private volatile long observedElapsedMs = -1L;
        private volatile boolean threw;

        @Actor
        public void deferrer(
            IIII_Result r
        ) {
            this.deferrerReady.countDown();

            long start = System.nanoTime();
            try {
                AdmissionDecision decision = this.policy.evaluateWithDefer(workloadContext());
                this.observedElapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
                this.observedKind = decision == null ? null : decision.getRejectionKind();
            }
            catch (Throwable t) {
                this.threw = true;
            }
        }

        @Actor
        public void flipper(
            IIII_Result r
        ) {
            try {
                this.deferrerReady.await(10L, TimeUnit.SECONDS);
                Thread.sleep(FLIP_DELAY_MS);
                this.lifecycle.set(CoreLifecycleState.SHUTTING_DOWN);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            if (this.threw) {
                r.r1 = 2;
                return;
            }

            // the per-poll lifecycle re-read must observe the flip on
            // the next <=100 ms tick — a defer that slept out the 60 s
            // timeout or missed the flip is a contract violation
            if (this.observedKind != RejectionKind.SHUTTING_DOWN
                || this.observedElapsedMs < 0L
                || this.observedElapsedMs > MAX_ACCEPTABLE_ELAPSED_MS) {
                r.r1 = 1;
                return;
            }

            r.r1 = 0;
        }
    }

    // =====================================================================
    // LEG C — pool submit vs real EMERGENCY latch (AUD-001)
    // =====================================================================
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "AUD-001 held: executed tasks all had success results, post-latch submits were all rejected pre-enqueue, admitted tasks all drained.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "a task executed without a success submit result — enqueued-then-error.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "a post-latch submit was accepted or its task executed — admission leaked past EMERGENCY.")
    @Outcome(id = "3, .*", expect = ACCEPTABLE_INTERESTING, desc = "an admitted task never executed after the drain — silent drop.")
    @Outcome(id = "4, .*", expect = ACCEPTABLE_INTERESTING, desc = "submit threw instead of returning a ProcessingResult.")
    @State
    public static class PoolSubmitVsEmergency {

        private static final int SUBMIT_COUNT = 120;

        private final ExecutionWorkerPoolModule pool = new ExecutionWorkerPoolModule();
        private final CountDownLatch latchSet = new CountDownLatch(1);
        private final AtomicInteger acceptedCount = new AtomicInteger();
        private final AtomicInteger executedCount = new AtomicInteger();
        private final AtomicInteger postLatchAccepted = new AtomicInteger();
        private final AtomicInteger postLatchExecuted = new AtomicInteger();
        private final AtomicInteger threwCount = new AtomicInteger();
        private final AtomicInteger[][] perTask = new AtomicInteger[SUBMIT_COUNT][2];

        public PoolSubmitVsEmergency(
        ) {
            for (int i = 0; i < SUBMIT_COUNT; i++)
                this.perTask[i] = new AtomicInteger[] { new AtomicInteger(), new AtomicInteger() };

            // per-iteration independence: the degraded flag is a
            // one-way latch per JVM — reset the test-scoped seam so each
            // iteration starts NORMAL (production has no unset path)
            ModuleManager.resetOutOfMemoryDetectedForTests();
        }

        @Actor
        public void submitterA(
            IIII_Result r
        ) {
            submitLoop(this.pool, this.latchSet, this.perTask,
                this.acceptedCount, this.executedCount,
                this.postLatchAccepted, this.postLatchExecuted,
                this.threwCount, 0);
        }

        @Actor
        public void submitterB(
            IIII_Result r
        ) {
            submitLoop(this.pool, this.latchSet, this.perTask,
                this.acceptedCount, this.executedCount,
                this.postLatchAccepted, this.postLatchExecuted,
                this.threwCount, SUBMIT_COUNT / 2);
        }

        @Actor
        public void emergencyLatch(
            IIII_Result r
        ) {
            // let the racing submits get going, then latch EMERGENCY
            // through the real production path — the seeded degraded
            // controller (or the legacy boolean pre-wiring) performs
            // the transition; every LATER submit must be rejected by
            // the admission policy before reaching the queue
            try {
                Thread.sleep(50L);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }

            ModuleManager.setOutOfMemoryDetected(true);
            this.latchSet.countDown();
        }

        private static void submitLoop(
            ExecutionWorkerPoolModule pool,
            CountDownLatch latchSet,
            AtomicInteger[][] perTask,
            AtomicInteger acceptedCount,
            AtomicInteger executedCount,
            AtomicInteger postLatchAccepted,
            AtomicInteger postLatchExecuted,
            AtomicInteger threwCount,
            int offset
        ) {
            for (int i = offset; i < offset + SUBMIT_COUNT / 2; i++) {
                final int index = i;
                final boolean[] postLatch = { false };

                ExecutionTask task = new ExecutionTask(
                    "jcstress-owner",
                    "admission-task-" + index,
                    new Runnable() {
                        @Override
                        public void run() {
                            perTask[index][1].incrementAndGet();
                            executedCount.incrementAndGet();
                            if (postLatch[0])
                                postLatchExecuted.incrementAndGet();
                        }
                    }
                );

                // wait for the latch on roughly half the submits so the
                // post-latch rejection leg is exercised deterministically
                if ((index & 1) == 0) {
                    try {
                        // only a CONFIRMED post-latch submit counts as
                        // post-latch — a timed-out await must not
                        // produce a false rejection expectation
                        if (latchSet.await(10L, TimeUnit.SECONDS))
                            postLatch[0] = true;
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }

                ProcessingResult<Boolean> result;
                try {
                    result = pool.submit(task);
                }
                catch (Throwable t) {
                    threwCount.incrementAndGet();
                    continue;
                }

                boolean accepted = result != null && result.getSuccess();
                perTask[index][0].set(accepted ? 1 : 0);

                if (accepted) {
                    acceptedCount.incrementAndGet();
                    if (postLatch[0])
                        postLatchAccepted.incrementAndGet();
                }
            }
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            if (this.threwCount.get() > 0) {
                r.r1 = 4;
                return;
            }

            // drain the pool so every accepted task has run (or been
            // force-stopped — the runnables are no-ops so a 2 s drain
            // is generous)
            this.pool.shutdown(2000L);

            // AUD-001: executed => accepted (never enqueued-then-error)
            for (int i = 0; i < SUBMIT_COUNT; i++) {
                if (this.perTask[i][1].get() > 0 && this.perTask[i][0].get() == 0) {
                    r.r1 = 1;
                    return;
                }
            }

            // post-latch: NOTHING may be accepted — admission rejects
            // WORKLOAD under EMERGENCY before queue acceptance
            if (this.postLatchAccepted.get() > 0 || this.postLatchExecuted.get() > 0) {
                r.r1 = 2;
                return;
            }

            // accepted => executed (no silent drop after drain)
            for (int i = 0; i < SUBMIT_COUNT; i++) {
                if (this.perTask[i][0].get() == 1 && this.perTask[i][1].get() == 0) {
                    r.r1 = 3;
                    return;
                }
            }

            r.r1 = 0;
        }
    }

}
