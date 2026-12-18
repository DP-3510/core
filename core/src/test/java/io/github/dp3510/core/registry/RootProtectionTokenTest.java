package io.github.dp3510.core.registry;
// java
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.RegistryBootstrapModule;
import io.github.dp3510.core.interfaces.logging.LxLogInterceptorInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryInt;
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.interfaces.security.LxTokenManagerInt;
import io.github.dp3510.core.interfaces.security.LxTokenScopeInt;
import io.github.dp3510.core.interfaces.security.LxTokenTypeInt;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.interfaces.security.SecurityTokenState;
import io.github.dp3510.core.security.TokenManagerModule;
import io.github.dp3510.core.security.TokenOperationEvent;
import io.github.dp3510.core.security.TokenOperationKind;
import io.github.dp3510.core.security.TokenScopeModule;
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// rgp-4b (section 03 D3, audit 4.3.7/4.4): universal token validation on
// the PRODUCTION root registry — the root built by
// RegistryManagerModule.createWithRootRegistry now carries
// RootRegistrySecurityPolicyModule, so every privileged operation is
// decided by LxTokenManagerInt.validateToken before MUTATION_LOCK:
// revoked, expired and foreign-scope credentials are rejected before
// any state is touched, a failed validation emits exactly one denial
// outcome per layer with no partial structure, and the revoke-vs-mutate
// race linearizes on TOKEN_LOCK (validate-first finishes, revoke-first
// denies — never a third state)
public class RootProtectionTokenTest {

    @BeforeEach
    public void resetSharedState() {
        ModuleManager.resetForTests();
    }

    @AfterEach
    public void restoreSharedState() {
        ModuleManager.resetForTests();
    }

    @Test
    public void testValidTokenAuthorizesProductionRootMutation() {
        // the wired policy must not break the legitimate path: a real
        // registry-unlock token scoped to core-root authorizes the
        // atomic batch window exactly like the bootstrap tests prove
        RegistryModule root = createProductionRoot();
        assertTrue(root.requestLock().getSuccess());

        LxTokenInt token = RegistryTokenAuthorizationTest.issueSeededRegistryToken(RegistryBootstrapModule.ROOT_REGISTRY_ID);
        assertNotNull(token);

        ProcessingResult<Boolean> applied = root.mutateUnlocked(token, keyedBatch("valid", 2));
        assertTrue(applied.getSuccess(), "A valid token must authorize the batch: " + applied.getMessage());
        // reg-2 (F48): root reads are READ-gated — the registry-unlock
        // credential cannot carry READ, so the assertions present a real
        // READ-scoped token minted on the seeded manager
        LxTokenInt readToken = RegistryTokenAuthorizationTest.issueSeededRegistryReadToken(RegistryBootstrapModule.ROOT_REGISTRY_ID);
        assertEquals("value-valid-0", root.get("valid-0", readToken));
        assertEquals("value-valid-1", root.get("valid-1", readToken));
        assertEquals(RegistryLockState.LOCKED, root.getLockState(), "The prior LOCKED state must be restored after the batch.");
    }

    @Test
    public void testRevokedTokenRejectedOnProductionRoot() {
        RegistryModule root = createProductionRoot();
        assertTrue(root.requestLock().getSuccess());

        LxTokenInt token = RegistryTokenAuthorizationTest.issueSeededRegistryToken(RegistryBootstrapModule.ROOT_REGISTRY_ID);
        assertNotNull(token);

        LxTokenManagerInt tokenManager = ModuleManager.getTokenManager();
        assertNotNull(tokenManager);
        assertTrue(tokenManager.revokeToken(token.getTokenId(), "registry-test").getSuccess());

        // revocation prevents subsequent authorizations on BOTH
        // privileged entry points — the lock transition and the batch
        // window — and no state is touched
        assertFalse(root.requestUnlock(token).getSuccess());
        assertFalse(root.mutateUnlocked(token, keyedBatch("revoked", 1)).getSuccess());
        assertNull(root.get("revoked-0"));
        assertTrue(root.getEntries().isEmpty());
        assertEquals(RegistryLockState.LOCKED, root.getLockState());
    }

