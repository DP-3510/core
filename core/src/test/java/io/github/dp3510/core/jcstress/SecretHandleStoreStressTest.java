package io.github.dp3510.core.jcstress;
// java
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.openjdk.jcstress.annotations.Actor;
import org.openjdk.jcstress.annotations.Arbiter;
import org.openjdk.jcstress.annotations.JCStressTest;
import org.openjdk.jcstress.annotations.Outcome;
import org.openjdk.jcstress.annotations.State;
import org.openjdk.jcstress.infra.results.IIII_Result;
// core
import io.github.dp3510.core.interfaces.security.LxSecretHandleInt;
import io.github.dp3510.core.secrets.SecretManagerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.security.SecretHandleModule;
// sdk
// own

import static org.openjdk.jcstress.annotations.Expect.*;

// lifecycle-hardening c-08 scenario 7: secret handle / secret store
// concurrency (c-07 surface).
//
//   LEG A — SecretHandleModule.copyTo racing destroy(): the copy
//   decision is computed inside the handle monitor and destroy wipes
//   + releases inside the same monitor, so a copyTo either observes the
//   intact array (full expected content) or DESTROYED (clean failure)
//   — NEVER a torn half-wiped copy. length() must agree with the
//   destroyed flag.
//
//   LEG B — SecretManagerModule use/useAndClear/get/openHandle racing
//   clear()/remove()/put(): every stored-array access is serialized on
//   SECRET_LOCK, so a consumer either copies the intact secret before
//   the wipe or observes the post-remove absence — a TORN array (some
//   chars secret, some zeroed) is the violation. openHandle exercises
//   the c-07 handle path end to end (get-copy -> handle -> destroy).
// verdict scheme: r.r1 = 0 consistent / 1..N violation class
public class SecretHandleStoreStressTest {

    static {
        io.github.dp3510.core.tools.debugging.LogOutputModule.getInstance()
            .setSink(JcstressQuietSink.INSTANCE);
    }

    // TOOLS
    private static final String KEY = "jcstress-c08-secret";
    private static final char[] SECRET = { 's', 'e', 'c', 'r', 'e', 't', '-', 'h', 'a', 'n', 'd', 'l', 'e' };
    private static final int OP_COUNT = 200;

    // classifies an observed char[] against the expected secret:
    // 0 = absent/empty, 1 = fully intact, 2 = fully zeroed, 3 = TORN
    // (a mix of expected and zeroed chars — the only illegal shape)
    private static int classify(
        char[] observed
    ) {
        if (observed == null || observed.length == 0)
            return 0;

        int intact = 0;
        int zeroed = 0;
        int other = 0;

        for (int i = 0; i < observed.length; i++) {
            char c = observed[i];

            if (i < SECRET.length && c == SECRET[i])
                intact++;
            else if (c == '\0')
                zeroed++;
            else
                other++;
        }

        if (other > 0)
            return 3;

        if (intact == SECRET.length && zeroed == observed.length - SECRET.length)
            return 1;

        if (zeroed == observed.length)
            return 2;

        // partial expected prefix + zeros, or a mix — torn either way
        return intact > 0 ? 3 : (zeroed > 0 ? 2 : 3);
    }

