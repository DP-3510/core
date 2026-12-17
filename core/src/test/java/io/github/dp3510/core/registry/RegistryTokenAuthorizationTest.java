package io.github.dp3510.core.registry;
// java
import java.util.LinkedHashSet;
import java.util.Set;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.interfaces.security.LxModuleSecInt;
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.interfaces.security.LxTokenManagerInt;
import io.github.dp3510.core.interfaces.security.LxTokenScopeInt;
import io.github.dp3510.core.interfaces.security.LxTokenTypeInt;
import io.github.dp3510.core.interfaces.security.ModuleProtectionState;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.security.RegistryUnlockTokenTypeModule;
import io.github.dp3510.core.security.TokenAuthorizationPolicyModule;
import io.github.dp3510.core.security.TokenManagerModule;
import io.github.dp3510.core.security.TokenScopeModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

import static org.junit.jupiter.api.Assertions.*;

// sec-03: the registry UNLOCK privilege migrated onto the universal
// token infrastructure — requestUnlock(LxTokenInt) /
// mutateUnlocked(LxTokenInt, batch) authorize through the injected
// LxSecurityPolicyInt; TokenAuthorizationPolicyModule delegates the
// decision to LxTokenManagerInt.validateToken. Also hosts the shared
// issueRegistryToken helper the migrated registry tests use to mint
// real "registry-unlock" tokens on standalone managers
public class RegistryTokenAuthorizationTest {

    @AfterEach
    public void resetSharedState() {
        ModuleManager.resetForTests();
    }

    // TEST SUPPORT — mints a REAL registry-unlock LxTokenInt on a
    // standalone TokenManagerModule scoped to targetSecurityId with
    // {UNLOCK, WRITE}; sufficient for the open-policy structural checks
    // (scope binding) the default registries apply. Policy-path tests
    // must issue through ModuleManager.getTokenManager() instead — a
    // token issued elsewhere fails validateToken's record lookup
    static LxTokenInt issueRegistryToken(
        String targetSecurityId
    ) {
        TokenManagerModule tokenManager = new TokenManagerModule();
        tokenManager.registerTokenType(new RegistryUnlockTokenTypeModule());

        Set<SecurityOperationKind> permittedOperations = new LinkedHashSet<>();
        permittedOperations.add(SecurityOperationKind.UNLOCK);
        permittedOperations.add(SecurityOperationKind.WRITE);

        LxTokenScopeInt scope = new TokenScopeModule(targetSecurityId, permittedOperations);
        ProcessingResult<LxTokenInt> issued = tokenManager.issueToken(RegistryUnlockTokenTypeModule.TYPE_ID, "registry-test", scope);

        return issued.getSuccess() ? issued.getData() : null;
    }

    // issues a registry-unlock token through the SEEDED module-manager
    // token manager so TokenAuthorizationPolicyModule.validateToken can
    // resolve the record; registers the type idempotently first.
    // package-private: rgp-4b tests of the production root policy
    // (RootProtectionTokenTest, RegistryManagerModuleTest) mint real
    // credentials the same way
    static LxTokenInt issueSeededRegistryToken(
        String targetSecurityId
    ) {
        LxTokenManagerInt tokenManager = ModuleManager.getTokenManager();
        assertNotNull(tokenManager, "The seeded token manager must be available.");

        ProcessingResult<LxTokenTypeInt> typeResult = tokenManager.requireTokenType(RegistryUnlockTokenTypeModule.TYPE_ID);
        if (!typeResult.getSuccess())
            assertTrue(tokenManager.registerTokenType(new RegistryUnlockTokenTypeModule()).getSuccess());

        Set<SecurityOperationKind> permittedOperations = new LinkedHashSet<>();
        permittedOperations.add(SecurityOperationKind.UNLOCK);
        permittedOperations.add(SecurityOperationKind.WRITE);

        LxTokenScopeInt scope = new TokenScopeModule(targetSecurityId, permittedOperations);
        ProcessingResult<LxTokenInt> issued = tokenManager.issueToken(RegistryUnlockTokenTypeModule.TYPE_ID, "registry-test", scope);

        assertTrue(issued.getSuccess(), "Token issuance failed: " + issued.getMessage());
        return issued.getData();
    }

    @Test
    public void testRegistryUnlockTypeContract() {
        RegistryUnlockTokenTypeModule type = new RegistryUnlockTokenTypeModule();

        assertEquals("registry-unlock", type.getTypeId());
        assertEquals(RegistryUnlockTokenTypeModule.TYPE_ID, type.getTypeId());
        assertTrue(type.getMaxActiveTokens() > 0);
        assertTrue(type.getSecretLengthChars() <= 0);
        assertNull(type.getDefaultTtlMicros());
        assertFalse(type.isSingleUse(), "The registry-unlock credential stays reusable like the token it replaces.");
    }

