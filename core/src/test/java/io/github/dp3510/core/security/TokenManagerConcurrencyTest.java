package io.github.dp3510.core.security;
// java
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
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

// AUD-002 TOK-05: deterministic concurrency evidence for the token
// manager's TOKEN_LOCK linearization — the check-and-insert active
// limit, the revoke-vs-validate and sweep-vs-validate races resolved
// unambiguously per D-SEC-6. Every scenario is orchestrated with
// CountDownLatch start gates and bounded joins — no sleeps; assertions
// are on exact per-call outcomes or on the documented end-state space
// (a validation that linearized before the revocation legitimately
// succeeds, so only post-linearization violations are counted)
@Tag("concurrency")
public class TokenManagerConcurrencyTest {

    @Test
    public void testConcurrentIssuanceAtLimitNeverOverIssues() throws Exception {
        // the active-count check and the record insert are one atomic
        // section under TOKEN_LOCK: with limit 3 and 8 contenders
        // exactly 3 issuances may succeed — never more
        final TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("race-limit", 3, 16, null, false));
        final TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));

        final int contenders = 8;
        final CountDownLatch start = new CountDownLatch(1);
        final AtomicInteger issued = new AtomicInteger(0);
        final AtomicInteger rejected = new AtomicInteger(0);
        final AtomicInteger unexpected = new AtomicInteger(0);
        final List<LxTokenInt> tokens = new CopyOnWriteArrayList<>();

        Thread[] threads = new Thread[contenders];
        for (int t = 0; t < threads.length; t++) {
            final int index = t;
            threads[t] = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        start.await();

                        ProcessingResult<LxTokenInt> result = manager.issueToken("race-limit", "owner-" + index, scope);
                        if (result.getSuccess() && result.getData() != null) {
                            issued.incrementAndGet();
                            tokens.add(result.getData());
                        }
                        else if (!result.getSuccess() && result.getLogStatus() == LogStatus.WARNING)
                            rejected.incrementAndGet();
                        else
                            unexpected.incrementAndGet();
                    }
                    catch (Exception ignored) {

                    }
                }
            });
            threads[t].start();
        }

        start.countDown();
        for (int t = 0; t < threads.length; t++) {
            threads[t].join(TimeUnit.SECONDS.toMillis(60));
            assertFalse(threads[t].isAlive(), "Thread [" + t + "] did not finish.");
        }

        assertEquals(3, issued.get(), "Exactly the per-type active limit may be issued.");
        assertEquals(5, rejected.get(), "Every over-limit issuance must be WARNING-rejected.");
        assertEquals(0, unexpected.get(), "No issuance may fail with ERROR/EXCEPTION.");
        assertEquals(3, tokens.size());

        // the store agrees: 3 ACTIVE ids, active count 3, distinct ids
        assertEquals(3, manager.getActiveTokenCount("race-limit"));
        assertEquals(3, manager.getTokenIds(SecurityTokenState.ACTIVE).size());
    }

    @Test
    public void testConcurrentRevokeVersusValidateLinearizes() throws Exception {
        // D-SEC-6: revokeToken's ACTIVE->REVOKED transition and
        // validateToken's state check serialize on the same
        // TOKEN_LOCK — once revokeToken has RETURNED, every later
        // validation must be denied. Validators that entered before
        // the linearization point may legitimately succeed; only a
        // success observed after the revocation returned is a
        // violation
        final TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("race-revoke", 4, 16, null, false));
        final TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));

        final LxTokenInt token = manager.issueToken("race-revoke", "owner-a", scope).getData();
        assertNotNull(token);

        final int validators = 6;
        final int attemptsPerValidator = 25;
        final CountDownLatch start = new CountDownLatch(1);
        final AtomicBoolean revokeReturned = new AtomicBoolean(false);
        final AtomicInteger validateSucceeded = new AtomicInteger(0);
        final AtomicInteger validateDenied = new AtomicInteger(0);
        final AtomicInteger postRevokeSuccesses = new AtomicInteger(0);
        final AtomicInteger revokeFailures = new AtomicInteger(0);

        Thread revoker = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    start.await();

                    if (!manager.revokeToken(token.getTokenId(), "owner-a").getSuccess())
                        revokeFailures.incrementAndGet();

                    // the flag flips strictly AFTER the call returns:
                    // the TOKEN_LOCK linearization point is already
                    // past, so any validate acquiring the lock now must
                    // observe REVOKED
                    revokeReturned.set(true);
                }
                catch (Exception ignored) {

                }
            }
        });
        revoker.start();

        Thread[] threads = new Thread[validators];
        for (int t = 0; t < threads.length; t++) {
            threads[t] = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        start.await();

                        for (int i = 0; i < attemptsPerValidator; i++) {
                            boolean afterRevoke = revokeReturned.get();
                            ProcessingResult<Boolean> result = manager.validateToken(token, SecurityOperationKind.READ, "target-a");

                            if (result.getSuccess()) {
                                validateSucceeded.incrementAndGet();
                                if (afterRevoke)
                                    postRevokeSuccesses.incrementAndGet();
                            }
                            else
                                validateDenied.incrementAndGet();
                        }
                    }
                    catch (Exception ignored) {

                    }
                }
            });
            threads[t].start();
        }

        start.countDown();
        revoker.join(TimeUnit.SECONDS.toMillis(60));
        assertFalse(revoker.isAlive(), "The revoker did not finish.");
        for (int t = 0; t < threads.length; t++) {
            threads[t].join(TimeUnit.SECONDS.toMillis(60));
            assertFalse(threads[t].isAlive(), "Thread [" + t + "] did not finish.");
        }

        assertEquals(0, revokeFailures.get(), "The owner revocation of an ACTIVE token must succeed exactly once.");
        assertEquals(0, postRevokeSuccesses.get(),
            "No validation may succeed after the revocation linearization point.");
        assertTrue(validateSucceeded.get() + validateDenied.get() == validators * attemptsPerValidator,
            "Every validation attempt must produce an outcome.");
        assertTrue(validateSucceeded.get() > 0 || validateDenied.get() > 0, "The contention run must have executed validations.");

        // end state is deterministic: REVOKED, and every subsequent
        // validation is denied
        assertEquals(SecurityTokenState.REVOKED, manager.getTokenState(token.getTokenId()).getData());
        assertFalse(manager.validateToken(token, SecurityOperationKind.READ, "target-a").getSuccess());
        assertEquals(0, manager.getActiveTokenCount("race-revoke"));

        // F29: the revocation linearization point also wiped the
        // issued handle's own secret copy — a retained LxTokenInt
        // cannot keep live proof material after REVOKED
        assertTrue(token.getSecret().isCleared(), "The revoked token's handle secret copy must be wiped.");
    }

    @Test
    public void testConcurrentSweepVersusValidate() throws Exception {
        // a due-expired record and a live record race the sweep and
        // the validators: the due token must NEVER validate (its lazy
        // expiry transition + wipe linearize inside the same
        // TOKEN_LOCK hold as the denial), the live token must ALWAYS
        // validate, and the sweep may transition the due record at
        // most once
        final TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("race-due", 4, 16, -1000L, false));
        manager.registerTokenType(new TestTokenType("race-live", 4, 16, null, false));
        final TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));

        // issue the LIVE token first: every issueToken runs a lazy
        // sweep pass before inserting, so issuing the due token last
        // keeps it ACTIVE-but-due when the threads start — the race
        // then exercises the lazy transition inside validateToken
        // against the explicit sweep, not a pre-transitioned record
        final LxTokenInt live = manager.issueToken("race-live", "owner-a", scope).getData();
        final LxTokenInt due = manager.issueToken("race-due", "owner-a", scope).getData();
        assertNotNull(due);
        assertNotNull(live);

        final TokenRecordModule dueRecord = manager.getRegistryStore().get(due.getTokenId(), TokenRecordModule.class, manager.storeAccessCredential());
        assertNotNull(dueRecord);

        final int validators = 4;
        final int attemptsPerValidator = 20;
        final int sweepPasses = 30;
        final CountDownLatch start = new CountDownLatch(1);
        final AtomicInteger dueValidated = new AtomicInteger(0);
        final AtomicInteger dueDenied = new AtomicInteger(0);
        final AtomicInteger liveValidated = new AtomicInteger(0);
        final AtomicInteger liveDenied = new AtomicInteger(0);
        final AtomicInteger sweepTransitions = new AtomicInteger(0);

        Thread sweeper = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    start.await();

                    for (int i = 0; i < sweepPasses; i++) {
                        ProcessingResult<Integer> sweep = manager.sweepExpiredTokens();
                        if (sweep.getSuccess() && sweep.getData() != null)
                            sweepTransitions.addAndGet(sweep.getData());
                    }
                }
                catch (Exception ignored) {

                }
            }
        });
        sweeper.start();

        Thread[] threads = new Thread[validators];
        for (int t = 0; t < threads.length; t++) {
            threads[t] = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        start.await();

                        for (int i = 0; i < attemptsPerValidator; i++) {
                            if (manager.validateToken(due, SecurityOperationKind.READ, "target-a").getSuccess())
                                dueValidated.incrementAndGet();
                            else
                                dueDenied.incrementAndGet();

                            if (manager.validateToken(live, SecurityOperationKind.READ, "target-a").getSuccess())
                                liveValidated.incrementAndGet();
                            else
                                liveDenied.incrementAndGet();
                        }
                    }
                    catch (Exception ignored) {

                    }
                }
            });
            threads[t].start();
        }

        start.countDown();
        sweeper.join(TimeUnit.SECONDS.toMillis(60));
        assertFalse(sweeper.isAlive(), "The sweeper did not finish.");
        for (int t = 0; t < threads.length; t++) {
            threads[t].join(TimeUnit.SECONDS.toMillis(60));
            assertFalse(threads[t].isAlive(), "Thread [" + t + "] did not finish.");
        }

        // the due token was denied on EVERY attempt — a successful
        // validation of an expired record is impossible by
        // construction
        assertEquals(0, dueValidated.get(), "An expired token must never validate.");
        assertEquals(validators * attemptsPerValidator, dueDenied.get());

        // the live token validated on EVERY attempt — the sweep never
        // touches non-due records
        assertEquals(0, liveDenied.get(), "A live token must never be denied by the sweep race.");
        assertEquals(validators * attemptsPerValidator, liveValidated.get());

        // exactly one EXPIRED transition happened across the lazy
        // validate path and the sweep passes (the record can only
        // transition once)
        assertTrue(sweepTransitions.get() <= 1,
            "The due record may transition to EXPIRED at most once, saw [" + sweepTransitions.get() + "] sweep transitions.");

        // end state: due EXPIRED with wiped master secret, live ACTIVE
        assertEquals(SecurityTokenState.EXPIRED, manager.getTokenState(due.getTokenId()).getData());
        char[] master = dueRecord.secretForValidation();
        for (int i = 0; i < master.length; i++)
            assertEquals('\0', master[i], "The expired record master secret must be fully wiped.");

        // F29: whichever locked path performed the EXPIRED transition
        // (lazy validate commit or explicit sweep) also wiped the
        // issued handle's own secret copy
        assertTrue(due.getSecret().isCleared(), "The expired token's handle secret copy must be wiped.");
        assertFalse(live.getSecret().isCleared(), "The live token's handle secret copy must remain intact.");

        assertEquals(SecurityTokenState.ACTIVE, manager.getTokenState(live.getTokenId()).getData());
        assertTrue(manager.validateToken(live, SecurityOperationKind.READ, "target-a").getSuccess());
    }

    @Test
    public void testBlockingAuthorizeUseDoesNotSerializeTokenStore() throws Exception {
        // AUD-SEC-003c / D-TSM-04: authorizeUse runs in the lock-free
        // preview phase, so a BLOCKED callback stalls only its own
        // validateToken call — unrelated token operations on OTHER
        // records must complete while it is parked. Under the old
        // in-lock design every token op would queue behind TOKEN_LOCK
        final TokenManagerModule manager = new TokenManagerModule();
        final CountDownLatch authorizeEntered = new CountDownLatch(1);
        final CountDownLatch releaseAuthorize = new CountDownLatch(1);
        manager.registerTokenType(new TestTokenType("block-type", 4, 16, null, false) {
            @Override
            public ProcessingResult<Boolean> authorizeUse(
                LxTokenInt token,
                SecurityOperationKind operation,
                String targetSecurityId
            ) {
                authorizeEntered.countDown();
                try {
                    releaseAuthorize.await(60, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return ProcessingResult.error(LogStatus.ERROR, "authorizeUse was interrupted.");
                }

                return ProcessingResult.success(LogStatus.INFO, "The token use was authorized.", true);
            }
        });
        manager.registerTokenType(new TestTokenType("free-type", 4, 16, null, false));
        final TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));

        final LxTokenInt blocked = manager.issueToken("block-type", "owner-a", scope).getData();
        final LxTokenInt free = manager.issueToken("free-type", "owner-b", scope).getData();
        assertNotNull(blocked);
        assertNotNull(free);

        final AtomicReference<ProcessingResult<Boolean>> blockedResult = new AtomicReference<>();
        Thread validator = new Thread(new Runnable() {
            @Override
            public void run() {
                blockedResult.set(manager.validateToken(blocked, SecurityOperationKind.READ, "target-a"));
            }
        });
        validator.start();

        assertTrue(authorizeEntered.await(60, TimeUnit.SECONDS), "authorizeUse was not entered.");

        // while the SPI is parked, an unrelated validation and a state
        // read must BOTH complete — proof TOKEN_LOCK is free
        final AtomicReference<ProcessingResult<Boolean>> freeResult = new AtomicReference<>();
        Thread freeValidator = new Thread(new Runnable() {
            @Override
            public void run() {
                freeResult.set(manager.validateToken(free, SecurityOperationKind.READ, "target-a"));
            }
        });
        freeValidator.start();
        freeValidator.join(TimeUnit.SECONDS.toMillis(30));
        assertFalse(freeValidator.isAlive(), "An unrelated validation stalled behind the blocked authorizeUse.");
        assertNotNull(freeResult.get());
        assertTrue(freeResult.get().getSuccess(), "The unrelated token must validate while authorizeUse is blocked.");

        assertEquals(SecurityTokenState.ACTIVE, manager.getTokenState(free.getTokenId()).getData());

        // releasing the callback lets the blocked validation commit —
        // nothing interleaved, so it succeeds
        releaseAuthorize.countDown();
        validator.join(TimeUnit.SECONDS.toMillis(60));
        assertFalse(validator.isAlive(), "The blocked validator did not finish.");
        assertNotNull(blockedResult.get());
        assertTrue(blockedResult.get().getSuccess(), "The blocked validation must succeed once released.");
    }

    // INTERNAL TYPES
    // test token type: same shape as the TOK-03/TOK-04 test doubles —
    // configurable issuance policy, permissive scope validation and
    // usage policy
    private static class TestTokenType implements LxTokenTypeInt {

        private final String TYPE_ID;
        private final int MAX_ACTIVE_TOKENS;
        private final int SECRET_LENGTH_CHARS;
        private final Long DEFAULT_TTL_MICROS;
        private final boolean SINGLE_USE;

        public TestTokenType(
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
            this.SINGLE_USE = singleUse;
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
        public boolean isSingleUse() { return this.SINGLE_USE; }

        @Override
        public ProcessingResult<Boolean> validateScope(
            LxTokenScopeInt scope
        ) {
            if (scope == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [scope] is null.");

            return ProcessingResult.success(LogStatus.INFO, "The scope was accepted.", true);
        }

        @Override
        public ProcessingResult<Boolean> authorizeUse(
            LxTokenInt token,
            SecurityOperationKind operation,
            String targetSecurityId
        ) {
            return ProcessingResult.success(LogStatus.INFO, "The token use was authorized.", true);
        }

    }
}
