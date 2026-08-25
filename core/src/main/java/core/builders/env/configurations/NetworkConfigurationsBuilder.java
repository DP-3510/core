package core.builders.env.configurations;
// java
// spring
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.tools.Parse;
import core.configs.NetworkConfigurations;

public class NetworkConfigurationsBuilder {
    
    private NetworkConfigurations tryToBuild() {
        
        ProcessingResult<Integer> appPortResult = Parse.toPort("APP_PORT", System.getenv("APP_PORT"));
        ProcessingResult<Boolean> sllEnabledResult = Parse.toBoolean("SSL_ENABLED", System.getenv("SSL_ENABLED"));

        ProcessingResult<String> sslContextNameResult = Parse.toString("SSL_CONTEXT_NAME", System.getenv("SSL_CONTEXT_NAME"));

        ProcessingResult<String> tlsVersionResult = Parse.toString("TLS_VERSION", System.getenv("TLS_VERSION"));
        ProcessingResult<Boolean> mtlsEnabledResult = Parse.toBoolean("mTLS_ENABLED", System.getenv("mTLS_ENABLED"));

        ProcessingResult<String> keyStorePathResult = Parse.toString("KEY_STORE_PATH", System.getenv("KEY_STORE_PATH"));
        ProcessingResult<String> keyStoreTypeResult = Parse.toString("KEY_STORE_TYPE", System.getenv("KEY_STORE_TYPE"));

        ProcessingResult<String> trustStorePathResult = Parse.toString("TRUST_STORE_PATH", System.getenv("TRUST_STORE_PATH"));
        ProcessingResult<String> trustStoreTypeResult = Parse.toString("TRUST_STORE_TYPE", System.getenv("TRUST_STORE_TYPE"));

        ProcessingResult<String> keyStoreAliasResult = Parse.toString("KEY_STORE_ALIAS", System.getenv("KEY_STORE_ALIAS"));

        if (appPortResult.getSuccess() && 
            sllEnabledResult.getSuccess() && 
            sslContextNameResult.getSuccess() &&
            
            tlsVersionResult.getSuccess() && 
            mtlsEnabledResult.getSuccess() && 
            
            keyStorePathResult.getSuccess() && 
            keyStoreTypeResult.getSuccess() &&
            
            trustStorePathResult.getSuccess() && 
            trustStoreTypeResult.getSuccess() && 
            
            keyStoreAliasResult.getSuccess()
        ) {
            return new NetworkConfigurations(
                appPortResult.getData(),             
                sllEnabledResult.getData(), 
                sslContextNameResult.getData(),
                
                tlsVersionResult.getData(), 
                mtlsEnabledResult.getData(), 
                
                keyStorePathResult.getData(), 
                keyStoreTypeResult.getData(),
                
                trustStorePathResult.getData(), 
                trustStoreTypeResult.getData(), 
                
                keyStoreAliasResult.getData()
            );
        }        
        return null;
    }

    public ProcessingResult<NetworkConfigurations> processing() {
        try {
            NetworkConfigurations NETWORK_CONFIGURATIONS = tryToBuild();

            if (NETWORK_CONFIGURATIONS == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed built NETWORK_CONFIGURATIONS module.");

            return ProcessingResult.success(LogStatus.INFO, "NETWORK_CONFIGURATIONS module was built successfully.", NETWORK_CONFIGURATIONS);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building NETWORK_CONFIGURATIONS module", e);
        }
    }
}