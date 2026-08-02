package core.main;
// java
import java.net.http.HttpClient;
import java.util.Scanner;
import java.util.LinkedHashMap;
// mvn
import com.fasterxml.jackson.databind.ObjectMapper;
// own
import core.configs.*;
import core.secrets.SecretManager;
import core.terminal.Terminal;

public class ModuleManager {
    
    // Configs
    private volatile static MainConfigurations MAIN_CONFIGURATIONS = new MainConfigurations();
    private volatile static DebuggingConfigurations DEBUGGING_CONFIGURATIONS = new DebuggingConfigurations();

    private volatile static NetworkConfigurations NETWORK_CONFIGURATIONS;
    private volatile static VaultConfigurations VAULT_CONFIGURATIONS;

    private volatile static ClientsConfigurations CLIENTS_CONFIGURATIONS;
    
    // Getters
    public static MainConfigurations getMainConfigurations() { return MAIN_CONFIGURATIONS; }
    public static DebuggingConfigurations getDebuggingConfigurations() { return DEBUGGING_CONFIGURATIONS; }

    public static NetworkConfigurations getNetworkConfigurations() { return NETWORK_CONFIGURATIONS; } 
    public static VaultConfigurations getVaultConfigurations() { return VAULT_CONFIGURATIONS; } 

    public static ClientsConfigurations getClientsConfigurations() { return CLIENTS_CONFIGURATIONS; }
    
        // Setters
    public static void setMainConfigurations(MainConfigurations mainConfigurations) { MAIN_CONFIGURATIONS = mainConfigurations; }
    public static void setDebuggingConfigurations(DebuggingConfigurations debuggingConfigurations) { DEBUGGING_CONFIGURATIONS = debuggingConfigurations; }

    public static void setNetworkConfigurations(NetworkConfigurations networkConfigurations) { NETWORK_CONFIGURATIONS = networkConfigurations; }
    public static void setVaultConfigurations(VaultConfigurations vaultConfigurations) { VAULT_CONFIGURATIONS = vaultConfigurations; }

    public static void setClientsConfigurations(ClientsConfigurations clientsConfigurations) { CLIENTS_CONFIGURATIONS = clientsConfigurations; }
    
    private volatile static LinkedHashMap<String, Object> ADDITIONAL_CONFIGURATIONS = new LinkedHashMap<>();

    // Additional configurations
     public static boolean existAdditionalConfigurations(String key) {
        if (key == null)
            return false;
        
        return ADDITIONAL_CONFIGURATIONS.containsKey(key);
    }

    public static Object getAdditionalConfigurations(String key) {
        if (key == null) 
            return null;
        
        if (!ADDITIONAL_CONFIGURATIONS.containsKey(key))
            return null;

        return ADDITIONAL_CONFIGURATIONS.get(key);
    }
    
    public static void addAdditionalConfigurations(String key, Object configurationsObject) {
        if (key == null || configurationsObject == null)
            return;

        if (ADDITIONAL_CONFIGURATIONS.containsKey(key))
            return;

        ADDITIONAL_CONFIGURATIONS.put(key, configurationsObject);
    }

    public static void replaceAdditionalConfigurations(String key, Object configurationsObject) {
        if (key == null || configurationsObject == null)
            return;

        if (!ADDITIONAL_CONFIGURATIONS.containsKey(key))
            return;

        ADDITIONAL_CONFIGURATIONS.replace(key, configurationsObject);
    }

    public static void removeAdditionalConfigurations(String key) {
        if (key == null)
            return;

        if (!ADDITIONAL_CONFIGURATIONS.containsKey(key))
            return;
        
        ADDITIONAL_CONFIGURATIONS.remove(key);
    }

    // Secrets
    private volatile static SecretManager SECRET_MANAGER = new SecretManager();

    public static SecretManager getSecreManager() { return SECRET_MANAGER; }

    // Tools
    private volatile static ObjectMapper OBJECT_MAPPER;
    private volatile static Scanner SCANNER;

    private volatile static HttpClient CUSTOM_HTTP_CLIENT;
    private volatile static HttpClient DEFAULT_HTTP_CLIENT;
    private volatile static HttpClient TRUST_EVERY_ONE_HTTP_CLIENT;
    
        // Getters
    public static ObjectMapper getObjectMapper() { return OBJECT_MAPPER; }
    public static Scanner getScanner() { return SCANNER; }

    public static HttpClient getCustomHttpClient() { return CUSTOM_HTTP_CLIENT; }
    public static HttpClient getDefaultHttpClient() { return DEFAULT_HTTP_CLIENT; }
    public static HttpClient getTrustEveryOneHttpClient() { return TRUST_EVERY_ONE_HTTP_CLIENT; }
    
        // Setters
    public static void setObjectMapper(ObjectMapper objectMapper) { OBJECT_MAPPER = objectMapper;}
    public static void setScanner(Scanner scanner) { SCANNER = scanner; }

    // Terminal
    private volatile static Terminal TERMINAL;
        // Getters
        public static Terminal getTerminal() { return TERMINAL; }
        public static void initTerminal() {
            TERMINAL = new Terminal();
        }
}