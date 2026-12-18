package io.github.dp3510.core.registry;
// java
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.logging.LxLogInterceptorInt;
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.interfaces.security.LxModuleSecInt;
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.interfaces.security.LxTokenManagerInt;
import io.github.dp3510.core.interfaces.security.LxTokenScopeInt;
import io.github.dp3510.core.interfaces.security.LxTokenTypeInt;
import io.github.dp3510.core.interfaces.security.ModuleProtectionState;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.security.RegistryUnlockTokenTypeModule;
import io.github.dp3510.core.security.RootRegistrySecurityPolicyModule;
import io.github.dp3510.core.security.TokenAuthorizationPolicyModule;
import io.github.dp3510.core.security.TokenManagerModule;
import io.github.dp3510.core.security.TokenModule;
import io.github.dp3510.core.security.TokenOperationEvent;
import io.github.dp3510.core.security.TokenOperationKind;
import io.github.dp3510.core.security.TokenScopeModule;
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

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
    // token issued elsewhere fails validateToken's record lookup.
    // FSR-03: the "registry-unlock" type is not publicly issuable and
    // its id is reserved, so test minting goes through the same
    // impl-only privileged channel the composition root uses
    static LxTokenInt issueRegistryToken(
        String targetSecurityId
    ) {
        TokenManagerModule tokenManager = new TokenManagerModule();
        tokenManager.registerPrivilegedTokenType(new RegistryUnlockTokenTypeModule());

        Set<SecurityOperationKind> permittedOperations = new LinkedHashSet<>();
        permittedOperations.add(SecurityOperationKind.UNLOCK);
        permittedOperations.add(SecurityOperationKind.WRITE);

        LxTokenScopeInt scope = new TokenScopeModule(targetSecurityId, permittedOperations);
        ProcessingResult<LxTokenInt> issued = tokenManager.issuePrivilegedToken(RegistryUnlockTokenTypeModule.TYPE_ID, "registry-test", scope);

        return issued.getSuccess() ? issued.getData() : null;
    }

    // issues a registry-unlock token through the SEEDED module-manager
    // token manager so TokenAuthorizationPolicyModule.validateToken can
    // resolve the record; registers the type idempotently first.
    // package-private: rgp-4b tests of the production root policy
    // (RootProtectionTokenTest, RegistryManagerModuleTest) mint real
    // credentials the same way. FSR-03: minting goes through the
    // impl-only privileged channel — the seeded manager must be the
    // concrete TokenManagerModule (a foreign LxTokenManagerInt has no
    // privileged path, same fail-closed rule as the bootstrap issuer)
    static LxTokenInt issueSeededRegistryToken(
        String targetSecurityId
    ) {
        LxTokenManagerInt tokenManager = ModuleManager.getTokenManager();
        assertNotNull(tokenManager, "The seeded token manager must be available.");
        assertTrue(tokenManager instanceof TokenManagerModule, "The seeded token manager must be the concrete TokenManagerModule for privileged issuance.");

        TokenManagerModule tokenManagerModule = (TokenManagerModule) tokenManager;

        ProcessingResult<LxTokenTypeInt> typeResult = tokenManager.requireTokenType(RegistryUnlockTokenTypeModule.TYPE_ID);
        if (!typeResult.getSuccess())
            assertTrue(tokenManagerModule.registerPrivilegedTokenType(new RegistryUnlockTokenTypeModule()).getSuccess());

        Set<SecurityOperationKind> permittedOperations = new LinkedHashSet<>();
        permittedOperations.add(SecurityOperationKind.UNLOCK);
        permittedOperations.add(SecurityOperationKind.WRITE);

        LxTokenScopeInt scope = new TokenScopeModule(targetSecurityId, permittedOperations);
        ProcessingResult<LxTokenInt> issued = tokenManagerModule.issuePrivilegedToken(RegistryUnlockTokenTypeModule.TYPE_ID, "registry-test", scope);

        assertTrue(issued.getSuccess(), "Token issuance failed: " + issued.getMessage());
        return issued.getData();
    }

    // reg-2 (F48) shared helper: mints a REAL READ-scoped token on the
    // SEEDED token manager so root-registry read assertions observe
    // entry state instead of the READ denial shape. The
    // "registry-unlock" type cannot carry READ (its scope validator
    // restricts operations to {UNLOCK, WRITE}), so the test registers
    // the permissive fixture type through the public channel and issues
    // through LxTokenManagerInt.issueToken — the record the lazy
    // TokenAuthorizationPolicyModule resolves via
    // ModuleManager.getTokenManager(). package-private like
    // issueSeededRegistryToken: registry-package tests share it
    static LxTokenInt issueSeededRegistryReadToken(
        String targetSecurityId
    ) {
        LxTokenManagerInt tokenManager = ModuleManager.getTokenManager();
        assertNotNull(tokenManager, "The seeded token manager must be available.");
        assertTrue(tokenManager instanceof TokenManagerModule, "The seeded token manager must be the concrete TokenManagerModule for type registration.");

        TokenManagerModule tokenManagerModule = (TokenManagerModule) tokenManager;

        ProcessingResult<LxTokenTypeInt> typeResult = tokenManager.requireTokenType("registry-read");
        if (!typeResult.getSuccess())
            assertTrue(tokenManager.registerTokenType(new PermissiveTokenType("registry-read")).getSuccess());

        Set<SecurityOperationKind> permittedOperations = new LinkedHashSet<>();
        permittedOperations.add(SecurityOperationKind.READ);

        LxTokenScopeInt scope = new TokenScopeModule(targetSecurityId, permittedOperations);
        ProcessingResult<LxTokenInt> issued = tokenManager.issueToken("registry-read", "registry-read-test", scope);

        assertTrue(issued.getSuccess(), "Read token issuance failed: " + issued.getMessage());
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
        assertFalse(type.isPubliclyIssuable(), "The registry-unlock credential must not be mintable through the public issueToken path (FSR-03).");
    }

    @Test
    public void testGenericIssueTokenCannotMintRegistryUnlockType() {
        // FSR-03 / SEC-004: the public LxTokenManagerInt.issueToken path
        // must reject the privileged "registry-unlock" type even when it
        // is legitimately registered — in-process callers holding only
        // the interface surface cannot forge a root credential
        TokenOperationCapture capture = attachTokenCapture();

        try {
            TokenManagerModule tokenManager = new TokenManagerModule();
            assertTrue(tokenManager.registerPrivilegedTokenType(new RegistryUnlockTokenTypeModule()).getSuccess());
            capture.reset();

            Set<SecurityOperationKind> permittedOperations = new LinkedHashSet<>();
            permittedOperations.add(SecurityOperationKind.UNLOCK);
            permittedOperations.add(SecurityOperationKind.WRITE);

            LxTokenScopeInt scope = new TokenScopeModule("fsr03-root", permittedOperations);
            ProcessingResult<LxTokenInt> denied = tokenManager.issueToken(RegistryUnlockTokenTypeModule.TYPE_ID, "attacker", scope);

            assertFalse(denied.getSuccess(), "The public issueToken path must not mint registry-unlock tokens.");
            assertEquals(LogStatus.SECURITY, denied.getLogStatus());
            assertEquals("type-not-issuable", lastTokenEventDetail(capture, TokenOperationKind.TOKEN_ISSUED));

            // the privileged channel still mints the same scope
            ProcessingResult<LxTokenInt> issued = tokenManager.issuePrivilegedToken(RegistryUnlockTokenTypeModule.TYPE_ID, "registry-bootstrap", scope);
            assertTrue(issued.getSuccess(), "Privileged issuance failed: " + issued.getMessage());
            assertEquals(RegistryUnlockTokenTypeModule.TYPE_ID, issued.getData().getTokenTypeId());
        }
        finally {
            detachTokenCapture(capture);
        }
    }

    @Test
    public void testReservedTypeIdCannotBeSquattedThroughPublicRegistration() {
        // FSR-03 / SEC-004 anti-squat: foreign code registering a type
        // under the reserved "registry-unlock" id BEFORE the bootstrap
        // path would win first-wins and hand the privileged issuance
        // channel to a hostile policy — the public registration path
        // must reject the reserved id outright
        TokenOperationCapture capture = attachTokenCapture();

        try {
            TokenManagerModule tokenManager = new TokenManagerModule();

            LxTokenTypeInt squatter = new RegistryUnlockTokenTypeModule() {
                @Override
                public ProcessingResult<Boolean> validateScope(
                    LxTokenScopeInt scope
                ) {
                    return ProcessingResult.success(LogStatus.INFO, "The squatter scope was accepted.", Boolean.TRUE);
                }
            };

            ProcessingResult<Boolean> denied = tokenManager.registerTokenType(squatter);
            assertFalse(denied.getSuccess(), "Public registration under the reserved type id must be rejected.");
            assertEquals("reserved-type-id", lastTokenEventDetail(capture, TokenOperationKind.TOKEN_TYPE_REGISTERED));

            // even a plainly public type cannot claim the reserved id
            LxTokenTypeInt publicSquatter = new RegistryUnlockTokenTypeModule() {
                @Override
                public boolean isPubliclyIssuable() { return true; }
            };
            assertFalse(tokenManager.registerTokenType(publicSquatter).getSuccess());

            // the id stays unregistered — requireTokenType reports it absent
            assertFalse(tokenManager.requireTokenType(RegistryUnlockTokenTypeModule.TYPE_ID).getSuccess());

            // the privileged registration still binds the real type
            assertTrue(tokenManager.registerPrivilegedTokenType(new RegistryUnlockTokenTypeModule()).getSuccess());
            assertTrue(tokenManager.requireTokenType(RegistryUnlockTokenTypeModule.TYPE_ID).getSuccess());
        }
        finally {
            detachTokenCapture(capture);
        }
    }

    @Test
    public void testForeignPublicTypeCannotUnlockRootRegistry() {
        // FSR-03 F1: a foreign type registered through the PUBLIC
        // registerTokenType path and issued through the PUBLIC
        // issueToken path must never vend the root UNLOCK/WRITE
        // capability — even with a scope that names the root registry
        // and permits UNLOCK+WRITE and a fully permissive type policy.
        // The capability follows the REGISTRATION CHANNEL, not the
        // type id or the type's self-declared SPI
        TokenManagerModule tokenManager = new TokenManagerModule();
        assertTrue(tokenManager.registerTokenType(new PermissiveTokenType("fsr03-evil")).getSuccess());

        Set<SecurityOperationKind> permittedOperations = new LinkedHashSet<>();
        permittedOperations.add(SecurityOperationKind.UNLOCK);
        permittedOperations.add(SecurityOperationKind.WRITE);

        LxTokenScopeInt scope = new TokenScopeModule("fsr03-open-root", permittedOperations);
        ProcessingResult<LxTokenInt> issued = tokenManager.issueToken("fsr03-evil", "attacker", scope);
        assertTrue(issued.getSuccess(), "Public issuance of the foreign type must still work for its own capabilities: " + issued.getMessage());
        assertFalse(((TokenModule) issued.getData()).isPrivilegedTypeToken(), "A publicly registered type must not carry the privileged stamp.");

        RegistryModule root = new RegistryModule("fsr03-open-root", true, RegistryLockState.LOCKED);
        assertFalse(root.requestUnlock(issued.getData()).getSuccess(),
            "A public-type token must not unlock a ROOT registry.");
        assertEquals(RegistryLockState.LOCKED, root.getLockState());

        RegistryMutationBatch batch = new RegistryMutationBatch();
        batch.addKeyedRegister("attacker", "fsr03-key", "value");
        assertFalse(root.mutateUnlocked(issued.getData(), batch).getSuccess(),
            "A public-type token must not run a WRITE batch on a ROOT registry.");
        assertNull(root.get("fsr03-key"));
    }

    @Test
    public void testPrivilegedChannelGrantsRootCapabilityRegardlessOfTypeId() {
        // FSR-03 F1: the capability is bound to the REGISTRATION
        // CHANNEL — a type bound through registerPrivilegedTokenType
        // vends root-capable credentials even under a foreign type id,
        // while the same type registered publicly would not. This is
        // the composition root's deliberate capability grant
        TokenManagerModule tokenManager = new TokenManagerModule();
        PermissiveTokenType privileged = new PermissiveTokenType("fsr03-privileged-custom");
        assertTrue(tokenManager.registerPrivilegedTokenType(privileged).getSuccess());

        Set<SecurityOperationKind> permittedOperations = new LinkedHashSet<>();
        permittedOperations.add(SecurityOperationKind.UNLOCK);

        LxTokenScopeInt scope = new TokenScopeModule("fsr03-priv-root", permittedOperations);
        ProcessingResult<LxTokenInt> issued = tokenManager.issueToken("fsr03-privileged-custom", "registry-bootstrap", scope);
        assertTrue(issued.getSuccess(), "Privileged-registered types stay publicly issuable when the SPI allows it: " + issued.getMessage());
        assertTrue(((TokenModule) issued.getData()).isPrivilegedTypeToken(), "A privileged-registered type must stamp its handles.");

        RegistryModule root = new RegistryModule("fsr03-priv-root", true, RegistryLockState.LOCKED);
        assertTrue(root.requestUnlock(issued.getData()).getSuccess(),
            "A privileged-channel token must unlock a ROOT registry.");
        assertEquals(RegistryLockState.UNLOCKED, root.getLockState());
    }

    @Test
    public void testCustomPublicTypeRetainsNonRootRegistryCapability() {
        // FSR-03 F1: the restriction applies to the ROOT capability
        // only — a publicly registered custom type keeps every
        // non-root capability, including UNLOCK/WRITE on consumer-owned
        // non-root registries
        TokenManagerModule tokenManager = new TokenManagerModule();
        assertTrue(tokenManager.registerTokenType(new PermissiveTokenType("fsr03-custom")).getSuccess());

        Set<SecurityOperationKind> permittedOperations = new LinkedHashSet<>();
        permittedOperations.add(SecurityOperationKind.UNLOCK);
        permittedOperations.add(SecurityOperationKind.WRITE);

        LxTokenScopeInt scope = new TokenScopeModule("fsr03-worker", permittedOperations);
        LxTokenInt token = tokenManager.issueToken("fsr03-custom", "owner-a", scope).getData();
        assertNotNull(token);

        RegistryModule worker = new RegistryModule("fsr03-worker", false, RegistryLockState.LOCKED);
        assertTrue(worker.requestUnlock(token).getSuccess(),
            "A public-type token must still unlock a NON-ROOT registry.");
        assertEquals(RegistryLockState.UNLOCKED, worker.getLockState());
    }

    @Test
    public void testProductionRootDeniesPublicTypeEvenWhenValidationPasses() {
        // FSR-03 F1 end-to-end on the PRODUCTION root policy: the
        // foreign token is a REAL issued credential — validateToken
        // passes every pipeline stage (record, scope, authorizeUse,
        // secret) — yet the capability boundary still denies UNLOCK
        // because the type was never privileged-registered. This is
        // exactly the residual hole the scope-only structural check
        // left open
        ModuleManager.resetForTests();

        try {
            LxTokenManagerInt seeded = ModuleManager.getTokenManager();
            assertNotNull(seeded);
            assertTrue(seeded instanceof TokenManagerModule);
            TokenManagerModule tokenManager = (TokenManagerModule) seeded;

            assertTrue(tokenManager.registerTokenType(new PermissiveTokenType("fsr03-policy-evil")).getSuccess());

            Set<SecurityOperationKind> permittedOperations = new LinkedHashSet<>();
            permittedOperations.add(SecurityOperationKind.UNLOCK);
            permittedOperations.add(SecurityOperationKind.WRITE);

            LxTokenScopeInt scope = new TokenScopeModule("fsr03-policy-root", permittedOperations);
            ProcessingResult<LxTokenInt> issued = tokenManager.issueToken("fsr03-policy-evil", "attacker", scope);
            assertTrue(issued.getSuccess(), "Public issuance failed: " + issued.getMessage());
            LxTokenInt token = issued.getData();

            // the token pipeline itself authorizes the credential —
            // the denial must come from the capability boundary, not
            // from validation
            assertTrue(tokenManager.validateToken(token, SecurityOperationKind.UNLOCK, "fsr03-policy-root").getSuccess(),
                "validateToken must pass for the real issued credential.");

            RegistryModule root = new RegistryModule("fsr03-policy-root", true, RegistryLockState.LOCKED, new RootRegistrySecurityPolicyModule());
            assertFalse(root.requestUnlock(token).getSuccess(),
                "The production root must deny a public-type token at the capability boundary.");
            assertEquals(RegistryLockState.LOCKED, root.getLockState());

            RegistryMutationBatch batch = new RegistryMutationBatch();
            batch.addKeyedRegister("attacker", "fsr03-policy-key", "value");
            assertFalse(root.mutateUnlocked(token, batch).getSuccess(),
                "The production root must deny the WRITE batch for a public-type token.");
            assertNull(root.get("fsr03-policy-key"));
        }
        finally {
            ModuleManager.resetForTests();
        }
    }

    // TEST SUPPORT — captures TokenOperationEvents so denial DETAIL
    // strings (the structured audit reason) can be asserted; mirrors
    // the OperationCapture pattern of RootProtectionTokenTest
    private static TokenOperationCapture attachTokenCapture() {
        TokenOperationCapture capture = new TokenOperationCapture();
        LogOutputModule.getInstance().registerLogInterceptor(capture);
        return capture;
    }

    private static void detachTokenCapture(
        TokenOperationCapture capture
    ) {
        LogOutputModule.getInstance().unregisterLogInterceptor(capture);
    }

    private static String lastTokenEventDetail(
        TokenOperationCapture capture,
        TokenOperationKind operation
    ) {
        for (int i = capture.TOKEN_EVENTS.size() - 1; i >= 0; i--) {
            TokenOperationEvent event = capture.TOKEN_EVENTS.get(i);
            if (event.getOperation() == operation)
                return event.getDetail();
        }

        return null;
    }

    private static final class TokenOperationCapture implements LxLogInterceptorInt {

        private final List<TokenOperationEvent> TOKEN_EVENTS;

        public TokenOperationCapture() {
            this.TOKEN_EVENTS = new ArrayList<>();
        }

        public void reset() {
            this.TOKEN_EVENTS.clear();
        }

        @Override
        public String getInterceptorId() {
            return "fsr03-token-capture";
        }

        @Override
        public ProcessingResult<LogEvent<?>> intercept(
            LogEvent<?> event
        ) {
            if (event.getData() instanceof TokenOperationEvent)
                this.TOKEN_EVENTS.add((TokenOperationEvent) event.getData());

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "event intercepted.", event);
        }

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
        // reg-2 (F48): root reads are READ-gated — the registry-unlock
        // credential cannot carry READ, so the assertion presents a
        // real READ-scoped token minted on the seeded manager
        assertEquals("value", root.get("policy-key", issueSeededRegistryReadToken("policy-root")));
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

    // INTERNAL TYPES
    // FSR-03 F1 fixture: a fully permissive foreign token type —
    // publicly issuable (inherited default), accepts any non-null
    // scope and authorizes every use. Registered through whichever
    // channel the test selects; its SPI claims must never influence
    // the root capability decision
    private static class PermissiveTokenType implements LxTokenTypeInt {

        private final String TYPE_ID;

        public PermissiveTokenType(
            String typeId
        ) {
            this.TYPE_ID = typeId;
        }

        @Override
        public String getTypeId() { return this.TYPE_ID; }

        @Override
        public int getMaxActiveTokens() { return 0; }

        @Override
        public int getSecretLengthChars() { return 0; }

        @Override
        public Long getDefaultTtlMicros() { return null; }

        @Override
        public boolean isSingleUse() { return false; }

        @Override
        public ProcessingResult<Boolean> validateScope(
            LxTokenScopeInt scope
        ) {
            if (scope == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [scope] is null.");

            return ProcessingResult.success(LogStatus.INFO, "The permissive scope was accepted.", Boolean.TRUE);
        }

        @Override
        public ProcessingResult<Boolean> authorizeUse(
            LxTokenInt token,
            SecurityOperationKind operation,
            String targetSecurityId
        ) {
            return ProcessingResult.success(LogStatus.INFO, "The permissive use was authorized.", Boolean.TRUE);
        }

    }

}
