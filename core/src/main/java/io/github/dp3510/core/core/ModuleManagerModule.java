package io.github.dp3510.core.core;
// java
import java.net.http.HttpClient;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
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
import io.github.dp3510.core.secrets.SecretManagerModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public final class ModuleManagerModule implements LxModuleRegistryInt {

    // VARIABLES
    public static final String MODULE_REGISTRY_KEY = "module-registry";
    public static final String TERMINAL_KEY = "terminal";
    public static final String TERMINAL_PROGRESS_CONTROLLER_KEY = "terminal-progress-controller";
    public static final String NETWORK_REQUEST_SENDER_KEY = "network-request-sender";

    private static final Set<String> FIXED_ROOT_KEYS = Set.of(
        MODULE_REGISTRY_KEY,
        TERMINAL_KEY,
        TERMINAL_PROGRESS_CONTROLLER_KEY,
        NETWORK_REQUEST_SENDER_KEY
    );

    private final ConcurrentHashMap<Class<?>, Object> TYPED_MODULES;
    private final ConcurrentHashMap<String, Object> ADDITIONAL_MODULES;
    private final BuilderRegistry BUILDER_REGISTRY;
    private final ModuleFactoryRegistry MODULE_FACTORY_REGISTRY;

    // CONSTRUCTORS
    public ModuleManagerModule() {
        this.TYPED_MODULES = new ConcurrentHashMap<>();
        this.ADDITIONAL_MODULES = new ConcurrentHashMap<>();
        this.BUILDER_REGISTRY = new BuilderRegistry();
        this.MODULE_FACTORY_REGISTRY = new ModuleFactoryRegistry();

        seedDefaults();
    }

    // GETTERS & SETTERS
    public BuilderRegistry getBuilderRegistry() { return this.BUILDER_REGISTRY; }
    public ModuleFactoryRegistry getModuleFactoryRegistry() { return this.MODULE_FACTORY_REGISTRY; }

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

    private boolean isFixedRootType(
        Class<?> type
    ) {
        try {
            return type == ModuleManagerModule.class || type == TerminalModule.class || type == LxNetworkClientInt.class || type == LxProgressControllerInt.class;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking fixed root type.", e);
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

            return this.TYPED_MODULES.putIfAbsent(type, module) == null;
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

            return this.TYPED_MODULES.replace(type, module) != null;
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

            Object module = this.TYPED_MODULES.get(type);
            if (module == null)
                return null;

            return type.cast(module);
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

            return this.TYPED_MODULES.remove(type) != null;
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
            return type != null && this.TYPED_MODULES.containsKey(type);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking typed module.", e);
            return false;
        }
    }

    public Set<Class<?>> getTypedModuleTypes() {
        return new LinkedHashSet<>(this.TYPED_MODULES.keySet());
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

            return this.ADDITIONAL_MODULES.putIfAbsent(key, module) == null;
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

            if (!this.ADDITIONAL_MODULES.containsKey(key)) {
                ProcessingResult.error(LogStatus.WARNING, "The keyed module [" + key + "] is not registered.");
                return false;
            }

            return this.ADDITIONAL_MODULES.replace(key, module) != null;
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

            return this.ADDITIONAL_MODULES.get(key);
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

            if (!this.ADDITIONAL_MODULES.containsKey(key))
                return false;

            return this.ADDITIONAL_MODULES.remove(key) != null;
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
            return key != null && this.ADDITIONAL_MODULES.containsKey(key);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking keyed module [" + key + "].", e);
            return false;
        }
    }

    public Set<String> getModuleKeys() {
        return new LinkedHashSet<>(this.ADDITIONAL_MODULES.keySet());
    }

    public ProcessingResult<Object> requireModule(
        String key
    ) {
        try {
            if (key == null || key.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot require keyed module because variable [key] is null or empty.");

            Object module = this.ADDITIONAL_MODULES.get(key);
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
    // typed class and keyed entry atomically; only fixed-root type/key pairs are
    // accepted and a null module is rejected instead of clearing the entries
    public <T> void storeFixedRootModule(
        Class<T> type,
        String key,
        T module
    ) {
        try {
            if (type == null || key == null)
                return;

            if (!isFixedRootType(type) || !isFixedRootKey(key)) {
                ProcessingResult.error(LogStatus.WARNING, "The fixed root module [" + key + "] with type [" + type.getName() + "] cannot be stored.");
                return;
            }

            if (module == null) {
                ProcessingResult.error(LogStatus.WARNING, "The fixed root module [" + key + "] cannot be cleared.");
                return;
            }

            this.TYPED_MODULES.put(type, module);
            this.ADDITIONAL_MODULES.put(key, module);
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

            this.ADDITIONAL_MODULES.put(key, module);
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

            if (module == null)
                this.TYPED_MODULES.remove(type);
            else
                this.TYPED_MODULES.put(type, module);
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

            Object module = this.ADDITIONAL_MODULES.get(key);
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
    // registrations alike), drops consumer-registered builders and module
    // factories, and re-seeds the post-construction defaults, so tests do
    // not fight static registry state left by earlier classes.
    // Production code must never call this; it is not part of
    // LxModuleRegistryInt and is absent from the consumer contract docs;
    // see known-issues.md.
    public void resetForTests() {
        try {
            this.TYPED_MODULES.clear();
            this.ADDITIONAL_MODULES.clear();

            // the builder and factory registries are empty at construction
            // and hold no seeded entries, so the reset drains them through
            // their public removal API
            String[] builderKeys = this.BUILDER_REGISTRY.getBuilderKeys().toArray(new String[0]);
            for (int i = 0; i < builderKeys.length; i++)
                this.BUILDER_REGISTRY.removeBuilder(builderKeys[i]);

            String[] factoryKeys = this.MODULE_FACTORY_REGISTRY.getFactoryKeys().toArray(new String[0]);
            for (int i = 0; i < factoryKeys.length; i++)
                this.MODULE_FACTORY_REGISTRY.removeFactory(factoryKeys[i]);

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
    // under the typed class and the reserved fixed-root key
    private void seedDefaults() {
        // seed default modules (moved from the former ModuleManager static block)
        this.TYPED_MODULES.put(LxEnvironmentInt.class, EnvironmentModule.system());
        this.TYPED_MODULES.put(MainModule.class, new MainModule());
        this.TYPED_MODULES.put(DebuggingModule.class, new DebuggingModule());
        this.TYPED_MODULES.put(FileLoggingModule.class, new FileLoggingModule());
        this.TYPED_MODULES.put(PerformanceModule.class, new PerformanceModule());
        this.TYPED_MODULES.put(ExecutionModule.class, new ExecutionModule());
        this.TYPED_MODULES.put(CoreLifecycleStatus.class, new CoreLifecycleStatus(CoreLifecycleState.NOT_STARTED, "Core was not started."));
        this.TYPED_MODULES.put(LxSecretStoreInt.class, new SecretManagerModule());
        this.TYPED_MODULES.put(HttpClientModules.class, new HttpClientModules());

        // self-hosting registration: the registry registers itself under its
        // typed class and the reserved fixed-root key before any facade call
        // can fetch it
        this.TYPED_MODULES.put(ModuleManagerModule.class, this);
        this.ADDITIONAL_MODULES.put(MODULE_REGISTRY_KEY, this);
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
