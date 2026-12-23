package io.github.dp3510.core.security;
// java
import java.util.Collections;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.interfaces.security.LxTokenScopeInt;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.interfaces.security.SecurityTokenState;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.security.TokenScopeModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// lifecycle-hardening b-03 — TokenManagerModule.stop() coverage:
// the shutdown sweep zeroes EVERY record's master secret and every
// issued handle copy for ALL states, drops the weak handle refs,
// emits exactly one summary result, is idempotent, and closes the
// issuance/registration/sweep entry points fail-fast afterwards.
public class TokenManagerModuleStopTest {

    @Test
    public void testStopWipesEveryRecordSecretAndHandleCopy() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("stop-type", 4, 16, null, false));

        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.WRITE));
        ProcessingResult<LxTokenInt> first = manager.issueToken("stop-type", "owner-a", scope);
        ProcessingResult<LxTokenInt> second = manager.issueToken("stop-type", "owner-b", scope);
        assertTrue(first.getSuccess());
        assertTrue(second.getSuccess());
        LxTokenInt firstHandle = first.getData();
        LxTokenInt secondHandle = second.getData();
        assertFalse(firstHandle.getSecret().isCleared());

        ProcessingResult<Boolean> stopResult = manager.stop();
        assertTrue(stopResult.getSuccess());

        // every issued handle's defensive copy is zeroed
        assertTrue(firstHandle.getSecret().isCleared(), "The first issued handle secret must be cleared by the shutdown sweep.");
        assertTrue(secondHandle.getSecret().isCleared(), "The second issued handle secret must be cleared by the shutdown sweep.");

        // every stored record's MASTER secret is zeroed — verified
        // through the package-private test seam
        for (String tokenId : new String[] {firstHandle.getTokenId(), secondHandle.getTokenId()}) {
            TokenRecordModule record = manager.getRegistryStore().get(tokenId, TokenRecordModule.class, manager.storeAccessCredential());
            assertNotNull(record, "Wiped records remain as tombstones, never removed.");
            char[] master = record.secretForValidation();
            for (int i = 0; i < master.length; i++)
                assertEquals('\0', master[i], "The record master secret [" + tokenId + "] must be fully zeroed at index [" + i + "]");
        }
    }

    @Test
    public void testStopSweepsNonActiveStatesToo() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("states-type", 4, 16, null, false));

        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.WRITE));
        ProcessingResult<LxTokenInt> issued = manager.issueToken("states-type", "owner-a", scope);
        assertTrue(issued.getSuccess());
        String tokenId = issued.getData().getTokenId();

        // a REVOKED record is already wiped by the lifecycle path — the
        // shutdown sweep must still count it and stay a success
        assertTrue(manager.revokeToken(tokenId, "owner-a").getSuccess());

        ProcessingResult<LxTokenInt> active = manager.issueToken("states-type", "owner-b", scope);
        assertTrue(active.getSuccess());

        ProcessingResult<Boolean> stopResult = manager.stop();
        assertTrue(stopResult.getSuccess());
        assertTrue(active.getData().getSecret().isCleared());
    }

    @Test
    public void testStopIsIdempotent() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("idem-type", 4, 16, null, false));
        manager.issueToken("idem-type", "owner-a", new TokenScopeModule("t", Collections.singleton(SecurityOperationKind.READ)));

        assertTrue(manager.stop().getSuccess());
        assertTrue(manager.stop().getSuccess());
        assertTrue(manager.stop().getSuccess());
    }

    @Test
    public void testStopOnNeverUsedManagerIsSuccessNoOp() {
        TokenManagerModule manager = new TokenManagerModule();

        // never registered a type, never issued — the sweep iterates an
        // empty store and succeeds without any registration mutation
        assertTrue(manager.stop().getSuccess());
    }

    @Test
    public void testPostStopEntryPointsFailClosed() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("closed-type", 4, 16, null, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.WRITE));
        manager.issueToken("closed-type", "owner-a", scope);
        manager.stop();

        // new issuance is refused before any registry access
        assertFalse(manager.issueToken("closed-type", "owner-b", scope).getSuccess());
        assertFalse(manager.issuePrivilegedToken("closed-type", "owner-b", scope).getSuccess());

        // type registration and the privileged channel are closed
        assertFalse(manager.registerTokenType(new TestTokenType("late-type", 4, 16, null, false)).getSuccess());
        assertFalse(manager.registerPrivilegedTokenType(new TestTokenType("late-priv", 4, 16, null, false)).getSuccess());
        assertFalse(manager.registerPrivilegedRevoker("late-revoker").getSuccess());

        // the expiry sweep is a clean no-op success, not an error
        ProcessingResult<Integer> sweep = manager.sweepExpiredTokens();
        assertTrue(sweep.getSuccess());
        assertEquals(0, sweep.getData().intValue());
    }

    @Test
    public void testPostStopValidationFailsClosedOnWipedSecret() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("val-type", 4, 16, null, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.WRITE));
        ProcessingResult<LxTokenInt> issued = manager.issueToken("val-type", "owner-a", scope);
        assertTrue(issued.getSuccess());
        LxTokenInt handle = issued.getData();

        // pre-stop the token validates
        assertTrue(manager.validateToken(handle, SecurityOperationKind.WRITE, "target-a").getSuccess());

        manager.stop();

        // post-stop the wiped secret can never validate again — fail
        // closed even though the record tombstone and state survive
        assertFalse(manager.validateToken(handle, SecurityOperationKind.WRITE, "target-a").getSuccess());
    }

    @Test
    public void testTeardownContractSurface() {
        TokenManagerModule manager = new TokenManagerModule();

        assertTrue(manager instanceof LxTeardownInt);
        assertEquals(TeardownOwnership.CORE_INFRA, ((LxTeardownInt) manager).teardownOwnership());
        // early CORE_INFRA: the secret authorities stop before every
        // producer that could still hold a token/secret reference
        assertEquals(-10, ((LxTeardownInt) manager).teardownOrder());
    }

    // minimal accepting type — same shape as TokenManagerModuleTest's
    // TestTokenType (kept local so this file stays self-contained)
    private static class TestTokenType implements io.github.dp3510.core.interfaces.security.LxTokenTypeInt {

        private final String TYPE_ID;
        private final int MAX_ACTIVE_TOKENS;
        private final int SECRET_LENGTH_CHARS;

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
        }

        @Override
        public String getTypeId() { return this.TYPE_ID; }

        @Override
        public int getMaxActiveTokens() { return this.MAX_ACTIVE_TOKENS; }

        @Override
        public int getSecretLengthChars() { return this.SECRET_LENGTH_CHARS; }

        @Override
        public Long getDefaultTtlMicros() { return null; }

        @Override
        public boolean isSingleUse() { return false; }

        @Override
        public ProcessingResult<Boolean> validateScope(LxTokenScopeInt scope) {
            return ProcessingResult.success(io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus.INFO, "accepted", true);
        }

        @Override
        public ProcessingResult<Boolean> authorizeUse(
            LxTokenInt token,
            SecurityOperationKind operation,
            String targetSecurityId
        ) {
            return ProcessingResult.success(io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus.INFO, "authorized", true);
        }
    }
}
