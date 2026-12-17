package io.github.dp3510.core.core;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.security.LxModuleSecInt;
import io.github.dp3510.core.interfaces.security.LxSecurityPolicyInt;
import io.github.dp3510.core.interfaces.security.ModuleProtectionState;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.security.OpenSecurityPolicyModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

// sec-07: pins the LxModuleSecInt adoption of ModuleManagerModule — the
// security-contract view identity, the MODULE_STORE RegistryLockState ->
// ModuleProtectionState mapping (UNPROTECTED never reported), idempotent
// transitions, the open-policy checkPermission gate, token-free
// functional-module add/replace/remove and the gated protection
// transitions under a non-open policy
public class ModuleManagerSecurityTest {

    @Test
    public void testSecurityContractIdentityAndPolicy() {
        LxModuleSecInt security = ModuleManager.getModuleRegistrySecurity();

        assertNotNull(security);
        assertSame(security, ((ModuleManagerModule) ModuleManager.getModuleRegistry()).getSecurityContract());
        assertEquals("core-module-registry", security.getSecurityId());
        assertEquals(((ModuleManagerModule) ModuleManager.getModuleRegistry()).getRegistryStore().getRegistryId(), security.getSecurityId());

        LxSecurityPolicyInt policy = security.getSecurityPolicy();
        assertNotNull(policy);
        assertTrue(policy instanceof OpenSecurityPolicyModule);
        assertEquals("open", policy.getPolicyId());

        assertNotEquals(ModuleProtectionState.UNPROTECTED, security.getProtectionState());
    }

    @Test
    public void testProtectionStateMappingNeverUnprotected() {
        ModuleManagerModule registry = new ModuleManagerModule();
        LxModuleSecInt security = registry.getSecurityContract();

        assertEquals(ModuleProtectionState.UNLOCKED, security.getProtectionState());
        assertNotEquals(ModuleProtectionState.UNPROTECTED, security.getProtectionState());

        try {
            assertTrue(security.requestLock().getSuccess());
            assertEquals(ModuleProtectionState.LOCKED, security.getProtectionState());
            assertNotEquals(ModuleProtectionState.UNPROTECTED, security.getProtectionState());
        }
        finally {
            security.requestUnlock(null);
        }

        assertEquals(ModuleProtectionState.UNLOCKED, security.getProtectionState());
        assertNotEquals(ModuleProtectionState.UNPROTECTED, security.getProtectionState());
    }