    @Test
    public void testExpiredTokenRejectedOnProductionRoot() {
        RegistryModule root = createProductionRoot();
        assertTrue(root.requestLock().getSuccess());

        LxTokenManagerInt tokenManager = ModuleManager.getTokenManager();
        assertNotNull(tokenManager);

        // negative TTL => the record is due-expired at issuance; the
        // lazy expiry transition fires inside validateToken under
        // TOKEN_LOCK, so the very first authorization attempt denies
        assertTrue(tokenManager.registerTokenType(new TestTokenType("rgp4b-expiring", 4, 16, -1000L, false)).getSuccess());

        Set<SecurityOperationKind> permittedOperations = new LinkedHashSet<>();
        permittedOperations.add(SecurityOperationKind.WRITE);
        LxTokenScopeInt scope = new TokenScopeModule(RegistryBootstrapModule.ROOT_REGISTRY_ID, permittedOperations);

        ProcessingResult<LxTokenInt> issued = tokenManager.issueToken("rgp4b-expiring", "rgp4b-test", scope);
        assertTrue(issued.getSuccess(), "Token issuance failed: " + issued.getMessage());
        LxTokenInt token = issued.getData();

        assertFalse(root.mutateUnlocked(token, keyedBatch("expired", 1)).getSuccess());
        assertNull(root.get("expired-0"));
        assertEquals(SecurityTokenState.EXPIRED, tokenManager.getTokenState(token.getTokenId()).getData(),
            "The denied validation must have performed the lazy expiry transition.");
        assertEquals(RegistryLockState.LOCKED, root.getLockState());
    }

    @Test
    public void testForeignScopeTokenRejectedOnProductionRoot() {
        RegistryModule root = createProductionRoot();
        assertTrue(root.requestLock().getSuccess());

        // a genuine issued credential bound to ANOTHER target: the
        // validateToken scope gate denies it for core-root even though
        // the handle and secret are real
        LxTokenInt foreignTarget = RegistryTokenAuthorizationTest.issueSeededRegistryToken("rgp4b-foreign-target");
        assertNotNull(foreignTarget);

        assertFalse(root.requestUnlock(foreignTarget).getSuccess());
        assertFalse(root.mutateUnlocked(foreignTarget, keyedBatch("foreign", 1)).getSuccess());
        assertNull(root.get("foreign-0"));

        // a credential scoped to core-root but WITHOUT the WRITE
        // operation is denied by the same scope gate for the batch path;
        // FSR-03: the "registry-unlock" type is not publicly issuable,
        // so the mint goes through the impl-only privileged channel
        LxTokenManagerInt tokenManager = ModuleManager.getTokenManager();
        assertNotNull(tokenManager);
        assertTrue(tokenManager instanceof TokenManagerModule, "The seeded token manager must be the concrete TokenManagerModule for privileged issuance.");

        Set<SecurityOperationKind> unlockOnly = new LinkedHashSet<>();
        unlockOnly.add(SecurityOperationKind.UNLOCK);
        LxTokenScopeInt scope = new TokenScopeModule(RegistryBootstrapModule.ROOT_REGISTRY_ID, unlockOnly);

        ProcessingResult<LxTokenInt> issued = ((TokenManagerModule) tokenManager).issuePrivilegedToken("registry-unlock", "rgp4b-test", scope);
        assertTrue(issued.getSuccess(), "Token issuance failed: " + issued.getMessage());

        assertFalse(root.mutateUnlocked(issued.getData(), keyedBatch("wrong-op", 1)).getSuccess());
        assertNull(root.get("wrong-op-0"));
        assertEquals(RegistryLockState.LOCKED, root.getLockState());
    }

