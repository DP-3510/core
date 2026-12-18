package io.github.dp3510.core.core;
// java
import java.util.LinkedHashSet;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.interfaces.modules.LxModuleRegistryInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryManagerInt;
import io.github.dp3510.core.interfaces.registry.RegistryBootstrapPhase;
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.interfaces.registry.RootProtectionMode;
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.interfaces.security.LxTokenManagerInt;
import io.github.dp3510.core.interfaces.security.LxTokenScopeInt;
import io.github.dp3510.core.interfaces.security.LxTokenTypeInt;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.modules.RootProtectionModule;
import io.github.dp3510.core.registry.RegistryManagerModule;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.security.RegistryUnlockTokenTypeModule;
import io.github.dp3510.core.security.TokenManagerModule;
import io.github.dp3510.core.security.TokenScopeModule;
import io.github.dp3510.core.tools.debugging.CoreOperationEvent;
import io.github.dp3510.core.tools.debugging.CoreOperationEventEmitter;
import io.github.dp3510.core.tools.debugging.CoreOperationKind;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// registry bootstrap wiring (ur-03, spec section 16): owns the single
// RegistryManagerModule instance of the process — created while the
// bootstrap phase is IN_PROGRESS with the root registry self-registered —
// stores it as the keyed additional module ModuleManagerModule
// .REGISTRY_MANAGER_KEY (a reserved fixed-root key, so consumer
// add/replace/remove is rejected with WARNING and only this composition
// root can populate it) and closes the phase exactly once when the core
// starter finishes its registration window, ahead of upper-layer module
// registration. ur-04 (D-UR-2): closing the window also LOCKs the root
// registry — the bootstrap availability window is the ONLY unprotected
// interval; every later root mutation requires an explicit UNLOCK via an
// LxTokenInt issued by issueRootUnlockToken()
//
// the manager is built OUTSIDE the ModuleManager monitor because its
// factory emits ProcessingResult logs; the keyed store inside the monitor
// goes through storeFixedRootModule. ur-05 note on T-0002: the store now
// delegates to the universal RegistryModule, so a ProcessingResult IS
// constructed while the ModuleManager.class monitor is held — this is
// safe because the only locks acquired underneath are the store's
// MUTATION_LOCK and LogOutputModule's OUTPUT_LOCK, both leaf locks that
// never acquire ModuleManager.class while held (no ABBA cycle); the
// check+store stays atomic inside the monitor exactly as before
public class RegistryBootstrapModule {

    // VARIABLES
    public static final String REGISTRY_MANAGER_KEY = ModuleManagerModule.REGISTRY_MANAGER_KEY;
    // aliases the shared contract constant so the registry package can
    // enforce the reserved-id invariant without a core -> registry
    // package cycle; the literal stays a compile-time constant
    public static final String ROOT_REGISTRY_ID = LxRegistryManagerInt.ROOT_REGISTRY_ID;
    private static final String ROOT_UNLOCK_TOKEN_OWNER = "registry-bootstrap";

    // CONSTRUCTORS
    public RegistryBootstrapModule(

    ) {
    }

