package io.github.dp3510.core.lifecycle;
// java
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.RecordingTerminalProgressRendererResolver;
import io.github.dp3510.core.interfaces.lifecycle.LxStoppableInt;
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.interfaces.security.LxTokenScopeInt;
import io.github.dp3510.core.interfaces.security.LxTokenTypeInt;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.security.TokenManagerModule;
import io.github.dp3510.core.security.TokenScopeModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.network.NetworkRequestSenderModule;
import io.github.dp3510.core.tools.progress.TerminalProgressControllerModule;
import io.github.dp3510.core.tools.progress.TerminalProgressLineBuilderModule;
// own

import static org.junit.jupiter.api.Assertions.*;

// lifecycle-hardening b-07 — ShutdownTeardownStressTest
// (ConcurrentStop): jcstress's actor model fits poorly for
// stop()-vs-first-use races (the spec's sanctioned fallback — a plain
// multi-threaded stress test under core/src/test with the same
// rigor). Per iteration a FRESH trio of teardown candidates is built —
// NetworkRequestSenderModule (lazily created body-reader executor),
// TokenManagerModule (secret sweep) and
// TerminalProgressControllerModule (session sweep) — then:
//   - STOPPER threads call LxStoppableInt.stop() concurrently on all
//     three modules (multiple stoppers per module prove the
//     idempotent-stop contract under real concurrency)
//   - USER threads race first-use: issueToken/validateToken on the
//     token manager, startProgress on the progress controller, and
//     the sender's private resolveBodyReaderExecutor() via reflection
//     (the exact first-use seam b-03 hardened — STOPPED re-check
//     under the creation monitor)
// Invariants: every stop() returns success (idempotent under
// concurrency), no thread throws or escapes, termination is bounded,
// post-stop the sender can never hand out an executor again, every
// committed token is fully wiped (validate fails closed, handle
// secret cleared), and a second stop() round stays a clean no-op.
// Orchestrated with CountDownLatch start gates and bounded joins —
// no sleeps.
@Tag("concurrency")
public class ShutdownTeardownStressTest {

    // VARIABLES
    private static final int ITERATIONS = 200;
    private static final int STOPPERS_PER_MODULE = 2;
    private static final int USERS_PER_MODULE = 2;
    private static final int USER_OPS = 40;
    private static final long JOIN_BOUND_SECONDS = 15L;

    private static final String TOKEN_TYPE_ID = "teardown-stress-type";
    private static final String TOKEN_TARGET = "teardown-stress-target";

    private static final Method BODY_READER_RESOLVER = resolveBodyReaderResolver();