    @Test
    public void testTransitionsAreIdempotent() {
        ModuleManagerModule registry = new ModuleManagerModule();
        LxModuleSecInt security = registry.getSecurityContract();

        try {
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
        finally {
            security.requestUnlock(null);
        }
    }

    @Test
    public void testCheckPermissionPermitsAllOperationsUnderOpenPolicy() {
        LxModuleSecInt security = ModuleManager.getModuleRegistrySecurity();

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
    public void testFunctionalModuleOpsNeedNoToken() {
        String key = "sec07-functional-keyed-module";
        Object marker = new Object();
        Object replacement = new Object();

        ModuleManager.removeAdditionalModule(key);
        ModuleManager.removeModule(SentinelModule.class);

        try {
            // keyed add -> replace -> remove with NO authorization at all
            assertTrue(ModuleManager.addAdditionalModule(key, marker));
            assertFalse(ModuleManager.addAdditionalModule(key, marker));
            assertSame(marker, ModuleManager.getAdditionalModules(key));

            assertTrue(ModuleManager.replaceAdditionalModule(key, replacement));
            assertSame(replacement, ModuleManager.getAdditionalModules(key));

            assertTrue(ModuleManager.removeAdditionalModule(key));
            assertFalse(ModuleManager.removeAdditionalModule(key));

            // typed add -> replace -> remove with NO authorization at all
            assertTrue(ModuleManager.addModule(SentinelModule.class, new SentinelModule()));
            assertFalse(ModuleManager.addModule(SentinelModule.class, new SentinelModule()));

            assertTrue(ModuleManager.replaceModule(SentinelModule.class, new SentinelModule()));
            assertTrue(ModuleManager.removeModule(SentinelModule.class));
            assertFalse(ModuleManager.removeModule(SentinelModule.class));
        }
        finally {
            ModuleManager.removeAdditionalModule(key);
            ModuleManager.removeModule(SentinelModule.class);
        }
    }

    @Test
    public void testProtectLocksStoreAndBlocksFunctionalOps() {
        ModuleManagerModule registry = new ModuleManagerModule();
        LxModuleSecInt security = registry.getSecurityContract();
        String key = "sec07-protected-key";
        Object marker = new Object();

        try {
            ProcessingResult<ModuleProtectionState> protect = security.requestProtect(null);
            assertTrue(protect.getSuccess());
            assertEquals(ModuleProtectionState.LOCKED, protect.getData());
            assertEquals(ModuleProtectionState.LOCKED, security.getProtectionState());

            // while the store is LOCKED the functional module ops are
            // rejected by the store's own mutation gate — protection
            // actually protects
            assertFalse(registry.addModule(key, marker), "A locked module store must reject keyed registration.");
            assertFalse(registry.addModule(SentinelModule.class, new SentinelModule()), "A locked module store must reject typed registration.");
        }
        finally {
            security.requestUnlock(null);
        }

        assertEquals(ModuleProtectionState.UNLOCKED, security.getProtectionState());
        assertTrue(registry.addModule(key, marker));
        assertTrue(registry.removeModule(key));
    }

    @Test
    public void testUnprotectIsAlwaysDenied() {
        ModuleManagerModule registry = new ModuleManagerModule();
        LxModuleSecInt security = registry.getSecurityContract();

        ProcessingResult<ModuleProtectionState> unprotect = security.requestUnprotect(null);
        assertFalse(unprotect.getSuccess());
        assertEquals(ModuleProtectionState.UNLOCKED, security.getProtectionState());
        assertNotEquals(ModuleProtectionState.UNPROTECTED, security.getProtectionState());
    }

    @Test
    public void testNonOpenPolicyDeniesTransitionsButNotFunctionalOps() {
        ModuleManagerModule registry = new ModuleManagerModule(new DenyAllSecurityPolicyModule());
        LxModuleSecInt security = registry.getSecurityContract();
        String key = "sec07-denied-policy-key";
        Object marker = new Object();

        try {
            // the injected non-open policy denies every gated transition
            // and every checkPermission call — no authorization was
            // presented
            assertFalse(security.requestLock().getSuccess());
            assertFalse(security.requestUnlock(null).getSuccess());
            assertFalse(security.requestProtect(null).getSuccess());
            assertFalse(security.requestUnprotect(null).getSuccess());

            SecurityOperationKind[] kinds = SecurityOperationKind.values();
            for (int i = 0; i < kinds.length; i++)
                assertFalse(security.checkPermission(kinds[i], null).getSuccess(), "operation [" + kinds[i] + "] must be denied.");

            assertEquals(ModuleProtectionState.UNLOCKED, security.getProtectionState());

            // functional module registration/replacement/removal never
            // consult the security policy — dynamic replaceability is
            // preserved even under a deny-all policy
            assertTrue(registry.addModule(key, marker));
            assertTrue(registry.replaceModule(key, new Object()));
            assertTrue(registry.removeModule(key));
        }
        finally {
            registry.removeModule(key);
        }
    }

    // INTERNAL TYPES
    private static final class SentinelModule {

    }

    private static final class DenyAllSecurityPolicyModule implements LxSecurityPolicyInt {

        @Override
        public String getPolicyId() { return "deny-all"; }

        @Override
        public ProcessingResult<Boolean> authorize(
            SecurityOperationKind operation,
            LxModuleSecInt target,
            Object authorization
        ) {
            return ProcessingResult.error(LogStatus.SECURITY, "Access denied.");
        }

    }

}
