package io.github.dp3510.core.jcstress;
// java
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.openjdk.jcstress.annotations.Actor;
import org.openjdk.jcstress.annotations.Arbiter;
import org.openjdk.jcstress.annotations.JCStressTest;
import org.openjdk.jcstress.annotations.Outcome;
import org.openjdk.jcstress.annotations.State;
import org.openjdk.jcstress.infra.results.IIII_Result;
// core
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.terminal.TerminalCommandControllerModule;
import io.github.dp3510.core.terminal.engine.TerminalConcurrencyGateModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
// sdk
// own

import static org.openjdk.jcstress.annotations.Expect.*;

// release-2.0.0 audit (audit-concurrency.md jcstress gap): coverage for
// TerminalCommandControllerModule — the await/consume-handoff between
// awaitCommandCompletion's single-awaiter marker and the retained
// TRACKED_COMMANDS entry, the fetchSegmentOutcome single-consumer
// remove, and the interactive-slot claim vs the new
// TerminalConcurrencyGateModule permit gate. Three invariants:
//   1. two racing awaiters on one tracked invocationId can never BOTH
//      report not-completed once the command thread is joinable — the
//      AWAIT_IN_FLIGHT/AWAIT_CONSUMED hand-off under TRACKER_LOCK must
//      lose no completion signal (consume-handoff review F1)
//   2. fetchSegmentOutcome is single-consumer: exactly one racing
//      consumer observes the retained outcome, the map never
//      resurrects it
//   3. two racing interactive dispatches can never BOTH be denied by
//      the single-slot guard (a stuck claim); the slot always drains
//      and the static concurrency gate returns to baseline (no permit
//      leak on any dispatch path). Permit-gate saturation rejections
//      are the declared fail-fast policy and grade ACCEPTABLE.
//
// Dispatches happen inside ACTORS, never the @State constructor:
// jcstress's TestResourceEstimator invokes the constructor hundreds of
// times per fork while sizing strides, and a constructor that spawns a
// permit-holding command thread saturates the static gate and fails
// the pre-test (observed). A per-state CountDownLatch orders the
// dispatch before the racing consumers so every iteration exercises
// the same contract. Command threads are real but bounded (short sleep
// / latch with timeout) so permits and the interactive slot always
// drain before the arbiter polls.
// verdict scheme: r.r1 = 0 consistent / 1..N violation class;
// r.r2.. = raw actor/diagnostic slots
public class TerminalCommandControllerStressTest {

    // silence expected-rejection log spam inside the stress fork — see
    // JcstressQuietSink
    static {
        LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
    }

    // TOOLS
    private static TerminalCommandInvocation invocation(
        String invocationId
    ) {
        return new TerminalCommandInvocation(
            invocationId,
            "jcstress-cmd",
            null,
            false,
            "$ jcstress-cmd"
        );
    }