    // BOOTSTRAP PHASE
    // opens (or re-enters) the bootstrap window: idempotent — an already
    // registered manager is returned unchanged so repeated starter runs and
    // resetForTests cycles stay consistent; while IN_PROGRESS the manager
    // gate allows every registry-set mutation, which is the bootstrap-time
    // registration window of spec section 16
    public ProcessingResult<LxRegistryManagerInt> processing() {
        try {
            LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
            boolean managerWasAlreadyOpen = registryManager != null;

            if (!managerWasAlreadyOpen) {
                ProcessingResult<RegistryManagerModule> createResult = RegistryManagerModule.createWithRootRegistry(ROOT_REGISTRY_ID);
                if (!createResult.getSuccess())
                    return emitManagementResult(
                        false,
                        createResult.getLogStatus(),
                        "Cannot open the registry bootstrap phase because the registry manager was not created: " + createResult.getMessage(),
                        null,
                        null,
                        CoreOperationKind.MODULE_REGISTERED,
                        REGISTRY_MANAGER_KEY,
                        null
                    );

                RegistryManagerModule registryManagerModule = createResult.getData();

                synchronized (ModuleManager.class) {
                    if (ModuleManager.getRegistryManager() == null)
                        ((ModuleManagerModule) ModuleManager.getModuleRegistry()).storeFixedRootModule(REGISTRY_MANAGER_KEY, registryManagerModule);
                }

                registryManager = ModuleManager.getRegistryManager();
                if (registryManager == null)
                    return emitManagementResult(
                        false,
                        LogStatus.ERROR,
                        "Cannot open the registry bootstrap phase because the registry manager was not stored.",
                        null,
                        null,
                        CoreOperationKind.MODULE_REGISTERED,
                        REGISTRY_MANAGER_KEY,
                        null
                    );
            }

            // ur-05 (spec section 11): the module registry itself runs on
            // the universal system — its typed/keyed store plus the
            // builder and module-factory stores are NON-ROOT registries
            // registered with the registry-of-registries; registration is
            // idempotent (an already-registered store id is skipped) so
            // repeated starter runs and resetForTests cycles stay
            // consistent
            ProcessingResult<Boolean> storesResult = registerModuleRegistryStores(registryManager);
            if (!storesResult.getSuccess())
                return emitManagementResult(
                    false,
                    storesResult.getLogStatus(),
                    "Cannot open the registry bootstrap phase because the module registry stores were not registered: " + storesResult.getMessage(),
                    null,
                    null,
                    CoreOperationKind.MODULE_REGISTERED,
                    REGISTRY_MANAGER_KEY,
                    null
                );

            if (managerWasAlreadyOpen)
                return emitManagementResult(
                    true,
                    LogStatus.INFO,
                    "The registry manager [" + REGISTRY_MANAGER_KEY + "] is already registered.",
                    registryManager,
                    null,
                    CoreOperationKind.MODULE_REGISTERED,
                    REGISTRY_MANAGER_KEY,
                    null
                );

            return emitManagementResult(
                true,
                LogStatus.INFO,
                "The registry bootstrap phase was opened with root registry [" + ROOT_REGISTRY_ID + "].",
                registryManager,
                null,
                CoreOperationKind.MODULE_REGISTERED,
                REGISTRY_MANAGER_KEY,
                null
            );
        }
        catch (Exception e) {
            return emitManagementResult(
                false,
                LogStatus.EXCEPTION,
                "Exception while opening the registry bootstrap phase.",
                null,
                e,
                CoreOperationKind.MODULE_REGISTERED,
                REGISTRY_MANAGER_KEY,
                null
            );
        }
    }