    @Test
    public void testFailedValidationEmitsExactlyOneDenialEventAndNoPartialStructure() {
        OperationCapture capture = attachCapture();

        try {
            RegistryModule root = createProductionRoot();
            assertTrue(root.requestLock().getSuccess());

            LxTokenInt token = RegistryTokenAuthorizationTest.issueSeededRegistryToken(RegistryBootstrapModule.ROOT_REGISTRY_ID);
            assertNotNull(token);

            LxTokenManagerInt tokenManager = ModuleManager.getTokenManager();
            assertNotNull(tokenManager);
            assertTrue(tokenManager.revokeToken(token.getTokenId(), "registry-test").getSuccess());

            // drop every event emitted so far (lock transition, token
            // type registration, issuance, revocation) — only the denied
            // mutation below may produce outcomes
            capture.reset();

            ProcessingResult<Boolean> denied = root.mutateUnlocked(token, keyedBatch("denied", 2));
            assertFalse(denied.getSuccess());

            // exactly ONE registry-operation outcome for the batch —
            // the policy returns the manager's result unwrapped, so no
            // second denial event is emitted by the registry layer
            List<RegistryOperationEvent> batchEvents = new ArrayList<>();
            for (int i = 0; i < capture.REGISTRY_EVENTS.size(); i++) {
                RegistryOperationEvent event = capture.REGISTRY_EVENTS.get(i);
                if (event.getOperation() == RegistryOperationKind.MUTATION_BATCH
                    && RegistryBootstrapModule.ROOT_REGISTRY_ID.equals(event.getRegistryId()))
                    batchEvents.add(event);
            }
            assertEquals(1, batchEvents.size(), "A failed validation must emit exactly one MUTATION_BATCH outcome.");
            assertFalse(batchEvents.get(0).isSuccess());

            // and exactly ONE token-layer denial for this token — the
            // TOKEN_VALIDATION_DENIED audit event of validateToken
            List<TokenOperationEvent> tokenDenials = new ArrayList<>();
            for (int i = 0; i < capture.TOKEN_EVENTS.size(); i++) {
                TokenOperationEvent event = capture.TOKEN_EVENTS.get(i);
                if (event.getOperation() == TokenOperationKind.TOKEN_VALIDATION_DENIED
                    && token.getTokenId().equals(event.getTokenId()))
                    tokenDenials.add(event);
            }
            assertEquals(1, tokenDenials.size(), "A failed validation must emit exactly one TOKEN_VALIDATION_DENIED outcome.");

            // no partial structure: validation ran before MUTATION_LOCK,
            // so neither batch op landed and the lock state is untouched
            assertNull(root.get("denied-0"));
            assertNull(root.get("denied-1"));
            assertTrue(root.getEntries().isEmpty());
            assertEquals(RegistryLockState.LOCKED, root.getLockState());
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    @Tag("concurrency")
    public void testConcurrentRevokeVersusMutateLinearizes() throws Exception {
        // audit 4.3.7: revokeToken takes only TOKEN_LOCK; mutateUnlocked
        // validates through the same lock before MUTATION_LOCK — the
        // linearization point is the token check itself. Every round
        // must end in one of the two legal states: validate-first (the
        // whole batch applied atomically) or revoke-first (denied, zero
        // entries) — never a partial batch, never a post-revocation
        // success
        RegistryModule root = createProductionRoot();
        assertTrue(root.requestLock().getSuccess());

        LxTokenManagerInt tokenManager = ModuleManager.getTokenManager();
        assertNotNull(tokenManager);

        // reg-2 (F48): root reads are READ-gated and the registry-unlock
        // credential cannot carry READ — one reusable READ-scoped token
        // observes the batch outcome in every round
        final LxTokenInt readToken = RegistryTokenAuthorizationTest.issueSeededRegistryReadToken(RegistryBootstrapModule.ROOT_REGISTRY_ID);
        assertNotNull(readToken);

        final int rounds = 50;
        int appliedRounds = 0;
        int deniedRounds = 0;

        for (int round = 0; round < rounds; round++) {
            final LxTokenInt token = RegistryTokenAuthorizationTest.issueSeededRegistryToken(RegistryBootstrapModule.ROOT_REGISTRY_ID);
            assertNotNull(token, "Token issuance failed in round [" + round + "].");

            final RegistryMutationBatch batch = keyedBatch("lin-" + round, 3);
            final CountDownLatch start = new CountDownLatch(1);
            final AtomicReference<ProcessingResult<Boolean>> mutateOutcome = new AtomicReference<>();
            final AtomicReference<ProcessingResult<Boolean>> revokeOutcome = new AtomicReference<>();

            Thread mutator = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        start.await();
                        mutateOutcome.set(root.mutateUnlocked(token, batch));
                    }
                    catch (Exception e) {
                        mutateOutcome.set(ProcessingResult.error(LogStatus.EXCEPTION, "Exception while applying the mutation batch.", e));
                    }
                }
            });

