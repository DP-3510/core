package io.github.dp3510.core.main;
// java
import java.net.http.HttpClient;
import java.util.Scanner;
import java.util.Set;
import java.util.LinkedHashSet;
import java.util.concurrent.ConcurrentHashMap;
// mvn
import tools.jackson.databind.ObjectMapper;
// own
import io.github.dp3510.core.configs.*;
import io.github.dp3510.core.interfaces.LxPerformanceMonitorInt;
import io.github.dp3510.core.interfaces.LxTerminalProgressControllerInt;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.lifecycle.CoreLifecycleStatus;
import io.github.dp3510.core.secrets.SecretManager;
import io.github.dp3510.core.terminal.Terminal;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.tools.debugging.FileLoggingController;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.performance.PerformanceMonitor;
import io.github.dp3510.core.tools.progress.TerminalProgressController;

public class ModuleManager {

    private static final ConcurrentHashMap<String, Object> ADDITIONAL_MODULES = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Object> TYPED_MODULES = new ConcurrentHashMap<>();

    static {
        TYPED_MODULES.put(Environment.class, Environment.system());
        TYPED_MODULES.put(MainConfigurations.class, new MainConfigurations());
        TYPED_MODULES.put(DebuggingConfigurations.class, new DebuggingConfigurations());
        TYPED_MODULES.put(FileLoggingConfigurations.class, new FileLoggingConfigurations());
        TYPED_MODULES.put(PerformanceConfigurations.class, new PerformanceConfigurations());
        TYPED_MODULES.put(CoreLifecycleStatus.class, new CoreLifecycleStatus(CoreLifecycleState.NOT_STARTED, "Core was not started."));
        TYPED_MODULES.put(SecretManager.class, new SecretManager());
        TYPED_MODULES.put(HttpClientModules.class, new HttpClientModules());
    }

    // Environment
    public static Environment getEnvironment() {
        return getModule(Environment.class);
    }

    public static synchronized void setEnvironment(
        Environment environment
    ) {
        if (environment == null)
            return;

        storeModule(Environment.class, environment);

        ProcessingResult.success(LogStatus.INFO, "The ENVIRONMENT module was set.");
    }

    public static boolean existEnvironmentVariable(
        String key
    ) {
        if (key == null || key.isEmpty())
            return false;

        Environment environment = getModule(Environment.class);
        if (environment == null)
            return false;

        return environment.asMap().containsKey(key);
    }

