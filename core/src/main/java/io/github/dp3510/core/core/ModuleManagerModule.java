package io.github.dp3510.core.core;
// java
import java.net.http.HttpClient;
import java.util.Map;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.interfaces.modules.LxModuleRegistryInt;
import io.github.dp3510.core.interfaces.network.LxNetworkClientInt;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.lifecycle.CoreLifecycleStatus;
import io.github.dp3510.core.modules.*;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.registry.RegistryMutationBatch;
import io.github.dp3510.core.secrets.SecretManagerModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// ur-05 (spec section 11): the module registry now runs ON the universal
// registry system — the typed (Class-keyed) and keyed (String-keyed)
// module entries are stored in a dedicated NON-ROOT RegistryModule
// (MODULE_STORE, consumer-owned lock domain kept UNLOCKED for the process
// lifetime because module registration legitimately continues after the
// core bootstrap window closes). The universal store provides the
// storage, the single-monitor locking, the REMOVED tombstones and the
// per-entry metadata (owner/registeredAtMicros/state); every former store
// path now emits its registry-op ProcessingResult through it. The
// TYPED_MODULES/ADDITIONAL_MODULES semantics — fixed-root guards, the
// putIfAbsent/update-only replace contracts, the silent fixed-root
// storeModule skip and the null-module typed remove — are preserved on
// this facade, which remains the LxModuleRegistryInt implementation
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

    private final RegistryModule MODULE_STORE;
    private final BuilderRegistry BUILDER_REGISTRY;
    private final ModuleFactoryRegistry MODULE_FACTORY_REGISTRY;

    // CONSTRUCTORS
    public ModuleManagerModule() {
        this.MODULE_STORE = new RegistryModule(MODULE_STORE_ID, false);
        this.BUILDER_REGISTRY = new BuilderRegistry();
        this.MODULE_FACTORY_REGISTRY = new ModuleFactoryRegistry();

        seedDefaults();
    }

    // GETTERS & SETTERS
    public BuilderRegistry getBuilderRegistry() { return this.BUILDER_REGISTRY; }
    public ModuleFactoryRegistry getModuleFactoryRegistry() { return this.MODULE_FACTORY_REGISTRY; }

    // ur-05: the universal-registry store backing the typed/keyed module
    // entries; a NON-ROOT consumer-owned registry that the bootstrap wiring
    // registers with the registry-of-registries
    public RegistryModule getRegistryStore() { return this.MODULE_STORE; }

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
                ProcessingResult.error(LogStatus.WARNING, "The fixed root module [" + type.getName() + "] cannot be replaced.");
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
                ProcessingResult.error(LogStatus.WARNING, "The fixed root module [" + type.getName() + "] cannot be removed.");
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
                ProcessingResult.error(LogStatus.WARNING, "The fixed root module key [" + key + "] cannot be registered again.");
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
                ProcessingResult.error(LogStatus.WARNING, "The fixed root module key [" + key + "] cannot be replaced.");
                return false;
            }

            if (!this.MODULE_STORE.exists(key)) {
                ProcessingResult.error(LogStatus.WARNING, "The keyed module [" + key + "] is not registered.");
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
                ProcessingResult.error(LogStatus.WARNING, "The fixed root module key [" + key + "] cannot be removed.");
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
                ProcessingResult.error(LogStatus.WARNING, "The fixed root module pair [type " + type.getName() + ", key " + key + "] is not declared and cannot be stored.");
                return;
            }

            if (module == null) {
                ProcessingResult.error(LogStatus.WARNING, "The fixed root module [" + key + "] cannot be cleared.");
                return;
            }

            RegistryMutationBatch batch = new RegistryMutationBatch();
            batch.addTypedReplace(OWNER_MODULE_REGISTRY, type, module);
            batch.addKeyedReplace(OWNER_MODULE_REGISTRY, key, module);

            this.MODULE_STORE.mutateUnlocked(null, batch);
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
                ProcessingResult.error(LogStatus.ERROR, "Variable [key] is not a reservable fixed root key [" + key + "].");
                return;
            }

            if (module == null) {
                ProcessingResult.error(LogStatus.WARNING, "The fixed root module key [" + key + "] cannot be cleared.");
                return;
            }

            this.MODULE_STORE.replace(OWNER_MODULE_REGISTRY, key, module);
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
                if (this.MODULE_STORE.exists(type))
                    this.MODULE_STORE.remove(type);
            }
            else {
                this.MODULE_STORE.replace(OWNER_MODULE_REGISTRY, type, module);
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
        seedBatch.addTypedReplace(OWNER_MODULE_REGISTRY, HttpClientModules.class, new HttpClientModules());

        // self-hosting registration: the registry registers itself under its
        // typed class and the reserved fixed-root key before any facade call
        // can fetch it
        seedBatch.addTypedReplace(OWNER_MODULE_REGISTRY, ModuleManagerModule.class, this);
        seedBatch.addKeyedReplace(OWNER_MODULE_REGISTRY, MODULE_REGISTRY_KEY, this);

        this.MODULE_STORE.applySeedBatch(seedBatch);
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

    }
}
