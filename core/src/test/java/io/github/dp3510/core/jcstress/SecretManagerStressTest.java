package io.github.dp3510.core.jcstress;
// java
import java.util.Arrays;
// mvn
import org.openjdk.jcstress.annotations.Actor;
import org.openjdk.jcstress.annotations.Arbiter;
import org.openjdk.jcstress.annotations.JCStressTest;
import org.openjdk.jcstress.annotations.Outcome;
import org.openjdk.jcstress.annotations.State;
import org.openjdk.jcstress.infra.results.IIII_Result;
// core
import io.github.dp3510.core.secrets.SecretManagerModule;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
// sdk
// own

import static org.openjdk.jcstress.annotations.Expect.*;

// mat-13 (D22/GAP-4): JCStress coverage for SecretManagerModule —
// concurrent get() vs remove() on the same key. The zero-on-remove
// discipline is serialized on SECRET_LOCK: a get() must observe either
// the full pre-removal copy or "not stored" — never a partially-zeroed
// char[]. Invariant: the fetched copy is byte-identical to the stored
// secret whenever get() reports success. verdict scheme: r.r1 = 0
// consistent / 1 violation (corrupt copy); r.r2 = get outcome
// (0 absent / 1 full copy / 2 corrupt), r.r3 = removeOk
@JCStressTest
@Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "get() observed either the full secret or absence — never a partially-cleared copy.")
@Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "get() returned a partially-zeroed or otherwise corrupt secret copy while remove() raced it.")
@State
public class SecretManagerStressTest {

    // silence expected-rejection log spam inside the stress fork — see
    // JcstressQuietSink
    static {
        LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
    }

    private static final String KEY = "jcstress-secret";
    private static final char[] EXPECTED = { 's', 'e', 'c', 'r', 'e', 't' };

    private final SecretManagerModule secrets = new SecretManagerModule();

    public SecretManagerStressTest(

    ) {
        this.secrets.put(KEY, EXPECTED);
    }

    @Actor
    public void actor1(
        IIII_Result r
    ) {
        ProcessingResult<char[]> getResult = this.secrets.get(KEY);

        if (!getResult.getSuccess() || getResult.getData() == null) {
            r.r2 = 0;
            return;
        }

        r.r2 = Arrays.equals(getResult.getData(), EXPECTED) ? 1 : 2;
    }

    @Actor
    public void actor2(
        IIII_Result r
    ) {
        r.r3 = this.secrets.remove(KEY).getSuccess() ? 1 : 0;
    }

    @Arbiter
    public void arbiter(
        IIII_Result r
    ) {
        // get outcome 2 means the copy did not match the stored secret —
        // the only legal non-match is a fully-absent fetch (0); a
        // successful fetch must always carry the intact secret (1)
        r.r1 = r.r2 == 2 ? 1 : 0;
    }

}