    // closes the bootstrap window exactly once AND engages root protection
    // (ur-04): requires processing() to have opened the manager first —
    // closing an unopened bootstrap is an error, not an implicit open.
    // ORDERING INVARIANT (review-ur-04 F1): the root LOCK is re-asserted
    // BEFORE the phase flip — entry mutations gate only on LOCK_STATE, so
    // flipping to COMPLETED while the root is still UNLOCKED would leave a
    // window where a concurrent root mutation succeeds with no token.
    // requestLock is unprivileged and idempotent (already-LOCKED -> success
    // WARNING), so a repeated starter run stays safe; if the LOCK fails the
    // ERROR return happens while the phase is still IN_PROGRESS, keeping
    // the completion retryable instead of COMPLETED-but-UNLOCKED. The
    // returned result stays the phase result, preserving the ur-03 contract
    // (double completion -> WARNING); a missing root or a failed LOCK is
    // reported as ERROR because root protection cannot be engaged
    //
    // RGP-3a (section 03 D1): BEFORE the lock/flip the configured root
    // protection mode is resolved from the RootProtectionModule built
    // during buildBasicModules (absent -> STRICT_PROTECTION fail-safe
    // default) and latched through the impl-only
    // RegistryManagerModule.selectProtectionMode — the latch runs ahead of
    // requestLock so a latch failure leaves phase, lock state and mode all
    // untouched, and a LOCK failure leaves the mode latched while the
    // phase stays IN_PROGRESS; the retry re-selects the same mode
    // idempotently (selectProtectionMode accepts same-mode re-selection
    // and rejects post-COMPLETED selection, so the latch can never be
    // re-driven once the phase flipped)
    public ProcessingResult<RegistryBootstrapPhase> completeBootstrap() {
        try {
            LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
            if (registryManager == null)
                return emitManagementResult(
                    false,
                    LogStatus.ERROR,
                    "Cannot complete the registry bootstrap phase because the registry manager was not opened.",
                    null,
                    null,
                    CoreOperationKind.LIFECYCLE_STATE_CHANGED,
                    "registry-bootstrap-phase",
                    null
                );

            LxRegistryInt rootRegistry = registryManager.getRootRegistry();
            if (rootRegistry == null)
                return emitManagementResult(
                    false,
                    LogStatus.ERROR,
                    "Cannot complete the registry bootstrap phase because the root registry is not installed.",
                    null,
                    null,
                    CoreOperationKind.LIFECYCLE_STATE_CHANGED,
                    "registry-bootstrap-phase",
                    null
                );

            if (!(registryManager instanceof RegistryManagerModule))
                return emitManagementResult(
                    false,
                    LogStatus.ERROR,
                    "Cannot complete the registry bootstrap phase because the registry manager is not the universal registry manager.",
                    null,
                    null,
                    CoreOperationKind.LIFECYCLE_STATE_CHANGED,
                    "registry-bootstrap-phase",
                    null
                );

            ProcessingResult<RootProtectionMode> protectionModeResult = resolveProtectionMode();
            if (!protectionModeResult.getSuccess())
                return emitManagementResult(
                    false,
                    protectionModeResult.getLogStatus(),
                    "Cannot complete the registry bootstrap phase because the root protection mode was not resolved: " + protectionModeResult.getMessage(),
                    null,
                    null,
                    CoreOperationKind.LIFECYCLE_STATE_CHANGED,
                    "registry-bootstrap-phase",
                    null
                );

            ProcessingResult<RootProtectionMode> modeResult = ((RegistryManagerModule) registryManager).selectProtectionMode(protectionModeResult.getData());
            if (!modeResult.getSuccess())
                return emitManagementResult(
                    false,
                    modeResult.getLogStatus(),
                    "Cannot complete the registry bootstrap phase because the root protection mode was not selected: " + modeResult.getMessage(),
                    null,
                    null,
                    CoreOperationKind.LIFECYCLE_STATE_CHANGED,
                    "registry-bootstrap-phase",
                    null
                );

            ProcessingResult<RegistryLockState> lockResult = rootRegistry.requestLock();
            if (!lockResult.getSuccess())
                return emitManagementResult(
                    false,
                    lockResult.getLogStatus(),
                    "Cannot complete the registry bootstrap phase because the root registry was not LOCKED: " + lockResult.getMessage(),
                    null,
                    null,
                    CoreOperationKind.LIFECYCLE_STATE_CHANGED,
                    "registry-bootstrap-phase",
                    null
                );

            // the phase flip itself already emits the BOOTSTRAP_COMPLETE
            // registry-operation event (category CORE) inside the manager —
            // returning it unwrapped keeps exactly one event per outcome
            return registryManager.completeBootstrap();
        }
        catch (Exception e) {
            return emitManagementResult(
                false,
                LogStatus.EXCEPTION,
                "Exception while completing the registry bootstrap phase.",
                null,
                e,
                CoreOperationKind.LIFECYCLE_STATE_CHANGED,
                "registry-bootstrap-phase",
                null
            );
        }
    }

