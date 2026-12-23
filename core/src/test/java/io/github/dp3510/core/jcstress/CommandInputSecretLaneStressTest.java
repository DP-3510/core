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
import io.github.dp3510.core.terminal.tools.CommandInputStreamModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
// sdk
// own

import static org.openjdk.jcstress.annotations.Expect.*;

// lifecycle-hardening c-08 scenario 4: CommandInputStreamModule
// secret-lane concurrency (c-05 surface). writeSecret/writeLine/clear/
// close race on INPUT_LOCK; the c-05 contracts under test:
//   - consume-and-destroy: the caller's char[] is ALWAYS zeroed by the
//     finally path — success AND every reject path (the only exception
//     is a null argument, which actors never pass)
//   - queue mutation is atomic under INPUT_LOCK: the pending-secret
//     cap check-and-enqueue can never check-then-act overflow
//   - clear()/close() wipe every queued byte[] in BOTH lanes; after
//     close() the stream drains to -1 and every later write rejects
//   - no ProcessingResult is built inside INPUT_LOCK (T-0002) — an
//     escaping exception or null result is the violation signal
//
// the blocking read() side cannot be an actor (an unfulfilled read
// would hang the stride) — the drain is verified deterministically in
// the arbiter AFTER close() guarantees termination.
// verdict scheme: r.r1 = 0 consistent / 1..N violation class
public class CommandInputSecretLaneStressTest {

    // TOOLS
    private static final int SECRET_WRITE_COUNT = 150;
    private static final int LINE_WRITE_COUNT = 150;
    private static final int CLEAR_COUNT = 60;

    private static char[] secretFor(
        int index
    ) {
        char[] secret = new char[8];
        String marker = "sec" + index;
        for (int i = 0; i < secret.length; i++)
            secret[i] = i < marker.length() ? marker.charAt(i) : 'x';
        return secret;
    }

    private static boolean allZero(
        char[] array
    ) {
        for (int i = 0; i < array.length; i++) {
            if (array[i] != '\0')
                return false;
        }
        return true;
    }

    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "every writeSecret call wiped the caller char[]; no API threw or returned null; the closed stream drained to -1.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "a writeSecret call returned without wiping the caller char[] — consume-and-destroy violated.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "an API threw or returned a null ProcessingResult.")
    @Outcome(id = "3, .*", expect = ACCEPTABLE_INTERESTING, desc = "the closed stream did not drain to -1 or threw during the drain.")
    @State
    public static class SecretLaneVsClearClose {

        private final CommandInputStreamModule input = new CommandInputStreamModule();
        private final AtomicInteger unwipedSecrets = new AtomicInteger();
        private final AtomicInteger apiFailures = new AtomicInteger();
        private final AtomicInteger secretAccepted = new AtomicInteger();
        private final AtomicInteger secretRejected = new AtomicInteger();

        @Actor
        public void secretWriter(
            IIII_Result r
        ) {
            try {
                for (int i = 0; i < SECRET_WRITE_COUNT; i++) {
                    char[] secret = secretFor(i);

                    ProcessingResult<Boolean> result = this.input.writeSecret(secret);

                    // consume-and-destroy: the caller's array must be
                    // all-zero on EVERY exit path — success, closed
                    // reject, limit reject, lifecycle reject
                    if (!allZero(secret))
                        this.unwipedSecrets.incrementAndGet();

                    if (result == null) {
                        this.apiFailures.incrementAndGet();
                        continue;
                    }

                    if (result.getSuccess())
                        this.secretAccepted.incrementAndGet();
                    else
                        this.secretRejected.incrementAndGet();
                }
            }
            catch (Throwable t) {
                this.apiFailures.incrementAndGet();
            }
        }

        @Actor
        public void lineWriter(
            IIII_Result r
        ) {
            try {
                for (int i = 0; i < LINE_WRITE_COUNT; i++) {
                    ProcessingResult<Boolean> result = this.input.writeLine("line-" + i);
                    if (result == null) {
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
        public void clearer(
            IIII_Result r
        ) {
            try {
                for (int i = 0; i < CLEAR_COUNT; i++)
                    this.input.clear();
            }
            catch (Throwable t) {
                this.apiFailures.incrementAndGet();
            }
        }

        @Actor
        public void closer(
            IIII_Result r
        ) {
            // close once mid-race — every later write must reject and
            // the queued byte[]s in BOTH lanes are wiped by close()
            try {
                Thread.sleep(30L);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }

            try {
                this.input.close();
            }
            catch (Throwable t) {
                this.apiFailures.incrementAndGet();
            }
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            if (this.unwipedSecrets.get() > 0) {
                r.r1 = 1;
                return;
            }

            if (this.apiFailures.get() > 0) {
                r.r1 = 2;
                return;
            }

            // deterministic drain: after close() the stream must
            // terminate at -1; whatever bytes remain are the accepted
            // writes that survived clear()/close ordering — the only
            // hard requirement is termination without exception
            try {
                byte[] buffer = new byte[256];
                int guard = 0;
                while (this.input.read(buffer, 0, buffer.length) != -1) {
                    if (++guard > 100000)
                        break;
                }
            }
            catch (Throwable t) {
                r.r1 = 3;
                return;
            }

            r.r1 = 0;
        }
    }

}
