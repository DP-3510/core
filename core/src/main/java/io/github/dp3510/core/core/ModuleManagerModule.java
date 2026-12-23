package io.github.dp3510.core.core;
// java
import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.interfaces.modules.LxModuleRegistryInt;
import io.github.dp3510.core.interfaces.network.LxNetworkClientInt;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.interfaces.runtime.LxDegradedModeInt;
import io.github.dp3510.core.interfaces.execution.LxAdmissionPolicyInt;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.interfaces.terminal.LxSecretInputInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryEntryInt;
import io.github.dp3510.core.interfaces.registry.RegistryEntryState;
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.interfaces.security.LxModuleSecInt;
import io.github.dp3510.core.interfaces.security.LxSecurityPolicyInt;
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.interfaces.security.LxTokenManagerInt;
import io.github.dp3510.core.interfaces.security.ModuleProtectionState;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.lifecycle.CoreLifecycleMutationGateModule;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.lifecycle.CoreLifecycleStatus;
import io.github.dp3510.core.lifecycle.JvmLivenessSentinelTeardownModule;
import io.github.dp3510.core.lifecycle.TerminalKeepAliveTeardownModule;
import io.github.dp3510.core.modules.*;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.registry.RegistryMutationBatch;
import io.github.dp3510.core.security.OpenSecurityPolicyModule;
import io.github.dp3510.core.security.TokenManagerModule;
import io.github.dp3510.core.secrets.SecretManagerModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.tools.SecretInputModule;
import io.github.dp3510.core.tools.debugging.CoreOperationEvent;
import io.github.dp3510.core.tools.debugging.CoreOperationEventEmitter;
import io.github.dp3510.core.tools.debugging.CoreOperationKind;
import io.github.dp3510.core.tools.debugging.LogOutputTeardownModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.execution.DefaultAdmissionPolicyModule;
import io.github.dp3510.core.tools.debugging.RuntimeDegradedModeControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// ur-05 (spec section 11): the module registry now runs ON the universal
// registry system — the typed (Class-keyed) and keyed (String-keyed)
// module entries are stored in a dedicated NON-ROOT RegistryModule
// (MODULE_STORE, consumer-owned lock domain kept UNLOCKED for the process
// lifetime because module registration legitimately continues after the
// core bootstrap window closes — UNLOCKED is the LOCK domain only:
// lifecycle-hardening a-02 installs the core lifecycle mutation gate on
// it, so every entry mutation is denied once the lifecycle latches
// FAILED/SHUTTING_DOWN/TERMINATED while reads and lock transitions stay
// open). The universal store provides the
// storage, the single-monitor locking, the REMOVED tombstones and the
// per-entry metadata (owner/registeredAtMicros/state); every former store
// path now emits its registry-op ProcessingResult through it. The
// TYPED_MODULES/ADDITIONAL_MODULES semantics — fixed-root guards, the
// putIfAbsent/update-only replace contracts, the silent fixed-root
// storeModule skip and the null-module typed remove — are preserved on
// this facade, which remains the LxModuleRegistryInt implementation
//
// sec-07 security contract adoption (section 02 addendum, Q-6 = YES):
// the module registry exposes its LxModuleSecInt surface through
// getSecurityContract() — a delegating view over the MODULE_STORE
// lock/token machinery, same pattern as RegistryModule's view (the
// view keeps the frozen LxModuleRegistryInt surface untouched and the
// linearization domain is the store's own MUTATION_LOCK). The default
// OpenSecurityPolicyModule permits everything, so functional-module
// registration/replacement/removal stays token-free — dynamic
// replaceability is a hard requirement; LOCK/UNLOCK/PROTECT/UNPROTECT
// transitions funnel through checkPermission so a stricter injected
// policy (token authorization, sec-03/04) can gate them
//
// sec-04 token-manager wiring (section 02 SEC-04): LxTokenManagerInt is
// seeded as a REGULAR typed module — deliberately NOT a fixed root
// (Q-2 default; replaceability decision Q-4): consumers may swap or
// remove it through the standard typed-module replaceModule/removeModule
// path like any other seeded module, and nothing hardcodes the concrete
// TokenManagerModule. Its dedicated TOKEN_STORE registry self-registers
// lazily through ModuleManager.registerConsumerRegistryStore on first
// use, so it works both inside and after the bootstrap window
public final class ModuleManagerModule implements LxModuleRegistryInt {

    // VARIABLES
    public static final String MODULE_REGISTRY_KEY = "module-registry";
    public static final String TERMINAL_KEY = "terminal";
    public static final String TERMINAL_PROGRESS_CONTROLLER_KEY = "terminal-progress-controller";
    public static final String NETWORK_REQUEST_SENDER_KEY = "network-request-sender";
    // ur-03: the universal registry manager slot — a fixed root so consumer
    // add/replace/remove through the keyed registry is rejected with WARNING
    // and only the composition-root bootstrap path can populate it
    public static final String REGISTRY_MANAGER_KEY = "registry-manager";

    private static final String MODULE_STORE_ID = "core-module-registry";
    private static final String OWNER_MODULE_REGISTRY = "core-module-registry";

    private static final Set<String> FIXED_ROOT_KEYS = Set.of(
        MODULE_REGISTRY_KEY,
        TERMINAL_KEY,
        TERMINAL_PROGRESS_CONTROLLER_KEY,
        NETWORK_REQUEST_SENDER_KEY,
        REGISTRY_MANAGER_KEY
    );