    @Test
    public void testTokenPolicyAuthorizesIssuedTokenOnRootRegistry() {
        ModuleManager.resetForTests();

        RegistryModule root = new RegistryModule("policy-root", true, RegistryLockState.LOCKED, new TokenAuthorizationPolicyModule());
        LxTokenInt token = issueSeededRegistryToken("policy-root");

        // the privileged UNLOCK path validates the token through
        // TokenAuthorizationPolicyModule -> validateToken
        ProcessingResult<RegistryLockState> unlocked = root.requestUnlock(token);
        assertTrue(unlocked.getSuccess(), "UNLOCK with a valid token failed: " + unlocked.getMessage());
        assertEquals(RegistryLockState.UNLOCKED, root.getLockState());

        // WRITE-scoped batch mutation validates the same credential
        RegistryMutationBatch batch = new RegistryMutationBatch();
        batch.addKeyedRegister("owner", "policy-key", "value");
        assertTrue(root.mutateUnlocked(token, batch).getSuccess());
        assertEquals("value", root.get("policy-key"));
    }

    @Test
    public void testTokenPolicyDeniesMissingForeignAndWrongScopeCredentials() {
        ModuleManager.resetForTests();

        RegistryModule root = new RegistryModule("policy-deny-root", true, RegistryLockState.LOCKED, new TokenAuthorizationPolicyModule());

        // no credential at all
        assertFalse(root.requestUnlock().getSuccess());
        assertFalse(root.requestUnlock(null).getSuccess());

        // a token scoped to ANOTHER registry is denied by validateToken
        // (scope gate) even though it is a real issued credential
        LxTokenInt foreign = issueSeededRegistryToken("other-root");
        assertFalse(root.requestUnlock(foreign).getSuccess());
        assertEquals(RegistryLockState.LOCKED, root.getLockState());

        // a non-token credential presented through the security view
        // is denied by the policy itself
        assertFalse(root.getSecurityContract().requestUnlock("not-a-token").getSuccess());
        assertEquals(RegistryLockState.LOCKED, root.getLockState());
    }

    @Test
    public void testTokenPolicyDeniesRevokedToken() {
        ModuleManager.resetForTests();

        RegistryModule root = new RegistryModule("policy-revoke-root", true, RegistryLockState.LOCKED, new TokenAuthorizationPolicyModule());
        LxTokenInt token = issueSeededRegistryToken("policy-revoke-root");

        LxTokenManagerInt tokenManager = ModuleManager.getTokenManager();
        assertTrue(tokenManager.revokeToken(token.getTokenId(), "registry-test").getSuccess());

        assertFalse(root.requestUnlock(token).getSuccess());
        assertEquals(RegistryLockState.LOCKED, root.getLockState());
    }

    @Test
    public void testSecurityContractViewRoutesTokenCredentialOnce() {
        ModuleManager.resetForTests();

        RegistryModule root = new RegistryModule("policy-view-root", true, RegistryLockState.LOCKED, new TokenAuthorizationPolicyModule());
        LxModuleSecInt security = root.getSecurityContract();
        LxTokenInt token = issueSeededRegistryToken("policy-view-root");

        // the view dispatches LxTokenInt credentials to the privileged
        // overload WITHOUT a second policy check — a valid token
        // transitions exactly once
        ProcessingResult<ModuleProtectionState> unlocked = security.requestUnlock(token);
        assertTrue(unlocked.getSuccess(), "View UNLOCK with a valid token failed: " + unlocked.getMessage());
        assertEquals(ModuleProtectionState.UNLOCKED, unlocked.getData());
        assertEquals(ModuleProtectionState.UNLOCKED, security.getProtectionState());

        // non-token credentials still fall back to the no-arg path and
        // are denied by the token policy
        assertFalse(security.requestUnlock(null).getSuccess());
        assertFalse(security.requestUnlock(new Object()).getSuccess());
    }

    @Test
    public void testOpenPolicyRegistryKeepsStructuralScopeBinding() {
        // the default open policy permits the operation, so the
        // structural scope check is the only gate: own-scoped tokens
        // pass, foreign-scoped and scope-less credentials fail closed
        RegistryModule root = new RegistryModule("open-policy-root", true, RegistryLockState.LOCKED);

        LxTokenInt own = issueRegistryToken("open-policy-root");
        assertNotNull(own);
        assertTrue(root.requestUnlock(own).getSuccess());

        RegistryModule second = new RegistryModule("open-policy-root-2", true, RegistryLockState.LOCKED);
        assertFalse(second.requestUnlock(own).getSuccess(), "A token scoped to another registry must be rejected.");
        assertEquals(RegistryLockState.LOCKED, second.getLockState());
    }

}
