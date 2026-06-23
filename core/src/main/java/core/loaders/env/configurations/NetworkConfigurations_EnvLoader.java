package core.loaders.env.configurations;
// java
// spring
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.tools.Parse_Tools;
import core.configs.Network_Configurations;

public class NetworkConfigurations_EnvLoader {
    private static void tryToLoad() {
        ProcessingResult<Integer> appPortResult = Parse_Tools.toPort("APP_PORT", System.getenv("APP_PORT"));
        if (appPortResult.getSuccess())
            Network_Configurations.APP_PORT = appPortResult.getData();
        
        ProcessingResult<Boolean> sllEnabledResult = Parse_Tools.toBoolean("SSL_ENABLED", System.getenv("SSL_ENABLED"));
        if (sllEnabledResult.getSuccess()) {
            Network_Configurations.SSL_ENABLED = sllEnabledResult.getData();
            
            if (Network_Configurations.SSL_ENABLED != null && Network_Configurations.SSL_ENABLED) {
                ProcessingResult<String> sslContextNameResult = Parse_Tools.toString("SSL_CONTEXT_NAME", System.getenv("SSL_CONTEXT_NAME"));

                ProcessingResult<String> tlsVersionResult = Parse_Tools.toString("TLS_VERSION", System.getenv("TLS_VERSION"));
                ProcessingResult<Boolean> mtlsEnabledResult = Parse_Tools.toBoolean("mTLS_ENABLED", System.getenv("mTLS_ENABLED"));

                ProcessingResult<String> keyStorePathResult = Parse_Tools.toString("KEY_STORE_PATH", System.getenv("KEY_STORE_PATH"));
                ProcessingResult<String> keyStoreTypeResult = Parse_Tools.toString("KEY_STORE_TYPE", System.getenv("KEY_STORE_TYPE"));

                ProcessingResult<String> trustStorePathResult = Parse_Tools.toString("TRUST_STORE_PATH", System.getenv("TRUST_STORE_PATH"));
                ProcessingResult<String> trustStoreTypeResult = Parse_Tools.toString("TRUST_STORE_TYPE", System.getenv("TRUST_STORE_TYPE"));

                ProcessingResult<String> keyStoreAliasResult = Parse_Tools.toString("KEY_STORE_ALIAS", System.getenv("KEY_STORE_ALIAS"));

                if (sslContextNameResult.getSuccess())
                    Network_Configurations.SSL_CONTEXT_NAME = sslContextNameResult.getData();
                
                if (tlsVersionResult.getSuccess())
                    Network_Configurations.TLS_VERSION = tlsVersionResult.getData();
                if (mtlsEnabledResult.getSuccess())
                    Network_Configurations.mTLS_ENABLED = mtlsEnabledResult.getData();
                
                if (keyStorePathResult.getSuccess())
                    Network_Configurations.KEY_STORE_PATH = keyStorePathResult.getData();
                if (keyStoreTypeResult.getSuccess())
                    Network_Configurations.KEY_STORE_TYPE = keyStoreTypeResult.getData();
                
                if (trustStorePathResult.getSuccess())
                    Network_Configurations.TRUST_STORE_PATH = trustStorePathResult.getData();
                if (trustStoreTypeResult.getSuccess())
                    Network_Configurations.TRUST_STORE_TYPE = trustStoreTypeResult.getData();
                
                if (keyStoreAliasResult.getSuccess())
                    Network_Configurations.KEY_STORE_ALIAS = keyStoreAliasResult.getData();
            }
        }
    }

    private static void validate() {
        boolean result = true;

        if (Network_Configurations.APP_PORT == null)
            result = false;
        
        if (Network_Configurations.SSL_ENABLED == null) {
            result = false;
        }
        else if (Network_Configurations.SSL_ENABLED) {
            if (Network_Configurations.SSL_CONTEXT_NAME == null)
                result = false;
            
            if (Network_Configurations.TLS_VERSION == null)
                result = false;
            if (Network_Configurations.mTLS_ENABLED == null)
                result = false;
            

            if (Network_Configurations.KEY_STORE_PATH == null)
                result = false;
            if (Network_Configurations.KEY_STORE_TYPE == null)
                result = false;
            
            if (Network_Configurations.TRUST_STORE_PATH == null)
                result = false;
            if (Network_Configurations.TRUST_STORE_TYPE == null)
                result = false;
            
            if (Network_Configurations.KEY_STORE_ALIAS == null)
                result = false;
        }

        Network_Configurations.WERE_LOADED = result;
    }

    public static void processing() {
        try {
            tryToLoad();
            validate();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading network configurations", e);
        }
    }
}