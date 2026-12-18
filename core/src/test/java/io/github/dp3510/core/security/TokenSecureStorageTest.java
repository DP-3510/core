package io.github.dp3510.core.security;
// java
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
// mvn
import org.junit.jupiter.api.Test;
// core
// sdk
// own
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

import static org.junit.jupiter.api.Assertions.*;

// AUD-002 TOK-05 (audit §4.3.11): the mandated secure-storage guarantees
// pinned by tests — no String secret anywhere in the value objects,
// no secret material in toString/ProcessingResult/event surfaces, the
// Arrays.fill('\0') wipe verified by reflection on EVERY lifecycle end
// (revoke, lazy + sweep expiry, LxTokenSecretInt.clear(), TokenModule
// lifecycle end, failed issuance, single-use consume), private
// zeroed useSecret copies, idempotent clear, char[]-only compare and
// transfer, and token id != secret so a copied-id forgery fails
// validateToken. The secret String used for leak assertions is built
// test-side inside useSecret — production code never creates it
public class TokenSecureStorageTest {

    @Test
    public void testNoStringFieldHoldsSecretMaterial() throws Exception {
        // reflection scan of the value objects: any field whose name
        // marks it as secret material must be char[]-backed, never
        // String — ids, owners and type ids are legitimately String,
        // proof material is not
        for (Class<?> type : new Class<?>[] { TokenSecretModule.class, TokenModule.class, TokenRecordModule.class }) {
            for (Field field : type.getDeclaredFields()) {
                if (!field.getName().toUpperCase().contains("SECRET"))
                    continue;

                assertNotEquals(String.class, field.getType(),
                    type.getSimpleName() + " must not declare String field [" + field.getName() + "] for secret material.");
            }
        }

        // the char[]-backed secret holders sit exactly where expected
        assertEquals(char[].class, TokenRecordModule.class.getDeclaredField("SECRET").getType());
        assertEquals(char[].class, TokenSecretModule.class.getDeclaredField("SECRET").getType());
    }

    @Test
    public void testToStringNeverContainsSecretMaterial() throws Exception {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("leak-type", 4, 24, null, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));
        OperationCapture capture = attachCapture();

        try {
            ProcessingResult<LxTokenInt> issueResult = manager.issueToken("leak-type", "owner-a", scope);
            assertTrue(issueResult.getSuccess());
            LxTokenInt token = issueResult.getData();
            String secretText = secretAsString(token.getSecret());
            assertNotNull(secretText);

            TokenRecordModule record = manager.getRegistryStore().get(token.getTokenId(), TokenRecordModule.class, manager.storeAccessCredential());
            assertNotNull(record);

            // toString of the handle, the stored record, every emitted
            // audit event and the ProcessingResult wrappers
            assertDoesNotContainSecret("token.toString()", token.toString(), secretText);
            assertDoesNotContainSecret("record.toString()", record.toString(), secretText);
            assertDoesNotContainSecret("issueResult.toString()", issueResult.toString(), secretText);

            ProcessingResult<Boolean> validateResult = manager.validateToken(token, SecurityOperationKind.READ, "target-a");
            assertDoesNotContainSecret("validateResult.toString()", validateResult.toString(), secretText);

            List<TokenOperationEvent> events = fetchOperationEvents(capture);
            assertFalse(events.isEmpty(), "The issuance + validation must emit audit events.");
            for (int i = 0; i < events.size(); i++)
                assertDoesNotContainSecret("event[" + i + "].toString()", events.get(i).toString(), secretText);
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testProcessingResultNeverCarriesSecret() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("result-type", 4, 24, null, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));

        ProcessingResult<LxTokenInt> issueResult = manager.issueToken("result-type", "owner-a", scope);
        assertTrue(issueResult.getSuccess());
        LxTokenInt token = issueResult.getData();
        String secretText = secretAsString(token.getSecret());
        assertNotNull(secretText);

        List<ProcessingResult<?>> results = new ArrayList<>();
        results.add(issueResult);
        results.add(manager.validateToken(token, SecurityOperationKind.READ, "target-a"));
        results.add(manager.validateToken(token, SecurityOperationKind.READ, "target-b"));
        results.add(manager.validateToken(token, SecurityOperationKind.WRITE, "target-a"));
        results.add(manager.getTokenState(token.getTokenId()));
        results.add(manager.issueToken("missing-type", "owner-a", scope));
        results.add(manager.revokeToken(token.getTokenId(), "owner-a"));
        results.add(manager.sweepExpiredTokens());
        // exception path: a handle whose getTokenId explodes must still
        // produce an EXCEPTION result that carries no secret material
        results.add(manager.validateToken(new ExplodingToken(), SecurityOperationKind.READ, "target-a"));

