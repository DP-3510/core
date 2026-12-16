package io.github.dp3510.core.jcstress;
// java
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.openjdk.jcstress.annotations.Actor;
import org.openjdk.jcstress.annotations.Arbiter;
import org.openjdk.jcstress.annotations.JCStressTest;
import org.openjdk.jcstress.annotations.Outcome;
import org.openjdk.jcstress.annotations.State;
import org.openjdk.jcstress.infra.results.I_Result;
// core
// sdk
// own

import static org.openjdk.jcstress.annotations.Expect.*;

// mat-13 (D22/GAP-4) toolchain smoke test — a trivial atomic-counter
// race that must always grade OK; it exists to prove the jcstress
// profile wiring (compile -> fork -> verdict -> results dir)
// end-to-end before the real module stress tests land
@JCStressTest
@Outcome(id = "0", expect = ACCEPTABLE,             desc = "Both increments landed: the counter advanced by exactly two per sample.")
@Outcome(id = "1", expect = ACCEPTABLE_INTERESTING, desc = "Lost update detected: fewer than two increments were observed.")
@Outcome(id = "2", expect = ACCEPTABLE_INTERESTING, desc = "Impossible counter value observed.")
@State
public class SmokeTest {

    private final AtomicInteger counter = new AtomicInteger();

    @Actor
    public void actor1() {
        this.counter.incrementAndGet();
    }

    @Actor
    public void actor2() {
        this.counter.incrementAndGet();
    }

    @Arbiter
    public void arbiter(I_Result r) {
        r.r1 = this.counter.get() == 2 ? 0 : (this.counter.get() < 2 ? 1 : 2);
    }

}
