package io.github.dp3510.core.security;
// java
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
// mvn
import io.github.dp3510.core.interfaces.logging.LxLogInterceptorInt;
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.interfaces.security.LxTokenScopeInt;
import io.github.dp3510.core.interfaces.security.LxTokenSecretInt;
import io.github.dp3510.core.interfaces.security.LxTokenTypeInt;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.interfaces.security.SecurityTokenState;
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

// AUD-SEC-003c / D-TSM-04: the two-phase validateToken epoch proof —
// phase A runs every user SPI (authorizeUse, getSecret/useSecret)
// with NO monitor held, phase B commits inside TOKEN_LOCK only after
// re-verifying record identity + VERSION + ACTIVE state. These tests
// pin the "state-changed" denial detail, the unchanged sequential
// denial details, hostile-SPI linearization and the pinned token id
public class TokenValidateEpochTest {

    @Test
    public void testBlockingAuthorizeUseLetsConcurrentRevokeLand() throws Exception {
        // THE epoch proof: authorizeUse blocks on a latch while a
        // concurrent revokeToken commits — under the old design the
        // revoke would deadlock behind TOKEN_LOCK; now it linearizes
        // first and the blocked validation is denied "state-changed"
        final TokenManagerModule manager = new TokenManagerModule();
        final CountDownLatch authorizeEntered = new CountDownLatch(1);
        final CountDownLatch releaseAuthorize = new CountDownLatch(1);
        manager.registerTokenType(new TestTokenType("epoch-revoke", 4, 16, null, false) {
            @Override
            public ProcessingResult<Boolean> authorizeUse(
                LxTokenInt token,
                SecurityOperationKind operation,
                String targetSecurityId
            ) {
                authorizeEntered.countDown();
                ProcessingResult<Boolean> interrupted = awaitLatch(releaseAuthorize);
                if (interrupted != null)
                    return interrupted;

                return ProcessingResult.success(LogStatus.INFO, "The token use was authorized.", true);
            }
        });
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));
        OperationCapture capture = attachCapture();

        try {
            final LxTokenInt token = manager.issueToken("epoch-revoke", "owner-a", scope).getData();
            assertNotNull(token);

            final AtomicReference<ProcessingResult<Boolean>> validation = new AtomicReference<>();
            Thread validator = new Thread(new Runnable() {
                @Override
                public void run() {
                    validation.set(manager.validateToken(token, SecurityOperationKind.READ, "target-a"));
                }
            });
            validator.start();

            // the callback is now blocked inside phase A with NO
            // monitor held
            assertTrue(authorizeEntered.await(60, TimeUnit.SECONDS), "authorizeUse was not entered.");

            // the revoke completes while the SPI is still blocked —
            // proof that TOKEN_LOCK is not held by the preview phase
            ProcessingResult<Boolean> revoke = manager.revokeToken(token.getTokenId(), "owner-a");
            assertTrue(revoke.getSuccess(), "revokeToken must complete while authorizeUse is blocked.");
            assertEquals(SecurityTokenState.REVOKED, manager.getTokenState(token.getTokenId()).getData());

            releaseAuthorize.countDown();
            validator.join(TimeUnit.SECONDS.toMillis(60));
            assertFalse(validator.isAlive(), "The validator did not finish.");

            assertNotNull(validation.get());
            assertFalse(validation.get().getSuccess(), "The raced validation must be denied.");
            assertEquals(SecurityTokenState.REVOKED, manager.getTokenState(token.getTokenId()).getData());

            List<TokenOperationEvent> events = fetchOperationEvents(capture);
            assertEquals("state-changed", lastDenialDetail(events),
                "A validation that loses the revoke-vs-validate race must be denied state-changed.");
        }
        finally {
            releaseAuthorize.countDown();
            detachCapture(capture);
        }
    }

    @Test
    public void testSingleUseConsumeVersusBlockedValidate() throws Exception {
        // consume-vs-validate: the first validation blocks inside
        // authorizeUse; an uncontended second validation consumes the
        // single-use token first — the blocked one must observe the
        // VERSION bump and deny "state-changed", exactly one consume
        final TokenManagerModule manager = new TokenManagerModule();
        final AtomicInteger authorizeCalls = new AtomicInteger(0);
        final CountDownLatch firstAuthorizeEntered = new CountDownLatch(1);
        final CountDownLatch releaseFirstAuthorize = new CountDownLatch(1);
        manager.registerTokenType(new TestTokenType("epoch-consume", 4, 16, null, true) {
            @Override
            public ProcessingResult<Boolean> authorizeUse(
                LxTokenInt token,
                SecurityOperationKind operation,
                String targetSecurityId
            ) {
                if (authorizeCalls.incrementAndGet() == 1) {
                    firstAuthorizeEntered.countDown();
                    ProcessingResult<Boolean> interrupted = awaitLatch(releaseFirstAuthorize);
                    if (interrupted != null)
                        return interrupted;
                }

                return ProcessingResult.success(LogStatus.INFO, "The token use was authorized.", true);
            }
        });
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));
        OperationCapture capture = attachCapture();

        try {
            final LxTokenInt token = manager.issueToken("epoch-consume", "owner-a", scope).getData();
            assertNotNull(token);

            final AtomicReference<ProcessingResult<Boolean>> blocked = new AtomicReference<>();
            Thread blockedValidator = new Thread(new Runnable() {
                @Override
                public void run() {
                    blocked.set(manager.validateToken(token, SecurityOperationKind.READ, "target-a"));
                }
            });
            blockedValidator.start();

            // the first authorizeUse is now blocked mid-preview
            assertTrue(firstAuthorizeEntered.await(60, TimeUnit.SECONDS), "The first authorizeUse was not entered.");

            // the second validation's authorizeUse is call #2 — it is
            // not blocked and commits the consume first
            ProcessingResult<Boolean> winner = manager.validateToken(token, SecurityOperationKind.READ, "target-a");
            assertTrue(winner.getSuccess(), "The uncontended validation must consume the single-use token.");
            assertEquals(SecurityTokenState.REVOKED, manager.getTokenState(token.getTokenId()).getData());

            releaseFirstAuthorize.countDown();
            blockedValidator.join(TimeUnit.SECONDS.toMillis(60));
            assertFalse(blockedValidator.isAlive(), "The blocked validator did not finish.");

            assertNotNull(blocked.get());
            assertFalse(blocked.get().getSuccess(), "The raced validation must be denied.");

            List<TokenOperationEvent> events = fetchOperationEvents(capture);
            assertEquals("state-changed", lastDenialDetail(events),
                "The validation that loses consume-vs-validate must be denied state-changed.");
            assertEquals(1, countEvents(events, TokenOperationKind.TOKEN_CONSUMED),
                "Exactly one single-use consume may be committed.");
            assertEquals(0, manager.getActiveTokenCount("epoch-consume"));
        }
        finally {
            releaseFirstAuthorize.countDown();
            detachCapture(capture);
        }
    }

    @Test
    public void testExpirySweepBetweenPreviewAndCommit() throws Exception {
        // a due-expired record previews as ACTIVE, the explicit sweep
        // transitions it to EXPIRED mid-preview — the commit sees the
        // VERSION bump and denies "state-changed" (had OUR commit won
        // the lock first it would have performed the lazy transition
        // itself and denied "not-active" — both are correct denials)
        final TokenManagerModule manager = new TokenManagerModule();
        final CountDownLatch authorizeEntered = new CountDownLatch(1);
        final CountDownLatch releaseAuthorize = new CountDownLatch(1);
        // negative TTL: the record is due-expired but still ACTIVE
        manager.registerTokenType(new TestTokenType("epoch-expiry", 4, 16, -1000L, false) {
            @Override
            public ProcessingResult<Boolean> authorizeUse(
                LxTokenInt token,
                SecurityOperationKind operation,
                String targetSecurityId
            ) {
                authorizeEntered.countDown();
                ProcessingResult<Boolean> interrupted = awaitLatch(releaseAuthorize);
                if (interrupted != null)
                    return interrupted;

                return ProcessingResult.success(LogStatus.INFO, "The token use was authorized.", true);
            }
        });
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));
        OperationCapture capture = attachCapture();

        try {
            final LxTokenInt token = manager.issueToken("epoch-expiry", "owner-a", scope).getData();
            assertNotNull(token);

            final AtomicReference<ProcessingResult<Boolean>> validation = new AtomicReference<>();
            Thread validator = new Thread(new Runnable() {
                @Override
                public void run() {
                    validation.set(manager.validateToken(token, SecurityOperationKind.READ, "target-a"));
                }
            });
            validator.start();

            assertTrue(authorizeEntered.await(60, TimeUnit.SECONDS), "authorizeUse was not entered.");

            // the sweep lands between preview and commit
            ProcessingResult<Integer> sweep = manager.sweepExpiredTokens();
            assertTrue(sweep.getSuccess());
            assertEquals(1, sweep.getData(), "The due record must be swept exactly once.");
            assertEquals(SecurityTokenState.EXPIRED, manager.getTokenState(token.getTokenId()).getData());

            releaseAuthorize.countDown();
            validator.join(TimeUnit.SECONDS.toMillis(60));
            assertFalse(validator.isAlive(), "The validator did not finish.");

            assertNotNull(validation.get());
            assertFalse(validation.get().getSuccess(), "The raced validation must be denied.");
            assertEquals("state-changed", lastDenialDetail(fetchOperationEvents(capture)),
                "A validation that loses the expiry race must be denied state-changed.");
        }
        finally {
            releaseAuthorize.countDown();
            detachCapture(capture);
        }
    }

    @Test
    public void testSequentialDenialDetailsUnchanged() {
        // with no interleaved transition the denial details are
        // bit-for-bit the pre-epoch ones, in pipeline order
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("seq-scope", 4, 16, null, false));
        manager.registerTokenType(new TestTokenType("seq-policy", 4, 16, null, false) {
            @Override
            public ProcessingResult<Boolean> authorizeUse(
                LxTokenInt token,
                SecurityOperationKind operation,
                String targetSecurityId
            ) {
                return ProcessingResult.error(LogStatus.WARNING, "usage denied by test type.");
            }
        });
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));
        OperationCapture capture = attachCapture();

        try {
            LxTokenInt scoped = manager.issueToken("seq-scope", "owner-a", scope).getData();
            LxTokenInt policy = manager.issueToken("seq-policy", "owner-a", scope).getData();
            assertNotNull(scoped);
            assertNotNull(policy);

            // scope-denied: WRITE is not in the permitted set
            assertFalse(manager.validateToken(scoped, SecurityOperationKind.WRITE, "target-a").getSuccess());

            // type-policy-denied: authorizeUse rejects
            assertFalse(manager.validateToken(policy, SecurityOperationKind.READ, "target-a").getSuccess());

            // secret-mismatch: real id, wrong proof material
            char[] wrongSecret = new char[16];
            LxTokenInt forged = new TokenModule(
                scoped.getTokenId(),
                scoped.getTokenTypeId(),
                scoped.getOwner(),
                SecurityTokenState.ACTIVE,
                scoped.getIssuedAtMicros(),
                scoped.getExpiresAtMicros(),
                scoped.getScope(),
                wrongSecret,
                manager,
                false
            );
            Arrays.fill(wrongSecret, '\0');
            assertFalse(manager.validateToken(forged, SecurityOperationKind.READ, "target-a").getSuccess());

            // not-active: revoked record
            assertTrue(manager.revokeToken(scoped.getTokenId(), "owner-a").getSuccess());
            assertFalse(manager.validateToken(scoped, SecurityOperationKind.READ, "target-a").getSuccess());

            // unknown-token: no registered record at all
            char[] missingSecret = new char[16];
            LxTokenInt missing = new TokenModule(
                "tok-missing",
                "seq-scope",
                "owner-a",
                SecurityTokenState.ACTIVE,
                System.currentTimeMillis() * 1000L,
                null,
                scope,
                missingSecret,
                manager,
                false
            );
            Arrays.fill(missingSecret, '\0');
            assertFalse(manager.validateToken(missing, SecurityOperationKind.READ, "target-a").getSuccess());

            List<TokenOperationEvent> events = fetchOperationEvents(capture);
            List<String> details = new ArrayList<>();
            for (int i = 0; i < events.size(); i++) {
                if (events.get(i).getOperation() == TokenOperationKind.TOKEN_VALIDATION_DENIED)
                    details.add(events.get(i).getDetail());
            }
            assertEquals(
                Arrays.asList("scope-denied", "type-policy-denied", "secret-mismatch", "not-active", "unknown-token"),
                details,
                "Sequential denial details must be unchanged by the two-phase redesign."
            );
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testAuthorizeUseMayCallManagerReadMethods() {
        // hostile SPI reentrancy: authorizeUse invokes manager read
        // methods synchronously — phase A holds NO monitor, so these
        // must complete without deadlock and the validation succeeds
        final TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("epoch-read", 4, 16, null, false) {
            @Override
            public ProcessingResult<Boolean> authorizeUse(
                LxTokenInt token,
                SecurityOperationKind operation,
                String targetSecurityId
            ) {
                manager.getTokenState(token.getTokenId());
                manager.getActiveTokenCount("epoch-read");
                manager.getTokenIds(SecurityTokenState.ACTIVE);

                return ProcessingResult.success(LogStatus.INFO, "The token use was authorized.", true);
            }
        });
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));

        LxTokenInt token = manager.issueToken("epoch-read", "owner-a", scope).getData();
        assertNotNull(token);

        ProcessingResult<Boolean> result = manager.validateToken(token, SecurityOperationKind.READ, "target-a");
        assertTrue(result.getSuccess(), "A validation whose authorizeUse calls manager reads must succeed.");
        assertEquals(SecurityTokenState.ACTIVE, manager.getTokenState(token.getTokenId()).getData());
    }

    @Test
    public void testAuthorizeUseRevokingTokenDeniesOuterValidation() {
        // hostile SPI mutation: authorizeUse revokes the very token
        // being validated — the inner revoke commits first (phase A
        // holds no monitor), the outer commit sees VERSION++ and denies
        // "state-changed": correct linearization, not a deadlock
        final TokenManagerModule manager = new TokenManagerModule();
        final AtomicReference<ProcessingResult<Boolean>> innerRevoke = new AtomicReference<>();
        manager.registerTokenType(new TestTokenType("epoch-selfrevoke", 4, 16, null, false) {
            @Override
            public ProcessingResult<Boolean> authorizeUse(
                LxTokenInt token,
                SecurityOperationKind operation,
                String targetSecurityId
            ) {
                innerRevoke.set(manager.revokeToken(token.getTokenId(), "owner-a"));

                return ProcessingResult.success(LogStatus.INFO, "The token use was authorized.", true);
            }
        });
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));
        OperationCapture capture = attachCapture();

        try {
            LxTokenInt token = manager.issueToken("epoch-selfrevoke", "owner-a", scope).getData();
            assertNotNull(token);

            ProcessingResult<Boolean> result = manager.validateToken(token, SecurityOperationKind.READ, "target-a");

            assertNotNull(innerRevoke.get(), "The inner revokeToken must have run.");
            assertTrue(innerRevoke.get().getSuccess(), "The SPI-driven revocation of an ACTIVE token must succeed.");
            assertFalse(result.getSuccess(), "The outer validation must be denied after the interleaved revoke.");
            assertEquals(SecurityTokenState.REVOKED, manager.getTokenState(token.getTokenId()).getData());
            assertEquals("state-changed", lastDenialDetail(fetchOperationEvents(capture)),
                "The outer validation must observe the SPI-driven revoke as state-changed.");
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testHostileHandlePinnedTokenId() {
        // a foreign LxTokenInt whose getTokenId() returns a DIFFERENT
        // value on every call: the manager pins the id into one local,
        // so the store fetch, the SPI-visible decision and the audit
        // context all agree on the FIRST claimed id — the validation
        // succeeds against the real record exactly once
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("epoch-shifty", 4, 16, null, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));

        LxTokenInt real = manager.issueToken("epoch-shifty", "owner-a", scope).getData();
        assertNotNull(real);

        ShiftingTokenIdHandle hostile = new ShiftingTokenIdHandle(real);
        ProcessingResult<Boolean> result = manager.validateToken(hostile, SecurityOperationKind.READ, "target-a");

        assertTrue(result.getSuccess(), "The pinned token id must validate the real record consistently.");
        assertEquals(1, hostile.idCalls, "getTokenId must be invoked exactly once per validation.");
        assertEquals(SecurityTokenState.ACTIVE, manager.getTokenState(real.getTokenId()).getData());
    }

    // INTERNAL TYPES
    // test token type: same shape as the TOK-04 test doubles —
    // configurable issuance policy, permissive scope validation and
    // usage policy; individual tests override authorizeUse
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

    // hostile handle: getTokenId() returns the real id on the first
    // call and a shifting bogus id afterwards — every other accessor
    // delegates to the real handle so the secret still matches
    private static final class ShiftingTokenIdHandle implements LxTokenInt {

        private final LxTokenInt DELEGATE;
        private int idCalls;

        public ShiftingTokenIdHandle(
            LxTokenInt delegate
        ) {
            this.DELEGATE = delegate;
        }

        @Override
        public String getTokenId() {
            this.idCalls++;
            return this.idCalls == 1 ? this.DELEGATE.getTokenId() : "tok-shifted-" + this.idCalls;
        }

        @Override
        public String getTokenTypeId() { return this.DELEGATE.getTokenTypeId(); }

        @Override
        public String getOwner() { return this.DELEGATE.getOwner(); }

        @Override
        public SecurityTokenState getState() { return this.DELEGATE.getState(); }

        @Override
        public long getIssuedAtMicros() { return this.DELEGATE.getIssuedAtMicros(); }

        @Override
        public Long getExpiresAtMicros() { return this.DELEGATE.getExpiresAtMicros(); }

        @Override
        public LxTokenScopeInt getScope() { return this.DELEGATE.getScope(); }

        @Override
        public LxTokenSecretInt getSecret() { return this.DELEGATE.getSecret(); }

    }

    // TOOLS
    private static ProcessingResult<Boolean> awaitLatch(
        CountDownLatch latch
    ) {
        try {
            latch.await(60, TimeUnit.SECONDS);
            return null;
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ProcessingResult.error(LogStatus.ERROR, "The test latch wait was interrupted.");
        }
    }

    private static String lastDenialDetail(
        List<TokenOperationEvent> events
    ) {
        for (int i = events.size() - 1; i >= 0; i--) {
            if (events.get(i).getOperation() == TokenOperationKind.TOKEN_VALIDATION_DENIED)
                return events.get(i).getDetail();
        }

        return null;
    }

    private static int countEvents(
        List<TokenOperationEvent> events,
        TokenOperationKind kind
    ) {
        int count = 0;
        for (int i = 0; i < events.size(); i++) {
            if (events.get(i).getOperation() == kind)
                count++;
        }

        return count;
    }

    private static OperationCapture attachCapture() {
        OperationCapture capture = new OperationCapture();
        LogOutputModule.getInstance().registerLogInterceptor(capture);
        return capture;
    }

    private static void detachCapture(
        OperationCapture capture
    ) {
        LogOutputModule.getInstance().unregisterLogInterceptor(capture);
    }

    private static List<TokenOperationEvent> fetchOperationEvents(
        OperationCapture capture
    ) {
        return new ArrayList<>(capture.EVENTS);
    }

    private static final class OperationCapture implements LxLogInterceptorInt {

        private final List<TokenOperationEvent> EVENTS;

        public OperationCapture() {
            this.EVENTS = new ArrayList<>();
        }

        @Override
        public String getInterceptorId() {
            return "tok05-epoch-operation-capture";
        }

        @Override
        public ProcessingResult<LogEvent<?>> intercept(
            LogEvent<?> event
        ) {
            if (event.getData() instanceof TokenOperationEvent)
                this.EVENTS.add((TokenOperationEvent) event.getData());

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "event intercepted.", event);
        }

    }
}
