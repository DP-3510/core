package core.main;
// java
import java.net.http.HttpClient;
import java.util.Scanner;
import java.util.Set;
import java.util.LinkedHashMap;
// mvn
import com.fasterxml.jackson.databind.ObjectMapper;
// own
import core.configs.*;
import core.secrets.SecretManager;
import core.terminal.Terminal;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class ModuleManager {
    
    // Configs
    private volatile static MainConfigurations MAIN_CONFIGURATIONS = new MainConfigurations();
    private volatile static DebuggingConfigurations DEBUGGING_CONFIGURATIONS = new DebuggingConfigurations();

    private volatile static NetworkConfigurations NETWORK_CONFIGURATIONS;
    private volatile static VaultConfigurations VAULT_CONFIGURATIONS;

    private volatile static ClientsConfigurations CLIENTS_CONFIGURATIONS;
    
    // Getters
    public static MainConfigurations getMainConfigurations() { 
        return MAIN_CONFIGURATIONS;
    }
    public static DebuggingConfigurations getDebuggingConfigurations() { 
        return DEBUGGING_CONFIGURATIONS;
    }

    public static NetworkConfigurations getNetworkConfigurations() { 
        ProcessingResult.success(LogStatus.INFO, "NETWORK_CONFIGURATIONS module was retrieved.");
        return NETWORK_CONFIGURATIONS; 
    }
    public static VaultConfigurations getVaultConfigurations() { 
        ProcessingResult.success(LogStatus.INFO, "VAULT_CONFIGURATIONS module was retrieved.");
        return VAULT_CONFIGURATIONS;
    }

    public static ClientsConfigurations getClientsConfigurations() { 
        ProcessingResult.success(LogStatus.INFO, "CLIENTS_CONFIGURATIONS module was retrieved.");
        return CLIENTS_CONFIGURATIONS;
    }
    
        // Setters
    public static void setMainConfigurations(MainConfigurations mainConfigurations) { 
        MAIN_CONFIGURATIONS = mainConfigurations; 
        ProcessingResult.success(LogStatus.INFO, "MAIN_CONFIGURATIONS module was set.");
    }
    public static void setDebuggingConfigurations(DebuggingConfigurations debuggingConfigurations) { 
        DEBUGGING_CONFIGURATIONS = debuggingConfigurations; 
        ProcessingResult.success(LogStatus.INFO, "DEBUGGING_CONFIGURATIONS module was set.");
    }

    public static void setNetworkConfigurations(NetworkConfigurations networkConfigurations) { 
        NETWORK_CONFIGURATIONS = networkConfigurations; 
        ProcessingResult.success(LogStatus.INFO, "NETWORK_CONFIGURATIONS module was set.");
    }
    public static void setVaultConfigurations(VaultConfigurations vaultConfigurations) { 
        VAULT_CONFIGURATIONS = vaultConfigurations; 
        ProcessingResult.success(LogStatus.INFO, "VAULT_CONFIGURATIONS module was set.");
    }

    public static void setClientsConfigurations(ClientsConfigurations clientsConfigurations) { 
        CLIENTS_CONFIGURATIONS = clientsConfigurations; 
        ProcessingResult.success(LogStatus.INFO, "CLIENTS_CONFIGURATIONS module was set.");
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
    
    private volatile static LinkedHashMap<String, Object> ADDITIONAL_MODULES = new LinkedHashMap<>();

    // Additional configurations
    public static boolean existAdditionalModules(String key) {
        ProcessingResult.success(LogStatus.INFO, "ADDITIONAL_MODULES was invoked with the [exist] function.");

        if (key == null)
            return false;
        
        return ADDITIONAL_MODULES.containsKey(key);
    }

    public static Set getAdditionalModulesKeySet() {
        return ADDITIONAL_MODULES.keySet();
    }

    public static Object getAdditionalModules(String key) {
        ProcessingResult.success(LogStatus.INFO, "ADDITIONAL_MODULES was invoked with the [get] function.");
        
        if (key == null) 
            return null;
        
        if (!ADDITIONAL_MODULES.containsKey(key))
            return null;

        ProcessingResult.success(LogStatus.INFO, "[get] function argument: [" + key + "].");
        return ADDITIONAL_MODULES.get(key);
    }
    
    public static void addAdditionalModules(String key, Object configurationsObject) {
        ProcessingResult.success(LogStatus.INFO, "ADDITIONAL_MODULES was invoked with the [add] function.");
        
        if (key == null || configurationsObject == null)
            return;

        if (ADDITIONAL_MODULES.containsKey(key))
            return;

        ProcessingResult.success(LogStatus.INFO, "[add] function arguments: [" + key + "], [" + configurationsObject.toString() + "]");
        ADDITIONAL_MODULES.put(key, configurationsObject);
    }

    public static void replaceAdditionalModules(String key, Object configurationsObject) {
        ProcessingResult.success(LogStatus.INFO, "ADDITIONAL_MODULES was invoked with the [replace] function.");

        if (key == null || configurationsObject == null)
            return;

        if (!ADDITIONAL_MODULES.containsKey(key))
            return;
        
        ProcessingResult.success(LogStatus.INFO, "[replace] function arguments: [" + key + "], [" + configurationsObject.toString() + "]");
        ADDITIONAL_MODULES.replace(key, configurationsObject);
    }

    public static void removeAdditionalModules(String key) {
        ProcessingResult.success(LogStatus.INFO, "ADDITIONAL_MODULES was invoked with the [remove] function.");

        if (key == null)
            return;

        if (!ADDITIONAL_MODULES.containsKey(key))
            return;
        
        ProcessingResult.success(LogStatus.INFO, "[remove] function argument: [" + key + "].");
        ADDITIONAL_MODULES.remove(key);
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
        ProcessingResult.success(LogStatus.INFO, "CUSTOM_HTTP_CLIENT module was retrieved.");

        return CUSTOM_HTTP_CLIENT;

    }
    public static HttpClient getDefaultHttpClient() { 
        ProcessingResult.success(LogStatus.INFO, "DEFAULT_HTTP_CLIENT module was retrieved.");

        return DEFAULT_HTTP_CLIENT;

    }
    public static HttpClient getTrustEveryOneHttpClient() { 
        ProcessingResult.success(LogStatus.INFO, "TRUST_EVERY_ONE_HTTP_CLIENT module was retrieved.");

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
        ProcessingResult.success(LogStatus.INFO, "CUSTOM_HTTP_CLIENT module was set.");

        CUSTOM_HTTP_CLIENT = customHttpClient;

    }
    public static void setDefaultHttpClient(HttpClient defaultHttpClient) { 
        ProcessingResult.success(LogStatus.INFO, "DEFAULT_HTTP_CLIENT module was set.");

        DEFAULT_HTTP_CLIENT = defaultHttpClient;

    }
    public static void setTrustEveryOneHttpClient(HttpClient trustEveryOneHttpClient) { 
        ProcessingResult.success(LogStatus.INFO, "TRUST_EVERY_ONE_HTTP_CLIENT module was set.");

        TRUST_EVERY_ONE_HTTP_CLIENT = trustEveryOneHttpClient;
    }

    // Terminal
    private volatile static Terminal TERMINAL;
        // Getters
        public static Terminal getTerminal() { 
            ProcessingResult.success(LogStatus.MESSAGE, "TERMINAL module was retrieved.");
            return TERMINAL;
        }
        
        public static void initTerminal() {
            ProcessingResult.success(LogStatus.MESSAGE, "TERMINAL module was initialized, wait until it will be enabled.");
            TERMINAL = new Terminal();
        }
}