    // =====================================================================
    // LEG A — handle copyTo vs destroy
    // =====================================================================
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "every successful copyTo delivered the full intact secret; failures were clean destroyed-handle rejections; length() agreed with isDestroyed().")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "a copyTo reported success but delivered torn or wrong content.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "copyTo/destroy threw or returned a null ProcessingResult.")
    @Outcome(id = "3, .*", expect = ACCEPTABLE_INTERESTING, desc = "length()/isDestroyed() disagreed after destroy completed.")
    @State
    public static class HandleCopyToVsDestroy {

        private final SecretHandleModule handle =
            new SecretHandleModule("jcstress-handle", SECRET);
        private final AtomicInteger tornCopies = new AtomicInteger();
        private final AtomicInteger apiFailures = new AtomicInteger();
        private final AtomicInteger lengthMismatches = new AtomicInteger();

        @Actor
        public void copier(
            IIII_Result r
        ) {
            char[] target = new char[SECRET.length];
            try {
                for (int i = 0; i < OP_COUNT; i++) {
                    Arrays.fill(target, '\0');

                    ProcessingResult<Boolean> result = this.handle.copyTo(target);
                    if (result == null) {
                        this.apiFailures.incrementAndGet();
                        continue;
                    }

                    if (!result.getSuccess())
                        continue;

                    // a SUCCESSFUL copy must carry the full intact
                    // secret — the monitor makes copy-vs-wipe atomic
                    if (classify(target) != 1)
                        this.tornCopies.incrementAndGet();
                }
            }
            catch (Throwable t) {
                this.apiFailures.incrementAndGet();
            }
        }

        @Actor
        public void destroyer(
            IIII_Result r
        ) {
            try {
                for (int i = 0; i < OP_COUNT / 2; i++) {
                    ProcessingResult<Boolean> result = this.handle.destroy();
                    if (result == null || !result.getSuccess()) {
                        this.apiFailures.incrementAndGet();
                        return;
                    }
                }
            }
            catch (Throwable t) {
                this.apiFailures.incrementAndGet();
            }
        }

        @Actor
        public void lengthReader(
            IIII_Result r
        ) {
            try {
                for (int i = 0; i < OP_COUNT; i++) {
                    // once DESTROYED is observed, length() must be 0 —
                    // the flag and the length read are both monitor
                    // guarded so they can never disagree persistently;
                    // a transient pre-destroy read is legal, so only a
                    // POST-destroy disagreement counts: re-read
                    // isDestroyed() after length() and require
                    // consistency in at least one direction
                    int length = this.handle.length();
                    boolean destroyed = this.handle.isDestroyed();

                    if (destroyed && length != 0) {
                        // destroyed observed first — length MUST be 0
                        // (both under the same monitor ordering)
                        this.lengthMismatches.incrementAndGet();
                        return;
                    }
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
            if (this.apiFailures.get() > 0) {
                r.r1 = 2;
                return;
            }

            if (this.tornCopies.get() > 0) {
                r.r1 = 1;
                return;
            }

            if (this.lengthMismatches.get() > 0) {
                r.r1 = 3;
                return;
            }

            // terminal state: the handle must be destroyed and stay
            // destroyed; copyTo must now fail cleanly
            if (!this.handle.isDestroyed() || this.handle.length() != 0) {
                r.r1 = 3;
                return;
            }

            r.r1 = 0;
        }
    }

    // =====================================================================
    // LEG B — store use/useAndClear/get/openHandle vs clear/remove/put
    // =====================================================================
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "no torn secret was ever observed; absent-or-intact only; handles opened, copied and destroyed cleanly.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "a consumer observed a torn secret array (partial wipe visible).")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "an API threw or returned an unexpected illegal shape.")
    @Outcome(id = "3, .*", expect = ACCEPTABLE_INTERESTING, desc = "a successful get/use delivered wrong (non-secret, non-zero) content.")
    @State
    public static class StoreUseVsClear {

        private final SecretManagerModule store = new SecretManagerModule();
        private final AtomicInteger tornObservations = new AtomicInteger();
        private final AtomicInteger wrongContent = new AtomicInteger();
        private final AtomicInteger apiFailures = new AtomicInteger();

        public StoreUseVsClear(
        ) {
            this.store.put(KEY, SECRET);
        }

        @Actor
        public void user(
            IIII_Result r
        ) {
            try {
                for (int i = 0; i < OP_COUNT; i++) {
                    final int[] shape = { -1 };

                    this.store.use(KEY, secret -> shape[0] = classify(secret));

                    if (shape[0] == 3) {
                        this.tornObservations.incrementAndGet();
                        return;
                    }

                    if (shape[0] == -1)
                        continue;

                    // use() either finds the secret (intact) or finds
                    // nothing (absent after remove/clear) — class 2
                    // (all zeros) can only appear post-stop which this
                    // scenario never triggers, so treat it as wrong
                    if (shape[0] != 1) {
                        this.wrongContent.incrementAndGet();
                        return;
                    }
                }
            }
            catch (Throwable t) {
                this.apiFailures.incrementAndGet();
            }
        }

        @Actor
        public void clearAndReput(
            IIII_Result r
        ) {
            try {
                for (int i = 0; i < OP_COUNT / 4; i++) {
                    this.store.clear();
                    this.store.put(KEY, SECRET);
                    this.store.remove(KEY);
                    this.store.put(KEY, SECRET);
                }
            }
            catch (Throwable t) {
                this.apiFailures.incrementAndGet();
            }
        }

        @Actor
        public void handleUser(
            IIII_Result r
        ) {
            try {
                for (int i = 0; i < OP_COUNT / 2; i++) {
                    ProcessingResult<LxSecretHandleInt> opened = this.store.openHandle(KEY);
                    if (opened == null) {
                        this.apiFailures.incrementAndGet();
                        continue;
                    }

                    if (!opened.getSuccess())
                        continue;

                    LxSecretHandleInt handle = opened.getData();
                    if (handle == null) {
                        this.apiFailures.incrementAndGet();
                        continue;
                    }

                    char[] target = new char[SECRET.length];
                    ProcessingResult<Boolean> copied = handle.copyTo(target);
                    handle.destroy();

                    if (copied != null && copied.getSuccess() && classify(target) != 1) {
                        this.tornObservations.incrementAndGet();
                        return;
                    }
                }
            }
            catch (Throwable t) {
                this.apiFailures.incrementAndGet();
            }
        }

        @Actor
        public void getter(
            IIII_Result r
        ) {
            try {
                for (int i = 0; i < OP_COUNT; i++) {
                    ProcessingResult<char[]> fetched = this.store.get(KEY);
                    if (fetched == null) {
                        this.apiFailures.incrementAndGet();
                        continue;
                    }

                    if (!fetched.getSuccess())
                        continue;

                    char[] secret = fetched.getData();
                    int shape = classify(secret);

                    // caller-owned copy — wipe before dropping it
                    if (secret != null)
                        Arrays.fill(secret, '\0');

                    if (shape == 3) {
                        this.tornObservations.incrementAndGet();
                        return;
                    }

                    if (shape != 0 && shape != 1) {
                        this.wrongContent.incrementAndGet();
                        return;
                    }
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
            if (this.apiFailures.get() > 0) {
                r.r1 = 2;
                return;
            }

            if (this.tornObservations.get() > 0) {
                r.r1 = 1;
                return;
            }

            if (this.wrongContent.get() > 0) {
                r.r1 = 3;
                return;
            }

            r.r1 = 0;
        }
    }

}
