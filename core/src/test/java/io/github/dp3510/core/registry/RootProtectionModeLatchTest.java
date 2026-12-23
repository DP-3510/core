package io.github.dp3510.core.registry;
// java
// mvn
import io.github.dp3510.core.interfaces.registry.LxRegistryManagerInt;
import io.github.dp3510.core.interfaces.registry.RootProtectionMode;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class RootProtectionModeLatchTest {

    @Test
    public void testSelectProtectionModeDuringBootstrap() {
        RegistryManagerModule manager = new RegistryManagerModule();

        assertNull(manager.getProtectionMode());

        ProcessingResult<RootProtectionMode> selected = manager.selectProtectionMode(RootProtectionMode.STRICT_PROTECTION);
        assertTrue(selected.getSuccess());
        assertEquals(LogStatus.INFO, selected.getLogStatus());
        assertEquals(RootProtectionMode.STRICT_PROTECTION, selected.getData());
        assertEquals(RootProtectionMode.STRICT_PROTECTION, manager.getProtectionMode());
    }

    @Test
    public void testSameModeReselectionIsIdempotent() {
        RegistryManagerModule manager = new RegistryManagerModule();

        assertTrue(manager.selectProtectionMode(RootProtectionMode.DYNAMIC_ACCESS).getSuccess());

        // a failed completeBootstrap() retry must not be rejected: same-mode
        // re-selection while IN_PROGRESS is idempotent success
        ProcessingResult<RootProtectionMode> reselected = manager.selectProtectionMode(RootProtectionMode.DYNAMIC_ACCESS);
        assertTrue(reselected.getSuccess());
        assertEquals(LogStatus.INFO, reselected.getLogStatus());
        assertEquals(RootProtectionMode.DYNAMIC_ACCESS, reselected.getData());
        assertEquals(RootProtectionMode.DYNAMIC_ACCESS, manager.getProtectionMode());
    }

    @Test
    public void testDifferentModeReselectionIsRejected() {
        RegistryManagerModule manager = new RegistryManagerModule();

        assertTrue(manager.selectProtectionMode(RootProtectionMode.STRICT_PROTECTION).getSuccess());

        // "mode fixed after selection": a different mode is WARNING-rejected
        ProcessingResult<RootProtectionMode> rejected = manager.selectProtectionMode(RootProtectionMode.DYNAMIC_ACCESS);
        assertFalse(rejected.getSuccess());
        assertEquals(LogStatus.WARNING, rejected.getLogStatus());
        assertNull(rejected.getData());
        assertEquals(RootProtectionMode.STRICT_PROTECTION, manager.getProtectionMode());
    }

    @Test
    public void testSelectProtectionModeAfterBootstrapCompletedIsRejected() {
        RegistryManagerModule manager = new RegistryManagerModule();

        assertTrue(manager.selectProtectionMode(RootProtectionMode.STRICT_PROTECTION).getSuccess());
        assertTrue(manager.completeBootstrap().getSuccess());

        // "no runtime re-selection": any selection after COMPLETED is rejected
        ProcessingResult<RootProtectionMode> rejected = manager.selectProtectionMode(RootProtectionMode.STRICT_PROTECTION);
        assertFalse(rejected.getSuccess());
        assertEquals(LogStatus.WARNING, rejected.getLogStatus());
        assertEquals(RootProtectionMode.STRICT_PROTECTION, manager.getProtectionMode());

        // even the never-selected mode cannot be latched after COMPLETED
        RegistryManagerModule unlatched = new RegistryManagerModule();
        assertTrue(unlatched.completeBootstrap().getSuccess());

        ProcessingResult<RootProtectionMode> late = unlatched.selectProtectionMode(RootProtectionMode.DYNAMIC_ACCESS);
        assertFalse(late.getSuccess());
        assertEquals(LogStatus.WARNING, late.getLogStatus());
        assertNull(unlatched.getProtectionMode());
    }

    @Test
    public void testSelectProtectionModeNullArg() {
        RegistryManagerModule manager = new RegistryManagerModule();

        ProcessingResult<RootProtectionMode> rejected = manager.selectProtectionMode(null);
        assertFalse(rejected.getSuccess());
        assertEquals(LogStatus.ERROR, rejected.getLogStatus());
        assertNull(manager.getProtectionMode());
    }

    @Test
    public void testGetProtectionModeThroughInterface() {
        LxRegistryManagerInt manager = new RegistryManagerModule();

        assertNull(manager.getProtectionMode());

        ((RegistryManagerModule) manager).selectProtectionMode(RootProtectionMode.DYNAMIC_ACCESS);
        assertEquals(RootProtectionMode.DYNAMIC_ACCESS, manager.getProtectionMode());
    }

    @Test
    public void testIsRootTokenIssuancePermittedMatrix() {
        // IN_PROGRESS permits issuance in both modes (the bootstrap window
        // is the issuance window for STRICT_PROTECTION)
        RegistryManagerModule strictInProgress = new RegistryManagerModule();
        strictInProgress.selectProtectionMode(RootProtectionMode.STRICT_PROTECTION);
        assertTrue(strictInProgress.isRootTokenIssuancePermitted());

        RegistryManagerModule dynamicInProgress = new RegistryManagerModule();
        dynamicInProgress.selectProtectionMode(RootProtectionMode.DYNAMIC_ACCESS);
        assertTrue(dynamicInProgress.isRootTokenIssuancePermitted());

        // COMPLETED + STRICT_PROTECTION closes root token issuance
        assertTrue(strictInProgress.completeBootstrap().getSuccess());
        assertFalse(strictInProgress.isRootTokenIssuancePermitted());

        // COMPLETED + DYNAMIC_ACCESS keeps issuance available
        assertTrue(dynamicInProgress.completeBootstrap().getSuccess());
        assertTrue(dynamicInProgress.isRootTokenIssuancePermitted());

        // COMPLETED without any latched mode stays closed
        RegistryManagerModule unlatched = new RegistryManagerModule();
        assertTrue(unlatched.completeBootstrap().getSuccess());
        assertFalse(unlatched.isRootTokenIssuancePermitted());

        // lifecycle-hardening a-04 TERMINATED row: issuance is denied
        // unconditionally — even under DYNAMIC_ACCESS, "token AND phase
        // both required" and the terminal phase removes the phase half
        RegistryManagerModule terminatedDynamic = new RegistryManagerModule();
        terminatedDynamic.selectProtectionMode(RootProtectionMode.DYNAMIC_ACCESS);
        assertTrue(terminatedDynamic.completeBootstrap().getSuccess());
        assertTrue(terminatedDynamic.isRootTokenIssuancePermitted());
        assertTrue(terminatedDynamic.terminateRegistryManagement().getSuccess());
        assertFalse(terminatedDynamic.isRootTokenIssuancePermitted());

        RegistryManagerModule terminatedStrict = new RegistryManagerModule();
        terminatedStrict.selectProtectionMode(RootProtectionMode.STRICT_PROTECTION);
        assertTrue(terminatedStrict.terminateRegistryManagement().getSuccess());
        assertFalse(terminatedStrict.isRootTokenIssuancePermitted());
    }
}
