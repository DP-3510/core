package io.github.dp3510.core.security;
// java
import java.util.ArrayList;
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

// AUD-002 TOK-03: the token manager must keep the store + type registry
// + lifecycle transitions under one TOKEN_LOCK, make check-and-insert
// atomic for the per-type active limit, clean up fully on failed
// issuance, perform lazy expiry transitions with secret wipe, and emit
// the structured TokenOperationEvent audit triple post-lock
public class TokenManagerModuleTest {

    @Test
    public void testRegisterTokenTypeAndRequire() {
        TokenManagerModule manager = new TokenManagerModule();
        OperationCapture capture = attachCapture();

        try {
            TestTokenType type = new TestTokenType("test-type", 4, 16, null, false);
            ProcessingResult<Boolean> registerResult = manager.registerTokenType(type);
            assertTrue(registerResult.getSuccess());

            ProcessingResult<LxTokenTypeInt> requireResult = manager.requireTokenType("test-type");
            assertTrue(requireResult.getSuccess());
            assertSame(type, requireResult.getData());

            // duplicate registration is rejected
            ProcessingResult<Boolean> duplicateResult = manager.registerTokenType(new TestTokenType("test-type", 4, 16, null, false));
            assertFalse(duplicateResult.getSuccess());

            // unknown type require fails
            assertFalse(manager.requireTokenType("missing-type").getSuccess());

            List<TokenOperationEvent> events = fetchOperationEvents(capture);
            assertEquals(2, events.size(), "One TOKEN_TYPE_REGISTERED event per registration attempt.");
            assertEquals(TokenOperationKind.TOKEN_TYPE_REGISTERED, events.get(0).getOperation());
            assertEquals("test-type", events.get(0).getTokenTypeId());
            assertTrue(events.get(0).isSuccess());
            assertFalse(events.get(1).isSuccess());
            assertEquals("duplicate-type", events.get(1).getDetail());
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testIssueTokenSuccessAndStateReads() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("issue-type", 4, 16, null, false));
        OperationCapture capture = attachCapture();

        try {
            TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.WRITE));
            ProcessingResult<LxTokenInt> issueResult = manager.issueToken("issue-type", "owner-a", scope);

            assertTrue(issueResult.getSuccess());
            LxTokenInt token = issueResult.getData();
            assertNotNull(token);
            assertNotNull(token.getTokenId());
            assertTrue(token.getTokenId().startsWith("tok-"));
            assertEquals("issue-type", token.getTokenTypeId());
            assertEquals("owner-a", token.getOwner());
            assertEquals(SecurityTokenState.ACTIVE, token.getState());
            assertNull(token.getExpiresAtMicros());
            assertSame(scope, token.getScope());
            assertNotNull(token.getSecret());
            assertFalse(token.getSecret().isCleared());

            // state/count/id reads agree with the issued record
            assertEquals(SecurityTokenState.ACTIVE, manager.getTokenState(token.getTokenId()).getData());
            assertEquals(1, manager.getActiveTokenCount("issue-type"));
            assertTrue(manager.getTokenIds(SecurityTokenState.ACTIVE).contains(token.getTokenId()));
            assertFalse(manager.getTokenIds(SecurityTokenState.EXPIRED).contains(token.getTokenId()));

            // the handle-side live peek agrees with the record state
            assertEquals(SecurityTokenState.ACTIVE, token.getState());

