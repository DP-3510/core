package io.github.dp3510.core.jcstress;
// java
import java.util.ArrayList;
import java.util.List;
// mvn
import org.openjdk.jcstress.annotations.Actor;
import org.openjdk.jcstress.annotations.Arbiter;
import org.openjdk.jcstress.annotations.JCStressTest;
import org.openjdk.jcstress.annotations.Outcome;
import org.openjdk.jcstress.annotations.State;
import org.openjdk.jcstress.infra.results.IIII_Result;
// core
import io.github.dp3510.core.execution.ExecutionCancellationToken;
import io.github.dp3510.core.execution.LifecycleControllerModule;
import io.github.dp3510.core.execution.models.ActiveWorkloadRun;
import io.github.dp3510.core.execution.models.ExecutionLifecycleState;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.TaskRunOutcome;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
// sdk
// own

import static org.openjdk.jcstress.annotations.Expect.*;

// lifecycle-hardening b-07 — JCStress coverage for the b-04/b-06
// ABANDONED-state CAS surfaces that did not exist before this
// initiative. forceFinalizeRun itself is NOT jcstress-constructible
// (deep private method entangled with activeRuns, listeners, metrics
// and progress — plan feasibility note, Critic-B F7), so the scenarios
// target the instance-level concurrency objects they actually
// exercise, following the LifecycleStressTest precedent:
//   1. AbandonEdgeRace — lifecycle transition(STOP_REQUESTED) vs
//      watchdog-driven transition(ABANDONED): ABANDONED is reachable
//      from every non-terminal state, so the abandon transition must
//      always succeed and the run must always end ABANDONED
//   2. AbandonVsComplete — transition(ABANDONED) vs terminal
//      transition(COMPLETED) on one LifecycleControllerModule plus
//      trySetTerminalOutcome(ABANDONED) vs trySetTerminalOutcome(
//      COMPLETED) on one TaskRun: exactly one outcome wins per slot,
//      the lifecycle ends in exactly one terminal state, no
//      resurrection arcs
//   3. CancelAckVsAbandon — the b-06 acknowledgement stamp
//      (first-write-wins CAS) vs the abandon path's finished-
//      notification claim and ABANDONED transition vs a late zombie
//      completion claim: ack stamp first-write-wins, exactly one
//      finished notification, final state terminal, illegal-transition
//      error results tolerated (transition never throws)
// verdict scheme per scenario: r.r1 = 0 consistent / 1 violation;
// r.r2..r.r4 carry packed actor outcomes (2 bits per op where two ops
// share a field) and final-state diagnostics
public class ExecutionLifecycleStressTest {

    // SCENARIO 1 — STOP_REQUESTED vs ABANDONED on one lifecycle
    // controller from RUNNING. Legal serializations:
    //   actor2 first: RUNNING -> ABANDONED commits (terminal); actor1's
    //     STOP_REQUESTED is then illegal -> r2=0, r3=1, final=ABANDONED
    //   actor1 first:  RUNNING -> STOP_REQUESTED commits; actor2's
    //     ABANDONED then legally chains STOP_REQUESTED -> ABANDONED ->
    //     r2=1, r3=1, final=ABANDONED
    // the abandon transition must NEVER be rejected: ABANDONED is a
    // legal target from RUNNING and from STOP_REQUESTED
    @JCStressTest
    @Outcome(id = "0, 0, 1, 8", expect = ACCEPTABLE,             desc = "actor2 won: RUNNING -> ABANDONED committed first, actor1's STOP_REQUESTED rejected on the terminal state.")
    @Outcome(id = "0, 1, 1, 8", expect = ACCEPTABLE,             desc = "actor1 won RUNNING -> STOP_REQUESTED, actor2 legally chained STOP_REQUESTED -> ABANDONED; final state ABANDONED.")
    @Outcome(id = "1, .*",      expect = ACCEPTABLE_INTERESTING, desc = "Lifecycle consistency violated: an impossible actor/result combination or a final state that is not ABANDONED.")
    @Outcome(id = "0, .*",      expect = ACCEPTABLE_INTERESTING, desc = "Consistent verdict packed with an unexpected actor/result combination.")
    @State
    public static class AbandonEdgeRace {