        for (int i = 0; i < results.size(); i++) {
            ProcessingResult<?> result = results.get(i);
            assertDoesNotContainSecret("result[" + i + "].getMessage()", result.getMessage(), secretText);
            assertDoesNotContainSecret("result[" + i + "].getLog()", result.getLog(), secretText);
            assertDoesNotContainSecret("result[" + i + "].getStackTrace()", String.valueOf(result.getStackTrace()), secretText);
            assertDoesNotContainSecret("result[" + i + "].getData()", String.valueOf(result.getData()), secretText);
        }
    }

    @Test
    public void testSecretWipedOnRevokeAndExpiryTransitions() throws Exception {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("wipe-revoke", 4, 16, null, false));
        manager.registerTokenType(new TestTokenType("wipe-lazy", 4, 16, -1000L, false));
        manager.registerTokenType(new TestTokenType("wipe-sweep", 4, 16, -1000L, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));

        // issuance order matters: every issueToken runs a lazy sweep
        // pass first, so the due-expired records must be transitioned
        // BEFORE the next issuance or the sweep inside that issuance
        // performs the transition instead of the path under test
        LxTokenInt revoked = manager.issueToken("wipe-revoke", "owner-a", scope).getData();
        LxTokenInt lazyExpired = manager.issueToken("wipe-lazy", "owner-a", scope).getData();

        TokenRecordModule revokedRecord = manager.getRegistryStore().get(revoked.getTokenId(), TokenRecordModule.class, manager.storeAccessCredential());
        TokenRecordModule lazyRecord = manager.getRegistryStore().get(lazyExpired.getTokenId(), TokenRecordModule.class, manager.storeAccessCredential());
        assertNotNull(revokedRecord);
        assertNotNull(lazyRecord);

        // both masters hold live secret material while ACTIVE
        assertFalse(allZeroed(readCharArrayField(revokedRecord, "SECRET")), "The ACTIVE record must hold secret material.");
        assertFalse(allZeroed(readCharArrayField(lazyRecord, "SECRET")));

        // lazy expiry FIRST: revokeToken and every other locked
        // operation run a sweep pass before their own work, so the
        // due record must hit its lazy transition via the state read
        // before any later call can sweep it
        assertEquals(SecurityTokenState.EXPIRED, manager.getTokenState(lazyExpired.getTokenId()).getData());
        assertAllZeroed(readCharArrayField(lazyRecord, "SECRET"), "lazy expiry must wipe the record master secret.");

        // revoke: ACTIVE->REVOKED + wipe inside TOKEN_LOCK
        assertTrue(manager.revokeToken(revoked.getTokenId(), "owner-a").getSuccess());
        assertAllZeroed(readCharArrayField(revokedRecord, "SECRET"), "revoke must wipe the record master secret.");

        // sweep expiry: the explicit maintenance pass performs the
        // transition + wipe for the remaining due record
        LxTokenInt swept = manager.issueToken("wipe-sweep", "owner-a", scope).getData();
        TokenRecordModule sweptRecord = manager.getRegistryStore().get(swept.getTokenId(), TokenRecordModule.class, manager.storeAccessCredential());
        assertNotNull(sweptRecord);
        assertFalse(allZeroed(readCharArrayField(sweptRecord, "SECRET")), "The freshly issued record must hold secret material.");

        assertTrue(manager.sweepExpiredTokens().getSuccess());
        assertEquals(SecurityTokenState.EXPIRED, manager.getTokenState(swept.getTokenId()).getData());
        assertAllZeroed(readCharArrayField(sweptRecord, "SECRET"), "sweep expiry must wipe the record master secret.");
    }

    @Test
    public void testSecretWipedOnSecretClearLifecycleEndAndConsume() throws Exception {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("wipe-handle", 4, 16, null, false));
        manager.registerTokenType(new TestTokenType("wipe-single", 4, 16, null, true));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));

        // TokenModule lifecycle end: the package-private clearSecret()
        // is the handle-side terminal wipe invoked by the manager on
        // consume; calling it directly pins the same wipe + idempotence
        LxTokenInt handle = manager.issueToken("wipe-handle", "owner-a", scope).getData();
        assertTrue(handle instanceof TokenModule);
        assertFalse(handle.getSecret().isCleared());
        assertFalse(allZeroed(readHandleSecretArray((TokenModule) handle)), "The issued handle must hold secret material.");

        ((TokenModule) handle).clearSecret();
        assertTrue(handle.getSecret().isCleared(), "clearSecret() must mark the handle secret cleared.");
        assertAllZeroed(readHandleSecretArray((TokenModule) handle), "clearSecret() must wipe the handle secret copy.");

        // idempotent: a second lifecycle-end wipe is a no-op
        ((TokenModule) handle).clearSecret();
        assertTrue(handle.getSecret().isCleared());

        // LxTokenSecretInt.clear() on a standalone holder: the terminal
        // wipe is verified by reflection on the private SECRET array
        TokenSecretModule standalone = new TokenSecretModule(new char[] { 's', 'e', 'c', 'r', 'e', 't' });
        assertFalse(allZeroed(readCharArrayField(standalone, "SECRET")));
        standalone.clear();
        assertTrue(standalone.isCleared());
        assertAllZeroed(readCharArrayField(standalone, "SECRET"), "clear() must wipe the stored secret.");

        // single-use consume: validateToken flips ACTIVE->REVOKED,
        // wipes the record master AND clears the handle secret copy
        LxTokenInt single = manager.issueToken("wipe-single", "owner-a", scope).getData();
        TokenRecordModule singleRecord = manager.getRegistryStore().get(single.getTokenId(), TokenRecordModule.class, manager.storeAccessCredential());
        assertNotNull(singleRecord);

        assertTrue(manager.validateToken(single, SecurityOperationKind.READ, "target-a").getSuccess());
        assertAllZeroed(readCharArrayField(singleRecord, "SECRET"), "single-use consume must wipe the record master secret.");
        assertTrue(single.getSecret().isCleared(), "single-use consume must clear the handle secret copy.");
        assertAllZeroed(readHandleSecretArray((TokenModule) single), "single-use consume must wipe the handle secret copy.");
    }

    @Test
    public void testHandleSecretWipedOnEveryTerminalTransition() throws Exception {
        // F29: the issued handle's own TokenSecretModule copy must be
        // wiped on EVERY terminal transition — lazy expiry, sweep
        // expiry, single revoke, bulk target revoke and consume — not
        // only on single-use consume. Ordering matters: every
        // issueToken runs a lazy sweep pass before inserting, so due-
        // expired records must be transitioned by the path under test
        // before the next issuance can sweep them
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("wipe-h-revoke", 4, 16, null, false));
        manager.registerTokenType(new TestTokenType("wipe-h-mass", 4, 16, null, false));
        manager.registerTokenType(new TestTokenType("wipe-h-lazy", 4, 16, -1000L, false));
        manager.registerTokenType(new TestTokenType("wipe-h-sweep", 4, 16, -1000L, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));

        LxTokenInt revoked = manager.issueToken("wipe-h-revoke", "owner-a", scope).getData();
        LxTokenInt massA = manager.issueToken("wipe-h-mass", "owner-a", scope).getData();
        LxTokenInt massB = manager.issueToken("wipe-h-mass", "owner-b", scope).getData();
        // the lazy-expiry probe is issued LAST of the non-due batch so
        // no later issuance sweeps it before the state read under test
        LxTokenInt lazyExpired = manager.issueToken("wipe-h-lazy", "owner-a", scope).getData();

        // every issued handle starts with live secret material
        assertFalse(revoked.getSecret().isCleared());
        assertFalse(massA.getSecret().isCleared());
        assertFalse(massB.getSecret().isCleared());
        assertFalse(lazyExpired.getSecret().isCleared());
        assertFalse(allZeroed(readHandleSecretArray((TokenModule) revoked)), "The ACTIVE handle must hold secret material.");
        assertFalse(allZeroed(readHandleSecretArray((TokenModule) lazyExpired)));

        // lazy expiry via the authoritative state read: EXPIRED
        // transition must wipe the handle copy too
        assertEquals(SecurityTokenState.EXPIRED, manager.getTokenState(lazyExpired.getTokenId()).getData());
        assertTrue(lazyExpired.getSecret().isCleared(), "Lazy expiry must clear the handle secret copy.");
        assertAllZeroed(readHandleSecretArray((TokenModule) lazyExpired), "Lazy expiry must wipe the handle secret array.");

        // sweep expiry: issued after the lazy probe so its own
        // issuance sweep cannot pre-transition it; the explicit sweep
        // performs the transition + handle wipe
        LxTokenInt swept = manager.issueToken("wipe-h-sweep", "owner-a", scope).getData();
        assertFalse(swept.getSecret().isCleared());
        assertTrue(manager.sweepExpiredTokens().getSuccess());
        assertEquals(SecurityTokenState.EXPIRED, manager.getTokenState(swept.getTokenId()).getData());
        assertTrue(swept.getSecret().isCleared(), "Sweep expiry must clear the handle secret copy.");
        assertAllZeroed(readHandleSecretArray((TokenModule) swept), "Sweep expiry must wipe the handle secret array.");

        // single revoke by the owner
        assertTrue(manager.revokeToken(revoked.getTokenId(), "owner-a").getSuccess());
        assertTrue(revoked.getSecret().isCleared(), "Revoke must clear the handle secret copy.");
        assertAllZeroed(readHandleSecretArray((TokenModule) revoked), "Revoke must wipe the handle secret array.");

        // repeated revoke is rejected (not-active) and the handle
        // stays wiped — the transition wipe is idempotent
        assertFalse(manager.revokeToken(revoked.getTokenId(), "owner-a").getSuccess());
        assertTrue(revoked.getSecret().isCleared());
        assertAllZeroed(readHandleSecretArray((TokenModule) revoked), "A repeated revoke must leave the handle secret wiped.");

        // bulk target revoke, owner-scoped: massA (owner-a) is wiped,
        // massB (owner-b) is untouched and keeps its secret
        assertTrue(manager.revokeTokensForTarget("target-a", "owner-a").getSuccess());
        assertTrue(massA.getSecret().isCleared(), "Bulk revoke must clear the handle secret copy.");
        assertAllZeroed(readHandleSecretArray((TokenModule) massA), "Bulk revoke must wipe the handle secret array.");
        assertFalse(massB.getSecret().isCleared(), "A token the revoker may not revoke must keep its handle secret.");
        assertFalse(allZeroed(readHandleSecretArray((TokenModule) massB)));
        assertEquals(SecurityTokenState.ACTIVE, manager.getTokenState(massB.getTokenId()).getData());

        // the second owner's bulk revoke wipes the remaining handle
        assertTrue(manager.revokeTokensForTarget("target-a", "owner-b").getSuccess());
        assertTrue(massB.getSecret().isCleared(), "The second bulk revoke must clear the remaining handle secret copy.");
        assertAllZeroed(readHandleSecretArray((TokenModule) massB), "The second bulk revoke must wipe the handle secret array.");
    }

    @Test
    public void testIssuedHandleTrackingIsBoundedAndPurged() throws Exception {
        // F29 boundedness: ISSUED_HANDLES tracks one weak reference per
        // issued handle; a terminal transition drops the entry and a
        // handle cleared through the package-private path is purged by
        // the next locked lifecycle pass — the map must never grow
        // past the set of live issued handles
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("track-type", 0, 16, null, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));

        LxTokenInt first = manager.issueToken("track-type", "owner-a", scope).getData();
        LxTokenInt second = manager.issueToken("track-type", "owner-b", scope).getData();
        assertNotNull(first);
        assertNotNull(second);

        Map<?, ?> issuedHandles = readIssuedHandles(manager);
        assertEquals(2, issuedHandles.size(), "Each issued handle must be tracked exactly once.");
        assertTrue(issuedHandles.containsKey(first.getTokenId()));
        assertTrue(issuedHandles.containsKey(second.getTokenId()));

        // a terminal transition wipes the handle AND drops its entry
        assertTrue(manager.revokeToken(first.getTokenId(), "owner-a").getSuccess());
        assertEquals(1, issuedHandles.size(), "The wiped handle's tracking entry must be dropped.");
        assertFalse(issuedHandles.containsKey(first.getTokenId()));

        // a handle cleared outside the transition path (the
        // package-private clearSecret used by tests) is purged by the
        // next locked lifecycle pass even though its record stays
        // ACTIVE — the tracking entry must not linger
        ((TokenModule) second).clearSecret();
        assertTrue(manager.sweepExpiredTokens().getSuccess());
        assertTrue(issuedHandles.isEmpty(), "Cleared handle references must be purged from the tracking map.");
        assertEquals(SecurityTokenState.ACTIVE, manager.getTokenState(second.getTokenId()).getData(),
            "The purge removes only the tracking entry — the record lifecycle is untouched.");
    }

    @Test
    public void testFailedIssuanceLeavesNoSecretResidue() throws Exception {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("wipe-fail", 4, 16, null, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));

        // LOCK the backing store so the record insert is rejected —
        // the compensating path removes the record and wipes the
        // master secret; the uninserted record is not externally
        // reachable, so the wipe primitive it invokes is pinned
        // directly below on a same-package record instance
        assertTrue(manager.getRegistryStore().requestLock(manager.storeAccessCredential()).getSuccess());

        ProcessingResult<LxTokenInt> rejected = manager.issueToken("wipe-fail", "owner-a", scope);
        assertFalse(rejected.getSuccess());

        assertTrue(manager.getRegistryStore().requestUnlock(manager.storeAccessCredential()).getSuccess());

        // nothing was stored: no ids, no active count, no residue
        assertTrue(manager.getTokenIds(SecurityTokenState.ACTIVE).isEmpty());
        assertEquals(0, manager.getActiveTokenCount("wipe-fail"));
        assertTrue(manager.getRegistryStore().getRegisteredKeys(manager.storeAccessCredential()).isEmpty());

        // the wipe primitive used by the compensating cleanup path:
        // TokenRecordModule.wipeSecret() must zero the master array
        char[] knownSecret = new char[] { 'f', 'a', 'i', 'l', 'e', 'd' };
        TokenRecordModule orphan = new TokenRecordModule(
            "tok-orphan",
            "wipe-fail",
            "owner-a",
            SecurityTokenState.ACTIVE,
            0L,
            null,
            scope,
            knownSecret
        );
        assertFalse(allZeroed(readCharArrayField(orphan, "SECRET")), "The record ctor must retain a defensive secret copy.");

        orphan.wipeSecret();
        assertAllZeroed(readCharArrayField(orphan, "SECRET"), "wipeSecret() must zero the record master secret.");

        // and a fresh issuance still succeeds — no partial state
        ProcessingResult<LxTokenInt> issued = manager.issueToken("wipe-fail", "owner-a", scope);
        assertTrue(issued.getSuccess());
        assertEquals(1, manager.getActiveTokenCount("wipe-fail"));
    }

    @Test
    public void testUseSecretCopyIsPrivateAndZeroed() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("copy-type", 4, 16, null, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));

        LxTokenInt token = manager.issueToken("copy-type", "owner-a", scope).getData();
        final LxTokenSecretInt secret = token.getSecret();
        final String originalText = secretAsString(secret);
        assertNotNull(originalText);

        // mutating the private copy must not corrupt the stored
        // secret; the array reference is retained ONLY to prove the
        // finally-wipe (test-side violation of the no-retain contract,
        // by design — same pattern as TokenSecretModuleTest)
        final char[][] retained = new char[1][];
        secret.useSecret(new LxTokenSecretInt.TokenSecretAction() {
            @Override
            public void execute(char[] copy) {
                retained[0] = copy;
                Arrays.fill(copy, 'z');
            }
        });

        assertNotNull(retained[0]);
        assertAllZeroed(retained[0], "The useSecret copy must be zeroed after the action returns.");

        final String[] reread = new String[1];
        secret.useSecret(new LxTokenSecretInt.TokenSecretAction() {
            @Override
            public void execute(char[] copy) {
                reread[0] = new String(copy);
            }
        });
        assertEquals(originalText, reread[0], "Mutating the private copy must not affect the stored secret.");

        // the copy is zeroed in finally even when the action throws —
        // useSecret reports through ProcessingResult and never
        // propagates the action failure
        final char[][] retainedOnThrow = new char[1][];
        secret.useSecret(new LxTokenSecretInt.TokenSecretAction() {
            @Override
            public void execute(char[] copy) {
                retainedOnThrow[0] = copy;
                throw new RuntimeException("action failure");
            }
        });
        assertNotNull(retainedOnThrow[0]);
        assertAllZeroed(retainedOnThrow[0], "The useSecret copy must be zeroed in finally even when the action throws.");
    }

    @Test
    public void testClearIsIdempotentAndPostClearUseSecretNoOps() {
        // isCleared transitions false -> true exactly once; clear()
        // and the TokenModule lifecycle-end wipe are idempotent; a
        // post-clear useSecret is a no-op that never resurrects the
        // wiped material into a fresh copy
        TokenSecretModule secretModule = new TokenSecretModule(new char[] { '1', '2', '3' });
        assertFalse(secretModule.isCleared());

        secretModule.clear();
        assertTrue(secretModule.isCleared());
        secretModule.clear();
        assertTrue(secretModule.isCleared());

        final boolean[] actionRan = new boolean[1];
        secretModule.useSecret(new LxTokenSecretInt.TokenSecretAction() {
            @Override
            public void execute(char[] copy) {
                actionRan[0] = true;
            }
        });
        assertFalse(actionRan[0], "useSecret must be a no-op once the secret is cleared.");

        // a null secret constructs an already-cleared holder
        assertTrue(new TokenSecretModule(null).isCleared());

        // the handle-side lifecycle-end wipe behaves identically
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("idem-type", 4, 16, null, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));
        LxTokenInt token = manager.issueToken("idem-type", "owner-a", scope).getData();
        assertTrue(token instanceof TokenModule);

        ((TokenModule) token).clearSecret();
        assertTrue(token.getSecret().isCleared());
        ((TokenModule) token).clearSecret();
        assertTrue(token.getSecret().isCleared());

        final boolean[] handleActionRan = new boolean[1];
        token.getSecret().useSecret(new LxTokenSecretInt.TokenSecretAction() {
            @Override
            public void execute(char[] copy) {
                handleActionRan[0] = true;
            }
        });
        assertFalse(handleActionRan[0], "useSecret on a lifecycle-ended handle must be a no-op.");
    }

    @Test
    public void testSecretComparisonAndTransferAreCharArrayOnly() throws Exception {
        // the compare and generation helpers take and return char[]
        // only — no String representation is ever created for
        // comparison or transfer (code-level pin via reflection on
        // the declared signatures)
        Method compare = TokenSecretModule.class.getDeclaredMethod("constantTimeEquals", char[].class, char[].class);
        assertEquals(boolean.class, compare.getReturnType());

        Method generate = TokenSecretModule.class.getDeclaredMethod("generate", int.class);
        assertEquals(char[].class, generate.getReturnType());

        Method useSecret = TokenSecretModule.class.getDeclaredMethod("useSecret", LxTokenSecretInt.TokenSecretAction.class);
        assertNotNull(useSecret);

        Method action = LxTokenSecretInt.TokenSecretAction.class.getDeclaredMethod("execute", char[].class);
        assertEquals(void.class, action.getReturnType());

        // record/handle secret accessors are char[]-typed too
        assertEquals(char[].class, TokenRecordModule.class.getDeclaredMethod("copySecret").getReturnType());
        assertEquals(char[].class, TokenRecordModule.class.getDeclaredMethod("secretForValidation").getReturnType());
        assertEquals(void.class, TokenRecordModule.class.getDeclaredMethod("wipeSecret").getReturnType());
    }

    @Test
    public void testTokenIdIsNotTheSecret() throws Exception {
        // the id is a String identifier; the proof material is
        // char[]-backed — a forged handle carrying the copied id but
        // no matching secret fails validateToken by construction
        assertEquals(String.class, TokenModule.class.getDeclaredField("TOKEN_ID").getType());
        assertEquals(String.class, TokenRecordModule.class.getDeclaredField("TOKEN_ID").getType());
        assertEquals(char[].class, TokenRecordModule.class.getDeclaredField("SECRET").getType());

        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("forge-type", 4, 16, null, false));
        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));

        LxTokenInt real = manager.issueToken("forge-type", "owner-a", scope).getData();
        String secretText = secretAsString(real.getSecret());
        assertNotNull(secretText);

        // the public id is not and cannot be the secret
        assertNotEquals(secretText, real.getTokenId());
        assertFalse(real.getTokenId().contains(secretText));

        // forgery 1: copied id + unrelated secret copy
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
        Arrays.fill(wrongSecret, '\0');
        assertFalse(manager.validateToken(forged, SecurityOperationKind.READ, "target-a").getSuccess(),
            "A handle with a copied id but a non-matching secret must fail validation.");

        // forgery 2: the id itself used AS the secret — id != secret
        LxTokenInt idAsSecret = new TokenModule(
            real.getTokenId(),
            real.getTokenTypeId(),
            real.getOwner(),
            SecurityTokenState.ACTIVE,
            real.getIssuedAtMicros(),
            real.getExpiresAtMicros(),
            real.getScope(),
            real.getTokenId().toCharArray(),
            manager,
            false
        );
        assertFalse(manager.validateToken(idAsSecret, SecurityOperationKind.READ, "target-a").getSuccess(),
            "The token id used as secret material must fail validation.");

        // the real handle still validates — the denials consumed
        // nothing and corrupted nothing
        assertTrue(manager.validateToken(real, SecurityOperationKind.READ, "target-a").getSuccess());
        assertEquals(SecurityTokenState.ACTIVE, manager.getTokenState(real.getTokenId()).getData());
    }

    // INTERNAL TYPES
    // test token type: configurable issuance policy; validateScope
    // accepts by default and authorizeUse always permits — same shape
    // as the TOK-03/TOK-04 test doubles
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

    // a handle whose id accessor explodes — used to prove the
    // EXCEPTION ProcessingResult path still carries no secret
    private static final class ExplodingToken implements LxTokenInt {

        @Override
        public String getTokenId() { throw new RuntimeException("probe failure"); }

        @Override
        public String getTokenTypeId() { return "exploding-type"; }

        @Override
        public String getOwner() { return "owner-a"; }

        @Override
        public SecurityTokenState getState() { return SecurityTokenState.ACTIVE; }

        @Override
        public long getIssuedAtMicros() { return 0L; }

        @Override
        public Long getExpiresAtMicros() { return null; }

        @Override
        public LxTokenScopeInt getScope() { return null; }

        @Override
        public LxTokenSecretInt getSecret() { return null; }

    }

    // TOOLS
    // test-side secret extraction: builds a String of the secret
    // INSIDE useSecret purely so leak assertions have something to
    // search for — production code never creates this String
    private static String secretAsString(
        LxTokenSecretInt secret
    ) {
        final String[] captured = new String[1];
        secret.useSecret(new LxTokenSecretInt.TokenSecretAction() {
            @Override
            public void execute(char[] copy) {
                captured[0] = new String(copy);
            }
        });
        return captured[0];
    }

    private static void assertDoesNotContainSecret(
        String label,
        String text,
        String secretText
    ) {
        assertNotNull(text, label + " must not be null.");
        assertFalse(text.contains(secretText), label + " must not contain secret material.");
    }

    private static void assertAllZeroed(
        char[] array,
        String message
    ) {
        assertNotNull(array);
        for (int i = 0; i < array.length; i++)
            assertEquals('\0', array[i], message + " [index " + i + "]");
    }

    private static boolean allZeroed(
        char[] array
    ) {
        if (array == null)
            return true;

        for (int i = 0; i < array.length; i++) {
            if (array[i] != '\0')
                return false;
        }

        return true;
    }

    // reflection read of a private char[] field — the wipe
    // verification mandated by TOK-05 reads the live array directly
    private static char[] readCharArrayField(
        Object target,
        String fieldName
    ) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        return (char[]) field.get(target);
    }

    // the issued handle's SECRET field is a TokenSecretModule holder;
    // unwrap it to reach the char[] master copy
    private static char[] readHandleSecretArray(
        TokenModule token
    ) throws Exception {
        Field holderField = TokenModule.class.getDeclaredField("SECRET");
        holderField.setAccessible(true);
        TokenSecretModule holder = (TokenSecretModule) holderField.get(token);
        return readCharArrayField(holder, "SECRET");
    }

    // reflection read of the manager's ISSUED_HANDLES weak-reference
    // tracking map — the F29 boundedness assertions inspect the live
    // map so entry add/drop/purge is pinned directly
    private static Map<?, ?> readIssuedHandles(
        TokenManagerModule manager
    ) throws Exception {
        Field field = TokenManagerModule.class.getDeclaredField("ISSUED_HANDLES");
        field.setAccessible(true);
        return (Map<?, ?>) field.get(manager);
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
            return "tok05-operation-capture";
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
