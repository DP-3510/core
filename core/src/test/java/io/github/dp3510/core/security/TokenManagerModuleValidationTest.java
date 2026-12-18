package io.github.dp3510.core.security;
// java
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
// mvn
import io.github.dp3510.core.interfaces.logging.LxLogInterceptorInt;
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.interfaces.security.LxTokenScopeInt;
import io.github.dp3510.core.interfaces.security.LxTokenTypeInt;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.interfaces.security.SecurityTokenState;
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

// AUD-002 TOK-04: validateToken must run the full pipeline under
// TOKEN_LOCK (exists -> ACTIVE/not-expired -> scope -> type policy ->
// constant-time secret match -> single-use consume), revokeToken /
// revokeTokensForTarget must enforce the owner-or-privileged rule with
// ACTIVE->REVOKED + secret wipe, and every outcome must be audited
// post-lock through the TokenOperationEvent triple
public class TokenManagerModuleValidationTest {

    @Test
    public void testValidateTokenSuccessAndRepeatableUse() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("val-type", 4, 16, null, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));
        OperationCapture capture = attachCapture();

        try {
            LxTokenInt token = manager.issueToken("val-type", "owner-a", scope).getData();
            assertNotNull(token);

            ProcessingResult<Boolean> first = manager.validateToken(token, SecurityOperationKind.READ, "target-a");
            assertTrue(first.getSuccess());
            assertEquals(Boolean.TRUE, first.getData());

            // a non-single-use token authorizes repeatedly
            ProcessingResult<Boolean> second = manager.validateToken(token, SecurityOperationKind.READ, "target-a");
            assertTrue(second.getSuccess());
            assertEquals(SecurityTokenState.ACTIVE, manager.getTokenState(token.getTokenId()).getData());

            List<TokenOperationEvent> events = fetchOperationEvents(capture);
            int validatedEvents = 0;
            for (int i = 0; i < events.size(); i++) {
                if (events.get(i).getOperation() != TokenOperationKind.TOKEN_VALIDATED)
                    continue;

                validatedEvents++;
                assertEquals(token.getTokenId(), events.get(i).getTokenId());
                assertEquals("val-type", events.get(i).getTokenTypeId());
                assertEquals("owner-a", events.get(i).getOwner());
                assertEquals("target-a", events.get(i).getTargetSecurityId());
                assertEquals(SecurityTokenState.ACTIVE, events.get(i).getTokenState());
                assertTrue(events.get(i).isSuccess());
            }
            assertEquals(2, validatedEvents, "One TOKEN_VALIDATED event per successful validation.");
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testValidateTokenDeniesWrongTargetAndWrongOperation() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("scope-type", 4, 16, null, false));
        // scope binds target-a and permits READ only
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));
        OperationCapture capture = attachCapture();

        try {
            LxTokenInt token = manager.issueToken("scope-type", "owner-a", scope).getData();

            // wrong target: the bound scope does not cover target-b
            ProcessingResult<Boolean> wrongTarget = manager.validateToken(token, SecurityOperationKind.READ, "target-b");
            assertFalse(wrongTarget.getSuccess());

            // wrong operation: WRITE is not in the permitted set
            ProcessingResult<Boolean> wrongOp = manager.validateToken(token, SecurityOperationKind.WRITE, "target-a");
            assertFalse(wrongOp.getSuccess());

            // the token stays ACTIVE — denials never consume it
            assertEquals(SecurityTokenState.ACTIVE, manager.getTokenState(token.getTokenId()).getData());
            assertEquals(1, manager.getActiveTokenCount("scope-type"));

            List<TokenOperationEvent> events = fetchOperationEvents(capture);
            int denials = 0;
            for (int i = 0; i < events.size(); i++) {
                if (events.get(i).getOperation() != TokenOperationKind.TOKEN_VALIDATION_DENIED)
                    continue;

                denials++;
                assertEquals(token.getTokenId(), events.get(i).getTokenId());
                assertFalse(events.get(i).isSuccess());
                assertNull(events.get(i).getTokenState(), "Failed outcomes carry no resulting state.");
                assertEquals("scope-denied", events.get(i).getDetail());
            }
            assertEquals(2, denials, "Every denied validation emits one TOKEN_VALIDATION_DENIED event.");
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testValidateTokenDeniesRevokedExpiredAndUnknown() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("state-type", 4, 16, null, false));
        // negative TTL => the record is due-expired at issuance
        manager.registerTokenType(new TestTokenType("ttl-deny-type", 4, 16, -1000L, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));
        OperationCapture capture = attachCapture();

        try {
            LxTokenInt live = manager.issueToken("state-type", "owner-a", scope).getData();
            LxTokenInt expiring = manager.issueToken("ttl-deny-type", "owner-a", scope).getData();

            // revoked token: validate after revoke is denied
            assertTrue(manager.revokeToken(live.getTokenId(), "owner-a").getSuccess());
            ProcessingResult<Boolean> revokedValidation = manager.validateToken(live, SecurityOperationKind.READ, "target-a");
            assertFalse(revokedValidation.getSuccess());
            assertEquals(SecurityTokenState.REVOKED, manager.getTokenState(live.getTokenId()).getData());

            // expired token: the validation itself performs the lazy
            // expiry transition and denies
            ProcessingResult<Boolean> expiredValidation = manager.validateToken(expiring, SecurityOperationKind.READ, "target-a");
            assertFalse(expiredValidation.getSuccess());
            assertEquals(SecurityTokenState.EXPIRED, manager.getTokenState(expiring.getTokenId()).getData());

            // unknown token id: a forged handle with a copied id but no
            // registered record is denied before any secret compare
            char[] forgedSecret = new char[16];
            LxTokenInt forged = new TokenModule(
                "tok-does-not-exist",
                "state-type",
                "owner-a",
                SecurityTokenState.ACTIVE,
                System.currentTimeMillis() * 1000L,
                null,
                scope,
                forgedSecret,
                manager,
                false
            );
            Arrays.fill(forgedSecret, '\0');
            assertFalse(manager.validateToken(forged, SecurityOperationKind.READ, "target-a").getSuccess());

            List<TokenOperationEvent> events = fetchOperationEvents(capture);
            List<TokenOperationEvent> denials = new ArrayList<>();
            for (int i = 0; i < events.size(); i++) {
                if (events.get(i).getOperation() == TokenOperationKind.TOKEN_VALIDATION_DENIED)
                    denials.add(events.get(i));
            }
            assertEquals(3, denials.size(), "One TOKEN_VALIDATION_DENIED event per denied validation.");
            assertEquals("not-active", denials.get(0).getDetail());
            assertEquals("not-active", denials.get(1).getDetail());
            assertEquals("unknown-token", denials.get(2).getDetail());
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testValidateTokenDeniesForgedHandleSecretMismatch() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("forge-type", 4, 16, null, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));
        OperationCapture capture = attachCapture();

        try {
            LxTokenInt real = manager.issueToken("forge-type", "owner-a", scope).getData();

            // forged handle: the REAL token id and metadata but a
            // secret copy that cannot match — id is not the secret
            char[] wrongSecret = new char[16];
            // '\0' can never appear in a generated secret (alphabet is
            // A-Za-z0-9), so this mismatch is deterministic
            LxTokenInt forged = new TokenModule(
                real.getTokenId(),
                real.getTokenTypeId(),
                real.getOwner(),
                SecurityTokenState.ACTIVE,
                real.getIssuedAtMicros(),
                real.getExpiresAtMicros(),
                real.getScope(),
                wrongSecret,
                manager,
                false
            );

            ProcessingResult<Boolean> forgedResult = manager.validateToken(forged, SecurityOperationKind.READ, "target-a");
            assertFalse(forgedResult.getSuccess());

            // the real handle still validates — the denial consumed
            // nothing and corrupted nothing
            assertTrue(manager.validateToken(real, SecurityOperationKind.READ, "target-a").getSuccess());
            assertEquals(SecurityTokenState.ACTIVE, manager.getTokenState(real.getTokenId()).getData());

            List<TokenOperationEvent> events = fetchOperationEvents(capture);
            TokenOperationEvent denied = events.get(events.size() - 2);
            assertEquals(TokenOperationKind.TOKEN_VALIDATION_DENIED, denied.getOperation());
            assertEquals("secret-mismatch", denied.getDetail());
            assertEquals(LogStatus.SECURITY, denied.getLogStatus());
            assertEquals(TokenOperationKind.TOKEN_VALIDATED, events.get(events.size() - 1).getOperation());
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testValidateTokenDeniesWhenTypePolicyRejects() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("policy-type", 4, 16, null, false) {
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
            LxTokenInt token = manager.issueToken("policy-type", "owner-a", scope).getData();
            ProcessingResult<Boolean> result = manager.validateToken(token, SecurityOperationKind.READ, "target-a");

            assertFalse(result.getSuccess());
            assertEquals(SecurityTokenState.ACTIVE, manager.getTokenState(token.getTokenId()).getData());

            List<TokenOperationEvent> events = fetchOperationEvents(capture);
            TokenOperationEvent denied = events.get(events.size() - 1);
            assertEquals(TokenOperationKind.TOKEN_VALIDATION_DENIED, denied.getOperation());
            assertEquals("type-policy-denied", denied.getDetail());
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testSingleUseTokenConsumesOnFirstValidation() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("single-type", 4, 16, null, true));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.WRITE));
        OperationCapture capture = attachCapture();

        try {
            LxTokenInt token = manager.issueToken("single-type", "owner-a", scope).getData();

            ProcessingResult<Boolean> first = manager.validateToken(token, SecurityOperationKind.WRITE, "target-a");
            assertTrue(first.getSuccess());

            // consumption is a revocation: state flips, active slot is
            // released, the handle-side secret copy is wiped
            assertEquals(SecurityTokenState.REVOKED, manager.getTokenState(token.getTokenId()).getData());
            assertEquals(0, manager.getActiveTokenCount("single-type"));
            assertTrue(token.getSecret().isCleared(), "The consumed handle's secret copy must be wiped.");

            // replay is denied — consume-vs-validate linearizes like
            // revoke-vs-validate
            ProcessingResult<Boolean> replay = manager.validateToken(token, SecurityOperationKind.WRITE, "target-a");
            assertFalse(replay.getSuccess());

            List<TokenOperationEvent> events = fetchOperationEvents(capture);
            boolean sawValidated = false;
            boolean sawConsumed = false;
            boolean sawReplayDenied = false;
            for (int i = 0; i < events.size(); i++) {
                if (events.get(i).getOperation() == TokenOperationKind.TOKEN_VALIDATED && events.get(i).isSuccess())
                    sawValidated = true;
                if (events.get(i).getOperation() == TokenOperationKind.TOKEN_CONSUMED) {
                    sawConsumed = true;
                    assertEquals(token.getTokenId(), events.get(i).getTokenId());
                    assertEquals(SecurityTokenState.REVOKED, events.get(i).getTokenState());
                    assertEquals("consumed", events.get(i).getDetail());
                }
                if (events.get(i).getOperation() == TokenOperationKind.TOKEN_VALIDATION_DENIED)
                    sawReplayDenied = true;
            }
            assertTrue(sawValidated, "The first validation must emit TOKEN_VALIDATED.");
            assertTrue(sawConsumed, "A successful single-use validation must emit TOKEN_CONSUMED.");
            assertTrue(sawReplayDenied, "The replayed validation must emit TOKEN_VALIDATION_DENIED.");
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testRevokeTokenOwnerVersusStrangerAndPrivileged() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("revoke-type", 4, 16, null, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));
        OperationCapture capture = attachCapture();

        try {
            LxTokenInt first = manager.issueToken("revoke-type", "owner-a", scope).getData();
            LxTokenInt second = manager.issueToken("revoke-type", "owner-b", scope).getData();

            // a stranger can neither revoke by id nor bulk-revoke the
            // target while ACTIVE tokens it does not own exist there
            assertFalse(manager.revokeToken(first.getTokenId(), "stranger").getSuccess());
            assertFalse(manager.revokeTokensForTarget("target-a", "stranger").getSuccess());
            assertEquals(SecurityTokenState.ACTIVE, manager.getTokenState(first.getTokenId()).getData());
            assertEquals(2, manager.getActiveTokenCount("revoke-type"));

            // the owner revokes its own token
            assertTrue(manager.revokeToken(first.getTokenId(), "owner-a").getSuccess());
            assertEquals(SecurityTokenState.REVOKED, manager.getTokenState(first.getTokenId()).getData());

            // re-revoking a non-ACTIVE token is rejected
            assertFalse(manager.revokeToken(first.getTokenId(), "owner-a").getSuccess());
            // revoking an unknown id is rejected
            assertFalse(manager.revokeToken("tok-missing", "owner-a").getSuccess());

            // a registered privileged revoker (composition root) may
            // revoke tokens it does not own
            assertTrue(manager.registerPrivilegedRevoker("admin").getSuccess());
            assertTrue(manager.revokeToken(second.getTokenId(), "admin").getSuccess());
            assertEquals(SecurityTokenState.REVOKED, manager.getTokenState(second.getTokenId()).getData());
            assertEquals(0, manager.getActiveTokenCount("revoke-type"));

            List<TokenOperationEvent> events = fetchOperationEvents(capture);
            // successful revocations: owner-a on first, admin on second
            int revokedEvents = 0;
            int deniedRevocations = 0;
            for (int i = 0; i < events.size(); i++) {
                if (events.get(i).getOperation() == TokenOperationKind.TOKEN_REVOKED) {
                    if (events.get(i).isSuccess())
                        revokedEvents++;
                    else
                        deniedRevocations++;
                }
            }
            assertEquals(2, revokedEvents, "Exactly the two permitted revocations succeed.");
            // stranger single + stranger bulk-denial + double-revoke +
            // unknown-id = 4 failed TOKEN_REVOKED outcomes
            assertEquals(4, deniedRevocations, "Every denied revocation attempt emits one TOKEN_REVOKED failure event.");
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testRevokeReleasesActiveSlot() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("slot-type", 1, 16, null, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));

        LxTokenInt first = manager.issueToken("slot-type", "owner-a", scope).getData();
        assertEquals(1, manager.getActiveTokenCount("slot-type"));

        // at the limit: a second issuance is rejected
        assertFalse(manager.issueToken("slot-type", "owner-b", scope).getSuccess());

        // revocation releases the slot — the same type can issue again
        assertTrue(manager.revokeToken(first.getTokenId(), "owner-a").getSuccess());
        assertEquals(0, manager.getActiveTokenCount("slot-type"));

        ProcessingResult<LxTokenInt> second = manager.issueToken("slot-type", "owner-b", scope);
        assertTrue(second.getSuccess());
        assertEquals(1, manager.getActiveTokenCount("slot-type"));
    }

    @Test
    public void testRevokeTokensForTargetBulkRules() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("bulk-type", 8, 16, null, false));
        TokenScopeModule scopeA = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));
        TokenScopeModule scopeB = new TokenScopeModule("target-b", Collections.singleton(SecurityOperationKind.READ));
        OperationCapture capture = attachCapture();

        try {
            LxTokenInt mine = manager.issueToken("bulk-type", "owner-a", scopeA).getData();
            LxTokenInt theirs = manager.issueToken("bulk-type", "owner-b", scopeA).getData();
            LxTokenInt other = manager.issueToken("bulk-type", "owner-a", scopeB).getData();

            // owner-a bulk-revokes target-a: only its OWN token there
            // is revoked; owner-b's token on the same target and the
            // target-b token survive
            ProcessingResult<Boolean> bulk = manager.revokeTokensForTarget("target-a", "owner-a");
            assertTrue(bulk.getSuccess());
            assertTrue(bulk.getData());
            assertEquals(SecurityTokenState.REVOKED, manager.getTokenState(mine.getTokenId()).getData());
            assertEquals(SecurityTokenState.ACTIVE, manager.getTokenState(theirs.getTokenId()).getData());
            assertEquals(SecurityTokenState.ACTIVE, manager.getTokenState(other.getTokenId()).getData());

            // a privileged revoker clears the remaining target-a token
            assertTrue(manager.registerPrivilegedRevoker("admin").getSuccess());
            ProcessingResult<Boolean> privilegedBulk = manager.revokeTokensForTarget("target-a", "admin");
            assertTrue(privilegedBulk.getSuccess());
            assertTrue(privilegedBulk.getData());
            assertEquals(SecurityTokenState.REVOKED, manager.getTokenState(theirs.getTokenId()).getData());
            assertEquals(SecurityTokenState.ACTIVE, manager.getTokenState(other.getTokenId()).getData());

            // nothing left for target-a: a repeat is a successful no-op
            assertTrue(manager.revokeTokensForTarget("target-a", "owner-a").getSuccess());

            List<TokenOperationEvent> events = fetchOperationEvents(capture);
            int revokedEvents = 0;
            for (int i = 0; i < events.size(); i++) {
                if (events.get(i).getOperation() == TokenOperationKind.TOKEN_REVOKED && events.get(i).isSuccess()) {
                    revokedEvents++;
                    assertEquals("target", events.get(i).getDetail());
                    assertEquals(SecurityTokenState.REVOKED, events.get(i).getTokenState());
                }
            }
            assertEquals(2, revokedEvents, "One TOKEN_REVOKED event per actually-revoked record.");
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testPrivilegedRevokerRegistrationContract() {
        // FINAL-SEC-003 Model A: registerPrivilegedRevoker is an
        // impl-only composition-root surface — it validates its input,
        // is idempotent, and admits the revoker string VERBATIM (the
        // trusted claim is compared by exact string equality, never
        // normalized or authenticated)
        TokenManagerModule manager = new TokenManagerModule();

        assertFalse(manager.registerPrivilegedRevoker(null).getSuccess());
        assertFalse(manager.registerPrivilegedRevoker("").getSuccess());

        assertTrue(manager.registerPrivilegedRevoker("admin").getSuccess());
        // idempotent: re-registering the same principal is a success
        assertTrue(manager.registerPrivilegedRevoker("admin").getSuccess());
    }

    @Test
    public void testOwnerAndRevokerAreVerbatimTrustedClaims() {
        // FINAL-SEC-003 Model A: owner/revoker strings are trusted
        // claims — recorded verbatim at issuance and compared by exact
        // equality at revocation; no authentication, normalization or
        // case folding is performed. Two tokens issued under the SAME
        // owner claim share its revocation rights because the claim —
        // not an authenticated principal — is the identity
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("claim-type", 8, 16, null, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));

        LxTokenInt first = manager.issueToken("claim-type", "owner-claim", scope).getData();
        LxTokenInt second = manager.issueToken("claim-type", "owner-claim", scope).getData();
        LxTokenInt other = manager.issueToken("claim-type", "other-claim", scope).getData();
        assertNotNull(first);
        assertNotNull(second);
        assertNotNull(other);

        // the owner claim is recorded verbatim on the record/handle
        assertEquals("owner-claim", first.getOwner());

        // near-miss revoker strings are NOT the claim — no normalization
        assertFalse(manager.revokeToken(first.getTokenId(), "Owner-Claim").getSuccess());
        assertFalse(manager.revokeToken(first.getTokenId(), " owner-claim").getSuccess());
        assertFalse(manager.revokeToken(first.getTokenId(), "owner-claim ").getSuccess());

        // the exact claim revokes; because identity IS the claim, it
        // also revokes the sibling token issued under the same claim
        assertTrue(manager.revokeToken(first.getTokenId(), "owner-claim").getSuccess());
        assertTrue(manager.revokeToken(second.getTokenId(), "owner-claim").getSuccess());

        // a different claim cannot revoke the remaining token
        assertFalse(manager.revokeToken(other.getTokenId(), "owner-claim").getSuccess());
        assertTrue(manager.revokeToken(other.getTokenId(), "other-claim").getSuccess());
    }

    @Test
    public void testValidateTokenRejectsBadArgs() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("arg-type", 4, 16, null, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));
        LxTokenInt live = manager.issueToken("arg-type", "owner-a", scope).getData();
        assertNotNull(live);

        OperationCapture capture = attachCapture();
        try {
            assertFalse(manager.validateToken(null, SecurityOperationKind.READ, "target-a").getSuccess());
            assertFalse(manager.validateToken(live, null, "target-a").getSuccess());
            assertFalse(manager.validateToken(live, SecurityOperationKind.READ, null).getSuccess());

            List<TokenOperationEvent> events = fetchOperationEvents(capture);
            assertEquals(3, events.size(), "Every denied validation attempt emits one outcome event.");
            for (int i = 0; i < events.size(); i++)
                assertEquals(TokenOperationKind.TOKEN_VALIDATION_DENIED, events.get(i).getOperation());
        }
        finally {
            detachCapture(capture);
        }
    }

    // INTERNAL TYPES
    // test token type: configurable issuance policy; validateScope
    // accepts by default, authorizeUse permits by default — individual
    // tests override authorizeUse to exercise the type-policy gate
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
            return "tok04-operation-capture";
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
