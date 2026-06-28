package core.configs;
// java
// spring
// own

public class Infrastructure_Configurations {
    
    public static Boolean IS_SERVICE; // Describes if the app is service or server.
    public static Boolean IS_CONNECTED_TO_INFRASTRUCTURE; // Describes if the app is connected to the infrastructure server "framework".
    
    public static String INFRASTRUCTURE_SERVER_PROTOCOL;
    public static String INFRASTRUCTURE_SERVER_HOST;
    public static Integer INFRASTRUCTURE_SERVER_PORT;
    public static String INFRASTRUCTURE_SERVER_ADDR;

    public static Boolean REQUIRES_CREDENTIALS;
    
    public static Boolean HAS_REMOTE_CONFIG;
    public static Boolean REMOTE_CONFIG_AUTO_LOAD; // Describes if the app is used to load it`s own additional config from infrastructure server.
    public static String REMOTE_CONFIG_NAME; // Describes the remote config name to load.

    public static Boolean HAS_REMOTE_SERVICE_REPORT;
    public static String REMOTE_SERVICE_REPORT_NAME;

    public static boolean WERE_LOADED;
}