    // UNLOCK PRIVILEGE (ur-04, D-UR-2 -> sec-03, D-SEC-8 -> sec-05 gate)
    // the ONLY supported issuance path for root UNLOCK privilege:
    // mints an LxTokenInt of the registered "registry-unlock" token type
    // scoped to the core root registry through the universal token
    // manager (ModuleManager.getTokenManager — SEC-04 surface). Callers
    // still need the concrete RegistryModule to consume the token
    // (requestUnlock(token) / mutateUnlocked(token, batch)) — the cast
    // to the implementation IS the second half of the privilege
    // boundary, same trust model as the fixed-root store bypass.
    // Legitimate holders: core composition-root code performing an
    // explicitly authorized root mutation.
    //
    // sec-05 (section 03 D2): issuance is gated by the bootstrap
    // protection-mode contract — RegistryManagerModule
    // .isRootTokenIssuancePermitted() permits issuance for the whole
    // IN_PROGRESS window in both modes and after COMPLETED only under
    // DYNAMIC_ACCESS, so post-bootstrap issuance for the root scope is
    // closed under STRICT_PROTECTION. The query is impl-only (same
    // cast trust model as selectProtectionMode), so a foreign
    // LxRegistryManagerInt implementation cannot prove the gate and is
    // rejected.
    //
    // FSR-03 / SEC-004 (hybrid disposition): the generic
    // LxTokenManagerInt.issueToken path can no longer mint the
    // "registry-unlock" type (isPubliclyIssuable == false, enforced
    // inside TokenManagerModule) and the reserved type id cannot be
    // registered through the public registerTokenType (anti-squat), so
    // this method is the ONLY supported mint path: it binds the type
    // through registerPrivilegedTokenType and issues through
    // issuePrivilegedToken on the concrete TokenManagerModule
    public ProcessingResult<LxTokenInt> issueRootUnlockToken() {
        try {
            // the bootstrap window must be open: without the registry
            // manager there is no root registry to unlock — same
            // precondition the retired manager-side mint enforced
            LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
            if (registryManager == null)
                return emitManagementResult(
                    false,
                    LogStatus.ERROR,
                    "Cannot issue a root unlock token because the registry manager was not opened.",
                    null,
                    null,
                    CoreOperationKind.ROOT_PROTECTION_DENIED,
                    ROOT_REGISTRY_ID,
                    null
                );

            if (!(registryManager instanceof RegistryManagerModule))
                return emitManagementResult(
                    false,
                    LogStatus.ERROR,
                    "Cannot issue a root unlock token because the registry manager is not the universal registry manager.",
                    null,
                    null,
                    CoreOperationKind.ROOT_PROTECTION_DENIED,
                    ROOT_REGISTRY_ID,
                    null
                );

            if (!((RegistryManagerModule) registryManager).isRootTokenIssuancePermitted())
                return emitManagementResult(
                    false,
                    LogStatus.SECURITY,
                    "Cannot issue a root unlock token because root token issuance is not permitted in the current bootstrap phase and protection mode.",
                    null,
                    null,
                    CoreOperationKind.ROOT_PROTECTION_DENIED,
                    ROOT_REGISTRY_ID,
                    null
                );

            LxTokenManagerInt tokenManager = ModuleManager.getTokenManager();
            if (tokenManager == null)
                return emitManagementResult(
                    false,
                    LogStatus.ERROR,
                    "Cannot issue a root unlock token because the token manager is not available.",
                    null,
                    null,
                    CoreOperationKind.ROOT_PROTECTION_DENIED,
                    ROOT_REGISTRY_ID,
                    null
                );

            // FSR-03 / SEC-004: the "registry-unlock" type opts out of
            // public issuance (LxTokenTypeInt.isPubliclyIssuable ==
            // false) and its type id is reserved, so BOTH the type
            // registration and the mint must go through the impl-only
            // privileged channel on the concrete TokenManagerModule —
            // the same cast trust model as the RegistryManagerModule
            // gate above: a foreign LxTokenManagerInt implementation
            // cannot prove the privileged path and is rejected
            if (!(tokenManager instanceof TokenManagerModule))
                return emitManagementResult(
                    false,
                    LogStatus.ERROR,
                    "Cannot issue a root unlock token because the token manager is not the universal token manager.",
                    null,
                    null,
                    CoreOperationKind.ROOT_PROTECTION_DENIED,
                    ROOT_REGISTRY_ID,
                    null
                );

            TokenManagerModule tokenManagerModule = (TokenManagerModule) tokenManager;

            // the "registry-unlock" type must be registered before
            // issuance; requireTokenType guards the registration so
            // repeated calls stay idempotent. The reserved type id can
            // only be bound through the privileged registration —
            // public registerTokenType rejects it (anti-squat)
            ProcessingResult<LxTokenTypeInt> typeResult = tokenManager.requireTokenType(RegistryUnlockTokenTypeModule.TYPE_ID);
            if (!typeResult.getSuccess()) {
                ProcessingResult<Boolean> registrationResult = tokenManagerModule.registerPrivilegedTokenType(new RegistryUnlockTokenTypeModule());
                if (!registrationResult.getSuccess())
                    return emitManagementResult(
                        false,
                        registrationResult.getLogStatus(),
                        "Cannot issue a root unlock token because the registry-unlock token type was not registered: " + registrationResult.getMessage(),
                        null,
                        null,
                        CoreOperationKind.ROOT_PROTECTION_DENIED,
                        ROOT_REGISTRY_ID,
                        null
                    );
            }

            Set<SecurityOperationKind> permittedOperations = new LinkedHashSet<>();
            permittedOperations.add(SecurityOperationKind.UNLOCK);
            permittedOperations.add(SecurityOperationKind.WRITE);

            LxTokenScopeInt scope = new TokenScopeModule(ROOT_REGISTRY_ID, permittedOperations);

            // the issuance outcome itself emits the TOKEN_ISSUED token
            // audit event inside the manager — returning it unwrapped
            // keeps exactly one event per outcome
            return tokenManagerModule.issuePrivilegedToken(RegistryUnlockTokenTypeModule.TYPE_ID, ROOT_UNLOCK_TOKEN_OWNER, scope);
        }
        catch (Exception e) {
            return emitManagementResult(
                false,
                LogStatus.EXCEPTION,
                "Exception while issuing the root unlock token.",
                null,
                e,
                CoreOperationKind.ROOT_PROTECTION_DENIED,
                ROOT_REGISTRY_ID,
                null
            );
        }
    }