            List<TokenOperationEvent> events = fetchOperationEvents(capture);
            assertEquals(1, events.size());
            TokenOperationEvent issued = events.get(0);
            assertEquals(TokenOperationKind.TOKEN_ISSUED, issued.getOperation());
            assertEquals(token.getTokenId(), issued.getTokenId());
            assertEquals("issue-type", issued.getTokenTypeId());
            assertEquals("owner-a", issued.getOwner());
            // issuance carries no target subject — the bound target
            // travels inside the scope, not the event payload
            assertNull(issued.getTargetSecurityId());
            assertEquals(SecurityTokenState.ACTIVE, issued.getTokenState());
            assertTrue(issued.isSuccess());
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testIssueTokenRejectsUnknownTypeAndBadArgs() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("known-type", 4, 16, null, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));
        OperationCapture capture = attachCapture();

        try {
            assertFalse(manager.issueToken("missing-type", "owner-a", scope).getSuccess());
            assertFalse(manager.issueToken(null, "owner-a", scope).getSuccess());
            assertFalse(manager.issueToken("known-type", "owner-a", null).getSuccess());

            assertEquals(0, manager.getActiveTokenCount("known-type"));
            assertTrue(manager.getTokenIds(SecurityTokenState.ACTIVE).isEmpty());

            List<TokenOperationEvent> events = fetchOperationEvents(capture);
            assertEquals(3, events.size(), "Every issuance attempt emits exactly one TOKEN_ISSUED outcome event.");
            for (int i = 0; i < events.size(); i++) {
                assertEquals(TokenOperationKind.TOKEN_ISSUED, events.get(i).getOperation());
                assertFalse(events.get(i).isSuccess());
                assertNull(events.get(i).getTokenState(), "Failed outcomes carry no resulting state.");
            }
            assertEquals("unknown-type", events.get(0).getDetail());
            assertEquals("missing-type-id", events.get(1).getDetail());
            assertEquals("missing-scope", events.get(2).getDetail());
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testIssueTokenRejectsScopeValidationFailure() {
        TokenManagerModule manager = new TokenManagerModule();
        // a type whose validateScope always rejects
        manager.registerTokenType(new TestTokenType("strict-type", 4, 16, null, false) {
            @Override
            public ProcessingResult<Boolean> validateScope(LxTokenScopeInt scope) {
                return ProcessingResult.error(LogStatus.WARNING, "scope rejected by test type.");
            }
        });
        OperationCapture capture = attachCapture();

        try {
            TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));
            ProcessingResult<LxTokenInt> issueResult = manager.issueToken("strict-type", "owner-a", scope);

            assertFalse(issueResult.getSuccess());
            assertEquals(0, manager.getActiveTokenCount("strict-type"));
            assertTrue(manager.getTokenIds(SecurityTokenState.ACTIVE).isEmpty());

            List<TokenOperationEvent> events = fetchOperationEvents(capture);
            TokenOperationEvent denied = events.get(events.size() - 1);
            assertEquals(TokenOperationKind.TOKEN_ISSUED, denied.getOperation());
            assertFalse(denied.isSuccess());
            assertEquals("scope-rejected", denied.getDetail());
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testActiveTokenLimitIsEnforcedAtomically() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("limited-type", 1, 16, null, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));
        OperationCapture capture = attachCapture();

        try {
            assertTrue(manager.issueToken("limited-type", "owner-a", scope).getSuccess());
            assertEquals(1, manager.getActiveTokenCount("limited-type"));

            // second issuance hits the per-type active limit
            ProcessingResult<LxTokenInt> rejected = manager.issueToken("limited-type", "owner-b", scope);
            assertFalse(rejected.getSuccess());
            assertEquals(1, manager.getActiveTokenCount("limited-type"), "A rejected issuance must not consume an active slot.");

            List<TokenOperationEvent> events = fetchOperationEvents(capture);
            TokenOperationEvent limitEvent = events.get(events.size() - 1);
            assertEquals(TokenOperationKind.TOKEN_ISSUED, limitEvent.getOperation());
            assertFalse(limitEvent.isSuccess());
            assertEquals("limit-reached", limitEvent.getDetail());
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testFailedIssuanceLeavesNoPartialToken() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("store-type", 4, 16, null, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));

        // LOCK the backing store so the record insert is rejected —
        // the compensating path must wipe the record secret and leave
        // no residue in the store
        assertTrue(manager.getRegistryStore().requestLock().getSuccess());

        ProcessingResult<LxTokenInt> rejected = manager.issueToken("store-type", "owner-a", scope);
        assertFalse(rejected.getSuccess());

        // nothing was stored: no ids, no active count, empty key set
        assertTrue(manager.getTokenIds(SecurityTokenState.ACTIVE).isEmpty());
        assertEquals(0, manager.getActiveTokenCount("store-type"));
        assertTrue(manager.getRegistryStore().getRegisteredKeys().isEmpty());

        // after unlock a fresh issuance succeeds — proving the failed
        // attempt left no partial state behind
        assertTrue(manager.getRegistryStore().requestUnlock().getSuccess());
        ProcessingResult<LxTokenInt> issued = manager.issueToken("store-type", "owner-a", scope);
        assertTrue(issued.getSuccess());
        assertEquals(1, manager.getActiveTokenCount("store-type"));
    }

    @Test
    public void testLazyExpiryTransitionOnStateRead() {
        TokenManagerModule manager = new TokenManagerModule();
        // negative TTL => expiresAtMicros is already in the past at
        // issuance, so the very next locked read performs the transition
        manager.registerTokenType(new TestTokenType("ttl-type", 4, 16, -1000L, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));
        OperationCapture capture = attachCapture();

        try {
            ProcessingResult<LxTokenInt> issueResult = manager.issueToken("ttl-type", "owner-a", scope);
            assertTrue(issueResult.getSuccess());
            LxTokenInt token = issueResult.getData();
            assertNotNull(token.getExpiresAtMicros());

            // the handle's live peek already reports the due expiry
            assertEquals(SecurityTokenState.EXPIRED, token.getState());

            // the authoritative locked read performs the transition
            assertEquals(SecurityTokenState.EXPIRED, manager.getTokenState(token.getTokenId()).getData());
            assertEquals(SecurityTokenState.EXPIRED, token.getState());

            // expired records release the active slot and move to the
            // EXPIRED id listing
            assertEquals(0, manager.getActiveTokenCount("ttl-type"));
            assertTrue(manager.getTokenIds(SecurityTokenState.EXPIRED).contains(token.getTokenId()));
            assertFalse(manager.getTokenIds(SecurityTokenState.ACTIVE).contains(token.getTokenId()));

            List<TokenOperationEvent> events = fetchOperationEvents(capture);
            TokenOperationEvent expiredEvent = events.get(events.size() - 1);
            assertEquals(TokenOperationKind.TOKEN_EXPIRED, expiredEvent.getOperation());
            assertEquals(token.getTokenId(), expiredEvent.getTokenId());
            assertEquals("ttl-type", expiredEvent.getTokenTypeId());
            assertEquals("owner-a", expiredEvent.getOwner());
            assertEquals(SecurityTokenState.EXPIRED, expiredEvent.getTokenState());
            assertEquals("lazy", expiredEvent.getDetail());
            assertTrue(expiredEvent.isSuccess());
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testSweepExpiredTokensTransitionsAndAudits() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("sweep-type", 4, 16, -1000L, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));
        OperationCapture capture = attachCapture();

        try {
            ProcessingResult<LxTokenInt> issueResult = manager.issueToken("sweep-type", "owner-a", scope);
            assertTrue(issueResult.getSuccess());
            String tokenId = issueResult.getData().getTokenId();

            // no intervening locked read: the record is still ACTIVE in
            // the store (due but not yet transitioned) until the sweep
            ProcessingResult<Integer> sweepResult = manager.sweepExpiredTokens();
            assertTrue(sweepResult.getSuccess());
            assertEquals(1, sweepResult.getData().intValue());

            assertEquals(SecurityTokenState.EXPIRED, manager.getTokenState(tokenId).getData());
            assertEquals(0, manager.getActiveTokenCount("sweep-type"));

            // a second sweep finds nothing left to transition
            assertEquals(0, manager.sweepExpiredTokens().getData().intValue());

            List<TokenOperationEvent> events = fetchOperationEvents(capture);
            TokenOperationEvent expiredEvent = events.get(events.size() - 1);
            assertEquals(TokenOperationKind.TOKEN_EXPIRED, expiredEvent.getOperation());
            assertEquals(tokenId, expiredEvent.getTokenId());
            assertEquals("sweep", expiredEvent.getDetail());
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testExpiredSecretIsWipedOnTransition() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("wipe-type", 4, 16, -1000L, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));

        ProcessingResult<LxTokenInt> issueResult = manager.issueToken("wipe-type", "owner-a", scope);
        assertTrue(issueResult.getSuccess());
        String tokenId = issueResult.getData().getTokenId();

        // read the stored record's master secret through the package-
        // private store before the transition — it must be non-zero
        TokenRecordModule recordBefore = manager.getRegistryStore().get(tokenId, TokenRecordModule.class);
        assertNotNull(recordBefore);
        char[] masterBefore = recordBefore.secretForValidation();
        boolean hadSecretMaterial = false;
        for (int i = 0; i < masterBefore.length; i++) {
            if (masterBefore[i] != '\0') {
                hadSecretMaterial = true;
                break;
            }
        }
        assertTrue(hadSecretMaterial, "The stored record must hold non-zero secret material while ACTIVE.");

        assertTrue(manager.sweepExpiredTokens().getSuccess());

        // the SAME stored record object now has a fully zeroed master
        // array — the wipe is observable on the live record reference
        char[] masterAfter = recordBefore.secretForValidation();
        for (int i = 0; i < masterAfter.length; i++)
            assertEquals('\0', masterAfter[i], "The record master secret must be fully wiped on the EXPIRED transition.");
    }

    @Test
    public void testValidateAndRevokeRejectInvalidInput() {
        TokenManagerModule manager = new TokenManagerModule();
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));

        // TOK-04 landed the real pipeline: null/unknown inputs are
        // still denied, and a bulk revocation with no matching ACTIVE
        // tokens is a successful no-op
        assertFalse(manager.validateToken(null, SecurityOperationKind.READ, "target-a").getSuccess());
        assertFalse(manager.revokeToken("tok-x", "owner-a").getSuccess());
        assertTrue(manager.revokeTokensForTarget("target-a", "owner-a").getSuccess());
    }

    // INTERNAL TYPES
    // test token type: fully configurable issuance policy; validateScope
    // accepts by default and authorizeUse always permits — TOK-04 owns
    // the real usage-policy coverage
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
            return "tok03-operation-capture";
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