    public static synchronized ProcessingResult<Environment> setEnvironmentVariable(
        String key,
        String value
    ) {
        try {
            if (key == null || key.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR, "Variable [environment variable name] is null or empty.");

            if (value == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [environment variable value] is null.");

            Environment environment = getModule(Environment.class);
            if (environment == null)
                return ProcessingResult.error(LogStatus.ERROR, "The ENVIRONMENT module is not registered.");

            Environment updatedEnvironment = environment.with(key, value);
            storeModule(Environment.class, updatedEnvironment);

            return ProcessingResult.success(LogStatus.INFO, "Environment variable [" + key + "] was set.", updatedEnvironment);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while setting environment variable [" + key + "].", e);
        }
    }

    // Configs
        // Getters
    public static MainConfigurations getMainConfigurations() {
        return getModule(MainConfigurations.class);
    }
    public static DebuggingConfigurations getDebuggingConfigurations() {
        return getModule(DebuggingConfigurations.class);
    }
    public static FileLoggingConfigurations getFileLoggingConfigurations() {
        return getModule(FileLoggingConfigurations.class);
    }
    public static FileLoggingController getFileLoggingController() {
        return getModule(FileLoggingController.class);
    }

    public static NetworkConfigurations getNetworkConfigurations() {
        return getModule(NetworkConfigurations.class);
    }
    public static VaultConfigurations getVaultConfigurations() {
        return getModule(VaultConfigurations.class);
    }

    public static ClientsConfigurations getClientsConfigurations() {
        return getModule(ClientsConfigurations.class);
    }

    public static PerformanceConfigurations getPerformanceConfigurations() {
        return getModule(PerformanceConfigurations.class);
    }

        // Setters
    public static void setMainConfigurations(MainConfigurations mainConfigurations) {
        storeModule(MainConfigurations.class, mainConfigurations);
        ProcessingResult.success(LogStatus.INFO, "The MAIN_CONFIGURATIONS module was set.");
    }
    public static void setDebuggingConfigurations(DebuggingConfigurations debuggingConfigurations) {
        storeModule(DebuggingConfigurations.class, debuggingConfigurations);
        ProcessingResult.success(LogStatus.INFO, "The DEBUGGING_CONFIGURATIONS module was set.");
    }
    public static void setFileLoggingConfigurations(FileLoggingConfigurations fileLoggingConfigurations) {
        storeModule(FileLoggingConfigurations.class, fileLoggingConfigurations);
        ProcessingResult.success(LogStatus.INFO, "The FILE_LOGGING_CONFIGURATIONS module was set.");
    }
    public static void setFileLoggingController(FileLoggingController fileLoggingController) {
        storeModule(FileLoggingController.class, fileLoggingController);
        ProcessingResult.success(LogStatus.INFO, "The FILE_LOGGING_CONTROLLER module was set.");
    }

    public static void setNetworkConfigurations(NetworkConfigurations networkConfigurations) {
        storeModule(NetworkConfigurations.class, networkConfigurations);
        ProcessingResult.success(LogStatus.INFO, "The NETWORK_CONFIGURATIONS module was set.");
    }
    public static void setVaultConfigurations(VaultConfigurations vaultConfigurations) {
        storeModule(VaultConfigurations.class, vaultConfigurations);
        ProcessingResult.success(LogStatus.INFO, "The VAULT_CONFIGURATIONS module was set.");
    }

    public static void setClientsConfigurations(ClientsConfigurations clientsConfigurations) {
        storeModule(ClientsConfigurations.class, clientsConfigurations);
        ProcessingResult.success(LogStatus.INFO, "The CLIENTS_CONFIGURATIONS module was set.");
    }

    public static void setPerformanceConfigurations(PerformanceConfigurations performanceConfigurations) {
        storeModule(PerformanceConfigurations.class, performanceConfigurations);
        ProcessingResult.success(LogStatus.INFO, "The PERFORMANCE_CONFIGURATIONS module was set.");
    }

    // Lifecycle
    public static CoreLifecycleStatus getCoreLifecycleStatus() {
        return getModule(CoreLifecycleStatus.class);
    }

    public static void setCoreLifecycleStatus(
        CoreLifecycleState state,
        String message
    ) {
        storeModule(CoreLifecycleStatus.class, new CoreLifecycleStatus(state, message));
    }

    // App version
    private volatile static String APP_VERSION = "not-set";

        // Getters
        public static String getAppVersion() {
            return APP_VERSION;
        }

        // Setters
        public static void setAppVersion(String appVersion) {
            APP_VERSION = appVersion;

            ProcessingResult.success(LogStatus.INFO, "APP_VERSION was set.");
        }

    // Type-safe modules for upper layers
    public static <T> boolean addModule(Class<T> type, T module) {
        if (type == null || module == null)
            return false;

        return TYPED_MODULES.putIfAbsent(type, module) == null;
    }

    public static <T> boolean replaceModule(Class<T> type, T module) {
        if (type == null || module == null)
            return false;

        return TYPED_MODULES.replace(type, module) != null;
    }

    public static <T> T getModule(Class<T> type) {
        if (type == null)
            return null;

        Object module = TYPED_MODULES.get(type);
        if (module == null)
            return null;

        return type.cast(module);
    }

    public static boolean removeModule(Class<?> type) {
        if (type == null)
            return false;

        return TYPED_MODULES.remove(type) != null;
    }

    public static boolean existModule(Class<?> type) {
        return type != null && TYPED_MODULES.containsKey(type);
    }

    public static Set<Class<?>> getTypedModuleTypes() {
        return new LinkedHashSet<>(TYPED_MODULES.keySet());
    }

    public static <T> ProcessingResult<T> requireModule(Class<T> type) {
        if (type == null)
            return ProcessingResult.error(LogStatus.ERROR, "Cannot require typed module because variable [type] is null.");

        T module = getModule(type);
        if (module == null)
            return ProcessingResult.error(LogStatus.ERROR, "The required typed module [" + type.getName() + "] is not registered.");

        return ProcessingResult.success(LogStatus.INFO, "The required typed module [" + type.getName() + "] was retrieved.", module);
    }

    public static <T> ProcessingResult<T> requireAdditionalModule(
        String key,
        Class<T> type
    ) {
        if (key == null || key.isEmpty())
            return ProcessingResult.error(LogStatus.ERROR, "Cannot require additional module because variable [key] is null or empty.");
        if (type == null)
            return ProcessingResult.error(LogStatus.ERROR, "Cannot require additional module [" + key + "] because variable [type] is null.");

        Object module = ADDITIONAL_MODULES.get(key);
        if (module == null)
            return ProcessingResult.error(LogStatus.ERROR, "The required additional module [" + key + "] is not registered.");
        if (!type.isInstance(module))
            return ProcessingResult.error(LogStatus.ERROR, "The required additional module [" + key + "] has type [" + module.getClass().getName() + "], expected [" + type.getName() + "].");

        return ProcessingResult.success(LogStatus.INFO, "The required additional module [" + key + "] was retrieved.", type.cast(module));
    }

    // Additional modules
    public static boolean existAdditionalModules(String key) {
        ProcessingResult.success(LogStatus.INFO, "The ADDITIONAL_MODULES [exist] function was invoked.");

        if (key == null)
            return false;

        return ADDITIONAL_MODULES.containsKey(key);
    }

    public static Set<String> getAdditionalModulesKeySet() {
        return new LinkedHashSet<>(ADDITIONAL_MODULES.keySet());
    }

    public static Object getAdditionalModules(String key) {
        if (key == null)
            return null;

        return ADDITIONAL_MODULES.get(key);
    }

    @Deprecated(since = "1.4.5", forRemoval = true)
    public static void addAdditionalModules(String key, Object configurationsObject) {
        addAdditionalModule(key, configurationsObject);
    }

    public static boolean addAdditionalModule(String key, Object configurationsObject) {
        ProcessingResult.success(LogStatus.INFO, "The ADDITIONAL_MODULES [add] function was invoked.");

        if (key == null || configurationsObject == null)
            return false;

        if (ADDITIONAL_MODULES.containsKey(key))
            return false;

        ProcessingResult.success(LogStatus.INFO, "[add] function argument: [" + key + "].");
        return ADDITIONAL_MODULES.putIfAbsent(key, configurationsObject) == null;
    }

    @Deprecated(since = "1.4.5", forRemoval = true)
    public static void replaceAdditionalModules(String key, Object configurationsObject) {
        replaceAdditionalModule(key, configurationsObject);
    }

    public static boolean replaceAdditionalModule(String key, Object configurationsObject) {
        ProcessingResult.success(LogStatus.INFO, "The ADDITIONAL_MODULES [replace] function was invoked.");

        if (key == null || configurationsObject == null)
            return false;

        if (!ADDITIONAL_MODULES.containsKey(key))
            return false;

        ProcessingResult.success(LogStatus.INFO, "[replace] function argument: [" + key + "].");
        return ADDITIONAL_MODULES.replace(key, configurationsObject) != null;
    }

    @Deprecated(since = "1.4.5", forRemoval = true)
    public static void removeAdditionalModules(String key) {
        removeAdditionalModule(key);
    }

    public static boolean removeAdditionalModule(String key) {
        ProcessingResult.success(LogStatus.INFO, "The ADDITIONAL_MODULES [remove] function was invoked.");

        if (key == null)
            return false;

        if (!ADDITIONAL_MODULES.containsKey(key))
            return false;

        ProcessingResult.success(LogStatus.INFO, "[remove] function argument: [" + key + "].");
        return ADDITIONAL_MODULES.remove(key) != null;
    }

    // Secrets
    public static SecretManager getSecretManager() {
        return getModule(SecretManager.class);
    }

    // Tools
        // Getters
    public static ObjectMapper getObjectMapper() {
        return getModule(ObjectMapper.class);
    }
    public static Scanner getScanner() {
        return getModule(Scanner.class);
    }

    public static HttpClient getCustomHttpClient() {
        HttpClientModules httpClientModules = getModule(HttpClientModules.class);
        if (httpClientModules == null)
            return null;

        return httpClientModules.customHttpClient;
    }
    public static HttpClient getDefaultHttpClient() {
        HttpClientModules httpClientModules = getModule(HttpClientModules.class);
        if (httpClientModules == null)
            return null;

        return httpClientModules.defaultHttpClient;
    }
    public static HttpClient getTrustEveryOneHttpClient() {
        HttpClientModules httpClientModules = getModule(HttpClientModules.class);
        if (httpClientModules == null)
            return null;

        return httpClientModules.trustEveryOneHttpClient;
    }

        // Setters
    public static void setObjectMapper(ObjectMapper objectMapper) {
        storeModule(ObjectMapper.class, objectMapper);

        ProcessingResult.success(LogStatus.INFO, "OBJECT_MAPPER was set.");
    }
    public static void setScanner(Scanner scanner) {
        storeModule(Scanner.class, scanner);

        ProcessingResult.success(LogStatus.INFO, "SCANNER was set.");
    }

    public static void setCustomHttpClient(HttpClient customHttpClient) {
        ProcessingResult.success(LogStatus.INFO, "The CUSTOM_HTTP_CLIENT module was set.");

        HttpClientModules httpClientModules = getModule(HttpClientModules.class);
        if (httpClientModules == null)
            return;

        httpClientModules.customHttpClient = customHttpClient;
    }
    public static void setDefaultHttpClient(HttpClient defaultHttpClient) {
        ProcessingResult.success(LogStatus.INFO, "The DEFAULT_HTTP_CLIENT module was set.");

        HttpClientModules httpClientModules = getModule(HttpClientModules.class);
        if (httpClientModules == null)
            return;

        httpClientModules.defaultHttpClient = defaultHttpClient;
    }
    public static void setTrustEveryOneHttpClient(HttpClient trustEveryOneHttpClient) {
        ProcessingResult.success(LogStatus.INFO, "The TRUST_EVERY_ONE_HTTP_CLIENT module was set.");

        HttpClientModules httpClientModules = getModule(HttpClientModules.class);
        if (httpClientModules == null)
            return;

        httpClientModules.trustEveryOneHttpClient = trustEveryOneHttpClient;
    }

    // Terminal progress
    public static LxTerminalProgressControllerInt getTerminalProgressController() {
        return getModule(LxTerminalProgressControllerInt.class);
    }

    public static void setTerminalProgressController(
        LxTerminalProgressControllerInt terminalProgressController
    ) {
        storeModule(LxTerminalProgressControllerInt.class, terminalProgressController);

        ProcessingResult.success(LogStatus.INFO, "The TERMINAL_PROGRESS_CONTROLLER module was set.");
    }

    public static void initTerminalProgressController() {
        if (getModule(LxTerminalProgressControllerInt.class) != null)
            return;

        boolean wasInitialized = false;
        synchronized (ModuleManager.class) {
            if (getModule(LxTerminalProgressControllerInt.class) == null) {
                storeModule(LxTerminalProgressControllerInt.class, new TerminalProgressController());
                wasInitialized = true;
            }
        }

        if (wasInitialized)
            ProcessingResult.success(LogStatus.INFO, "The TERMINAL_PROGRESS_CONTROLLER module was initialized.");
    }

    // Performance monitor
    public static LxPerformanceMonitorInt getPerformanceMonitor() {
        return getModule(LxPerformanceMonitorInt.class);
    }

    public static void setPerformanceMonitor(
        LxPerformanceMonitorInt performanceMonitor
    ) {
        storeModule(LxPerformanceMonitorInt.class, performanceMonitor);

        ProcessingResult.success(LogStatus.INFO, "The PERFORMANCE_MONITOR module was set.");
    }

    public static void initPerformanceMonitor() {
        if (getModule(LxPerformanceMonitorInt.class) != null)
            return;

        boolean wasInitialized = false;
        synchronized (ModuleManager.class) {
            if (getModule(LxPerformanceMonitorInt.class) == null) {
                storeModule(LxPerformanceMonitorInt.class, new PerformanceMonitor());
                wasInitialized = true;
            }
        }

        if (wasInitialized)
            ProcessingResult.success(LogStatus.INFO, "The PERFORMANCE_MONITOR module was initialized.");
    }

    // Terminal
        // Getters
        public static Terminal fetchTerminal() {
            return getModule(Terminal.class);
        }

        public static Terminal getTerminal() {
            return getModule(Terminal.class);
        }

        public static void setTerminal(
            Terminal terminal
        ) {
            storeModule(Terminal.class, terminal);

            ProcessingResult.success(LogStatus.MESSAGE, "The TERMINAL module was set.");
        }

        public static void initTerminal() {
            initTerminal(false);
        }

        public static void initTerminal(
            boolean daemonThread
        ) {
            if (getModule(Terminal.class) != null)
                return;

            synchronized (ModuleManager.class) {
                if (getModule(Terminal.class) == null) {
                    ProcessingResult.success(LogStatus.MESSAGE, "The TERMINAL module was initialized. Wait until it is enabled.");
                    storeModule(Terminal.class, new Terminal(daemonThread));
                }
            }
        }

    // Tools
    private static <T> void storeModule(
        Class<T> type,
        T module
    ) {
        if (module == null)
            TYPED_MODULES.remove(type);
        else
            TYPED_MODULES.put(type, module);
    }

    private static final class HttpClientModules {

        private volatile HttpClient customHttpClient;
        private volatile HttpClient defaultHttpClient;
        private volatile HttpClient trustEveryOneHttpClient;

    }
}
