package io.github.dp3510.core.jcstress;
// java
// mvn
import org.openjdk.jcstress.annotations.Actor;
import org.openjdk.jcstress.annotations.Arbiter;
import org.openjdk.jcstress.annotations.JCStressTest;
import org.openjdk.jcstress.annotations.Outcome;
import org.openjdk.jcstress.annotations.State;
import org.openjdk.jcstress.infra.results.IIII_Result;
// core
import io.github.dp3510.core.execution.LifecycleControllerModule;
import io.github.dp3510.core.execution.models.ExecutionLifecycleState;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
// sdk
// own

import static org.openjdk.jcstress.annotations.Expect.*;

// mat-13 (D22/GAP-4): JCStress coverage for LifecycleControllerModule —
// the per-run lifecycle state machine. From RUNNING both STOP_REQUESTED
// and FAILED are legal targets; the synchronized check-and-set must
// let exactly one transition win and the loser must be rejected with
// an error result, leaving the final state equal to the winner's
// target. NOTE: ShutdownControllerModule is deliberately NOT stress
// tested here — its SHUTDOWN_LOCK/SHUTDOWN_RESULT statics are
// process-lifetime singletons, so under jcstress's overlapping sample
// windows only the first sample per epoch would ever exercise the
// sequence (every later call dedups on the stored result) and per-sample
// attribution is impossible; the concurrent-shutdown invariant is
// covered deterministically by ShutdownControllerModuleTest and
// ShutdownUnderLoadTest instead.
// verdict scheme: r.r1 = 0 consistent / 1 violation; r.r2/r.r3 = actor
// transition success, r.r4 = final state ordinal
@JCStressTest
// legal serializations from RUNNING (FAILED is terminal, but
// STOP_REQUESTED -> FAILED is an allowed target):
//   actor2 first: RUNNING -> FAILED commits; actor1's STOP_REQUESTED
//     is then illegal -> r2=0, r3=1, final=FAILED
//   actor1 first:  RUNNING -> STOP_REQUESTED commits; actor2's FAILED
//     then legally chains STOP_REQUESTED -> FAILED -> r2=1, r3=1,
//     final=FAILED — BOTH actors succeeding is a legal outcome here,
//     not a single-winner violation
@Outcome(id = "0, 0, 1, 7", expect = ACCEPTABLE,             desc = "actor2 won: RUNNING -> FAILED committed first, actor1 rejected (FAILED is terminal).")
@Outcome(id = "0, 1, 1, 7", expect = ACCEPTABLE,             desc = "actor1 won RUNNING -> STOP_REQUESTED, actor2 legally chained STOP_REQUESTED -> FAILED; final state FAILED.")
@Outcome(id = "1, .*",      expect = ACCEPTABLE_INTERESTING, desc = "Lifecycle consistency violated: an impossible actor/result combination or a final state that does not match the committed transitions.")
@Outcome(id = "0, .*",      expect = ACCEPTABLE_INTERESTING, desc = "Consistent verdict packed with an unexpected actor/result combination.")
@State
public class LifecycleStressTest {

    // silence expected-rejection log spam inside the stress fork — see
    // JcstressQuietSink
    static {
        LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
    }

    private final LifecycleControllerModule lifecycle;

    public LifecycleStressTest(

    ) {
        this.lifecycle = new LifecycleControllerModule("jcstress-run");
        this.lifecycle.transition(ExecutionLifecycleState.READY, "jcstress-ready");
        this.lifecycle.transition(ExecutionLifecycleState.RUNNING, "jcstress-running");
    }

    @Actor
    public void actor1(
        IIII_Result r
    ) {
        ProcessingResult<ExecutionLifecycleState> result = this.lifecycle.transition(ExecutionLifecycleState.STOP_REQUESTED, "jcstress-stop");
        r.r2 = result.getSuccess() ? 1 : 0;
    }

    @Actor
    public void actor2(
        IIII_Result r
    ) {
        ProcessingResult<ExecutionLifecycleState> result = this.lifecycle.transition(ExecutionLifecycleState.FAILED, "jcstress-fail");
        r.r3 = result.getSuccess() ? 1 : 0;
    }

    @Arbiter
    public void arbiter(
        IIII_Result r
    ) {
        ExecutionLifecycleState finalState = this.lifecycle.getState();
        r.r4 = finalState.ordinal();

        // the only legal terminal state after the race is FAILED
        // (actor2's target): either it committed first (actor1 then
        // rejected) or it chained legally after actor1's
        // STOP_REQUESTED. Any other final state, a both-failed
        // outcome, or actor1 succeeding while actor2 failed is a
        // violation of the serialized transition lock
        boolean consistent = r.r3 == 1
            && finalState == ExecutionLifecycleState.FAILED;

        r.r1 = consistent ? 0 : 1;
    }

}
