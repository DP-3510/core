package core.loaders.env.configurations;
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.tools.Parse;
import core.configs.Infrastructure_Configurations;

public class InfrastructureConfigurations_EnvLoader {
    private static void tryToLoad() {
        ProcessingResult<Boolean> isServiceResult = Parse.toBoolean("IS_SERVICE", System.getenv("IS_SERVICE"));
        ProcessingResult<Boolean> isConnectedToInfrastructureResult = 
        Parse.toBoolean("IS_CONNECTED_TO_INFRASTRUCTURE", System.getenv("IS_CONNECTED_TO_INFRASTRUCTURE"));
        
        ProcessingResult<String> infrastructureServerProtocolResult = 
        Parse.toString("INFRASTRUCTURE_SERVER_PROTOCOL", System.getenv("INFRASTRUCTURE_SERVER_PROTOCOL"));
        
        ProcessingResult<String> infrastructureServerHostResult = 
        Parse.toString("INFRASTRUCTURE_SERVER_HOST", System.getenv("INFRASTRUCTURE_SERVER_HOST"));
        
        ProcessingResult<Integer> infrastructureServerPortResult = 
        Parse.toPort("INFRASTRUCTURE_SERVER_PORT", System.getenv("INFRASTRUCTURE_SERVER_PORT"));
        
        ProcessingResult<Boolean> requiresCredentialsResult = 
        Parse.toBoolean("REQUIRES_CREDENTIALS", System.getenv("REQUIRES_CREDENTIALS"));
        ProcessingResult<Boolean> credentialsLoadViaVaultResult = 
        Parse.toBoolean("CREDENTIALS_LOAD_VIA_VAULT", System.getenv("CREDENTIALS_LOAD_VIA_VAULT"));

        ProcessingResult<Boolean> configAutoLoadResult = Parse.toBoolean("CONFIG_AUTO_LOAD", System.getenv("CONFIG_AUTO_LOAD"));
        ProcessingResult<String> configNameResult = Parse.toString("CONFIG_NAME", System.getenv("CONFIG_NAME"));
        

        if (isServiceResult.getSuccess())
            Infrastructure_Configurations.IS_SERVICE = isServiceResult.getData();
        if (isConnectedToInfrastructureResult.getSuccess())
            Infrastructure_Configurations.IS_CONNECTED_TO_INFRASTRUCTURE = isConnectedToInfrastructureResult.getData();
        
        if (Infrastructure_Configurations.IS_CONNECTED_TO_INFRASTRUCTURE) {
            if (infrastructureServerProtocolResult.getSuccess())
                Infrastructure_Configurations.INFRASTRUCTURE_SERVER_PROTOCOL = infrastructureServerProtocolResult.getData();
            if (infrastructureServerHostResult.getSuccess())
                Infrastructure_Configurations.INFRASTRUCTURE_SERVER_HOST = infrastructureServerHostResult.getData();
            if (infrastructureServerPortResult.getSuccess())
                Infrastructure_Configurations.INFRASTRUCTURE_SERVER_PORT = infrastructureServerPortResult.getData();
            
            if (requiresCredentialsResult.getSuccess())
                Infrastructure_Configurations.REQUIRES_CREDENTIALS = requiresCredentialsResult.getData();
            if (credentialsLoadViaVaultResult.getSuccess())
                Infrastructure_Configurations.CREDENTIALS_LOAD_VIA_VAULT = credentialsLoadViaVaultResult.getData();
    
            if (configAutoLoadResult.getSuccess())
                Infrastructure_Configurations.CONFIG_AUTO_LOAD = configAutoLoadResult.getData();
            if (configNameResult.getSuccess())
                Infrastructure_Configurations.CONFIG_NAME = configNameResult.getData();
        }
    }

    private static void validate() {
        boolean result = true;

        if (Infrastructure_Configurations.IS_SERVICE == null)
            result = false;
        if (Infrastructure_Configurations.IS_CONNECTED_TO_INFRASTRUCTURE == null) {
            result = false;
        }
        else if (Infrastructure_Configurations.IS_CONNECTED_TO_INFRASTRUCTURE) {
            if (Infrastructure_Configurations.INFRASTRUCTURE_SERVER_PROTOCOL == null)
                result = false;
            if (Infrastructure_Configurations.INFRASTRUCTURE_SERVER_HOST == null)
                result = false;
            if (Infrastructure_Configurations.INFRASTRUCTURE_SERVER_PORT == null)
                result = false;
    
            if (result) {
                Infrastructure_Configurations.INFRASTRUCTURE_SERVER_ADDR = 
                Infrastructure_Configurations.INFRASTRUCTURE_SERVER_PROTOCOL + "://" +
                Infrastructure_Configurations.INFRASTRUCTURE_SERVER_HOST + ":" +
                Infrastructure_Configurations.INFRASTRUCTURE_SERVER_PORT + "/";
            }
    
            if (Infrastructure_Configurations.REQUIRES_CREDENTIALS == null)
                result = false;
            if (Infrastructure_Configurations.CREDENTIALS_LOAD_VIA_VAULT == null)
                result = false;
    
            if (Infrastructure_Configurations.CONFIG_AUTO_LOAD == null)
                result = false;
            if (Infrastructure_Configurations.CONFIG_NAME == null)
                result = false;    
        }

        Infrastructure_Configurations.WERE_LOADED = result;
    }

    public static void processing() {
        try {
            tryToLoad();
            validate();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading infrastructure configurations", e);
        }
    }
}