    // ur-06 (DEV-002 closure): the fixed-root type<->key CORRESPONDENCE is
    // declared as one pair table — the 3-arg storeFixedRootModule accepts
    // only a (type, key) pair listed here, so a fixed-root type can no
    // longer be written under a different fixed-root key. Every pair value
    // is a member of FIXED_ROOT_KEYS; REGISTRY_MANAGER_KEY stays in
    // FIXED_ROOT_KEYS but has no typed counterpart — it is a keyed-only
    // fixed root populated through the 2-arg overload by the bootstrap path
    private static final Map<Class<?>, String> FIXED_ROOT_PAIRS = Map.of(
        ModuleManagerModule.class, MODULE_REGISTRY_KEY,
        TerminalModule.class, TERMINAL_KEY,
        LxProgressControllerInt.class, TERMINAL_PROGRESS_CONTROLLER_KEY,
        LxNetworkClientInt.class, NETWORK_REQUEST_SENDER_KEY
    );

    // FSR-03 / SEC-004 replaceModule review (documentation only —
    // replacement semantics intentionally unchanged): the fixed-root
    // guard covers ModuleManagerModule itself, TerminalModule,
    // LxProgressControllerInt, LxNetworkClientInt and the keyed
    // REGISTRY_MANAGER_KEY, but the following security-critical
    // modules remain replaceable/removable through the standard
    // typed-module replaceModule/removeModule path BY DESIGN (trusted
    // in-process composition — STRICT_PROTECTION is not a sandbox):
    // - LxTokenManagerInt: replaceable per the sec-04 Q-4 decision
    //   documented above; swapping it replaces the whole token
    //   authority, and RegistryBootstrapModule.issueRootUnlockToken
    //   fails closed on a foreign implementation (it requires the
    //   concrete TokenManagerModule privileged channel);
    // - LxSecretStoreInt: the secret authority is equally swappable;
    // - RootProtectionModule (typed config): mutable post-bootstrap —
    //   ROOT_PROTECTION_MAX_ACTIVE_TOKENS is read lazily per issuance
    //   (the protection MODE itself is latched at bootstrap close and
    //   cannot be re-selected);
    // - every consumer registry store reachable through
    //   ModuleManager.registerConsumerRegistryStore.
    // storeFixedRootModule (both overloads) remains a public
    // composition-root bypass for the declared fixed-root pairs —
    // callers inside the trusted JVM can re-store fixed roots, which
    // is the documented trusted-JVM bound of the whole module
    // registry

    private final RegistryModule MODULE_STORE;
    private final BuilderRegistry BUILDER_REGISTRY;
    private final ModuleFactoryRegistry MODULE_FACTORY_REGISTRY;

    private final LxSecurityPolicyInt SECURITY_POLICY;
    private final LxModuleSecInt SECURITY_CONTRACT;

    // CONSTRUCTORS
    public ModuleManagerModule() {
        this(null);
    }

    // sec-07 policy injection point: a null policy falls back to the
    // open default so the no-arg composition path is unchanged; a
    // stricter policy (token authorization) is plugged in here by the
    // composition root once sec-03/04 land
    public ModuleManagerModule(
        LxSecurityPolicyInt securityPolicy
    ) {
        this.MODULE_STORE = new RegistryModule(MODULE_STORE_ID, false);
        this.BUILDER_REGISTRY = new BuilderRegistry();
        this.MODULE_FACTORY_REGISTRY = new ModuleFactoryRegistry();

        this.SECURITY_POLICY = securityPolicy != null ? securityPolicy : new OpenSecurityPolicyModule();
        this.SECURITY_CONTRACT = new SecurityContractView();

        // lifecycle-hardening a-02: install the core lifecycle mutation
        // gate on the three MODULE-DOMAIN stores BEFORE seedDefaults()
        // and before this instance is published through
        // ModuleManager.registry() — the ctor completes inside the
        // registry() monitor hold, so no foreign code can reach these
        // stores (or pre-install a different gate) during the window
        // (C-2: first-install-wins makes a foreign pre-install
        // impossible here by construction). Consumer stores registered
        // via ModuleManager.registerConsumerRegistryStore deliberately
        // get NO lifecycle gate — drain-window writes are legitimate and
        // their terminal protection is the a-04 terminateMutations sweep
        this.MODULE_STORE.installMutationGate(CoreLifecycleMutationGateModule.INSTANCE);
        this.BUILDER_REGISTRY.getRegistryStore().installMutationGate(CoreLifecycleMutationGateModule.INSTANCE);
        this.MODULE_FACTORY_REGISTRY.getRegistryStore().installMutationGate(CoreLifecycleMutationGateModule.INSTANCE);

        seedDefaults();
    }

    // GETTERS & SETTERS
    public BuilderRegistry getBuilderRegistry() { return this.BUILDER_REGISTRY; }
    public ModuleFactoryRegistry getModuleFactoryRegistry() { return this.MODULE_FACTORY_REGISTRY; }

    // ur-05: the universal-registry store backing the typed/keyed module
    // entries; a NON-ROOT consumer-owned registry that the bootstrap wiring
    // registers with the registry-of-registries
    public RegistryModule getRegistryStore() { return this.MODULE_STORE; }

