package core.loaders.env.configurations;
// java
// spring
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.tools.Parse_Tools;
import core.configs.Clients_Configurations;

public class ClientsConfigurations_EnvLoader {
    private static void tryToLoad() {
        ProcessingResult<Long> customHttpClientConnectionTimeOutMsResult = 
        Parse_Tools.toLong("CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", System.getenv("CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS"));
        ProcessingResult<String> customHttpClientTlsVersionOutResult = 
        Parse_Tools.toString("CUSTOM_HTTP_CLIENT_TLS_VERSION", System.getenv("CUSTOM_HTTP_CLIENT_TLS_VERSION"));
        
        ProcessingResult<Long> defaultHttpClientConnectionTimeOutMsResult = 
        Parse_Tools.toLong("DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", System.getenv("DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS"));
        ProcessingResult<String> defaultHttpClientTlsVersionOutResult = 
        Parse_Tools.toString("DEFAULT_HTTP_CLIENT_TLS_VERSION", System.getenv("DEFAULT_HTTP_CLIENT_TLS_VERSION"));
        
        ProcessingResult<Long> trustEveryOneHttpClientConnectionTimeOutMsResult = 
        Parse_Tools.toLong("TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", System.getenv("TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS"));
        ProcessingResult<String> trustEveryOneHttpClientTlsVersionOutResult = 
        Parse_Tools.toString("TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION", System.getenv("TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION"));
        

        if (customHttpClientConnectionTimeOutMsResult.getSuccess())
            Clients_Configurations.CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS = customHttpClientConnectionTimeOutMsResult.getData();
        if (customHttpClientTlsVersionOutResult.getSuccess())
            Clients_Configurations.CUSTOM_HTTP_CLIENT_TLS_VERSION = customHttpClientTlsVersionOutResult.getData();
        
        if (defaultHttpClientConnectionTimeOutMsResult.getSuccess())
            Clients_Configurations.DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS = defaultHttpClientConnectionTimeOutMsResult.getData();
        if (defaultHttpClientTlsVersionOutResult.getSuccess())
            Clients_Configurations.DEFAULT_HTTP_CLIENT_TLS_VERSION = defaultHttpClientTlsVersionOutResult.getData();
        
        if (trustEveryOneHttpClientConnectionTimeOutMsResult.getSuccess())
            Clients_Configurations.TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS = trustEveryOneHttpClientConnectionTimeOutMsResult.getData();
        if (trustEveryOneHttpClientTlsVersionOutResult.getSuccess())
            Clients_Configurations.TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION = trustEveryOneHttpClientTlsVersionOutResult.getData();
        
    }

    private static void validate() {
        boolean result = true;

        if (Clients_Configurations.CUSTOM_HTTP_CLIENT_TLS_VERSION == null)
            result = false;
        if (Clients_Configurations.CUSTOM_HTTP_CLIENT_TLS_VERSION == null)
            result = false;
        
        if (Clients_Configurations.DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS == null)
            result = false;
        if (Clients_Configurations.DEFAULT_HTTP_CLIENT_TLS_VERSION == null)
            result = false;
        
        if (Clients_Configurations.TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS == null)
            result = false;
        if (Clients_Configurations.TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION == null)
            result = false;

        Clients_Configurations.WERE_LOADED = result;
    }

    public static void processing() {
        try {
            tryToLoad();
            validate();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading clients configurations", e);
        }
    }
}
