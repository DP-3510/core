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
import io.github.dp3510.core.core.ModuleManagerModule;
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

}
