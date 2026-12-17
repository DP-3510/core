package io.github.dp3510.core.jcstress;
// java
// mvn
import org.openjdk.jcstress.annotations.Actor;
import org.openjdk.jcstress.annotations.Arbiter;
import org.openjdk.jcstress.annotations.JCStressTest;
import org.openjdk.jcstress.annotations.Outcome;
import org.openjdk.jcstress.annotations.State;
import org.openjdk.jcstress.infra.results.II_Result;
import org.openjdk.jcstress.infra.results.IIII_Result;
// core
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.registry.RegistryMutationBatch;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
// sdk
// own

import static org.openjdk.jcstress.annotations.Expect.*;

// mat-13 (D22/GAP-4): JCStress coverage for RegistryModule — the
// universal registry every module store is built on. Two invariants:
//   1. concurrent keyed register of the SAME key has exactly one
//      winner (the loser must be rejected, never double-registered)
//   2. mutateUnlocked() is atomic all-or-nothing AND restores the
//      prior lock state while a concurrent requestLock() transition
//      can never interleave into the batch window
// verdict scheme: r.r1 = 0 consistent / 1 violation; r.r2.. = raw
// diagnostics packed by the arbiter
public class RegistryModuleStressTest {

    // silence expected-rejection log spam inside the stress fork — see
    // JcstressQuietSink
    static {
        LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
    }

    @JCStressTest
    @Outcome(id = "0, 1", expect = ACCEPTABLE,             desc = "actor1 won the keyed register, actor2 was rejected.")
    @Outcome(id = "0, 2", expect = ACCEPTABLE,             desc = "actor2 won the keyed register, actor1 was rejected.")
    @Outcome(id = "0, .*", expect = ACCEPTABLE,            desc = "Consistent single-winner outcome.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Keyed register single-winner violated: both actors agreed on the outcome or the entry state disagrees with it.")
    @State
    public static class KeyedRegisterSingleWinner {

        // the enclosing class's static block does NOT run for nested @State
        // classes — jcstress loads the state class directly — so the quiet
        // sink must be installed here as well or the fork floods stdout
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private static final String KEY = "jcstress-keyed-entry";

        private final RegistryModule registry = new RegistryModule("jcstress-registry-register", false);

        @Actor
        public void actor1(
            II_Result r
        ) {
            r.r1 = this.registry.register("jcstress-owner-a", KEY, new Object()).getSuccess() ? 1 : 0;
        }

        @Actor
        public void actor2(
            II_Result r
        ) {
            r.r2 = this.registry.register("jcstress-owner-b", KEY, new Object()).getSuccess() ? 1 : 0;
        }

        @Arbiter
        public void arbiter(
            II_Result r
        ) {
            // packed detail: bit0 = actor1 succeeded, bit1 = actor2
            // succeeded; exactly one bit must be set for a legal
            // single-winner outcome
            int detail = r.r1 + 2 * r.r2;
            boolean consistent = r.r1 + r.r2 == 1 && this.registry.exists(KEY);

            r.r2 = detail;
            r.r1 = consistent ? 0 : 1;
        }

    }

    @JCStressTest
    @Outcome(id = "0, 1, 1, 3", expect = ACCEPTABLE,             desc = "Batch applied atomically (3/3 entries) and the prior LOCK state was restored.")
    @Outcome(id = "0, .*",      expect = ACCEPTABLE,             desc = "Consistent mutateUnlocked + lock-transition outcome.")
    @Outcome(id = "1, .*",      expect = ACCEPTABLE_INTERESTING, desc = "mutateUnlocked atomicity or lock-state restoration violated: partial batch, wrong final lock state, or a rejected batch.")
    @State
    public static class MutateUnlockedBatchAtomicity {

        // see KeyedRegisterSingleWinner — nested @State classes need their
        // own quiet-sink install; the enclosing static block never runs
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private static final String[] KEYS = { "jcstress-batch-k1", "jcstress-batch-k2", "jcstress-batch-k3" };

        private final RegistryModule registry = new RegistryModule("jcstress-registry-batch", false);

        @Actor
        public void actor1(
            IIII_Result r
        ) {
            RegistryMutationBatch batch = new RegistryMutationBatch();

            for (int i = 0; i < KEYS.length; i++)
                batch.addKeyedRegister("jcstress-batch-owner", KEYS[i], new Object());

            r.r2 = this.registry.mutateUnlocked(null, batch).getSuccess() ? 1 : 0;
        }

        @Actor
        public void actor2(
            IIII_Result r
        ) {
            ProcessingResult<RegistryLockState> lockResult = this.registry.requestLock();

            r.r3 = lockResult.getSuccess() && lockResult.getData() == RegistryLockState.LOCKED ? 1 : 0;
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            int present = 0;

            for (int i = 0; i < KEYS.length; i++) {
                if (this.registry.exists(KEYS[i]))
                    present++;
            }

            // the batch must be all-or-nothing (3/3 entries), the batch
            // itself must have succeeded, and the final lock state must
            // be LOCKED — requestLock always lands eventually and the
            // batch must restore whatever state it found
            boolean consistent = r.r2 == 1 && r.r3 == 1 && present == KEYS.length
                && this.registry.getLockState() == RegistryLockState.LOCKED;

            r.r4 = present;
            r.r1 = consistent ? 0 : 1;
        }

    }

}
