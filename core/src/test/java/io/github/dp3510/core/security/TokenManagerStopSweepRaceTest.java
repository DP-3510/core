package io.github.dp3510.core.security;
// java
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.interfaces.security.LxTokenScopeInt;
import io.github.dp3510.core.interfaces.security.LxTokenTypeInt;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.interfaces.security.SecurityTokenState;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// lifecycle-hardening b-07 — SecretManagerStressTest-adjacent
// coverage for the b-03 shutdown sweep vs the lazy expiry sweep:
// stop() and sweepExpiredTokens() both serialize on TOKEN_LOCK, so a
// due-expired record racing the shutdown sweep must end in exactly
// one consistent state — EXPIRED-with-wiped-secret or swept-wiped —
// and NEVER EXPIRED-with-live-secret, and no ACTIVE record may keep
// live secret material after stop() returns. The package-private
// secretForValidation() seam makes the master array directly
// observable, which the public API cannot express. Orchestrated with
// CountDownLatch start gates and bounded joins — no sleeps; every
// round uses a fresh manager so rounds cannot contaminate each other.
@Tag("concurrency")
public class TokenManagerStopSweepRaceTest {

    // VARIABLES
    private static final int ROUNDS = 30;
    private static final int TOKENS_PER_ROUND = 4;
    private static final int SWEEP_PASSES = 40;
    private static final long JOIN_BOUND_SECONDS = 20L;

    // TESTS
    @Test
    public void testStopVsSweepNeverLeavesExpiredRecordWithLiveSecret() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            runStopSweepRound(round);
        }
    }

    // HELPERS — private
    private void runStopSweepRound(
        int round
    ) throws Exception {
        final TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new RaceTokenType("stop-sweep-type-" + round, 16, 16, -1_000L, false));
        manager.registerTokenType(new RaceTokenType("stop-sweep-live-" + round, 16, 16, null, false));

        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));

        // due-expired tokens (negative default TTL -> immediately due)
        // plus live tokens; issue order keeps the due records ACTIVE-
        // but-due when the threads start — the lazy sweep inside
        // issueToken would otherwise pre-transition them
        List<LxTokenInt> liveTokens = new ArrayList<>();
        for (int i = 0; i < TOKENS_PER_ROUND; i++)
            liveTokens.add(manager.issueToken("stop-sweep-live-" + round, "live-" + i, scope).getData());

        List<LxTokenInt> dueTokens = new ArrayList<>();
        for (int i = 0; i < TOKENS_PER_ROUND; i++)
            dueTokens.add(manager.issueToken("stop-sweep-type-" + round, "due-" + i, scope).getData());

        List<String> allTokenIds = new ArrayList<>();
        for (LxTokenInt token : liveTokens)
            allTokenIds.add(token.getTokenId());
        for (LxTokenInt token : dueTokens)
            allTokenIds.add(token.getTokenId());

        final CountDownLatch start = new CountDownLatch(1);
        final AtomicInteger sweepRuns = new AtomicInteger(0);
        final AtomicInteger sweepFailures = new AtomicInteger(0);
        final AtomicInteger unexpected = new AtomicInteger(0);

        Thread stopper = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    start.await();
                    manager.stop();
                }
                catch (Exception e) {
                    unexpected.incrementAndGet();
                }
            }
        });
        stopper.start();

        Thread[] sweepers = new Thread[2];
        for (int t = 0; t < sweepers.length; t++) {
            sweepers[t] = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        start.await();

                        for (int i = 0; i < SWEEP_PASSES; i++) {
                            ProcessingResult<Integer> sweep = manager.sweepExpiredTokens();
                            if (sweep != null && Boolean.TRUE.equals(sweep.getSuccess()))
                                sweepRuns.incrementAndGet();
                            else
                                sweepFailures.incrementAndGet();
                        }
                    }
                    catch (Exception e) {
                        unexpected.incrementAndGet();
                    }
                }
            });
            sweepers[t].start();
        }

        start.countDown();
        stopper.join(TimeUnit.SECONDS.toMillis(JOIN_BOUND_SECONDS));

        for (int t = 0; t < sweepers.length; t++)
            sweepers[t].join(TimeUnit.SECONDS.toMillis(JOIN_BOUND_SECONDS));

        assertFalse(stopper.isAlive(), "the stop() thread did not terminate within the bound at round [" + round + "].");
        for (int t = 0; t < sweepers.length; t++)
            assertFalse(sweepers[t].isAlive(), "a sweep thread did not terminate within the bound at round [" + round + "].");

        assertEquals(0, unexpected.get(), "an unexpected throwable escaped a worker at round [" + round + "]:");
        assertTrue(sweepFailures.get() == 0, "sweepExpiredTokens returned a failure result at round [" + round + "] (post-stop it must be a clean no-op success).");
        assertTrue(sweepRuns.get() > 0, "the sweep threads never ran at round [" + round + "].");

        // post-stop truth: EVERY stored record — whatever state the
        // sweep linearized it into — must have a fully zeroed master
        // secret; in particular no record may end EXPIRED (or any
        // other state) with live secret material
        for (String tokenId : allTokenIds) {
            TokenRecordModule record = manager.getRegistryStore().get(tokenId, TokenRecordModule.class, manager.storeAccessCredential());
            assertNotNull(record, "token record [" + tokenId + "] must remain as a tombstone at round [" + round + "].");

            SecurityTokenState state = record.getState();
            char[] master = record.secretForValidation();

            for (int i = 0; i < master.length; i++) {
                assertEquals('\0', master[i],
                    "record [" + tokenId + "] in state [" + state + "] kept live secret material at index [" + i + "] after stop+sweep at round [" + round + "] — an EXPIRED-with-live-secret (or any live-secret) resurrection.");
            }

            // fail-closed double check through the public surface:
            // no wiped record may validate anymore
            LxTokenInt handle = findHandle(liveTokens, dueTokens, tokenId);
            assertNotNull(handle);
            assertFalse(manager.validateToken(handle, SecurityOperationKind.READ, "target-a").getSuccess(),
                "wiped record [" + tokenId + "] in state [" + state + "] validated post-stop at round [" + round + "].");
        }
    }

    private static LxTokenInt findHandle(
        List<LxTokenInt> liveTokens,
        List<LxTokenInt> dueTokens,
        String tokenId
    ) {
        for (LxTokenInt token : liveTokens)
            if (token.getTokenId().equals(tokenId))
                return token;

        for (LxTokenInt token : dueTokens)
            if (token.getTokenId().equals(tokenId))
                return token;

        return null;
    }

    // minimal accepting type — same shape as TokenManagerModuleStopTest's
    // TestTokenType (kept local so this file stays self-contained); a
    // negative default TTL makes issued tokens immediately due for the
    // lazy/explicit expiry sweeps
    private static class RaceTokenType implements LxTokenTypeInt {

        private final String TYPE_ID;
        private final int MAX_ACTIVE_TOKENS;
        private final int SECRET_LENGTH_CHARS;
        private final Long DEFAULT_TTL_MICROS;

        public RaceTokenType(
            String typeId,
            int maxActiveTokens,
            int secretLengthChars,
            Long defaultTtlMicros,
            boolean singleUse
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