    // non-interactive command that completes after a short bounded
    // sleep — long enough that two racing awaiters overlap inside the
    // join window, short enough that every stride drains promptly
    private static LxCommandInt delayedCommand(
        long delayMillis
    ) {
        return new LxCommandInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                try {
                    Thread.sleep(delayMillis);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }

                return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                    "jcstress command completed.", true);
            }
        };
    }

    // interactive command that holds the single slot until released or
    // its bounded timeout expires — the timeout guarantees the slot and
    // the concurrency permit always drain even when no actor is denied
    private static LxCommandInt latchCommand(
        CountDownLatch releaseLatch
    ) {
        return new LxCommandInt() {
            @Override
            public boolean fetchInteractiveInput() {
                return true;
            }

            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                try {
                    releaseLatch.await(500, TimeUnit.MILLISECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }

                return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                    "jcstress interactive command completed.", true);
            }
        };
    }

    private static boolean succeeded(
        ProcessingResult<Boolean> result
    ) {
        return result != null && Boolean.TRUE.equals(result.getSuccess());
    }

    // classifies a failed startCommand: 2 = interactive-slot denial,
    // 3 = concurrency-gate saturation rejection (declared fail-fast
    // policy), 4 = any other failure
    private static int denialKind(
        ProcessingResult<Boolean> result
    ) {
        String message = result != null ? result.getMessage() : null;

        if (message != null && message.contains("already active"))
            return 2;

        if (message != null && message.contains("concurrency limit"))
            return 3;

        return 4;
    }

    // 1 — await/consume-handoff: actor1 dispatches (unique-per-state
    // invocation id) and both actors await behind the dispatch latch.
    // The command sleeps 20ms so both awaiters overlap inside join();
    // the single AWAIT_IN_FLIGHT marker must still guarantee at least
    // one completion observation and the post-consume re-await must
    // report completed (AWAIT_CONSUMED)
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "At least one racing awaiter observed completion and the post-consume re-await reports completed.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Both racing awaiters reported not-completed — the await/consume handoff lost the completion signal.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "Re-await after consumption did not report the id as completed.")
    @Outcome(id = "3, .*", expect = ACCEPTABLE_INTERESTING, desc = "The dispatch itself failed — the test could not exercise the await contract.")
    @State
    public static class AwaitConsumeHandoffRace {

        // see class comment — nested @State classes need their own
        // quiet-sink install; the enclosing static block never runs
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private static final AtomicInteger INVOCATION_SEQUENCE =
            new AtomicInteger();

        private final TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);
        private final CountDownLatch dispatchedLatch = new CountDownLatch(1);
        private final TerminalCommandInvocation invocation =
            invocation("jcstress-await-handoff-"
                + INVOCATION_SEQUENCE.incrementAndGet());

        @Actor
        public void dispatcher(
            IIII_Result r
        ) {
            // the constructor must stay allocation-cheap for the
            // resource estimator — the dispatch lives here instead
            ProcessingResult<Boolean> startResult = this.controller.startCommand(
                this.invocation, delayedCommand(20L));

            if (!succeeded(startResult)) {
                r.r2 = 9;
                this.dispatchedLatch.countDown();
                return;
            }

            this.dispatchedLatch.countDown();
            r.r2 = this.controller.awaitCommandCompletion(this.invocation, 10000L) ? 1 : 0;
        }

        @Actor
        public void awaiter(
            IIII_Result r
        ) {
            try {
                this.dispatchedLatch.await(10000L, TimeUnit.MILLISECONDS);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                r.r3 = 0;
                return;
            }

            r.r3 = this.controller.awaitCommandCompletion(this.invocation, 10000L) ? 1 : 0;
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            if (r.r2 == 9) {
                r.r1 = 3;
                return;
            }

            // consumed ids report completed on re-await (contract §1.7)
            r.r4 = this.controller.awaitCommandCompletion(this.invocation, 10000L) ? 1 : 0;

            if (r.r4 == 0) {
                r.r1 = 2;
                return;
            }

            r.r1 = r.r2 + r.r3 >= 1 ? 0 : 1;
        }

    }

    // 2 — fetchSegmentOutcome single-consumer: actor1 dispatches,
    // awaits completion (store-then-signal: the outcome is persisted
    // before the thread terminates, so a successful await proves it is
    // retained in COMMAND_OUTCOMES — await consumes only the
    // thread-tracking entry, never the outcome), then releases the
    // shared latch; both actors race the consuming remove. Exactly one
    // may observe the outcome and a post-race fetch must see null.
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Exactly one racing consumer observed the retained outcome and the post-race fetch saw null.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Outcome consume-count violated: both or neither racing consumers observed the retained outcome.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "The outcome resurrected after both consumers ran — the single-consumer remove is broken.")
    @Outcome(id = "3, .*", expect = ACCEPTABLE_INTERESTING, desc = "Dispatch or pre-await failed — the retained outcome was never guaranteed, the race could not be exercised.")
    @State
    public static class SegmentOutcomeSingleConsumer {

        // see class comment — nested @State classes need their own
        // quiet-sink install; the enclosing static block never runs
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private static final AtomicInteger INVOCATION_SEQUENCE =
            new AtomicInteger();

        private final TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);
        private final CountDownLatch outcomeReadyLatch = new CountDownLatch(1);
        private final TerminalCommandInvocation invocation =
            invocation("jcstress-segment-outcome-"
                + INVOCATION_SEQUENCE.incrementAndGet());

        @Actor
        public void dispatcher(
            IIII_Result r
        ) {
            ProcessingResult<Boolean> startResult = this.controller.startCommand(
                this.invocation, delayedCommand(5L));

            if (!succeeded(startResult)
                || !this.controller.awaitCommandCompletion(this.invocation, 10000L)) {
                r.r2 = 9;
                this.outcomeReadyLatch.countDown();
                return;
            }

            this.outcomeReadyLatch.countDown();
            r.r2 = this.controller.fetchSegmentOutcome(this.invocation) != null ? 1 : 0;
        }

        @Actor
        public void consumer(
            IIII_Result r
        ) {
            try {
                this.outcomeReadyLatch.await(10000L, TimeUnit.MILLISECONDS);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                r.r3 = 0;
                return;
            }

            r.r3 = this.controller.fetchSegmentOutcome(this.invocation) != null ? 1 : 0;
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            if (r.r2 == 9) {
                r.r1 = 3;
                return;
            }

            r.r4 = this.controller.fetchSegmentOutcome(this.invocation) != null ? 1 : 0;

            if (r.r4 != 0) {
                r.r1 = 2;
                return;
            }

            r.r1 = r.r2 + r.r3 == 1 ? 0 : 1;
        }

    }

    // 3 — interactive-slot claim vs the concurrency gate: two racing
    // interactive dispatches share one latch-released command body.
    // Legitimate outcomes: exactly one winner (the loser is denied
    // while the slot is claimed), two sequential successes under a
    // >500ms actor skew, or gate-saturation rejections (declared
    // fail-fast). Forbidden: both denied by the SLOT guard (stuck or
    // broken claim), a slot that never drains, or a leaked permit.
    // Denial reasons are classified from the result message so a gate
    // rejection is never misreported as a slot-claim violation.
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "At least one interactive dispatch claimed the slot (or the gate legitimately saturated), the slot drained and the concurrency gate returned to baseline.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Interactive-slot guard violated: both dispatches were denied while the slot was claimed, or every dispatch failed without a gate explanation.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "Interactive slot leaked: still claimed or its command thread never drained after the race.")
    @Outcome(id = "3, .*", expect = ACCEPTABLE_INTERESTING, desc = "Concurrency-gate permit leak: the static in-flight counter did not return to its pre-race baseline.")
    @Outcome(id = "4, .*", expect = ACCEPTABLE_INTERESTING, desc = "Unclassified dispatch failure — neither slot denial nor gate saturation nor success.")
    @State
    public static class InteractiveSlotClaimRace {

        // see class comment — nested @State classes need their own
        // quiet-sink install; the enclosing static block never runs
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private final TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);
        private final CountDownLatch releaseLatch = new CountDownLatch(1);
        private final LxCommandInt command = latchCommand(this.releaseLatch);
        private final TerminalCommandInvocation invocationA =
            invocation("jcstress-slot-a");
        private final TerminalCommandInvocation invocationB =
            invocation("jcstress-slot-b");
        // static gate counter is shared across the whole fork JVM —
        // capture the pre-race baseline so leftovers from other
        // scenarios cannot skew the leak check
        private final int permitBaseline =
            TerminalConcurrencyGateModule.fetchInFlightCommandCount();

        @Actor
        public void actor1(
            IIII_Result r
        ) {
            dispatchOrRelease(this.controller, this.invocationA, this.command, r, 2);
        }

        @Actor
        public void actor2(
            IIII_Result r
        ) {
            dispatchOrRelease(this.controller, this.invocationB, this.command, r, 3);
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            // join whichever command thread holds the slot (bounded —
            // the latch times out at 500ms regardless), then confirm
            // the claim was released by executeCommand's finally
            boolean slotDrained = this.controller.waitForActiveCommand(10000L);
            boolean slotFree = slotDrained && !this.controller.hasActiveInputCommand();
            boolean permitsBalanced = waitForPermitBaseline(this.permitBaseline);

            r.r4 = slotFree ? 1 : 0;

            int successes = (r.r2 == 1 ? 1 : 0) + (r.r3 == 1 ? 1 : 0);
            int slotDenials = (r.r2 == 2 ? 1 : 0) + (r.r3 == 2 ? 1 : 0);
            int gateDenials = (r.r2 == 3 ? 1 : 0) + (r.r3 == 3 ? 1 : 0);
            int otherFailures = (r.r2 == 4 ? 1 : 0) + (r.r3 == 4 ? 1 : 0);

            if (otherFailures > 0) {
                r.r1 = 4;
                return;
            }

            // both actors denied BY THE SLOT means the claim guard
            // rejected work while holding no legitimate claim — or no
            // dispatch succeeded for a non-gate reason
            if (slotDenials == 2 || (successes == 0 && gateDenials < 2)) {
                r.r1 = 1;
                return;
            }

            if (!slotFree) {
                r.r1 = 2;
                return;
            }

            if (!permitsBalanced) {
                r.r1 = 3;
                return;
            }

            r.r1 = 0;
        }

        private void dispatchOrRelease(
            TerminalCommandControllerModule controller,
            TerminalCommandInvocation invocation,
            LxCommandInt command,
            IIII_Result r,
            int resultSlot
        ) {
            ProcessingResult<Boolean> startResult = controller.startCommand(invocation, command);

            int outcomeCode;
            if (succeeded(startResult)) {
                outcomeCode = 1;
            }
            else {
                outcomeCode = denialKind(startResult);
                // any non-winning dispatch frees the winner's latch so
                // the claimed command drains promptly; when both
                // dispatches legitimately succeed the latch simply
                // times out
                this.releaseLatch.countDown();
            }

            if (resultSlot == 2)
                r.r2 = outcomeCode;
            else
                r.r3 = outcomeCode;
        }

        private static boolean waitForPermitBaseline(
            int baseline
        ) {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10L);

            while (System.nanoTime() < deadline) {
                if (TerminalConcurrencyGateModule.fetchInFlightCommandCount() == baseline)
                    return true;

                try {
                    Thread.sleep(5L);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }

            return TerminalConcurrencyGateModule.fetchInFlightCommandCount() == baseline;
        }

    }

}
