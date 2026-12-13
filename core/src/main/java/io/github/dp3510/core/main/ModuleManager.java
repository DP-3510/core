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
    
    // Environment
    private volatile static Environment ENVIRONMENT = Environment.system();

    public static Environment getEnvironment() {
        ProcessingResult.success(LogStatus.INFO, "The ENVIRONMENT module was retrieved.");

        return ENVIRONMENT;
    }

    public static synchronized void setEnvironment(
        Environment environment
    ) {
        if (environment == null)
            return;

        ENVIRONMENT = environment;

        ProcessingResult.success(LogStatus.INFO, "The ENVIRONMENT module was set.");
    }

    public static boolean existEnvironmentVariable(
        String key
    ) {
        if (key == null || key.isEmpty())
            return false;

        return ENVIRONMENT.asMap().containsKey(key);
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

            Environment updatedEnvironment = ENVIRONMENT.with(key, value);
            ENVIRONMENT = updatedEnvironment;

            return ProcessingResult.success(LogStatus.INFO, "Environment variable [" + key + "] was set.", updatedEnvironment);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while setting environment variable [" + key + "].", e);
        }
    }

    // Configs
    private volatile static MainConfigurations MAIN_CONFIGURATIONS = new MainConfigurations();
    private volatile static DebuggingConfigurations DEBUGGING_CONFIGURATIONS = new DebuggingConfigurations();
    private volatile static FileLoggingConfigurations FILE_LOGGING_CONFIGURATIONS = new FileLoggingConfigurations();
    private volatile static FileLoggingController FILE_LOGGING_CONTROLLER;

    private volatile static NetworkConfigurations NETWORK_CONFIGURATIONS;
    private volatile static VaultConfigurations VAULT_CONFIGURATIONS;

    private volatile static ClientsConfigurations CLIENTS_CONFIGURATIONS;

    private volatile static PerformanceConfigurations PERFORMANCE_CONFIGURATIONS = new PerformanceConfigurations();

    // Getters
    public static MainConfigurations getMainConfigurations() { 
        return MAIN_CONFIGURATIONS;
    }
    public static DebuggingConfigurations getDebuggingConfigurations() { 
        return DEBUGGING_CONFIGURATIONS;
    }
    public static FileLoggingConfigurations getFileLoggingConfigurations() {
        return FILE_LOGGING_CONFIGURATIONS;
    }
    public static FileLoggingController getFileLoggingController() {
        return FILE_LOGGING_CONTROLLER;
    }

    public static NetworkConfigurations getNetworkConfigurations() { 
        ProcessingResult.success(LogStatus.INFO, "The NETWORK_CONFIGURATIONS module was retrieved.");
        return NETWORK_CONFIGURATIONS; 
    }
    public static VaultConfigurations getVaultConfigurations() { 
        ProcessingResult.success(LogStatus.INFO, "The VAULT_CONFIGURATIONS module was retrieved.");
        return VAULT_CONFIGURATIONS;
    }

    public static ClientsConfigurations getClientsConfigurations() {
        ProcessingResult.success(LogStatus.INFO, "The CLIENTS_CONFIGURATIONS module was retrieved.");
        return CLIENTS_CONFIGURATIONS;
    }

    public static PerformanceConfigurations getPerformanceConfigurations() {
        ProcessingResult.success(LogStatus.INFO, "The PERFORMANCE_CONFIGURATIONS module was retrieved.");
        return PERFORMANCE_CONFIGURATIONS;
    }

        // Setters
    public static void setMainConfigurations(MainConfigurations mainConfigurations) { 
        MAIN_CONFIGURATIONS = mainConfigurations; 
        ProcessingResult.success(LogStatus.INFO, "The MAIN_CONFIGURATIONS module was set.");
    }
    public static void setDebuggingConfigurations(DebuggingConfigurations debuggingConfigurations) { 
        DEBUGGING_CONFIGURATIONS = debuggingConfigurations; 
        ProcessingResult.success(LogStatus.INFO, "The DEBUGGING_CONFIGURATIONS module was set.");
    }
    public static void setFileLoggingConfigurations(FileLoggingConfigurations fileLoggingConfigurations) {
        FILE_LOGGING_CONFIGURATIONS = fileLoggingConfigurations;
        ProcessingResult.success(LogStatus.INFO, "The FILE_LOGGING_CONFIGURATIONS module was set.");
    }
    public static void setFileLoggingController(FileLoggingController fileLoggingController) {
        FILE_LOGGING_CONTROLLER = fileLoggingController;
        ProcessingResult.success(LogStatus.INFO, "The FILE_LOGGING_CONTROLLER module was set.");
    }

    public static void setNetworkConfigurations(NetworkConfigurations networkConfigurations) { 
        NETWORK_CONFIGURATIONS = networkConfigurations; 
        ProcessingResult.success(LogStatus.INFO, "The NETWORK_CONFIGURATIONS module was set.");
    }
    public static void setVaultConfigurations(VaultConfigurations vaultConfigurations) { 
        VAULT_CONFIGURATIONS = vaultConfigurations; 
        ProcessingResult.success(LogStatus.INFO, "The VAULT_CONFIGURATIONS module was set.");
    }

    public static void setClientsConfigurations(ClientsConfigurations clientsConfigurations) {
        CLIENTS_CONFIGURATIONS = clientsConfigurations;
        ProcessingResult.success(LogStatus.INFO, "The CLIENTS_CONFIGURATIONS module was set.");
    }

    public static void setPerformanceConfigurations(PerformanceConfigurations performanceConfigurations) {
        PERFORMANCE_CONFIGURATIONS = performanceConfigurations;
        ProcessingResult.success(LogStatus.INFO, "The PERFORMANCE_CONFIGURATIONS module was set.");
    }

    // Lifecycle
    private volatile static CoreLifecycleStatus CORE_LIFECYCLE_STATUS = new CoreLifecycleStatus(CoreLifecycleState.NOT_STARTED, "Core was not started.");

    public static CoreLifecycleStatus getCoreLifecycleStatus() {
        return CORE_LIFECYCLE_STATUS;
    }

    public static void setCoreLifecycleStatus(
        CoreLifecycleState state,
        String message
    ) {
        CORE_LIFECYCLE_STATUS = new CoreLifecycleStatus(state, message);
    }

    // App version
    private volatile static String APP_VERSION = "not-set";

        // Getters
        public static String getAppVersion() {
            ProcessingResult.success(LogStatus.INFO, "APP_VERSION was retrieved.");

            return APP_VERSION;
        }

        // Setters
        public static void setAppVersion(String appVersion) {
            APP_VERSION = appVersion;

            ProcessingResult.success(LogStatus.INFO, "APP_VERSION was set.");
        }
    
    private static final ConcurrentHashMap<String, Object> ADDITIONAL_MODULES = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Object> TYPED_MODULES = new ConcurrentHashMap<>();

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
        ProcessingResult.success(LogStatus.INFO, "The ADDITIONAL_MODULES [get] function was invoked.");
        
        if (key == null) 
            return null;
        
        if (!ADDITIONAL_MODULES.containsKey(key))
            return null;

        ProcessingResult.success(LogStatus.INFO, "[get] function argument: [" + key + "].");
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
    private volatile static SecretManager SECRET_MANAGER = new SecretManager();

    public static SecretManager getSecretManager() { return SECRET_MANAGER; }

    // Tools
    private volatile static ObjectMapper OBJECT_MAPPER;
    private volatile static Scanner SCANNER;

    private volatile static HttpClient CUSTOM_HTTP_CLIENT;
    private volatile static HttpClient DEFAULT_HTTP_CLIENT;
    private volatile static HttpClient TRUST_EVERY_ONE_HTTP_CLIENT;
    
        // Getters
    public static ObjectMapper getObjectMapper() { 
        ProcessingResult.success(LogStatus.INFO, "OBJECT_MAPPER was retrieved.");

        return OBJECT_MAPPER;
    }
    public static Scanner getScanner() { 
        ProcessingResult.success(LogStatus.INFO, "SCANNER was retrieved.");

        return SCANNER;
    }

    public static HttpClient getCustomHttpClient() { 
        ProcessingResult.success(LogStatus.INFO, "The CUSTOM_HTTP_CLIENT module was retrieved.");

        return CUSTOM_HTTP_CLIENT;

    }
    public static HttpClient getDefaultHttpClient() { 
        ProcessingResult.success(LogStatus.INFO, "The DEFAULT_HTTP_CLIENT module was retrieved.");

        return DEFAULT_HTTP_CLIENT;

    }
    public static HttpClient getTrustEveryOneHttpClient() { 
        ProcessingResult.success(LogStatus.INFO, "The TRUST_EVERY_ONE_HTTP_CLIENT module was retrieved.");

        return TRUST_EVERY_ONE_HTTP_CLIENT;
    }
    
        // Setters
    public static void setObjectMapper(ObjectMapper objectMapper) {
        OBJECT_MAPPER = objectMapper;

        ProcessingResult.success(LogStatus.INFO, "OBJECT_MAPPER was set.");
    }
    public static void setScanner(Scanner scanner) {
        SCANNER = scanner; 

        ProcessingResult.success(LogStatus.INFO, "SCANNER was set.");
    }

    public static void setCustomHttpClient(HttpClient customHttpClient) { 
        ProcessingResult.success(LogStatus.INFO, "The CUSTOM_HTTP_CLIENT module was set.");

        CUSTOM_HTTP_CLIENT = customHttpClient;

    }
    public static void setDefaultHttpClient(HttpClient defaultHttpClient) { 
        ProcessingResult.success(LogStatus.INFO, "The DEFAULT_HTTP_CLIENT module was set.");

        DEFAULT_HTTP_CLIENT = defaultHttpClient;

    }
    public static void setTrustEveryOneHttpClient(HttpClient trustEveryOneHttpClient) { 
        ProcessingResult.success(LogStatus.INFO, "The TRUST_EVERY_ONE_HTTP_CLIENT module was set.");

        TRUST_EVERY_ONE_HTTP_CLIENT = trustEveryOneHttpClient;
    }

    // Terminal progress
    private volatile static LxTerminalProgressControllerInt TERMINAL_PROGRESS_CONTROLLER;

    public static LxTerminalProgressControllerInt getTerminalProgressController() {
        ProcessingResult.success(LogStatus.INFO, "The TERMINAL_PROGRESS_CONTROLLER module was retrieved.");

        return TERMINAL_PROGRESS_CONTROLLER;
    }

    public static void setTerminalProgressController(
        LxTerminalProgressControllerInt terminalProgressController
    ) {
        TERMINAL_PROGRESS_CONTROLLER = terminalProgressController;

        ProcessingResult.success(LogStatus.INFO, "The TERMINAL_PROGRESS_CONTROLLER module was set.");
    }

    public static void initTerminalProgressController() {
        if (TERMINAL_PROGRESS_CONTROLLER != null)
            return;

        boolean wasInitialized = false;
        synchronized (ModuleManager.class) {
            if (TERMINAL_PROGRESS_CONTROLLER == null) {
                TERMINAL_PROGRESS_CONTROLLER = new TerminalProgressController();
                wasInitialized = true;
            }
        }

        if (wasInitialized)
            ProcessingResult.success(LogStatus.INFO, "The TERMINAL_PROGRESS_CONTROLLER module was initialized.");
    }

    // Performance monitor
    private volatile static LxPerformanceMonitorInt PERFORMANCE_MONITOR;

    public static LxPerformanceMonitorInt getPerformanceMonitor() {
        ProcessingResult.success(LogStatus.INFO, "The PERFORMANCE_MONITOR module was retrieved.");

        return PERFORMANCE_MONITOR;
    }

    public static void setPerformanceMonitor(
        LxPerformanceMonitorInt performanceMonitor
    ) {
        PERFORMANCE_MONITOR = performanceMonitor;

        ProcessingResult.success(LogStatus.INFO, "The PERFORMANCE_MONITOR module was set.");
    }

    public static void initPerformanceMonitor() {
        if (PERFORMANCE_MONITOR != null)
            return;

        boolean wasInitialized = false;
        synchronized (ModuleManager.class) {
            if (PERFORMANCE_MONITOR == null) {
                PERFORMANCE_MONITOR = new PerformanceMonitor();
                wasInitialized = true;
            }
        }

        if (wasInitialized)
            ProcessingResult.success(LogStatus.INFO, "The PERFORMANCE_MONITOR module was initialized.");
    }

    // Terminal
    private volatile static Terminal TERMINAL;
        // Getters
        public static Terminal fetchTerminal() {
            return TERMINAL;
        }

        public static Terminal getTerminal() { 
            ProcessingResult.success(LogStatus.INFO, "The TERMINAL module was retrieved.");
            return TERMINAL;
        }

        public static void setTerminal(
            Terminal terminal
        ) {
            TERMINAL = terminal;

            ProcessingResult.success(LogStatus.MESSAGE, "The TERMINAL module was set.");
        }
        
        public static void initTerminal() {
            initTerminal(false);
        }

        public static void initTerminal(
            boolean daemonThread
        ) {
            if (TERMINAL != null)
                return;

            synchronized (ModuleManager.class) {
                if (TERMINAL == null) {
                    ProcessingResult.success(LogStatus.MESSAGE, "The TERMINAL module was initialized. Wait until it is enabled.");
                    TERMINAL = new Terminal(daemonThread);
                }
            }
        }
}