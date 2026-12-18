package io.github.dp3510.core.security;
// java
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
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
    public void testRegisterTokenTypeConvertsThrowingTypeIdRead() {
        // FSR-03 F2: getTypeId() is foreign SPI — a throwing
        // implementation must convert to a clean error ProcessingResult
        // (EXCEPTION status, TOKEN_TYPE_REGISTERED audit event), never
        // escape as a raw exception
        TokenManagerModule manager = new TokenManagerModule();
        OperationCapture capture = attachCapture();

        try {
            LxTokenTypeInt throwingType = new LxTokenTypeInt() {
                @Override
                public String getTypeId() {
                    throw new RuntimeException("hostile type id read");
                }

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
                    return ProcessingResult.success(LogStatus.INFO, "accepted.", Boolean.TRUE);
                }

                @Override
                public ProcessingResult<Boolean> authorizeUse(
                    LxTokenInt token,
                    SecurityOperationKind operation,
                    String targetSecurityId
                ) {
                    return ProcessingResult.success(LogStatus.INFO, "authorized.", Boolean.TRUE);
                }
            };

            ProcessingResult<Boolean> result = manager.registerTokenType(throwingType);
            assertNotNull(result, "A throwing getTypeId() must still produce a result object.");
            assertFalse(result.getSuccess());
            assertEquals(LogStatus.EXCEPTION, result.getLogStatus());

            // nothing was registered under any id
            assertFalse(manager.requireTokenType("hostile type id read").getSuccess());

            List<TokenOperationEvent> events = fetchOperationEvents(capture);
            assertEquals(1, events.size(), "Exactly one TOKEN_TYPE_REGISTERED failure event.");
            assertEquals(TokenOperationKind.TOKEN_TYPE_REGISTERED, events.get(0).getOperation());
            assertFalse(events.get(0).isSuccess());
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
            // AUD-SEC-001: the issued scope is an immutable
            // TokenScopeModule snapshot normalized at issuance — never
            // the caller-supplied instance itself
            assertNotSame(scope, token.getScope());
            assertEquals("target-a", token.getScope().getTargetSecurityId());
            assertTrue(token.getScope().permits(SecurityOperationKind.WRITE, "target-a"));
            assertFalse(token.getScope().permits(SecurityOperationKind.READ, "target-a"));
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
        assertTrue(manager.getRegistryStore().requestLock(manager.storeAccessCredential()).getSuccess());

        ProcessingResult<LxTokenInt> rejected = manager.issueToken("store-type", "owner-a", scope);
        assertFalse(rejected.getSuccess());

        // nothing was stored: no ids, no active count, empty key set
        assertTrue(manager.getTokenIds(SecurityTokenState.ACTIVE).isEmpty());
        assertEquals(0, manager.getActiveTokenCount("store-type"));
        assertTrue(manager.getRegistryStore().getRegisteredKeys(manager.storeAccessCredential()).isEmpty());

        // after unlock a fresh issuance succeeds — proving the failed
        // attempt left no partial state behind
        assertTrue(manager.getRegistryStore().requestUnlock(manager.storeAccessCredential()).getSuccess());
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
        TokenRecordModule recordBefore = manager.getRegistryStore().get(tokenId, TokenRecordModule.class, manager.storeAccessCredential());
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
    public void testTokenTypeScalarsBoundAtRegistration() {
        TokenManagerModule manager = new TokenManagerModule();
        // registration-time values: secret length 8, no TTL, not
        // single-use, active limit 1
        ChangingTokenType type = new ChangingTokenType("changing-type", 1);
        assertTrue(manager.registerTokenType(type).getSuccess());

        // mutate every cheap scalar AND the limit AFTER registration —
        // the snapshot scalars must keep their registration-time
        // values while getMaxActiveTokens stays a live per-call read
        type.secretLengthChars = 24;
        type.defaultTtlMicros = 1000000L;
        type.singleUse = true;
        type.maxActiveTokens = 0;

        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));

        ProcessingResult<LxTokenInt> issueResult = manager.issueToken("changing-type", "owner-a", scope);
        assertTrue(issueResult.getSuccess());
        LxTokenInt token = issueResult.getData();

        // bound DEFAULT_TTL_MICROS: the registration value null means
        // no expiry even though the type now reports a TTL
        assertNull(token.getExpiresAtMicros());

        // bound SECRET_LENGTH_CHARS: the issued secret has the
        // registration length 8, not the mutated 24
        final int[] secretLength = new int[1];
        token.getSecret().useSecret(new LxTokenSecretInt.TokenSecretAction() {
            @Override
            public void execute(
                char[] secret
            ) {
                secretLength[0] = secret.length;
            }
        });
        assertEquals(8, secretLength[0]);

        // live getMaxActiveTokens: the registration value 1 would have
        // rejected a second issuance, the mutated 0 (unlimited) lets it
        // through — proving the limit is resolved per call, not bound
        assertTrue(manager.issueToken("changing-type", "owner-b", scope).getSuccess());

        // bound SINGLE_USE: the registration value false means a
        // successful validation does NOT consume the token even though
        // the type now reports single-use
        assertTrue(manager.validateToken(token, SecurityOperationKind.READ, "target-a").getSuccess());
        assertEquals(SecurityTokenState.ACTIVE, manager.getTokenState(token.getTokenId()).getData());
        assertTrue(manager.validateToken(token, SecurityOperationKind.READ, "target-a").getSuccess());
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

    @Test
    public void testIssuanceSpiRunsOutsideTokenLock() throws Exception {
        // AUD-SEC-003b / D-TSM-03: validateScope, getMaxActiveTokens and
        // the scope normalization getters are user SPI and must run in
        // the lock-free phase A — a parked validateScope must NOT hold
        // TOKEN_LOCK, so concurrent token operations linearize freely
        TokenManagerModule manager = new TokenManagerModule();
        final CountDownLatch scopeEntered = new CountDownLatch(1);
        final CountDownLatch scopeRelease = new CountDownLatch(1);
        BlockingScopeType blockingType = new BlockingScopeType("blocking-type", manager, scopeEntered, scopeRelease);
        assertTrue(manager.registerTokenType(blockingType).getSuccess());
        assertTrue(manager.registerTokenType(new TestTokenType("free-type", 4, 16, null, false)).getSuccess());
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));

        final AtomicReference<ProcessingResult<LxTokenInt>> blockedResult = new AtomicReference<>();
        Thread issuer = new Thread(new Runnable() {
            @Override
            public void run() {
                blockedResult.set(manager.issueToken("blocking-type", "owner-a", scope));
            }
        });
        issuer.start();

        // the foreign validateScope SPI is now parked in phase A
        assertTrue(scopeEntered.await(30, TimeUnit.SECONDS), "validateScope was not reached.");

        // the monitor must be free: a full unrelated issuance completes
        // on another thread while the SPI is still blocked — under the
        // old single-monitor design it would queue behind the park
        final AtomicReference<ProcessingResult<LxTokenInt>> otherResult = new AtomicReference<>();
        Thread otherIssuer = new Thread(new Runnable() {
            @Override
            public void run() {
                otherResult.set(manager.issueToken("free-type", "owner-b", scope));
            }
        });
        otherIssuer.start();
        otherIssuer.join(TimeUnit.SECONDS.toMillis(30));
        assertFalse(otherIssuer.isAlive(), "A concurrent issuance queued behind the parked validateScope SPI — user code still runs inside TOKEN_LOCK.");
        assertNotNull(otherResult.get());
        assertTrue(otherResult.get().getSuccess(), "The concurrent issuance must succeed while validateScope is blocked.");

        // a direct locked read also proceeds during the SPI park
        assertEquals(SecurityTokenState.ACTIVE, manager.getTokenState(otherResult.get().getData().getTokenId()).getData());

        scopeRelease.countDown();
        issuer.join(TimeUnit.SECONDS.toMillis(60));
        assertFalse(issuer.isAlive(), "The blocked issuance did not finish after release.");
        assertNotNull(blockedResult.get());
        assertTrue(blockedResult.get().getSuccess());
        assertTrue(blockingType.isReentrantCallSucceeded(), "validateScope must be able to call back into the manager lock-free.");
    }

    @Test
    public void testIssueTokenLockedRejectsOnHolderIdentityMismatch() throws Exception {
        // AUD-SEC-003b / D-TSM-03 phase-B recheck: the registration
        // holder bound by the lock-free phase A must be IDENTICAL to
        // the live TOKEN_TYPES entry at commit time — a type that
        // appeared inside the pre-lock/lock gap was never policy-
        // evaluated and must not issue. Driven through the private
        // locked section directly because the gap is not reachable
        // deterministically through the public entry point
        TokenManagerModule manager = new TokenManagerModule();
        TestTokenType type = new TestTokenType("shifted-type", 4, 16, null, false);
        assertTrue(manager.registerTokenType(type).getSuccess());
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));

        Class<?> holderClass = Class.forName("io.github.dp3510.core.security.TokenManagerModule$RegisteredTokenType");
        Class<?> planClass = Class.forName("io.github.dp3510.core.security.TokenManagerModule$IssuancePlan");
        Class<?> deferredClass = Class.forName("io.github.dp3510.core.security.TokenManagerModule$DeferredResult");

        Constructor<?> holderCtor = holderClass.getDeclaredConstructor(LxTokenTypeInt.class, int.class, Long.class, boolean.class, boolean.class, boolean.class);
        holderCtor.setAccessible(true);
        Constructor<?> planCtor = planClass.getDeclaredConstructor(holderClass, TokenScopeModule.class, int.class, int.class, int.class);
        planCtor.setAccessible(true);
        Constructor<?> deferredCtor = deferredClass.getDeclaredConstructor();
        deferredCtor.setAccessible(true);
        Method locked = TokenManagerModule.class.getDeclaredMethod("issueTokenLocked", String.class, String.class, planClass, deferredClass, List.class);
        locked.setAccessible(true);
        Field successField = deferredClass.getDeclaredField("success");
        successField.setAccessible(true);
        Field detailField = deferredClass.getDeclaredField("detail");
        detailField.setAccessible(true);

        // phase A saw NO registration (null holder) but the type is
        // live at commit time — the gap registration must not issue
        // under an unverified holder
        Object nullHolderPlan = planCtor.newInstance(null, scope, 0, 0, 0);
        Object deferredNull = deferredCtor.newInstance();
        locked.invoke(manager, "shifted-type", "owner-a", nullHolderPlan, deferredNull, new ArrayList<TokenRecordModule>());
        assertEquals(Boolean.FALSE, successField.get(deferredNull));
        assertEquals("type-changed", detailField.get(deferredNull));

        // phase A bound a DIFFERENT holder instance for the same type
        // id — the defensive identity recheck rejects equally
        Object staleHolder = holderCtor.newInstance(new TestTokenType("shifted-type", 4, 16, null, false), 16, null, false, true, false);
        Object stalePlan = planCtor.newInstance(staleHolder, scope, 0, 32, 16);
        Object deferredStale = deferredCtor.newInstance();
        locked.invoke(manager, "shifted-type", "owner-a", stalePlan, deferredStale, new ArrayList<TokenRecordModule>());
        assertEquals(Boolean.FALSE, successField.get(deferredStale));
        assertEquals("type-changed", detailField.get(deferredStale));

        // an unregistered type still reports the unchanged detail
        Object deferredMissing = deferredCtor.newInstance();
        locked.invoke(manager, "missing-type", "owner-a", nullHolderPlan, deferredMissing, new ArrayList<TokenRecordModule>());
        assertEquals(Boolean.FALSE, successField.get(deferredMissing));
        assertEquals("unknown-type", detailField.get(deferredMissing));

        // fail-closed: no active token and no ACTIVE id residue
        assertEquals(0, manager.getActiveTokenCount("shifted-type"));
        assertTrue(manager.getTokenIds(SecurityTokenState.ACTIVE).isEmpty());
    }

    @Test
    public void testRegistryStoreDeniesAccessWithoutOwnerCredential() {
        // reg-2 (audit F30): the TOKEN_STORE carries an
        // OwnerCredentialSecurityPolicyModule — every entry point on the
        // store reference obtained through getRegistryStore() (the same
        // instance the registry manager hands out under
        // "core-token-registry") is policy-gated, so a caller WITHOUT the
        // owner credential observes only denial shapes even though the
        // record itself holds secret material
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("gate-type", 4, 16, null, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));
        ProcessingResult<LxTokenInt> issued = manager.issueToken("gate-type", "owner-a", scope);
        assertTrue(issued.getSuccess());
        String tokenId = issued.getData().getTokenId();

        io.github.dp3510.core.registry.RegistryModule store = manager.getRegistryStore();

        // null credential: reads return the absent-entry shapes
        assertNull(store.get(tokenId, TokenRecordModule.class));
        assertFalse(store.exists(tokenId));
        assertTrue(store.getRegisteredKeys().isEmpty());
        assertTrue(store.getEntries().isEmpty());

        // mutations, lock transitions and the batch/wipe escapes are
        // denied with SECURITY (reg-2 review B1)
        assertFalse(store.register("intruder", tokenId, issued.getData()).getSuccess());
        assertFalse(store.remove(tokenId).getSuccess());
        assertFalse(store.requestLock().getSuccess());
        assertFalse(store.requestUnlock().getSuccess());

        io.github.dp3510.core.registry.RegistryMutationBatch wipe = new io.github.dp3510.core.registry.RegistryMutationBatch();
        wipe.addKeyedRemove(tokenId);
        store.applySeedBatch(wipe);
        store.applySeedBatch(wipe, new Object());
        store.clearForTests();
        store.clearForTests(new Object());
        assertNotNull(store.get(tokenId, TokenRecordModule.class, manager.storeAccessCredential()), "Denied seed/clear calls must leave the store untouched.");

        // a foreign credential is denied identically — identity match only
        assertNull(store.get(tokenId, TokenRecordModule.class, new Object()));
        assertFalse(store.exists(tokenId, new Object()));

        // the owner credential keeps every store flow working — this is
        // the same reference the module itself uses internally
        assertNotNull(store.get(tokenId, TokenRecordModule.class, manager.storeAccessCredential()));
        assertTrue(store.exists(tokenId, manager.storeAccessCredential()));
        assertFalse(store.getRegisteredKeys(manager.storeAccessCredential()).isEmpty());
        assertTrue(store.requestLock(manager.storeAccessCredential()).getSuccess());
        assertTrue(store.requestUnlock(manager.storeAccessCredential()).getSuccess());

        // and the module surface is unaffected by the store gate
        assertTrue(manager.validateToken(issued.getData(), SecurityOperationKind.READ, "target-a").getSuccess());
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

    // AUD-SEC-003a test double: every cheap scalar and the active limit
    // are mutable so a test can flip them after registration and prove
    // which values issuance/validation honor
    private static class ChangingTokenType extends TestTokenType {

        private int secretLengthChars;
        private Long defaultTtlMicros;
        private boolean singleUse;
        private int maxActiveTokens;

        public ChangingTokenType(
            String typeId,
            int maxActiveTokens
        ) {
            super(typeId, maxActiveTokens, 8, null, false);
            this.secretLengthChars = 8;
            this.defaultTtlMicros = null;
            this.singleUse = false;
            this.maxActiveTokens = maxActiveTokens;
        }

        @Override
        public int getMaxActiveTokens() { return this.maxActiveTokens; }

        @Override
        public int getSecretLengthChars() { return this.secretLengthChars; }

        @Override
        public Long getDefaultTtlMicros() { return this.defaultTtlMicros; }

        @Override
        public boolean isSingleUse() { return this.singleUse; }

    }

    // AUD-SEC-003b test double: validateScope parks on caller-supplied
    // latches so a test can prove the issuance SPI phase holds no
    // TOKEN_LOCK; once released it makes a re-entrant manager call to
    // prove callbacks may use the manager lock-free
    private static class BlockingScopeType implements LxTokenTypeInt {

        private final String TYPE_ID;
        private final TokenManagerModule MANAGER;
        private final CountDownLatch SCOPE_ENTERED;
        private final CountDownLatch SCOPE_RELEASE;
        private volatile boolean reentrantCallSucceeded;

        public BlockingScopeType(
            String typeId,
            TokenManagerModule manager,
            CountDownLatch scopeEntered,
            CountDownLatch scopeRelease
        ) {
            this.TYPE_ID = typeId;
            this.MANAGER = manager;
            this.SCOPE_ENTERED = scopeEntered;
            this.SCOPE_RELEASE = scopeRelease;
        }

        public boolean isReentrantCallSucceeded() { return this.reentrantCallSucceeded; }

        @Override
        public String getTypeId() { return this.TYPE_ID; }

        @Override
        public int getMaxActiveTokens() { return 0; }

        @Override
        public int getSecretLengthChars() { return 16; }

        @Override
        public Long getDefaultTtlMicros() { return null; }

        @Override
        public boolean isSingleUse() { return false; }

        @Override
        public ProcessingResult<Boolean> validateScope(
            LxTokenScopeInt scope
        ) {
            this.SCOPE_ENTERED.countDown();
            try {
                this.SCOPE_RELEASE.await(60, TimeUnit.SECONDS);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return ProcessingResult.error(LogStatus.EXCEPTION, "Interrupted while waiting for the test release latch.", e);
            }

            // re-entrant manager call from inside the SPI: must not
            // deadlock and must observe ordinary manager behavior
            this.reentrantCallSucceeded = this.MANAGER.sweepExpiredTokens().getSuccess();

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
