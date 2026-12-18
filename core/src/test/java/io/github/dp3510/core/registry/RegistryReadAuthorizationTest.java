package io.github.dp3510.core.registry;
// java
import java.util.Set;
// mvn
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.registry.LxRegistryEntryInt;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.security.OwnerCredentialSecurityPolicyModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// reg-2 (audit F48/F30): the credential-carrying RegistryModule overloads
// resolve the security policy BEFORE MUTATION_LOCK and report denials in
// the per-method shape — null for get/require/getEntry, false for exists,
// empty collections for the listings. This file exercises the mechanism
// on a standalone owner-policy registry; the production wiring proofs
// (SECRET_STORE / TOKEN_STORE / root) live in the module and bootstrap
// tests
public class RegistryReadAuthorizationTest {

    @Test
    public void testReadDenialShapesWithOwnerCredentialPolicy() {
        Object credential = new Object();
        RegistryModule registry = new RegistryModule("read-gate", false, new OwnerCredentialSecurityPolicyModule(credential));

        assertTrue(registry.register("owner", "key", "value", credential).getSuccess());
        assertTrue(registry.register("owner", String.class, "typed-value", credential).getSuccess());

        // null credential: every read observes the absent-entry shape
        assertNull(registry.get("key"));
        assertNull(registry.get(String.class));
        assertFalse(registry.exists("key"));
        assertFalse(registry.exists(String.class));
        assertTrue(registry.getRegisteredKeys().isEmpty());
        assertTrue(registry.getRegisteredTypes().isEmpty());
        assertTrue(registry.getEntries().isEmpty());

        // ProcessingResult reads propagate the policy's SECURITY denial
        ProcessingResult<Object> keyedRequire = registry.require("key");
        assertFalse(keyedRequire.getSuccess());
        assertEquals(LogStatus.SECURITY, keyedRequire.getLogStatus());

        ProcessingResult<String> typedRequire = registry.require(String.class);
        assertFalse(typedRequire.getSuccess());
        assertEquals(LogStatus.SECURITY, typedRequire.getLogStatus());

        ProcessingResult<LxRegistryEntryInt> keyedEntry = registry.getEntry("key");
        assertFalse(keyedEntry.getSuccess());
        assertEquals(LogStatus.SECURITY, keyedEntry.getLogStatus());

        ProcessingResult<LxRegistryEntryInt> typedEntry = registry.getEntry(String.class);
        assertFalse(typedEntry.getSuccess());
        assertEquals(LogStatus.SECURITY, typedEntry.getLogStatus());

        // a foreign credential is denied identically — the policy matches
        // by identity, never by value
        Object foreign = new Object();
        assertNull(registry.get("key", foreign));
        assertFalse(registry.exists("key", foreign));
        assertTrue(registry.getRegisteredKeys(foreign).isEmpty());
        assertFalse(registry.require("key", foreign).getSuccess());

        // the owner credential authorizes every read shape
        assertEquals("value", registry.get("key", credential));
        assertEquals("typed-value", registry.get(String.class, credential));
        assertTrue(registry.exists("key", credential));
        assertTrue(registry.exists(String.class, credential));

        Set<String> keys = registry.getRegisteredKeys(credential);
        assertEquals(1, keys.size());
        assertTrue(keys.contains("key"));

        Set<Class<?>> types = registry.getRegisteredTypes(credential);
        assertEquals(1, types.size());
        assertTrue(types.contains(String.class));

        assertEquals(2, registry.getEntries(credential).size());
        assertTrue(registry.getEntry("key", credential).getSuccess());
        assertTrue(registry.getEntry(String.class, credential).getSuccess());
        assertTrue(registry.require("key", credential).getSuccess());
        assertTrue(registry.require(String.class, credential).getSuccess());
    }

    @Test
    public void testMutationAndLockDenialWithOwnerCredentialPolicy() {
        Object credential = new Object();
        RegistryModule registry = new RegistryModule("mutate-gate", false, new OwnerCredentialSecurityPolicyModule(credential));

        // WRITE is policy-gated on non-root registries before MUTATION_LOCK
        ProcessingResult<Boolean> deniedRegister = registry.register("intruder", "key", "value");
        assertFalse(deniedRegister.getSuccess());
        assertEquals(LogStatus.SECURITY, deniedRegister.getLogStatus());

        assertFalse(registry.register("intruder", "key", "value", new Object()).getSuccess());
        assertFalse(registry.replace("intruder", "key", "value").getSuccess());
        assertFalse(registry.remove("key").getSuccess());
        assertFalse(registry.register("intruder", String.class, "typed").getSuccess());
        assertFalse(registry.remove(String.class).getSuccess());

        // lock transitions require the credential on EVERY kind —
        // OwnerCredentialSecurityPolicyModule does not exempt LOCK the
        // way the root policy does
        assertFalse(registry.requestLock().getSuccess());
        assertFalse(registry.requestUnlock().getSuccess());
        assertFalse(registry.requestLock(new Object()).getSuccess());

        // the owner credential authorizes mutations and transitions
        assertTrue(registry.register("owner", "key", "value", credential).getSuccess());
        assertTrue(registry.requestLock(credential).getSuccess());
        assertFalse(registry.register("owner", "other", "value", credential).getSuccess(), "A LOCKED store still rejects mutations.");
        assertTrue(registry.requestUnlock(credential).getSuccess());
        assertTrue(registry.remove("key", credential).getSuccess());
    }