    // INTERNAL
    // resolves the protection mode latched at bootstrap close from the
    // RootProtectionModule config built during buildBasicModules (before
    // either completeBootstrap() call site in CoreStarterModule); an
    // absent module means the bare/test bootstrap path and resolves to
    // the STRICT_PROTECTION fail-safe default. The stored value is
    // already validated to a RootProtectionMode name by
    // RootProtectionModuleBuilder — an unparseable value can only come
    // from a manually placed module and is reported as ERROR rather than
    // silently defaulted
    private ProcessingResult<RootProtectionMode> resolveProtectionMode() {
        try {
            RootProtectionModule rootProtectionModule = ModuleManager.getModule(RootProtectionModule.class);

            if (rootProtectionModule == null)
                return ProcessingResult.success(LogStatus.INFO, "The root protection module is not registered; the STRICT_PROTECTION default applies.", RootProtectionMode.STRICT_PROTECTION);

            try {
                return ProcessingResult.success(LogStatus.INFO, "The root protection mode [" + rootProtectionModule.ROOT_PROTECTION_MODE + "] was resolved.", RootProtectionMode.valueOf(rootProtectionModule.ROOT_PROTECTION_MODE));
            }
            catch (IllegalArgumentException e) {
                return ProcessingResult.error(LogStatus.ERROR, "Cannot resolve the root protection mode because the configured value [" + rootProtectionModule.ROOT_PROTECTION_MODE + "] is not a RootProtectionMode.");
            }
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the root protection mode.", e);
        }
    }

    // registers the three module-registry stores (typed/keyed module
    // entries, builders, module factories) with the registry-of-registries;
    // each store is a NON-ROOT RegistryModule whose lock domain stays
    // consumer-owned, so registration is allowed both inside the bootstrap
    // window and after COMPLETED. Already-registered store ids are skipped
    // so the call is idempotent across repeated starter runs — but only
    // when the occupying instance IS this store; a different instance
    // under a store id is an F39 collision and fails with SECURITY
    private ProcessingResult<Boolean> registerModuleRegistryStores(
        LxRegistryManagerInt registryManager
    ) {
        try {
            LxModuleRegistryInt moduleRegistry = ModuleManager.getModuleRegistry();
            if (!(moduleRegistry instanceof ModuleManagerModule))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot register the module registry stores because the module registry is not a ModuleManagerModule.");

            ModuleManagerModule moduleManagerModule = (ModuleManagerModule) moduleRegistry;

            RegistryModule[] stores = {
                moduleManagerModule.getRegistryStore(),
                moduleManagerModule.getBuilderRegistry().getRegistryStore(),
                moduleManagerModule.getModuleFactoryRegistry().getRegistryStore()
            };

            for (int i = 0; i < stores.length; i++) {
                RegistryModule store = stores[i];

                LxRegistryInt existingStore = registryManager.getRegistry(store.getRegistryId());

                if (existingStore != null) {
                    // audit F39: the same instance already present is the
                    // idempotent skip; a DIFFERENT instance occupying the
                    // store id is a collision — fail the bootstrap open
                    // with SECURITY instead of silently keeping the
                    // foreign store
                    if (existingStore != store)
                        return ProcessingResult.error(LogStatus.SECURITY, "Cannot register the module registry store [" + store.getRegistryId() + "] because a different registry instance already occupies the id.");

                    continue;
                }

                ProcessingResult<Boolean> registrationResult = registryManager.registerRegistry(store);
                if (!registrationResult.getSuccess())
                    return ProcessingResult.error(registrationResult.getLogStatus(), "Cannot register the module registry store [" + store.getRegistryId() + "]: " + registrationResult.getMessage());
            }

            return ProcessingResult.success(LogStatus.INFO, "The module registry stores were registered with the registry manager.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering the module registry stores.", e);
        }
    }

    // CORE-3 (section 03 D7): bootstrap-management outcomes are
    // management events — emitted as CORE-category pipeline events via
    // CoreOperationEventEmitter; the returned quiet *WithoutOutput
    // result preserves message, severity, payload and stack trace
    // byte-for-byte while the event carries the structured
    // CoreOperationEvent payload (one event per outcome, no duplicate
    // lines)
    private <T> ProcessingResult<T> emitManagementResult(
        boolean success,
        LogStatus logStatus,
        String message,
        T data,
        Throwable cause,
        CoreOperationKind kind,
        String subject,
        String detail
    ) {
        return CoreOperationEventEmitter.emit(
            success,
            logStatus,
            message,
            data,
            cause,
            new CoreOperationEvent(kind, subject, detail, success, logStatus)
        );
    }
}