    // SECURITY CONTRACT (sec-07)
    // the LxModuleSecInt surface of THIS module registry — a stable
    // per-instance view delegating to the MODULE_STORE lock machinery;
    // see SecurityContractView for the delegation shape
    public LxModuleSecInt getSecurityContract() { return this.SECURITY_CONTRACT; }

    // VALIDATORS
    public boolean isFixedRootKey(
        String key
    ) {
        try {
            return key != null && FIXED_ROOT_KEYS.contains(key);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking fixed root key [" + key + "].", e);
            return false;
        }
    }

    // ur-06: a fixed-root type is exactly a type declared in FIXED_ROOT_PAIRS
    private boolean isFixedRootType(
        Class<?> type
    ) {
        try {
            return type != null && FIXED_ROOT_PAIRS.containsKey(type);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking fixed root type.", e);
            return false;
        }
    }

    // ur-06: the (type, key) pair must be declared in FIXED_ROOT_PAIRS —
    // independent membership in the fixed-root type set and the fixed-root
    // key set is NOT sufficient (DEV-002)
    private boolean isFixedRootPair(
        Class<?> type,
        String key
    ) {
        try {
            return type != null
                && key != null
                && FIXED_ROOT_PAIRS.containsKey(type)
                && FIXED_ROOT_PAIRS.get(type).equals(key);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking fixed root pair.", e);
            return false;
        }
    }