    @Test
    public void testSeedBatchAndClearForTestsAreCredentialGated() {
        // reg-2 review B1: applySeedBatch and clearForTests are WRITE-class
        // mutations — without the gate a foreign reference could rewrite
        // or wipe the whole store bypassing every other check
        Object credential = new Object();
        RegistryModule registry = new RegistryModule("seed-gate", false, new OwnerCredentialSecurityPolicyModule(credential));

        RegistryMutationBatch batch = new RegistryMutationBatch();
        batch.addKeyedRegister("owner", "seeded", "value");

        // null and foreign credentials are denied before any state is
        // touched — the batch must leave the store empty
        registry.applySeedBatch(batch);
        registry.applySeedBatch(batch, new Object());
        assertFalse(registry.exists("seeded", credential));

        registry.clearForTests();
        registry.clearForTests(new Object());
        assertEquals(0, registry.getEntries(credential).size());

        // the owner credential authorizes both paths
        registry.applySeedBatch(batch, credential);
        assertTrue(registry.exists("seeded", credential));
        assertEquals("value", registry.get("seeded", credential));

        registry.clearForTests(credential);
        assertFalse(registry.exists("seeded", credential));
    }

    @Test
    public void testOpenPolicySeedBatchAndClearStayPermissive() {
        // the sanctioned seed/reset consumers (ModuleManagerModule.
        // seedDefaults/resetForTests on the open-policy stores) pass a
        // null credential which the open policy permits quietly — the
        // construction-time no-ProcessingResult-emission discipline is
        // preserved because the permit is successWithoutOutput
        RegistryModule registry = new RegistryModule("open-seed", false);

        RegistryMutationBatch batch = new RegistryMutationBatch();
        batch.addKeyedRegister("owner", "seeded", "value");
        registry.applySeedBatch(batch);
        assertTrue(registry.exists("seeded"));

        registry.clearForTests();
        assertFalse(registry.exists("seeded"));
    }

    @Test
    public void testNullBoundCredentialFailsClosed() {
        // a misconstructed policy (null bound credential) must deny
        // EVERYTHING — including calls that present some object —
        // instead of accidentally permitting null-credential callers
        RegistryModule registry = new RegistryModule("fail-closed", false, new OwnerCredentialSecurityPolicyModule(null));
        Object presented = new Object();

        assertNull(registry.get("key", presented));
        assertFalse(registry.exists("key", presented));
        assertTrue(registry.getRegisteredKeys(presented).isEmpty());
        assertFalse(registry.register("owner", "key", "value", presented).getSuccess());
        assertFalse(registry.requestLock(presented).getSuccess());
    }

    @Test
    public void testMetadataAccessorsStayUngated() {
        // reg-2: getRegistryId/isRoot/getLockState/getSecurityContract are
        // metadata, not entry reads — they must keep working without any
        // credential so callers can identify and inspect the store
        Object credential = new Object();
        RegistryModule registry = new RegistryModule("meta-gate", false, new OwnerCredentialSecurityPolicyModule(credential));

        assertEquals("meta-gate", registry.getRegistryId());
        assertFalse(registry.isRoot());
        assertNotNull(registry.getLockState());
        assertNotNull(registry.getSecurityContract());
        assertNotNull(registry.getSecurityContract().getSecurityPolicy());
    }

    @Test
    public void testOpenPolicyRegistryReadsStayPermissive() {
        // F48 regression guard: the default OpenSecurityPolicyModule
        // permits READ with a null credential, so every pre-existing
        // consumer store keeps its read semantics — the gate only bites
        // where a restrictive policy is plugged in
        RegistryModule registry = new RegistryModule("open-gate", false);

        assertTrue(registry.register("owner", "key", "value").getSuccess());
        assertEquals("value", registry.get("key"));
        assertTrue(registry.exists("key"));
        assertEquals(1, registry.getRegisteredKeys().size());
        assertTrue(registry.getEntries().size() >= 1);
        assertTrue(registry.require("key").getSuccess());
    }

    @Test
    public void testSecurityOperationKindCoverage() {
        // every SecurityOperationKind is gated identically — the policy
        // receives the operation verbatim; a caller cannot smuggle a
        // read through a write-authorized path or vice versa
        Object credential = new Object();
        RegistryModule registry = new RegistryModule("kind-gate", false, new OwnerCredentialSecurityPolicyModule(credential));

        for (SecurityOperationKind kind : SecurityOperationKind.values()) {
            ProcessingResult<Boolean> permitted = registry.checkPermission(kind, credential);
            assertTrue(permitted.getSuccess(), "The owner credential must authorize [" + kind + "].");

            ProcessingResult<Boolean> denied = registry.checkPermission(kind, null);
            assertFalse(denied.getSuccess(), "A null credential must be denied for [" + kind + "].");
            assertEquals(LogStatus.SECURITY, denied.getLogStatus());
        }
    }

}
