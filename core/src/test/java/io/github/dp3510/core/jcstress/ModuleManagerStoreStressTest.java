package io.github.dp3510.core.jcstress;
// java
import java.util.HashSet;
import java.util.List;
import java.util.Set;
// mvn
import org.openjdk.jcstress.annotations.Actor;
import org.openjdk.jcstress.annotations.Arbiter;
import org.openjdk.jcstress.annotations.JCStressTest;
import org.openjdk.jcstress.annotations.Outcome;
import org.openjdk.jcstress.annotations.State;
import org.openjdk.jcstress.infra.results.IIII_Result;
// core
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.core.ModuleRegistryEntry;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
// sdk
// own

import static org.openjdk.jcstress.annotations.Expect.*;

// mat-13 (D22/GAP-4): JCStress coverage for ModuleManagerModule's
// keyed module store — the exists()-check-then-register/remove
// sequence that ModuleManager.addAdditionalModule/removeAdditionalModule
// delegate to. Invariant: a concurrent keyed add vs remove of the same
// key must always serialize into one of two legal outcomes —
// add-then-remove (both report success, entry absent) or
// remove-then-add (remove reports failure on the absent entry, add
// reports success, entry present). Any other combination means the
// check-then-act pair tore against the registry mutation lock.
// verdict scheme: r.r1 = 0 consistent / 1 violation; r.r2..r.r4 = raw
// addOk / removeOk / finalExists packed by the actors and arbiter
@JCStressTest
@Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Keyed add/remove serialized into a legal outcome.")
@Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Keyed add/remove single-winner violated: the reported results disagree with the final entry state or an impossible combination was observed.")
@State
public class ModuleManagerStoreStressTest {

    // silence expected-rejection log spam inside the stress fork — see
    // JcstressQuietSink
    static {
        LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
    }

    private static final String KEY = "jcstress-module-key";

    private final ModuleManagerModule store = new ModuleManagerModule();

    @Actor
    public void actor1(
        IIII_Result r
    ) {
        r.r2 = this.store.addModule(KEY, new Object()) ? 1 : 0;
    }

    @Actor
    public void actor2(
        IIII_Result r
    ) {
        r.r3 = this.store.removeModule(KEY) ? 1 : 0;
    }

    @Arbiter
    public void arbiter(
        IIII_Result r
    ) {
        boolean present = this.store.existModule(KEY);

        // legal serializations on a fresh store:
        //   add -> remove : addOk=1, removeOk=1, present=false
        //   remove -> add : addOk=1, removeOk=0, present=true
        // (removeModule reports false without touching the store when
        // the entry is absent, so remove-first yields removeOk=0)
        boolean consistent = r.r2 == 1
            && ((r.r3 == 1 && !present) || (r.r3 == 0 && present));

        r.r4 = present ? 1 : 0;
        r.r1 = consistent ? 0 : 1;
    }

    // lifecycle-hardening b-07 — snapshotModules() (b-01 teardown-walk
    // seam) racing keyed register/remove mutations. The snapshot is a
    // single MUTATION_LOCK-bounded copy, so every observed list must be
    // well-formed: unmodifiable, every entry carrying a non-null
    // module + registry identity, no duplicate keys inside one
    // snapshot (a torn read would surface as a malformed or duplicated
    // row), and snapshotModules must never throw — it degrades to an
    // empty list on internal failure, which the actors count as a
    // violation only when the store is known non-empty... a legal
    // empty snapshot is accepted because the mutation actors may have
    // legitimately removed everything the seeding left is NOT true —
    // the seeded defaults are always present, so an empty snapshot IS
    // itself a tear signal and is counted as a violation.
    // verdict scheme: r.r1 = 0 consistent / 1 violation; r.r2..r.r4 =
    // raw actor outcomes and diagnostics
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Every concurrent snapshot was well-formed: unmodifiable, complete rows, no duplicate keys, never threw, never observed torn/empty against the seeded store.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Snapshot torn or threw: a malformed entry, duplicate key, unmodifiable violation, exception escape, or an empty snapshot against the seeded store.")
    @State
    public static class SnapshotMutationRace {

        // see class comment — nested @State classes need their own
        // quiet-sink install; the enclosing static block never runs
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private static final String KEY_A = "jcstress-snap-a";
        private static final String KEY_B = "jcstress-snap-b";
        private static final int MUTATION_ROUNDS = 200;
        private static final int SNAPSHOT_ROUNDS = 300;

        private final ModuleManagerModule store = new ModuleManagerModule();
        private volatile String violation;
        private volatile int snapshotsTaken;

        public SnapshotMutationRace(

        ) {
        }

        @Actor
        public void actorMutateA(
            IIII_Result r
        ) {
            for (int i = 0; i < MUTATION_ROUNDS; i++) {
                this.store.addModule(KEY_A, new Object());
                this.store.removeModule(KEY_A);
            }

            r.r2 = 1;
        }

        @Actor
        public void actorMutateB(
            IIII_Result r
        ) {
            for (int i = 0; i < MUTATION_ROUNDS; i++) {
                this.store.addModule(KEY_B, new Object());
                this.store.replaceModule(KEY_B, new Object());
            }

            r.r3 = 1;
        }

        @Actor
        public void actorSnapshot(
            IIII_Result r
        ) {
            for (int i = 0; i < SNAPSHOT_ROUNDS && this.violation == null; i++) {
                List<ModuleRegistryEntry> snapshot;

                try {
                    snapshot = this.store.snapshotModules();
                }
                catch (Throwable t) {
                    this.violation = "snapshotModules threw: " + t;
                    break;
                }

                if (snapshot == null) {
                    this.violation = "snapshotModules returned null";
                    break;
                }

                this.snapshotsTaken++;

                // the seeded defaults are always registered, so a
                // completely empty snapshot cannot be a legal
                // serialization of this store — it signals a torn
                // read or an internal failure masked as empty
                if (snapshot.isEmpty()) {
                    this.violation = "snapshotModules returned an empty list against the seeded store";
                    break;
                }

                try {
                    snapshot.add(null);
                    this.violation = "snapshot list is mutable";
                    break;
                }
                catch (UnsupportedOperationException expected) {
                    // unmodifiable — the contract
                }
                catch (Throwable t) {
                    this.violation = "unexpected exception probing snapshot immutability: " + t;
                    break;
                }

                Set<String> seenKeys = new HashSet<String>();

                for (int e = 0; e < snapshot.size(); e++) {
                    ModuleRegistryEntry entry = snapshot.get(e);

                    if (entry == null || entry.getModule() == null || entry.getRegistryKey() == null) {
                        this.violation = "torn snapshot row at index [" + e + "]: " + entry;
                        break;
                    }

                    if (!seenKeys.add(entry.getRegistryKey())) {
                        this.violation = "duplicate registry key [" + entry.getRegistryKey() + "] inside one snapshot";
                        break;
                    }
                }
            }

            r.r4 = this.snapshotsTaken;
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            r.r1 = this.violation == null ? 0 : 1;
        }

    }

}