    private boolean validateTypedArgs(
        Class<?> type,
        Object module
    ) {
        try {
            if (type == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [module type] is null.");
                return false;
            }

            if (module == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [module] is null.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating typed module arguments.", e);
            return false;
        }
    }

    private boolean validateKeyedArgs(
        String key,
        Object module
    ) {
        try {
            if (key == null || key.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [module key] is null or empty.");
                return false;
            }

            if (module == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [module] is null.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating keyed module arguments.", e);
            return false;
        }
    }

    // SECURITY GATE (sec-07)
    // the single pre-execution gate of the security contract: delegates
    // the decision to this registry's LxSecurityPolicyInt with the
    // security-contract view as the protected-object argument, so
    // target.getSecurityId() resolves to the MODULE_STORE registry id.
    // The default OpenSecurityPolicyModule permits everything quietly;
    // module add/replace/remove never call this gate — functional-module
    // registration stays token-free by design
    public ProcessingResult<Boolean> checkPermission(
        SecurityOperationKind operation,
        Object authorization
    ) {
        try {
            if (operation == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [security operation] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot check permission because variable [security operation] is null.");
            }

            return this.SECURITY_POLICY.authorize(operation, this.SECURITY_CONTRACT, authorization);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking permission on the module registry [" + MODULE_STORE_ID + "].", e);
        }
    }

    // TYPED REGISTRY
    public <T> boolean addModule(
        Class<T> type,
        T module
    ) {
        try {
            if (!validateTypedArgs(type, module))
                return false;

            // putIfAbsent semantics: an existing ACTIVE entry rejects
            // silently, exactly like the former ConcurrentHashMap
            if (this.MODULE_STORE.exists(type))
                return false;

            return this.MODULE_STORE.register(OWNER_MODULE_REGISTRY, type, module).getSuccess();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while adding typed module [" + type.getName() + "].", e);
            return false;
        }
    }

    public <T> boolean replaceModule(
        Class<T> type,
        T module
    ) {
        try {
            if (!validateTypedArgs(type, module))
                return false;

            if (isFixedRootType(type)) {
                // CORE-3 (section 03 D7): fixed-root denials are
                // management-state security events — emitted as a
                // CORE-category pipeline event; the returned quiet
                // result is discarded exactly like the former
                // fire-and-forget ProcessingResult.error
                CoreOperationEventEmitter.emit(
                    false,
                    LogStatus.WARNING,
                    "The fixed root module [" + type.getName() + "] cannot be replaced.",
                    null,
                    null,
                    new CoreOperationEvent(CoreOperationKind.MODULE_REPLACED, type.getName(), null, false, LogStatus.WARNING)
                );
                return false;
            }

            // the universal replace() is an upsert; the update-only
            // semantics of the former ConcurrentHashMap.replace (absent
            // entry -> false without a log) are kept by checking existence
            // first — a lost race degrades to the upsert, never to a wrong
            // rejection
            if (!this.MODULE_STORE.exists(type))
                return false;

            return this.MODULE_STORE.replace(OWNER_MODULE_REGISTRY, type, module).getSuccess();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while replacing typed module [" + type.getName() + "].", e);
            return false;
        }
    }

    public <T> T getModule(
        Class<T> type
    ) {
        try {
            if (type == null)
                return null;

            return this.MODULE_STORE.get(type);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching typed module.", e);
            return null;
        }
    }

    public boolean removeModule(
        Class<?> type
    ) {
        try {
            if (type == null)
                return false;

            if (isFixedRootType(type)) {
                CoreOperationEventEmitter.emit(
                    false,
                    LogStatus.WARNING,
                    "The fixed root module [" + type.getName() + "] cannot be removed.",
                    null,
                    null,
                    new CoreOperationEvent(CoreOperationKind.MODULE_REMOVED, type.getName(), null, false, LogStatus.WARNING)
                );
                return false;
            }

            if (!this.MODULE_STORE.exists(type))
                return false;

            return this.MODULE_STORE.remove(type).getSuccess();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while removing typed module.", e);
            return false;
        }
    }

    public boolean existModule(
        Class<?> type
    ) {
        try {
            return type != null && this.MODULE_STORE.exists(type);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking typed module.", e);
            return false;
        }
    }

    public Set<Class<?>> getTypedModuleTypes() {
        return this.MODULE_STORE.getRegisteredTypes();
    }

    public <T> ProcessingResult<T> requireModule(
        Class<T> type
    ) {
        try {
            if (type == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot require typed module because variable [type] is null.");

            T module = getModule(type);
            if (module == null)
                return ProcessingResult.error(LogStatus.ERROR, "The required typed module [" + type.getName() + "] is not registered.");

            return ProcessingResult.success(LogStatus.INFO, "The required typed module [" + type.getName() + "] was retrieved.", module);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requiring typed module.", e);
        }
    }

    // KEYED REGISTRY
    public boolean addModule(
        String key,
        Object module
    ) {
        try {
            if (!validateKeyedArgs(key, module))
                return false;

            if (isFixedRootKey(key)) {
                CoreOperationEventEmitter.emit(
                    false,
                    LogStatus.WARNING,
                    "The fixed root module key [" + key + "] cannot be registered again.",
                    null,
                    null,
                    new CoreOperationEvent(CoreOperationKind.MODULE_REGISTERED, key, null, false, LogStatus.WARNING)
                );
                return false;
            }

            if (this.MODULE_STORE.exists(key))
                return false;

            return this.MODULE_STORE.register(OWNER_MODULE_REGISTRY, key, module).getSuccess();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while adding keyed module [" + key + "].", e);
            return false;
        }
    }

    public boolean replaceModule(
        String key,
        Object module
    ) {
        try {
            if (!validateKeyedArgs(key, module))
                return false;

            if (isFixedRootKey(key)) {
                CoreOperationEventEmitter.emit(
                    false,
                    LogStatus.WARNING,
                    "The fixed root module key [" + key + "] cannot be replaced.",
                    null,
                    null,
                    new CoreOperationEvent(CoreOperationKind.MODULE_REPLACED, key, null, false, LogStatus.WARNING)
                );
                return false;
            }

            if (!this.MODULE_STORE.exists(key)) {
                CoreOperationEventEmitter.emit(
                    false,
                    LogStatus.WARNING,
                    "The keyed module [" + key + "] is not registered.",
                    null,
                    null,
                    new CoreOperationEvent(CoreOperationKind.MODULE_REPLACED, key, null, false, LogStatus.WARNING)
                );
                return false;
            }

            return this.MODULE_STORE.replace(OWNER_MODULE_REGISTRY, key, module).getSuccess();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while replacing keyed module [" + key + "].", e);
            return false;
        }
    }

    public Object getModule(
        String key
    ) {
        try {
            if (key == null)
                return null;

            return this.MODULE_STORE.get(key);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching keyed module [" + key + "].", e);
            return null;
        }
    }

    public boolean removeModule(
        String key
    ) {
        try {
            if (key == null)
                return false;

            if (isFixedRootKey(key)) {
                CoreOperationEventEmitter.emit(
                    false,
                    LogStatus.WARNING,
                    "The fixed root module key [" + key + "] cannot be removed.",
                    null,
                    null,
                    new CoreOperationEvent(CoreOperationKind.MODULE_REMOVED, key, null, false, LogStatus.WARNING)
                );
                return false;
            }

            if (!this.MODULE_STORE.exists(key))
                return false;

            return this.MODULE_STORE.remove(key).getSuccess();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while removing keyed module [" + key + "].", e);
            return false;
        }
    }

    public boolean existModule(
        String key
    ) {
        try {
            return key != null && this.MODULE_STORE.exists(key);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking keyed module [" + key + "].", e);
            return false;
        }
    }

    public Set<String> getModuleKeys() {
        return this.MODULE_STORE.getRegisteredKeys();
    }

    public ProcessingResult<Object> requireModule(
        String key
    ) {
        try {
            if (key == null || key.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot require keyed module because variable [key] is null or empty.");

            Object module = this.MODULE_STORE.get(key);
            if (module == null)
                return ProcessingResult.error(LogStatus.ERROR, "The required keyed module [" + key + "] is not registered.");

            return ProcessingResult.success(LogStatus.INFO, "The required keyed module [" + key + "] was retrieved.", module);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requiring keyed module [" + key + "].", e);
        }
    }

    // FIXED ROOT REGISTRATION (composition root only)
    // bypasses the fixed-root guards so the bootstrap can populate the reserved
    // typed class and keyed entry; only a (type, key) pair declared in
    // FIXED_ROOT_PAIRS is accepted (ur-06) and a null module is rejected
    // instead of clearing the entries.
    // Atomicity (ur-05/ur-06 implementer choice): the typed+keyed pair is
    // written as ONE RegistryMutationBatch inside a single MUTATION_LOCK
    // hold via mutateUnlocked — an observer can never see the typed entry
    // without the keyed entry (the former two-map put pair was not atomic)
    public <T> void storeFixedRootModule(
        Class<T> type,
        String key,
        T module
    ) {
        try {
            if (type == null || key == null)
                return;

            if (!isFixedRootPair(type, key)) {
                CoreOperationEventEmitter.emit(
                    false,
                    LogStatus.WARNING,
                    "The fixed root module pair [type " + type.getName() + ", key " + key + "] is not declared and cannot be stored.",
                    null,
                    null,
                    new CoreOperationEvent(CoreOperationKind.FIXED_ROOT_STORED, key, type.getName(), false, LogStatus.WARNING)
                );
                return;
            }

            if (module == null) {
                CoreOperationEventEmitter.emit(
                    false,
                    LogStatus.WARNING,
                    "The fixed root module [" + key + "] cannot be cleared.",
                    null,
                    null,
                    new CoreOperationEvent(CoreOperationKind.FIXED_ROOT_STORED, key, null, false, LogStatus.WARNING)
                );
                return;
            }

            RegistryMutationBatch batch = new RegistryMutationBatch();
            batch.addTypedReplace(OWNER_MODULE_REGISTRY, type, module);
            batch.addKeyedReplace(OWNER_MODULE_REGISTRY, key, module);

            // audit F16: the batch mutation result was previously
            // discarded — a failed fixed-root store must surface a log
            // line even though this composition-root method stays void
            ProcessingResult<Boolean> mutationResult = this.MODULE_STORE.mutateUnlocked(null, batch);

            if (mutationResult == null || !Boolean.TRUE.equals(mutationResult.getSuccess()))
                ProcessingResult.error(LogStatus.ERROR, "Cannot store the fixed root module [" + key + "].");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while storing fixed root module [" + key + "].", e);
        }
    }

    // FIXED-ROOT WIRING (composition root only; bypasses the keyed mutation
    // guards so the reserved fixed-root keys can be populated by the owning
    // orientation step; a null module is rejected, fixed roots cannot be cleared)
    public void storeFixedRootModule(
        String key,
        Object module
    ) {
        try {
            if (!isFixedRootKey(key) || MODULE_REGISTRY_KEY.equals(key)) {
                CoreOperationEventEmitter.emit(
                    false,
                    LogStatus.ERROR,
                    "Variable [key] is not a reservable fixed root key [" + key + "].",
                    null,
                    null,
                    new CoreOperationEvent(CoreOperationKind.FIXED_ROOT_STORED, key, null, false, LogStatus.ERROR)
                );
                return;
            }

            if (module == null) {
                CoreOperationEventEmitter.emit(
                    false,
                    LogStatus.WARNING,
                    "The fixed root module key [" + key + "] cannot be cleared.",
                    null,
                    null,
                    new CoreOperationEvent(CoreOperationKind.FIXED_ROOT_STORED, key, null, false, LogStatus.WARNING)
                );
                return;
            }

            // audit F16: the replace result was previously discarded —
            // a failed fixed-root store must surface a log line even
            // though this composition-root method stays void
            ProcessingResult<Boolean> replaceResult = this.MODULE_STORE.replace(OWNER_MODULE_REGISTRY, key, module);

            if (replaceResult == null || !Boolean.TRUE.equals(replaceResult.getSuccess()))
                ProcessingResult.error(LogStatus.ERROR, "Cannot store the fixed root module [" + key + "].");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while storing fixed root module [" + key + "].", e);
        }
    }

    // ADDITIONAL REGISTRY API (not part of LxModuleRegistryInt)
    public <T> void storeModule(
        Class<T> type,
        T module
    ) {
        try {
            if (type == null || isFixedRootType(type))
                return;

            if (module == null) {
                // the universal remove() rejects absent entries with an
                // ERROR result; the former ConcurrentHashMap.remove was
                // silent, so existence is checked first to preserve it
                if (this.MODULE_STORE.exists(type)) {
                    // audit F16: the remove result was previously
                    // discarded — a failed removal must surface a log
                    // line even though this method stays void
                    ProcessingResult<Boolean> removeResult = this.MODULE_STORE.remove(type);

                    if (removeResult == null || !Boolean.TRUE.equals(removeResult.getSuccess()))
                        ProcessingResult.error(LogStatus.ERROR, "Cannot remove the typed module [" + type.getName() + "].");
                }
            }
            else {
                // audit F16: the replace result was previously discarded —
                // a failed store must surface a log line even though this
                // method stays void
                ProcessingResult<Boolean> replaceResult = this.MODULE_STORE.replace(OWNER_MODULE_REGISTRY, type, module);

                if (replaceResult == null || !Boolean.TRUE.equals(replaceResult.getSuccess()))
                    ProcessingResult.error(LogStatus.ERROR, "Cannot store the typed module [" + type.getName() + "].");
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while storing typed module.", e);
        }
    }

    public <T> ProcessingResult<T> requireModule(
        String key,
        Class<T> type
    ) {
        try {
            if (key == null || key.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot require keyed module because variable [key] is null or empty.");

            if (type == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot require keyed module [" + key + "] because variable [type] is null.");

            Object module = this.MODULE_STORE.get(key);
            if (module == null)
                return ProcessingResult.error(LogStatus.ERROR, "The required keyed module [" + key + "] is not registered.");

            if (!type.isInstance(module))
                return ProcessingResult.error(LogStatus.ERROR, "The required keyed module [" + key + "] has type [" + module.getClass().getName() + "], expected [" + type.getName() + "].");

            return ProcessingResult.success(LogStatus.INFO, "The required keyed module [" + key + "] was retrieved.", type.cast(module));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requiring keyed module [" + key + "].", e);
        }
    }

    // REGISTRY SNAPSHOT (lifecycle-hardening b-01)
    // read-only, lock-bounded copy of every ACTIVE module entry for the
    // shutdown teardown walk: the underlying RegistryModule.getEntries()
    // takes MODULE_STORE's MUTATION_LOCK exactly once and copies the
    // entry snapshots — no ProcessingResult is constructed inside the
    // monitor (T-0002) — and this method only maps the already-immutable
    // LxRegistryEntryInt views into ModuleRegistryEntry rows. REMOVED
    // tombstones and entries without a payload are filtered out. The
    // returned list is unmodifiable; mutating the registry afterwards
    // never alters it. Reads stay permitted after the Area-3 registry
    // freeze (deny-mutation-only), so post-freeze calls return the same
    // content shape — see plan/lifecycle-hardening b-01/b-02 seam notes.
    public List<ModuleRegistryEntry> snapshotModules() {
        try {
            Set<LxRegistryEntryInt> entries = this.MODULE_STORE.getEntries();

            if (entries == null || entries.isEmpty())
                return Collections.emptyList();

            List<ModuleRegistryEntry> snapshot = new ArrayList<>(entries.size());
            long seq = 0;

            for (LxRegistryEntryInt entry : entries) {
                if (entry == null
                    || entry.getState() != RegistryEntryState.ACTIVE
                    || entry.getEntry() == null)
                    continue;

                snapshot.add(new ModuleRegistryEntry(
                    entry.getKey(),
                    entry.getType(),
                    entry.getEntry(),
                    entry.getOwner(),
                    seq++
                ));
            }

            return Collections.unmodifiableList(snapshot);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while snapshotting the module registry [" + MODULE_STORE_ID + "].", e);
            return Collections.emptyList();
        }
    }

    // TEST SUPPORT — test-scoped only, not a production API: clears every
    // typed and keyed entry (seeded modules, fixed roots, and consumer
    // registrations alike) through the universal store's test-only clear —
    // no REMOVED tombstones or per-entry registry-op logs survive the
    // reset — drops consumer-registered builders and module factories,
    // and re-seeds the post-construction defaults, so tests do not fight
    // static registry state left by earlier classes.
    // Production code must never call this; it is not part of
    // LxModuleRegistryInt and is absent from the consumer contract docs;
    // see known-issues.md.
    public void resetForTests() {
        try {
            this.MODULE_STORE.clearForTests();
            this.BUILDER_REGISTRY.getRegistryStore().clearForTests();
            this.MODULE_FACTORY_REGISTRY.getRegistryStore().clearForTests();

            seedDefaults();

            ProcessingResult.success(LogStatus.INFO, "The module registry was reset to the post-seed state.");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resetting the module registry for tests.", e);
        }
    }

    // INTERNAL
    // the single seed block shared by the constructor and the test-scoped
    // reset: populates the default typed modules plus the self-registration
    // under the typed class and the reserved fixed-root key as ONE atomic
    // batch on the universal store. applySeedBatch (not mutateUnlocked) is
    // used deliberately: seeding runs while this registry is still under
    // construction and a ProcessingResult log write would recurse through
    // ModuleManager.getDebuggingModule -> registry() -> constructor; the
    // batch is well-formed by construction so the skipped log emission is
    // safe and entry metadata is still recorded
    private void seedDefaults() {
        // seed default modules (moved from the former ModuleManager static block)
        RegistryMutationBatch seedBatch = new RegistryMutationBatch();
        seedBatch.addTypedReplace(OWNER_MODULE_REGISTRY, LxEnvironmentInt.class, EnvironmentModule.system());
        seedBatch.addTypedReplace(OWNER_MODULE_REGISTRY, MainModule.class, new MainModule());
        seedBatch.addTypedReplace(OWNER_MODULE_REGISTRY, DebuggingModule.class, new DebuggingModule());
        seedBatch.addTypedReplace(OWNER_MODULE_REGISTRY, FileLoggingModule.class, new FileLoggingModule());
        seedBatch.addTypedReplace(OWNER_MODULE_REGISTRY, PerformanceModule.class, new PerformanceModule());
        seedBatch.addTypedReplace(OWNER_MODULE_REGISTRY, ExecutionModule.class, new ExecutionModule());
        seedBatch.addTypedReplace(OWNER_MODULE_REGISTRY, CoreLifecycleStatus.class, new CoreLifecycleStatus(CoreLifecycleState.NOT_STARTED, "Core was not started."));
        seedBatch.addTypedReplace(OWNER_MODULE_REGISTRY, LxSecretStoreInt.class, new SecretManagerModule());
        // sec-04: the centralized token manager is seeded as a normal
        // typed module (not a fixed root — see the class header for the
        // Q-2/Q-4 replaceability decision); its TOKEN_STORE self-registers
        // lazily on first token operation
        seedBatch.addTypedReplace(OWNER_MODULE_REGISTRY, LxTokenManagerInt.class, new TokenManagerModule());
        seedBatch.addTypedReplace(OWNER_MODULE_REGISTRY, HttpClientModules.class, new HttpClientModules());
        // lifecycle-hardening c-01: the degraded-state controller is a
        // REGULAR typed module (replaceable so L1/L2 can substitute
        // their own LxDegradedModeInt policy); its probe daemon starts
        // at construction — i.e. at module registration — and ticks
        // while NORMAL as the sole automatic PRESSURE producer.
        // ModuleManager.resetForTests() stops the previous instance
        // before re-seeding so no probe thread leaks across resets
        seedBatch.addTypedReplace(OWNER_MODULE_REGISTRY, LxDegradedModeInt.class, new RuntimeDegradedModeControllerModule());
        // lifecycle-hardening c-03: the admission policy is a REGULAR
        // typed module (replaceable so L1/L2 can substitute their own
        // LxAdmissionPolicyInt); its suppliers resolve live through
        // ModuleManager so degraded-state/lifecycle/config changes are
        // picked up per call. ModuleManager.getAdmissionPolicy() falls
        // back to a shared default instance when the entry is absent —
        // admission can never silently turn off
        seedBatch.addTypedReplace(OWNER_MODULE_REGISTRY, LxAdmissionPolicyInt.class, new DefaultAdmissionPolicyModule());
        // lifecycle-hardening c-05: the masked secret-input lane is a
        // REGULAR typed module (replaceable so L1/L2 can substitute
        // their own LxSecretInputInt); ModuleManager.getSecretInput()
        // falls back to a shared default when the entry is absent —
        // the lane can never silently turn off
        seedBatch.addTypedReplace(OWNER_MODULE_REGISTRY, LxSecretInputInt.class, new SecretInputModule());

        // lifecycle-hardening b-03: thin LxTeardownInt adapters for the
        // STATIC sentinel/keep-alive seams — the shutdown teardown walk
        // is registry-driven and cannot discover static utilities, so
        // each adapter's stop() delegates to the shared stopTeardown()
        // mechanism (no-op success when never engaged)
        seedBatch.addTypedReplace(OWNER_MODULE_REGISTRY, JvmLivenessSentinelTeardownModule.class, new JvmLivenessSentinelTeardownModule());
        seedBatch.addTypedReplace(OWNER_MODULE_REGISTRY, TerminalKeepAliveTeardownModule.class, new TerminalKeepAliveTeardownModule());

        // lifecycle-hardening b-03: same adapter pattern for the
        // LogOutputModule singleton's async logging channels — the
        // bounded console sink and the route dispatcher are internal
        // collaborators of a static singleton the walk cannot see;
        // the adapter delegates to LogOutputModule.shutdownAsyncChannels()
        seedBatch.addTypedReplace(OWNER_MODULE_REGISTRY, LogOutputTeardownModule.class, new LogOutputTeardownModule());

        // self-hosting registration: the registry registers itself under its
        // typed class and the reserved fixed-root key before any facade call
        // can fetch it
        seedBatch.addTypedReplace(OWNER_MODULE_REGISTRY, ModuleManagerModule.class, this);
        seedBatch.addKeyedReplace(OWNER_MODULE_REGISTRY, MODULE_REGISTRY_KEY, this);

        this.MODULE_STORE.applySeedBatch(seedBatch);
    }

    // SECURITY CONTRACT VIEW (sec-07)
    // the module registry's LxModuleSecInt surface: every call delegates
    // to the MODULE_STORE's existing lock/token machinery, so the store
    // remains the single protected object and the linearization domain
    // is unchanged. ModuleProtectionState is mapped from the store's
    // RegistryLockState and UNPROTECTED is never reported — the lock
    // domain always exists
    private final class SecurityContractView implements LxModuleSecInt {

        // GETTERS & SETTERS
        @Override
        public String getSecurityId() { return MODULE_STORE.getRegistryId(); }

        @Override
        public ModuleProtectionState getProtectionState() {
            return toModuleProtectionState(MODULE_STORE.getLockState());
        }

        @Override
        public LxSecurityPolicyInt getSecurityPolicy() { return SECURITY_POLICY; }

        // TRANSITIONS
        // every transition funnels through checkPermission first (the
        // contract gate), then delegates to the MODULE_STORE transition
        // machinery so root token rules, idempotence and event emission
        // are preserved verbatim; results are re-wrapped quietly because
        // the delegated call already emitted its own pipeline event and
        // log line
        @Override
        public ProcessingResult<ModuleProtectionState> requestLock() {
            try {
                ProcessingResult<Boolean> permission = ModuleManagerModule.this.checkPermission(SecurityOperationKind.LOCK, null);
                if (!permission.getSuccess())
                    return toSecurityResultError(permission);

                return toSecurityResult(MODULE_STORE.requestLock());
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requesting LOCK through the security contract of the module registry.", e);
            }
        }

        @Override
        public ProcessingResult<ModuleProtectionState> requestUnlock(
            Object authorization
        ) {
            try {
                // an LxTokenInt credential keeps its privileged path
                // (sec-03): the delegated requestUnlock(LxTokenInt) runs
                // the checkPermission gate itself, so the view must NOT
                // pre-check it — a second validation would consume a
                // single-use token twice and double-emit token audit
                // events; any other credential falls back to the
                // contract no-arg transition (non-root open policy)
                if (authorization instanceof LxTokenInt)
                    return toSecurityResult(MODULE_STORE.requestUnlock((LxTokenInt) authorization));

                ProcessingResult<Boolean> permission = ModuleManagerModule.this.checkPermission(SecurityOperationKind.UNLOCK, authorization);
                if (!permission.getSuccess())
                    return toSecurityResultError(permission);

                return toSecurityResult(MODULE_STORE.requestUnlock());
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requesting UNLOCK through the security contract of the module registry.", e);
            }
        }

        @Override
        public ProcessingResult<ModuleProtectionState> requestProtect(
            Object authorization
        ) {
            try {
                ProcessingResult<Boolean> permission = ModuleManagerModule.this.checkPermission(SecurityOperationKind.PROTECT, authorization);
                if (!permission.getSuccess())
                    return toSecurityResultError(permission);

                // PROTECT maps to the LOCKED transition: a protected
                // module registry's safe state is LOCKED; UNLOCK stays
                // available through requestUnlock
                return toSecurityResult(MODULE_STORE.requestLock());
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requesting PROTECT through the security contract of the module registry.", e);
            }
        }

        @Override
        public ProcessingResult<ModuleProtectionState> requestUnprotect(
            Object authorization
        ) {
            try {
                ProcessingResult<Boolean> permission = ModuleManagerModule.this.checkPermission(SecurityOperationKind.UNPROTECT, authorization);
                if (!permission.getSuccess())
                    return toSecurityResultError(permission);

                // the store's lock domain always exists — it can never
                // become UNPROTECTED (D-SEC-3), so the transition is
                // refused even when the policy authorizes the operation
                return ProcessingResult.error(LogStatus.WARNING, "The module registry cannot be unprotected; its lock domain always exists.");
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requesting UNPROTECT through the security contract of the module registry.", e);
            }
        }

        // PRE-EXECUTION GATE
        @Override
        public ProcessingResult<Boolean> checkPermission(
            SecurityOperationKind operation,
            Object authorization
        ) {
            return ModuleManagerModule.this.checkPermission(operation, authorization);
        }

        // TOOLS
        private ModuleProtectionState toModuleProtectionState(
            RegistryLockState lockState
        ) {
            return lockState == RegistryLockState.LOCKED ? ModuleProtectionState.LOCKED : ModuleProtectionState.UNLOCKED;
        }

        // quiet re-wrap of a delegated transition outcome: the inner call
        // already emitted its pipeline event and log line, so the typed
        // adapter must not emit a second one; the data payload is mapped
        // RegistryLockState -> ModuleProtectionState
        private ProcessingResult<ModuleProtectionState> toSecurityResult(
            ProcessingResult<RegistryLockState> transition
        ) {
            if (transition == null || !Boolean.TRUE.equals(transition.getSuccess()))
                return toSecurityResultError(transition);

            return ProcessingResult.successWithoutOutput(transition.getLogStatus(), transition.getMessage(), toModuleProtectionState(transition.getData()));
        }

        private ProcessingResult<ModuleProtectionState> toSecurityResultError(
            ProcessingResult<?> result
        ) {
            LogStatus logStatus = result != null && result.getLogStatus() != null ? result.getLogStatus() : LogStatus.ERROR;
            String message = result != null ? result.getMessage() : "The security transition was denied.";

            return ProcessingResult.errorWithoutOutput(logStatus, message);
        }

    }

    // INTERNAL TYPES
    static final class HttpClientModules {

        private volatile HttpClient customHttpClient;
        private volatile HttpClient defaultHttpClient;
        private volatile HttpClient trustEveryOneHttpClient;

        public HttpClient getCustomHttpClient() { return this.customHttpClient; }
        public void setCustomHttpClient(HttpClient customHttpClient) { this.customHttpClient = customHttpClient; }
        public HttpClient getDefaultHttpClient() { return this.defaultHttpClient; }
        public void setDefaultHttpClient(HttpClient defaultHttpClient) { this.defaultHttpClient = defaultHttpClient; }
        public HttpClient getTrustEveryOneHttpClient() { return this.trustEveryOneHttpClient; }
        public void setTrustEveryOneHttpClient(HttpClient trustEveryOneHttpClient) { this.trustEveryOneHttpClient = trustEveryOneHttpClient; }

        // okhttp-http-clients s6: atomic swap-and-return variants backing
        // the ModuleManager.replace*HttpClient facade. Synchronized so two
        // concurrent rebuilds each observe a DISTINCT previous client —
        // the displaced client is returned exactly once, never twice and
        // never skipped, which is what makes the caller-side shutdown in
        // ModuleBuilderControllerModule.placeHttpClient race-safe. The
        // plain setters above stay for direct internal use (the
        // bootstrap-transaction snapshot restore writes refs back without
        // handing them out, so nothing can shut a restored client down).
        public synchronized HttpClient replaceCustomHttpClient(HttpClient customHttpClient) {
            HttpClient previous = this.customHttpClient;
            this.customHttpClient = customHttpClient;
            return previous;
        }
        public synchronized HttpClient replaceDefaultHttpClient(HttpClient defaultHttpClient) {
            HttpClient previous = this.defaultHttpClient;
            this.defaultHttpClient = defaultHttpClient;
            return previous;
        }
        public synchronized HttpClient replaceTrustEveryOneHttpClient(HttpClient trustEveryOneHttpClient) {
            HttpClient previous = this.trustEveryOneHttpClient;
            this.trustEveryOneHttpClient = trustEveryOneHttpClient;
            return previous;
        }

    }
}
