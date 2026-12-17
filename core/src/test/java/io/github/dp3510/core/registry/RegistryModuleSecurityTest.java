package io.github.dp3510.core.registry;
// java
// mvn
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.interfaces.security.LxModuleSecInt;
import io.github.dp3510.core.interfaces.security.LxSecurityPolicyInt;
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.interfaces.security.ModuleProtectionState;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.security.OpenSecurityPolicyModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

// sec-02: pins the LxModuleSecInt adoption of RegistryModule — the
// security-contract view identity, the LOCK_STATE ->
// ModuleProtectionState mapping (UNPROTECTED never reported),
// idempotent transitions, the open-policy checkPermission gate and the
// preserved root token path
public class RegistryModuleSecurityTest {

    @Test
    public void testSecurityContractIdentityAndPolicy() {
        RegistryModule registry = new RegistryModule("sec-identity", false);
        LxModuleSecInt security = registry.getSecurityContract();

        assertNotNull(security);
        assertSame(security, registry.getSecurityContract());
        assertEquals("sec-identity", security.getSecurityId());
        assertEquals("sec-identity", registry.getRegistryId());

        LxSecurityPolicyInt policy = security.getSecurityPolicy();
        assertNotNull(policy);
        assertTrue(policy instanceof OpenSecurityPolicyModule);
        assertEquals("open", policy.getPolicyId());

        assertEquals(ModuleProtectionState.UNLOCKED, security.getProtectionState());
    }

    @Test
    public void testProtectionStateMappingNeverUnprotected() {
        RegistryModule registry = new RegistryModule("sec-mapping", false, RegistryLockState.LOCKED);
        LxModuleSecInt security = registry.getSecurityContract();

        assertEquals(ModuleProtectionState.LOCKED, security.getProtectionState());
        assertNotEquals(ModuleProtectionState.UNPROTECTED, security.getProtectionState());

        assertTrue(security.requestUnlock(null).getSuccess());
        assertEquals(ModuleProtectionState.UNLOCKED, security.getProtectionState());
        assertNotEquals(ModuleProtectionState.UNPROTECTED, security.getProtectionState());

        assertTrue(security.requestLock().getSuccess());
        assertEquals(ModuleProtectionState.LOCKED, security.getProtectionState());
        assertNotEquals(ModuleProtectionState.UNPROTECTED, security.getProtectionState());
    }

    @Test
    public void testTransitionsAreIdempotent() {
        RegistryModule registry = new RegistryModule("sec-idempotent", false);
        LxModuleSecInt security = registry.getSecurityContract();

        ProcessingResult<ModuleProtectionState> lockedFirst = security.requestLock();
        ProcessingResult<ModuleProtectionState> lockedSecond = security.requestLock();
        assertTrue(lockedFirst.getSuccess());
        assertTrue(lockedSecond.getSuccess());
        assertEquals(ModuleProtectionState.LOCKED, lockedFirst.getData());
        assertEquals(ModuleProtectionState.LOCKED, lockedSecond.getData());

        ProcessingResult<ModuleProtectionState> unlockedFirst = security.requestUnlock(null);
        ProcessingResult<ModuleProtectionState> unlockedSecond = security.requestUnlock(new Object());
        assertTrue(unlockedFirst.getSuccess());
        assertTrue(unlockedSecond.getSuccess());
        assertEquals(ModuleProtectionState.UNLOCKED, unlockedFirst.getData());
        assertEquals(ModuleProtectionState.UNLOCKED, unlockedSecond.getData());
    }

    @Test
    public void testCheckPermissionPermitsAllOperations() {
        RegistryModule registry = new RegistryModule("sec-permission", false);
        LxModuleSecInt security = registry.getSecurityContract();

        SecurityOperationKind[] kinds = SecurityOperationKind.values();
        for (int i = 0; i < kinds.length; i++) {
            ProcessingResult<Boolean> permission = security.checkPermission(kinds[i], null);
            assertTrue(permission.getSuccess(), "operation [" + kinds[i] + "] was denied.");
            assertEquals(Boolean.TRUE, permission.getData());
        }

        assertTrue(security.checkPermission(SecurityOperationKind.WRITE, "any-credential").getSuccess());
        assertFalse(security.checkPermission(null, null).getSuccess());
    }

    @Test
    public void testProtectLocksAndUnprotectIsDenied() {
        RegistryModule registry = new RegistryModule("sec-protect", false);
        LxModuleSecInt security = registry.getSecurityContract();

        assertEquals(ModuleProtectionState.UNLOCKED, security.getProtectionState());

        ProcessingResult<ModuleProtectionState> protect = security.requestProtect(null);
        assertTrue(protect.getSuccess());
        assertEquals(ModuleProtectionState.LOCKED, protect.getData());
        assertEquals(ModuleProtectionState.LOCKED, security.getProtectionState());

        ProcessingResult<ModuleProtectionState> unprotect = security.requestUnprotect(null);
        assertFalse(unprotect.getSuccess());
        assertEquals(ModuleProtectionState.LOCKED, security.getProtectionState());
        assertNotEquals(ModuleProtectionState.UNPROTECTED, security.getProtectionState());
    }

    @Test
    public void testRootRegistrySecurityViewPreservesTokenPath() {
        RegistryModule root = new RegistryModule("sec-root", true, RegistryLockState.LOCKED);
        LxModuleSecInt security = root.getSecurityContract();

        assertEquals("sec-root", security.getSecurityId());
        assertEquals(ModuleProtectionState.LOCKED, security.getProtectionState());
        assertNotEquals(ModuleProtectionState.UNPROTECTED, security.getProtectionState());

        // root UNLOCK without a scoped token stays rejected through the
        // security view — the sec-03 LxTokenInt path is exercised here
        assertFalse(security.requestUnlock(null).getSuccess());
        assertEquals(ModuleProtectionState.LOCKED, security.getProtectionState());

        LxTokenInt token = RegistryTokenAuthorizationTest.issueRegistryToken("sec-root");
        assertNotNull(token);
        assertTrue(security.requestUnlock(token).getSuccess());
        assertEquals(ModuleProtectionState.UNLOCKED, security.getProtectionState());
    }

    @Test
    public void testLegacyEntryPointsKeepRegistryLockStateContract() {
        RegistryModule registry = new RegistryModule("sec-legacy", false);

        assertTrue(registry.requestLock().getSuccess());
        assertEquals(RegistryLockState.LOCKED, registry.requestLock().getData());
        assertTrue(registry.requestUnlock().getSuccess());
        assertEquals(RegistryLockState.UNLOCKED, registry.requestUnlock().getData());
    }

}