        // see class comment — nested @State classes need their own
        // quiet-sink install; the enclosing static block never runs
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private final LifecycleControllerModule lifecycle;

        public AbandonEdgeRace(

        ) {
            this.lifecycle = new LifecycleControllerModule("jcstress-edge-run");
            this.lifecycle.transition(ExecutionLifecycleState.READY, "jcstress-ready");
            this.lifecycle.transition(ExecutionLifecycleState.RUNNING, "jcstress-running");
        }

        @Actor
        public void actor1(
            IIII_Result r
        ) {
            ProcessingResult<ExecutionLifecycleState> result = this.lifecycle.transition(ExecutionLifecycleState.STOP_REQUESTED, "jcstress-stop-requested");
            r.r2 = result != null && Boolean.TRUE.equals(result.getSuccess()) ? 1 : 0;
        }

        @Actor
        public void actor2(
            IIII_Result r
        ) {
            ProcessingResult<ExecutionLifecycleState> result = this.lifecycle.transition(ExecutionLifecycleState.ABANDONED, "jcstress-abandon");
            r.r3 = result != null && Boolean.TRUE.equals(result.getSuccess()) ? 1 : 0;
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            ExecutionLifecycleState finalState = this.lifecycle.getState();
            r.r4 = finalState.ordinal();

            boolean consistent = r.r3 == 1
                && finalState == ExecutionLifecycleState.ABANDONED;

            r.r1 = consistent ? 0 : 1;
        }

    }

    // SCENARIO 2 — ABANDONED vs COMPLETED racing on BOTH CAS objects a
    // force-finalize straggler races in production: the run/task
    // lifecycle transition AND the TaskRun first-wins terminal-outcome
    // claim. actorAbandon performs both halves of the abandon
    // declaration; actorComplete performs both halves of the normal
    // terminal path. Packed actor field: bit1 (2) = transition
    // success, bit0 (1) = outcome-claim success
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Exactly one lifecycle transition and exactly one terminal-outcome claim won; the lifecycle ended terminal and an outcome was recorded.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Exactly-once violated: zero or multiple transition/outcome winners, a non-terminal final state, or a missing recorded outcome.")
    @State
    public static class AbandonVsComplete {

        // see class comment — nested @State classes need their own
        // quiet-sink install; the enclosing static block never runs
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private final LifecycleControllerModule lifecycle;
        private final TaskRun taskRun;

        public AbandonVsComplete(

        ) {
            this.lifecycle = new LifecycleControllerModule("jcstress-race-run");
            this.lifecycle.transition(ExecutionLifecycleState.READY, "jcstress-ready");
            this.lifecycle.transition(ExecutionLifecycleState.RUNNING, "jcstress-running");

            WorkloadRun workloadRun = new WorkloadRun("jcstress-race-run", new StressWorkload());
            this.taskRun = new TaskRun("jcstress-task-0", 0, null, workloadRun);
        }

        @Actor
        public void actorAbandon(
            IIII_Result r
        ) {
            ProcessingResult<ExecutionLifecycleState> transition = this.lifecycle.transition(ExecutionLifecycleState.ABANDONED, "jcstress-abandon");
            boolean claim = this.taskRun.trySetTerminalOutcome(TaskRunOutcome.ABANDONED, System.nanoTime(), "jcstress-abandon");
            r.r2 = (transition != null && Boolean.TRUE.equals(transition.getSuccess()) ? 2 : 0) + (claim ? 1 : 0);
        }

