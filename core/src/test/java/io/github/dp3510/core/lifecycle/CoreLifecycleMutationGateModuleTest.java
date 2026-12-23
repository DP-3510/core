package io.github.dp3510.core.lifecycle;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.interfaces.registry.LxRegistryMutationGateInt;
import io.github.dp3510.core.terminal.TerminalModule;

public class CoreLifecycleMutationGateModuleTest {

    private final CoreLifecycleStatus originalLifecycleStatus = ModuleManager.getCoreLifecycleStatus();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.resetForTests();

        if (this.originalLifecycleStatus != null)
            ModuleManager.setCoreLifecycleStatusForTests(this.originalLifecycleStatus.getState(), this.originalLifecycleStatus.getMessage());
    }

    // the permit matrix from the a-01 spec: typed/keyed entry mutations
    // are permitted only in the pre-terminal lifecycle states, while the
    // CoreLifecycleStatus typed entry is whitelisted unconditionally so
    // the legal FAILED / SHUTTING_DOWN / TERMINATED marks can land
    @Test
    public void testPermitMatrixAcrossLifecycleStates() {
        LxRegistryMutationGateInt gate = CoreLifecycleMutationGateModule.INSTANCE;

        CoreLifecycleState[] preTerminalStates = {
            CoreLifecycleState.NOT_STARTED,
            CoreLifecycleState.BASIC_STARTED,
            CoreLifecycleState.STARTED
        };
        CoreLifecycleState[] deniedStates = {
            CoreLifecycleState.FAILED,
            CoreLifecycleState.SHUTTING_DOWN,
            CoreLifecycleState.TERMINATED
        };

        for (int i = 0; i < preTerminalStates.length; i++) {
            CoreLifecycleState state = preTerminalStates[i];
            ModuleManager.setCoreLifecycleStatusForTests(state, "matrix-" + state.name());

            assertTrue(gate.permitsEntryMutation("test-registry", String.class, null), "typed mutation must be permitted in [" + state.name() + "].");
            assertTrue(gate.permitsEntryMutation("test-registry", null, "test-key"), "keyed mutation must be permitted in [" + state.name() + "].");
            assertTrue(gate.permitsEntryMutation("test-registry", CoreLifecycleStatus.class, null), "lifecycle-status typed mutation must always be permitted in [" + state.name() + "].");
        }

        for (int i = 0; i < deniedStates.length; i++) {
            CoreLifecycleState state = deniedStates[i];
            ModuleManager.setCoreLifecycleStatusForTests(state, "matrix-" + state.name());

            assertFalse(gate.permitsEntryMutation("test-registry", String.class, null), "typed mutation must be denied in [" + state.name() + "].");
            assertFalse(gate.permitsEntryMutation("test-registry", null, "test-key"), "keyed mutation must be denied in [" + state.name() + "].");
            assertTrue(gate.permitsEntryMutation("test-registry", CoreLifecycleStatus.class, null), "lifecycle-status typed mutation must stay permitted in [" + state.name() + "].");
        }
    }

    // survivable-modes exception (a-02): the TERMINAL fixed-root pair —
    // typed TerminalModule or keyed TERMINAL_KEY — stays permitted in
    // every lifecycle state so the keep-alive paths can install the
    // operator terminal after FAILED/SHUTTING_DOWN latches; every other
    // entry stays denied
    @Test
    public void testTerminalPairWhitelistAcrossLifecycleStates() {
        LxRegistryMutationGateInt gate = CoreLifecycleMutationGateModule.INSTANCE;

        CoreLifecycleState[] deniedStates = {
            CoreLifecycleState.FAILED,
            CoreLifecycleState.SHUTTING_DOWN,
            CoreLifecycleState.TERMINATED
        };

        for (int i = 0; i < deniedStates.length; i++) {
            CoreLifecycleState state = deniedStates[i];
            ModuleManager.setCoreLifecycleStatusForTests(state, "terminal-pair-" + state.name());

            assertTrue(gate.permitsEntryMutation("core-module-registry", TerminalModule.class, null), "typed TERMINAL mutation must stay permitted in [" + state.name() + "] for keep-alive.");
            assertTrue(gate.permitsEntryMutation("core-module-registry", null, ModuleManagerModule.TERMINAL_KEY), "keyed TERMINAL mutation must stay permitted in [" + state.name() + "] for keep-alive.");
            assertFalse(gate.permitsEntryMutation("core-module-registry", String.class, null), "non-terminal typed mutation must stay denied in [" + state.name() + "].");
            assertFalse(gate.permitsEntryMutation("core-module-registry", null, "other-key"), "non-terminal keyed mutation must stay denied in [" + state.name() + "].");
        }
    }

    // the whitelist keys on the entry TYPE, not on typed-vs-keyed
    // registration shape: a keyed op carrying the status type is still
    // the lifecycle channel and must pass
    @Test
    public void testStatusTypeWhitelistIsByTypeNotByOpShape() {
        LxRegistryMutationGateInt gate = CoreLifecycleMutationGateModule.INSTANCE;

        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.TERMINATED, "terminal");

        assertTrue(gate.permitsEntryMutation("test-registry", CoreLifecycleStatus.class, "status-key"));
        assertFalse(gate.permitsEntryMutation("test-registry", String.class, "other-key"));
    }

    // mirror consistency: every legal production transition must leave
    // getCoreLifecycleState() equal to the stored status state
    @Test
    public void testMirrorTracksLegalTransitions() {
        ModuleManager.resetForTests();
        assertEquals(CoreLifecycleState.NOT_STARTED, ModuleManager.getCoreLifecycleState());

        ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.BASIC_STARTED, "basic");
        assertEquals(CoreLifecycleState.BASIC_STARTED, ModuleManager.getCoreLifecycleState());
        assertEquals(CoreLifecycleState.BASIC_STARTED, ModuleManager.getCoreLifecycleStatus().getState());

        ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.STARTED, "started");
        assertEquals(CoreLifecycleState.STARTED, ModuleManager.getCoreLifecycleState());
        assertEquals(CoreLifecycleState.STARTED, ModuleManager.getCoreLifecycleStatus().getState());

        ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.SHUTTING_DOWN, "shutting-down");
        assertEquals(CoreLifecycleState.SHUTTING_DOWN, ModuleManager.getCoreLifecycleState());

        ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.TERMINATED, "terminated");
        assertEquals(CoreLifecycleState.TERMINATED, ModuleManager.getCoreLifecycleState());
    }

    // FAILED is reachable from any pre-terminal state and emits the CORE
    // milestone; the mirror must observe it like any other legal mark
    @Test
    public void testMirrorTracksFailedTransition() {
        ModuleManager.resetForTests();

        ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "bootstrap-failed");

        assertEquals(CoreLifecycleState.FAILED, ModuleManager.getCoreLifecycleState());
        assertEquals(CoreLifecycleState.FAILED, ModuleManager.getCoreLifecycleStatus().getState());
    }

    // the test-scoped writer bypasses transition validation but is still
    // a sanctioned writer: the mirror must observe exactly what was stored
    @Test
    public void testMirrorTracksTestWriter() {
        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.FAILED, "forced-failed");

        assertEquals(CoreLifecycleState.FAILED, ModuleManager.getCoreLifecycleState());
        assertEquals(CoreLifecycleState.FAILED, ModuleManager.getCoreLifecycleStatus().getState());
    }

    // a rejected transition must leave BOTH the stored status and the
    // mirror untouched — FAILED latches with no outgoing transitions
    @Test
    public void testRejectedTransitionLeavesMirrorUnchanged() {
        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.FAILED, "forced-failed");

        ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.STARTED, "illegal-retry");

        assertEquals(CoreLifecycleState.FAILED, ModuleManager.getCoreLifecycleState());
        assertEquals(CoreLifecycleState.FAILED, ModuleManager.getCoreLifecycleStatus().getState());
    }

    @Test
    public void testResetForTestsRestoresMirror() {
        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.TERMINATED, "forced-terminal");
        assertEquals(CoreLifecycleState.TERMINATED, ModuleManager.getCoreLifecycleState());

        ModuleManager.resetForTests();

        assertEquals(CoreLifecycleState.NOT_STARTED, ModuleManager.getCoreLifecycleState());
        assertEquals(CoreLifecycleState.NOT_STARTED, ModuleManager.getCoreLifecycleStatus().getState());
    }
}
