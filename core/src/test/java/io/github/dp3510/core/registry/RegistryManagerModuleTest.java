package io.github.dp3510.core.registry;
// java
import java.util.ArrayList;
import java.util.List;
// mvn
import io.github.dp3510.core.interfaces.registry.LxRegistryInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryManagerInt;
import io.github.dp3510.core.interfaces.registry.RegistryBootstrapPhase;
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class RegistryManagerModuleTest {

    @Test
    public void testBootstrapPhaseTransitionsExactlyOnce() {
        RegistryManagerModule manager = new RegistryManagerModule();

        assertEquals(RegistryBootstrapPhase.IN_PROGRESS, manager.getBootstrapPhase());

        ProcessingResult<RegistryBootstrapPhase> completed = manager.completeBootstrap();
        assertTrue(completed.getSuccess());
        assertEquals(RegistryBootstrapPhase.COMPLETED, completed.getData());
        assertEquals(RegistryBootstrapPhase.COMPLETED, manager.getBootstrapPhase());

        // double completion is rejected with WARNING
        ProcessingResult<RegistryBootstrapPhase> second = manager.completeBootstrap();
        assertFalse(second.getSuccess());
        assertEquals(LogStatus.WARNING, second.getLogStatus());
        assertEquals(RegistryBootstrapPhase.COMPLETED, manager.getBootstrapPhase());
    }

    // lifecycle-hardening a-04 TERMINATED row: the terminal phase is
    // reachable from COMPLETED, latched, and can never transition back —
    // completeBootstrap on TERMINATED is rejected like any other
    // non-IN_PROGRESS phase
    @Test
    public void testTerminatedPhaseRejectsCompleteBootstrap() {
        RegistryManagerModule manager = new RegistryManagerModule();
        assertTrue(manager.completeBootstrap().getSuccess());
        assertTrue(manager.terminateRegistryManagement().getSuccess());
        assertEquals(RegistryBootstrapPhase.TERMINATED, manager.getBootstrapPhase());

        ProcessingResult<RegistryBootstrapPhase> resurrect = manager.completeBootstrap();
        assertFalse(resurrect.getSuccess());
        assertEquals(LogStatus.WARNING, resurrect.getLogStatus());
        assertEquals(RegistryBootstrapPhase.TERMINATED, manager.getBootstrapPhase());
    }

    @Test
    public void testRegistryRegistrationEnumerationAndRequire() {
        RegistryManagerModule manager = new RegistryManagerModule();
        RegistryModule first = new RegistryModule("first", false);
        RegistryModule second = new RegistryModule("second", false);

        assertTrue(manager.registerRegistry(first).getSuccess());
        assertTrue(manager.registerRegistry(second).getSuccess());

        assertSame(first, manager.getRegistry("first"));
        assertSame(second, manager.getRegistry("second"));
        assertNull(manager.getRegistry("missing"));

        ProcessingResult<LxRegistryInt> required = manager.requireRegistry("first");
        assertTrue(required.getSuccess());
        assertSame(first, required.getData());

        assertFalse(manager.requireRegistry("missing").getSuccess());
        assertFalse(manager.requireRegistry("").getSuccess());

        // registration order is preserved
        List<String> ids = new ArrayList<>(manager.getRegistryIds());
        assertEquals("first", ids.get(0));
        assertEquals("second", ids.get(1));
        assertEquals(2, ids.size());

        // duplicate registry id is rejected
        ProcessingResult<Boolean> duplicate = manager.registerRegistry(new RegistryModule("first", false));
        assertFalse(duplicate.getSuccess());
        assertEquals(LogStatus.WARNING, duplicate.getLogStatus());
        assertSame(first, manager.getRegistry("first"));

        // unregister of an unknown id is an error result (registry unknown)
        ProcessingResult<Boolean> absent = manager.unregisterRegistry("missing");
        assertFalse(absent.getSuccess());
        assertEquals(LogStatus.ERROR, absent.getLogStatus());

        assertTrue(manager.unregisterRegistry("second").getSuccess());
        assertNull(manager.getRegistry("second"));
        assertFalse(manager.getRegistryIds().contains("second"));
    }

    @Test
    public void testNullRegistryArgs() {
        RegistryManagerModule manager = new RegistryManagerModule();

        assertFalse(manager.registerRegistry(null).getSuccess());
        assertFalse(manager.unregisterRegistry(null).getSuccess());
        assertFalse(manager.unregisterRegistry("").getSuccess());
        assertFalse(manager.requireRegistry(null).getSuccess());
        assertNull(manager.getRegistry(null));
    }

    @Test
    public void testRootRegistryLifecycle() {
        ProcessingResult<RegistryManagerModule> created = RegistryManagerModule.createWithRootRegistry("root-registry");
        assertTrue(created.getSuccess());

        RegistryManagerModule manager = created.getData();
        LxRegistryInt root = manager.getRootRegistry();
        assertNotNull(root);
        assertTrue(root.isRoot());
        assertEquals("root-registry", root.getRegistryId());
        assertSame(root, manager.getRegistry("root-registry"));

        // a second root is rejected even during IN_PROGRESS
        ProcessingResult<Boolean> secondRoot = manager.registerRegistry(new RegistryModule("other-root", true));
        assertFalse(secondRoot.getSuccess());
        assertEquals(LogStatus.WARNING, secondRoot.getLogStatus());
        assertSame(root, manager.getRootRegistry());

        // non-root registries join freely during bootstrap
        assertTrue(manager.registerRegistry(new RegistryModule("worker", false)).getSuccess());

        // after bootstrap the root set is closed: root registration rejected
        assertTrue(manager.completeBootstrap().getSuccess());
        assertFalse(manager.registerRegistry(new RegistryModule("late-root", true)).getSuccess());
        assertTrue(manager.registerRegistry(new RegistryModule("late-worker", false)).getSuccess());

        // root unregister while the root is LOCKED is rejected (D-UR-2)
        root.requestLock();
        ProcessingResult<Boolean> lockedUnregister = manager.unregisterRegistry("root-registry");
        assertFalse(lockedUnregister.getSuccess());
        assertEquals(LogStatus.WARNING, lockedUnregister.getLogStatus());
        assertSame(root, manager.getRootRegistry());

        // ur-04/sec-03/rgp-4b: the no-arg contract UNLOCK is rejected on
        // a root registry — the factory-built root carries
        // RootRegistrySecurityPolicyModule, which denies the missing
        // credential at the authorization layer (SECURITY) before the
        // structural gate is even reached; unlocking requires an
        // LxTokenInt scoped to its id issued by the seeded token manager
        assertFalse(root.requestUnlock().getSuccess());
        assertEquals(LogStatus.SECURITY, root.requestUnlock().getLogStatus());
        assertEquals(RegistryLockState.LOCKED, root.getLockState());

        LxTokenInt token = RegistryTokenAuthorizationTest.issueSeededRegistryToken("root-registry");
        assertNotNull(token);
        assertTrue(((RegistryModule) root).requestUnlock(token).getSuccess());
        assertEquals(RegistryLockState.UNLOCKED, root.getLockState());

        // once the root itself is UNLOCKED the manager honors its lock
        // state; the unregister atomically consumes the UNLOCKED state, so
        // the removed root is left LOCKED (ur-04 TOCTOU fix)
        assertTrue(manager.unregisterRegistry("root-registry").getSuccess());
        assertNull(manager.getRootRegistry());
        assertNull(manager.getRegistry("root-registry"));
        assertEquals(RegistryLockState.LOCKED, root.getLockState());
    }

    @Test
    public void testRootUnregisterAllowedDuringBootstrapWindow() {
        RegistryManagerModule manager = new RegistryManagerModule();
        RegistryModule root = new RegistryModule("bootstrap-root", true, RegistryLockState.LOCKED);

        assertTrue(manager.registerRegistry(root).getSuccess());
        assertSame(root, manager.getRootRegistry());

        // IN_PROGRESS is the initial availability window: unregistration is
        // allowed even while the root registry reports LOCKED
        assertTrue(manager.unregisterRegistry("bootstrap-root").getSuccess());
        assertNull(manager.getRootRegistry());
    }

    @Test
    public void testNonRootUnregisterAfterBootstrap() {
        RegistryManagerModule manager = new RegistryManagerModule();
        RegistryModule worker = new RegistryModule("worker", false);

        assertTrue(manager.registerRegistry(worker).getSuccess());
        assertTrue(manager.completeBootstrap().getSuccess());

        // non-root unregistration stays allowed after bootstrap
        assertTrue(manager.unregisterRegistry("worker").getSuccess());
        assertNull(manager.getRegistry("worker"));
    }

    // audit F27/F40: the reserved bootstrap root id "core-root" may only
    // ever be carried by a root-flagged registry — a non-root impostor
    // would take the non-root unlock-token path while wearing the root
    // identity, so registration is rejected with SECURITY in both
    // bootstrap phases
    @Test
    public void testReservedRootRegistryIdRequiresRootFlag() {
        RegistryManagerModule manager = new RegistryManagerModule();

        ProcessingResult<Boolean> impostor = manager.registerRegistry(new RegistryModule(LxRegistryManagerInt.ROOT_REGISTRY_ID, false));
        assertFalse(impostor.getSuccess());
        assertEquals(LogStatus.SECURITY, impostor.getLogStatus());
        assertNull(manager.getRegistry(LxRegistryManagerInt.ROOT_REGISTRY_ID));
        assertNull(manager.getRootRegistry());

        // the legitimate root registration under the reserved id still works
        RegistryModule root = new RegistryModule(LxRegistryManagerInt.ROOT_REGISTRY_ID, true);
        assertTrue(manager.registerRegistry(root).getSuccess());
        assertSame(root, manager.getRootRegistry());
        assertSame(root, manager.getRegistry(LxRegistryManagerInt.ROOT_REGISTRY_ID));

        // the minimal invariant binds the ID, not the flag: a root
        // registry under a different id is still allowed (bounded by the
        // single-root rule, not by this check)
        RegistryManagerModule dynamicManager = new RegistryManagerModule();
        assertTrue(dynamicManager.registerRegistry(new RegistryModule("dynamic-root", true)).getSuccess());
        assertTrue(dynamicManager.getRootRegistry().isRoot());
        assertEquals("dynamic-root", dynamicManager.getRootRegistry().getRegistryId());
    }

    @Test
    public void testReservedRootRegistryIdRejectedAfterBootstrap() {
        RegistryManagerModule manager = new RegistryManagerModule();
        assertTrue(manager.completeBootstrap().getSuccess());

        // after COMPLETED ordinary non-root registrations stay allowed,
        // but the reserved id still demands the root flag
        assertTrue(manager.registerRegistry(new RegistryModule("late-worker", false)).getSuccess());

        ProcessingResult<Boolean> impostor = manager.registerRegistry(new RegistryModule(LxRegistryManagerInt.ROOT_REGISTRY_ID, false));
        assertFalse(impostor.getSuccess());
        assertEquals(LogStatus.SECURITY, impostor.getLogStatus());
        assertNull(manager.getRegistry(LxRegistryManagerInt.ROOT_REGISTRY_ID));
    }

    @Test
    public void testCreateWithRootRegistryValidation() {
        assertFalse(RegistryManagerModule.createWithRootRegistry(null).getSuccess());
        assertFalse(RegistryManagerModule.createWithRootRegistry("").getSuccess());

        ProcessingResult<RegistryManagerModule> created = RegistryManagerModule.createWithRootRegistry("root");
        assertTrue(created.getSuccess());
        assertEquals(RegistryBootstrapPhase.IN_PROGRESS, created.getData().getBootstrapPhase());
        assertNotNull(created.getData().getRootRegistry());
    }
}