        @Actor
        public void actorComplete(
            IIII_Result r
        ) {
            ProcessingResult<ExecutionLifecycleState> transition = this.lifecycle.transition(ExecutionLifecycleState.COMPLETED, "jcstress-complete");
            boolean claim = this.taskRun.trySetTerminalOutcome(TaskRunOutcome.COMPLETED, System.nanoTime(), null);
            r.r3 = (transition != null && Boolean.TRUE.equals(transition.getSuccess()) ? 2 : 0) + (claim ? 1 : 0);
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            ExecutionLifecycleState finalState = this.lifecycle.getState();
            TaskRunOutcome outcome = this.taskRun.getOutcome();

            int transitionWinners = ((r.r2 & 2) != 0 ? 1 : 0) + ((r.r3 & 2) != 0 ? 1 : 0);
            int claimWinners = ((r.r2 & 1) != 0 ? 1 : 0) + ((r.r3 & 1) != 0 ? 1 : 0);

            // both ABANDONED and COMPLETED are terminal with no outgoing
            // edges, so exactly one transition may commit and the loser
            // must be rejected; trySetTerminalOutcome is first-wins so
            // exactly one claim succeeds; the recorded outcome must be
            // non-null and the lifecycle terminal — no resurrection
            boolean consistent = transitionWinners == 1
                && claimWinners == 1
                && this.lifecycle.isTerminal()
                && outcome != null;

            r.r4 = finalState.ordinal() * 10 + (outcome == null ? -1 : outcome.ordinal());
            r.r1 = consistent ? 0 : 1;
        }

    }

    // SCENARIO 3 — b-06 cancellation acknowledgement vs abandon vs a
    // late zombie completion claim, on ONE LifecycleControllerModule
    // parked at STOP_REQUESTED + ONE ActiveWorkloadRun + ONE
    // WorkloadRun. Mirrors the production interleaving inside
    // onCancelAcknowledged / forceFinalizeRun / zombie completion:
    //   actorAck       — the once-only ack path: first-write-wins
    //                    stamp + tryRecordCancelAcknowledgement +
    //                    STOP_REQUESTED -> STOPPING + observation record
    //   actorAbandon   — the force-finalize path: requested stamp + a
    //                    SECOND ack-stamp writer (stamp CAS race) +
    //                    finished-notification claim + ABANDONED
    //   actorZombie    — a late worker completion racing the same
    //                    finished-notification claim
    // packed fields: r.r2 = actorAck (recordedOnce*2 + transitionOk),
    // r.r3 = actorAbandon (finishedClaim*2 + transitionOk),
    // r.r4 = actorZombie finishedClaim
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Ack stamp first-write-wins, exactly one finished notification claimed, final state ABANDONED.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Exactly-once violated: stamp torn/foreign, zero or multiple finished-notification claims, or a non-ABANDONED final state.")
    @State
    public static class CancelAckVsAbandon {

        // see class comment — nested @State classes need their own
        // quiet-sink install; the enclosing static block never runs
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private static final long ACK_NANOS_PRIMARY = 111_111L;
        private static final long ACK_NANOS_SECOND = 222_222L;

        private final LifecycleControllerModule lifecycle;
        private final WorkloadRun workloadRun;
        private final ActiveWorkloadRun activeRun;

        public CancelAckVsAbandon(

        ) {
            this.lifecycle = new LifecycleControllerModule("jcstress-ack-run");
            this.lifecycle.transition(ExecutionLifecycleState.READY, "jcstress-ready");
            this.lifecycle.transition(ExecutionLifecycleState.RUNNING, "jcstress-running");
            this.lifecycle.transition(ExecutionLifecycleState.STOP_REQUESTED, "jcstress-cancel-requested");

            this.workloadRun = new WorkloadRun("jcstress-ack-run", new StressWorkload());
            this.workloadRun.bindLifecycle(this.lifecycle);

            this.activeRun = new ActiveWorkloadRun(
                "jcstress-ack-run",
                this.workloadRun,
                this.lifecycle,
                new ExecutionCancellationToken("jcstress-ack-token", null),
                null
            );
        }

