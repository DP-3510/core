package io.github.dp3510.core.lifecycle;
// java
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.interfaces.registry.LxRegistryMutationGateInt;
import io.github.dp3510.core.terminal.TerminalModule;

// Core-lifecycle mutation gate (lifecycle-hardening a-01): the
// LxRegistryMutationGateInt implementation a-02 installs on the
// MODULE-DOMAIN stores (MODULE_STORE + BUILDER_REGISTRY +
// MODULE_FACTORY_REGISTRY stores). Once the core lifecycle reaches a
// terminal-ish state — FAILED, SHUTTING_DOWN or TERMINATED — every
// typed/keyed entry mutation is denied; the CoreLifecycleStatus typed
// entry itself stays writable unconditionally so the legal FAILED /
// SHUTTING_DOWN / TERMINATED marks can still land (gating it would
// deadlock the lifecycle machine: FAILED could never be recorded once
// FAILED froze the store). Transition semantics are already guarded
// upstream by ModuleManager.isCoreLifecycleTransitionPermitted, so a
// permitted status write can never smuggle an illegal transition — the
// whitelist only lets the legal terminal marks through.
//
// The gate is mechanism-only and stateless: it applies to whichever
// stores a-02 installs it on. Consumer stores deliberately get NO
// lifecycle gate — drain-window writes are legitimate and a-04's
// slot-3 terminateMutations is their terminal protection.
//
// Monitor discipline (T-0002): permitsEntryMutation runs INSIDE the
// store's MUTATION_LOCK, so it performs a single volatile read of the
// ModuleManager lifecycle-state mirror — no ProcessingResult, no lock
// acquisition, no foreign SPI, no allocation.
public final class CoreLifecycleMutationGateModule implements LxRegistryMutationGateInt {

    // VARIABLES
    public static final CoreLifecycleMutationGateModule INSTANCE = new CoreLifecycleMutationGateModule();

    // CONSTRUCTORS
    private CoreLifecycleMutationGateModule(

    ) {
    }

    // LxRegistryMutationGateInt — the permitted-op matrix:
    //   NOT_STARTED / BASIC_STARTED / STARTED -> typed+keyed permit
    //   FAILED / SHUTTING_DOWN / TERMINATED   -> typed+keyed DENY
    //   CoreLifecycleStatus typed ops         -> permit in EVERY state
    //   TERMINAL fixed-root pair              -> permit in EVERY state
    //     (survivable-modes keep-alive exception — see permitsEntryMutation)
    // The registryId argument is currently unused — the lifecycle gate is
    // store-agnostic (installation scope is decided by a-02); the
    // descriptor is kept so future per-registry policies (a-04 phase
    // matrix) can discriminate without a contract change.
    public boolean permitsEntryMutation(
        String registryId,
        Class<?> type,
        String key
    ) {
        // unconditional whitelist: the lifecycle-status channel must stay
        // writable in every state or the terminal marks could never land
        if (type == CoreLifecycleStatus.class)
            return true;

        // survivable-modes exception (a-02 implementer deviation, flagged
        // for review): the TERMINAL fixed-root pair — typed TerminalModule
        // or keyed TERMINAL_KEY — stays writable in EVERY state so the
        // approved keep-alive paths (CoreBootstrapModule failsafe on
        // bootstrap failure, NEVER_TERMINATE bootstrap engagement, and
        // the shutdown-suppression re-invoke) can still install or
        // re-arm the operator terminal AFTER FAILED/SHUTTING_DOWN latches.
        // Without this the survivable modes are dead on arrival: their
        // whole contract is keeping a WORKING terminal alive precisely
        // when the lifecycle is terminal. The pair is the only whitelisted
        // module entry — every other typed/keyed mutation stays denied —
        // and a post-terminal terminal REMOVE self-heals because the
        // whitelisted re-install path remains open. Regular callers still
        // hit the ModuleManager facade gate; only the dedicated
        // TerminalKeepAliveModule bypass reaches this channel
        if (type == TerminalModule.class || ModuleManagerModule.TERMINAL_KEY.equals(key))
            return true;

        CoreLifecycleState state = ModuleManager.getCoreLifecycleState();

        // defensive permit-all: the mirror is initialized to NOT_STARTED
        // and only ever holds enum constants, so null is unreachable in
        // practice — treated as "no lifecycle policy" like an absent gate
        if (state == null)
            return true;

        return state == CoreLifecycleState.NOT_STARTED
            || state == CoreLifecycleState.BASIC_STARTED
            || state == CoreLifecycleState.STARTED;
    }
}