    // TESTS
    @Test
    public void testConcurrentStopRacingFirstUseIsExactlyOnceAndBounded() throws Exception {
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            runConcurrentStopIteration(iteration);
        }
    }

    // HELPERS — private
    private void runConcurrentStopIteration(
        int iteration
    ) throws Exception {
        final TokenManagerModule tokenManager = new TokenManagerModule();
        tokenManager.registerTokenType(new StressTokenType(TOKEN_TYPE_ID, 8, 16, null));
        final TokenScopeModule scope = new TokenScopeModule(TOKEN_TARGET, Collections.singleton(SecurityOperationKind.READ));

        final NetworkRequestSenderModule sender = new NetworkRequestSenderModule();
        final TerminalProgressControllerModule progress =
            new TerminalProgressControllerModule(new RecordingTerminalProgressRendererResolver(80), new TerminalProgressLineBuilderModule());

        final List<LxTokenInt> issuedHandles = new CopyOnWriteArrayList<>();
        final List<Throwable> failures = new CopyOnWriteArrayList<>();
        final AtomicInteger stopCalls = new AtomicInteger(0);
        final AtomicInteger failedStops = new AtomicInteger(0);

        final LxStoppableInt[] modules = { sender, tokenManager, progress };
        final int threadCount = modules.length * (STOPPERS_PER_MODULE + USERS_PER_MODULE);
        final CountDownLatch start = new CountDownLatch(1);
        final CountDownLatch done = new CountDownLatch(threadCount);

        Thread[] threads = new Thread[threadCount];
        int index = 0;

        // stoppers: two per module — concurrent stop() must be
        // idempotent, every caller observes success
        for (int m = 0; m < modules.length; m++) {
            final LxStoppableInt module = modules[m];

            for (int s = 0; s < STOPPERS_PER_MODULE; s++) {
                threads[index] = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            start.await();
                            stopCalls.incrementAndGet();

                            ProcessingResult<Boolean> stop = module.stop();
                            if (stop == null || !Boolean.TRUE.equals(stop.getSuccess()))
                                failedStops.incrementAndGet();
                        }
                        catch (Throwable t) {
                            failures.add(t);
                        }
                        finally {
                            done.countDown();
                        }
                    }
                });
                threads[index].setDaemon(true);
                index++;
            }
        }

        // users: two per module racing first-use operations
        for (int m = 0; m < modules.length; m++) {
            final int moduleIndex = m;

            for (int u = 0; u < USERS_PER_MODULE; u++) {
                final int userIndex = u;
                threads[index] = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            start.await();
                            runUserOps(moduleIndex, userIndex, iteration, tokenManager, scope, sender, progress, issuedHandles);
                        }
                        catch (Throwable t) {
                            failures.add(t);
                        }
                        finally {
                            done.countDown();
                        }
                    }
                });
                threads[index].setDaemon(true);
                index++;
            }
        }

        for (int i = 0; i < threads.length; i++)
            threads[i].start();

        start.countDown();

        assertTrue(done.await(JOIN_BOUND_SECONDS, TimeUnit.SECONDS),
            "concurrent stop/first-use did not terminate within the bound at iteration [" + iteration + "].");

        // the latch proves all work finished; join confirms the
        // threads themselves exited — bounded termination, no leak
        for (int i = 0; i < threads.length; i++) {
            threads[i].join(5000L);
            assertFalse(threads[i].isAlive(), "a stress thread survived the join bound at iteration [" + iteration + "].");
        }

        assertTrue(failures.isEmpty(),
            "unexpected throwable escaped a stress thread at iteration [" + iteration + "]: " + failures);
        assertEquals(0, failedStops.get(),
            "a concurrent stop() returned a non-success result at iteration [" + iteration + "].");
        assertEquals(modules.length * STOPPERS_PER_MODULE, stopCalls.get(),
            "not every stopper ran at iteration [" + iteration + "].");

        // post-stop truth — exactly-once side effects:
        // 1. sender: the stopped latch wins over recreation — the
        //    resolver returns null forever after
        assertNull(BODY_READER_RESOLVER.invoke(sender),
            "the body-reader resolver must return null after stop() at iteration [" + iteration + "].");

        // 2. token manager: every committed token is fully wiped —
        //    validation fails closed and the handle copy is cleared
        for (LxTokenInt handle : issuedHandles) {
            assertTrue(handle.getSecret().isCleared(),
                "issued handle [" + handle.getTokenId() + "] secret must be cleared post-stop at iteration [" + iteration + "].");
            assertFalse(tokenManager.validateToken(handle, SecurityOperationKind.READ, TOKEN_TARGET).getSuccess(),
                "wiped token [" + handle.getTokenId() + "] must not validate post-stop at iteration [" + iteration + "].");
        }

        // 3. progress controller + a second stop round: clean no-ops
        assertTrue(progress.stop().getSuccess());
        assertTrue(tokenManager.stop().getSuccess());
        assertTrue(sender.stop().getSuccess());
    }

    private void runUserOps(
        int moduleIndex,
        int userIndex,
        int iteration,
        TokenManagerModule tokenManager,
        TokenScopeModule scope,
        NetworkRequestSenderModule sender,
        TerminalProgressControllerModule progress,
        List<LxTokenInt> issuedHandles
    ) throws Exception {
        for (int op = 0; op < USER_OPS; op++) {
            if (moduleIndex == 0) {
                // sender first-use: the private executor resolver —
                // post-STOPPED it must return null, never recreate
                BODY_READER_RESOLVER.invoke(sender);
            }
            else if (moduleIndex == 1) {
                ProcessingResult<LxTokenInt> issue = tokenManager.issueToken(TOKEN_TYPE_ID, "user-" + iteration + "-" + userIndex + "-" + op, scope);
                if (issue != null && Boolean.TRUE.equals(issue.getSuccess()) && issue.getData() != null)
                    issuedHandles.add(issue.getData());

                if (!issuedHandles.isEmpty())
                    tokenManager.validateToken(issuedHandles.get(issuedHandles.size() - 1), SecurityOperationKind.READ, TOKEN_TARGET);
            }
            else {
                progress.startProgress("teardown-stress-" + iteration + "-" + userIndex + "-" + op);
            }
        }
    }

    private static Method resolveBodyReaderResolver() {
        try {
            Method method = NetworkRequestSenderModule.class.getDeclaredMethod("resolveBodyReaderExecutor");
            method.setAccessible(true);
            return method;
        }
        catch (Exception e) {
            throw new IllegalStateException("Cannot resolve the sender body-reader seam for the teardown stress test.", e);
        }
    }

    // minimal accepting token type — same shape as the surefire test
    // doubles; kept local so this file stays self-contained
    private static class StressTokenType implements LxTokenTypeInt {

        private final String TYPE_ID;
        private final int MAX_ACTIVE_TOKENS;
        private final int SECRET_LENGTH_CHARS;
        private final Long DEFAULT_TTL_MICROS;

        public StressTokenType(
            String typeId,
            int maxActiveTokens,
            int secretLengthChars,
            Long defaultTtlMicros
        ) {
            this.TYPE_ID = typeId;
            this.MAX_ACTIVE_TOKENS = maxActiveTokens;
            this.SECRET_LENGTH_CHARS = secretLengthChars;
            this.DEFAULT_TTL_MICROS = defaultTtlMicros;
        }

        @Override
        public String getTypeId() { return this.TYPE_ID; }

        @Override
        public int getMaxActiveTokens() { return this.MAX_ACTIVE_TOKENS; }

        @Override
        public int getSecretLengthChars() { return this.SECRET_LENGTH_CHARS; }

        @Override
        public Long getDefaultTtlMicros() { return this.DEFAULT_TTL_MICROS; }

        @Override
        public boolean isSingleUse() { return false; }

        @Override
        public ProcessingResult<Boolean> validateScope(LxTokenScopeInt scope) {
            return ProcessingResult.success(LogStatus.INFO, "accepted", true);
        }

        @Override
        public ProcessingResult<Boolean> authorizeUse(
            LxTokenInt token,
            SecurityOperationKind operation,
            String targetSecurityId
        ) {
            return ProcessingResult.success(LogStatus.INFO, "authorized", true);
        }
    }
}