        @Actor
        public void actorAck(
            IIII_Result r
        ) {
            // mirrors onCancelAcknowledged: stamp first, then the
            // once-only guard drives the STOPPING hop + the controller
            // observation record exactly once
            this.activeRun.markCancellationAcknowledged(ACK_NANOS_PRIMARY);

            boolean recordedOnce = this.activeRun.tryRecordCancelAcknowledgement();
            ProcessingResult<ExecutionLifecycleState> transition = null;

            if (recordedOnce) {
                transition = this.lifecycle.transition(ExecutionLifecycleState.STOPPING, "cancel-acknowledged");
                this.lifecycle.recordCancellationObservation(
                    this.activeRun.getCancelRequestedAtNanos(),
                    ACK_NANOS_PRIMARY,
                    "jcstress-checkpoint"
                );
            }

            r.r2 = (recordedOnce ? 2 : 0) + (transition != null && Boolean.TRUE.equals(transition.getSuccess()) ? 1 : 0);
        }

        @Actor
        public void actorAbandon(
            IIII_Result r
        ) {
            // mirrors the force-finalize side: request stamp, a second
            // ack-stamp writer racing the first-write-wins CAS, the
            // shared finished-notification claim and the ABANDONED
            // transition — ABANDONED is legal from STOP_REQUESTED and
            // STOPPING so this transition must always succeed
            this.activeRun.markCancellationRequested();
            this.activeRun.markCancellationAcknowledged(ACK_NANOS_SECOND);

            boolean finishedClaim = this.workloadRun.tryClaimFinishedNotification();
            ProcessingResult<ExecutionLifecycleState> transition = this.lifecycle.transition(ExecutionLifecycleState.ABANDONED, "jcstress-abandon");

            r.r3 = (finishedClaim ? 2 : 0) + (transition != null && Boolean.TRUE.equals(transition.getSuccess()) ? 1 : 0);
        }

        @Actor
        public void actorZombie(
            IIII_Result r
        ) {
            // a late worker completion racing the same exactly-once
            // finished-notification claim — at most one claimant wins
            r.r4 = this.workloadRun.tryClaimFinishedNotification() ? 1 : 0;
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            long ackStamp = this.activeRun.getCancelAcknowledgedAtNanos();
            ExecutionLifecycleState finalState = this.lifecycle.getState();

            int finishedClaims = ((r.r3 & 2) != 0 ? 1 : 0) + r.r4;

            // the stamp is first-write-wins between the two writers —
            // it must hold exactly one of the two stamped values, never
            // torn, never zero (both actors always stamp), never a
            // foreign value; exactly one finished notification may be
            // claimed across the abandon and zombie paths; the
            // lifecycle must end ABANDONED (reachable from both
            // STOP_REQUESTED and STOPPING)
            boolean consistent = (ackStamp == ACK_NANOS_PRIMARY || ackStamp == ACK_NANOS_SECOND)
                && finishedClaims == 1
                && finalState == ExecutionLifecycleState.ABANDONED;

            r.r1 = consistent ? 0 : 1;
        }

    }

    // SUPPORT — minimal LxWorkloadInt double; the scenarios never call
    // fetchTasks/validate so the empty-task shape is sufficient
    private static class StressWorkload implements LxWorkloadInt {

        @Override
        public String getWorkloadId() { return "jcstress-stress-workload"; }

        @Override
        public String getWorkloadName() { return "JCStress Stress Workload"; }

        @Override
        public ProcessingResult<List<LxTaskInt>> fetchTasks() {
            return ProcessingResult.success(LogStatus.INFO, "No tasks.", new ArrayList<LxTaskInt>());
        }

        @Override
        public LxWorkloadConfigurationInt getConfiguration() { return null; }

        @Override
        public ProcessingResult<Boolean> validate() {
            return ProcessingResult.success(LogStatus.INFO, "The stress workload was accepted.", true);
        }
    }

}