            Thread revoker = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        start.await();
                        revokeOutcome.set(tokenManager.revokeToken(token.getTokenId(), "registry-test"));
                    }
                    catch (Exception e) {
                        revokeOutcome.set(ProcessingResult.error(LogStatus.EXCEPTION, "Exception while revoking the token.", e));
                    }
                }
            });

            mutator.start();
            revoker.start();
            start.countDown();

            mutator.join(TimeUnit.SECONDS.toMillis(60));
            revoker.join(TimeUnit.SECONDS.toMillis(60));
            assertFalse(mutator.isAlive(), "The mutator must have finished in round [" + round + "].");
            assertFalse(revoker.isAlive(), "The revoker must have finished in round [" + round + "].");

            assertTrue(revokeOutcome.get() != null && revokeOutcome.get().getSuccess(),
                "Revocation must succeed in round [" + round + "]: " + (revokeOutcome.get() != null ? revokeOutcome.get().getMessage() : "no result"));

            ProcessingResult<Boolean> applied = mutateOutcome.get();
            assertNotNull(applied, "The mutator must have produced a result in round [" + round + "].");

            if (applied.getSuccess()) {
                // validate-first linearization: the authorized batch
                // ran to completion atomically — all three entries
                // present, prior lock state restored
                appliedRounds++;
                for (int i = 0; i < 3; i++)
                    assertEquals("value-lin-" + round + "-" + i, root.get("lin-" + round + "-" + i, readToken),
                        "Batch entry [lin-" + round + "-" + i + "] is missing or torn in round [" + round + "].");
            }
            else {
                // revoke-first linearization: the validation denied
                // before MUTATION_LOCK — zero entries, lock untouched
                deniedRounds++;
                for (int i = 0; i < 3; i++)
                    assertNull(root.get("lin-" + round + "-" + i, readToken),
                        "A denied batch must leave no entries in round [" + round + "].");
            }

            assertEquals(SecurityTokenState.REVOKED, tokenManager.getTokenState(token.getTokenId()).getData(),
                "The token must end REVOKED in round [" + round + "].");
            assertEquals(RegistryLockState.LOCKED, root.getLockState());
        }

        // both interleavings are legal per D-SEC-6, so no distribution
        // is asserted — only that every round was atomic
        assertEquals(rounds, appliedRounds + deniedRounds);
    }

    // TEST SUPPORT — builds the production root registry exactly the
    // way RegistryBootstrapModule.processing() does: the
    // createWithRootRegistry factory wires RootRegistrySecurityPolicyModule
    private static RegistryModule createProductionRoot() {
        ProcessingResult<RegistryManagerModule> created = RegistryManagerModule.createWithRootRegistry(RegistryBootstrapModule.ROOT_REGISTRY_ID);
        assertTrue(created.getSuccess(), "Root registry creation failed: " + created.getMessage());

        LxRegistryInt root = created.getData().getRootRegistry();
        assertNotNull(root, "The factory must install the root registry.");
        assertTrue(root instanceof RegistryModule, "The production root must be a RegistryModule.");

        return (RegistryModule) root;
    }

    private static RegistryMutationBatch keyedBatch(
        String keyPrefix,
        int opCount
    ) {
        RegistryMutationBatch batch = new RegistryMutationBatch();
        for (int i = 0; i < opCount; i++)
            batch.addKeyedRegister("rgp4b-owner", keyPrefix + "-" + i, "value-" + keyPrefix + "-" + i);

        return batch;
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

    // INTERNAL TYPES
    // test token type: configurable issuance policy mirroring the
    // TokenManagerModuleValidationTest helper — validateScope accepts
    // any non-null scope and authorizeUse permits by default; the
    // negative-TTL variant produces a record that is due-expired at
    // issuance so the lazy expiry transition is deterministic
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

    private static final class OperationCapture implements LxLogInterceptorInt {

        private final List<RegistryOperationEvent> REGISTRY_EVENTS;
        private final List<TokenOperationEvent> TOKEN_EVENTS;

        public OperationCapture() {
            this.REGISTRY_EVENTS = new ArrayList<>();
            this.TOKEN_EVENTS = new ArrayList<>();
        }

        public void reset() {
            this.REGISTRY_EVENTS.clear();
            this.TOKEN_EVENTS.clear();
        }

        @Override
        public String getInterceptorId() {
            return "rgp4b-operation-capture";
        }

        @Override
        public ProcessingResult<LogEvent<?>> intercept(
            LogEvent<?> event
        ) {
            if (event.getData() instanceof RegistryOperationEvent)
                this.REGISTRY_EVENTS.add((RegistryOperationEvent) event.getData());

            if (event.getData() instanceof TokenOperationEvent)
                this.TOKEN_EVENTS.add((TokenOperationEvent) event.getData());

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "event intercepted.", event);
        }

    }

}
