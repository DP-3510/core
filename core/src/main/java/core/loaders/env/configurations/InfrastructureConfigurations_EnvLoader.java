package core.loaders.env.configurations;
// java
// spring
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.configs.Infrastructure_Configurations;
import core.tools.Parse_Tool;

public class InfrastructureConfigurations_EnvLoader {
    private static void tryToLoad() {
        ProcessingResult<Boolean> isServiceResult = Parse_Tool.toBoolean("IS_SERVICE", System.getenv("IS_SERVICE"));
        if (isServiceResult.getSuccess())
            Infrastructure_Configurations.IS_SERVICE = isServiceResult.getData();
        
        ProcessingResult<Boolean> isConnectedToInfrastructureResult = 
        Parse_Tool.toBoolean("IS_CONNECTED_TO_INFRASTRUCTURE", System.getenv("IS_CONNECTED_TO_INFRASTRUCTURE"));
        if (isConnectedToInfrastructureResult.getSuccess()) {
            Infrastructure_Configurations.IS_CONNECTED_TO_INFRASTRUCTURE = isConnectedToInfrastructureResult.getData();
            
            if (Infrastructure_Configurations.IS_CONNECTED_TO_INFRASTRUCTURE != null && Infrastructure_Configurations.IS_CONNECTED_TO_INFRASTRUCTURE) {
                
                // infr netwoorking
                ProcessingResult<String> infrastructureServerProtocolResult = 
                Parse_Tool.toString("INFRASTRUCTURE_SERVER_PROTOCOL", System.getenv("INFRASTRUCTURE_SERVER_PROTOCOL"));
                
                ProcessingResult<String> infrastructureServerHostResult = 
                Parse_Tool.toString("INFRASTRUCTURE_SERVER_HOST", System.getenv("INFRASTRUCTURE_SERVER_HOST"));
                
                ProcessingResult<Integer> infrastructureServerPortResult = 
                Parse_Tool.toPort("INFRASTRUCTURE_SERVER_PORT", System.getenv("INFRASTRUCTURE_SERVER_PORT"));
                
                if (infrastructureServerProtocolResult.getSuccess())
                    Infrastructure_Configurations.INFRASTRUCTURE_SERVER_PROTOCOL = infrastructureServerProtocolResult.getData();
                if (infrastructureServerHostResult.getSuccess())
                    Infrastructure_Configurations.INFRASTRUCTURE_SERVER_HOST = infrastructureServerHostResult.getData();
                if (infrastructureServerPortResult.getSuccess())
                    Infrastructure_Configurations.INFRASTRUCTURE_SERVER_PORT = infrastructureServerPortResult.getData();
                
                // infr credentials
                ProcessingResult<Boolean> requiresCredentialsResult = 
                Parse_Tool.toBoolean("REQUIRES_CREDENTIALS", System.getenv("REQUIRES_CREDENTIALS"));
                if (requiresCredentialsResult.getSuccess())
                    Infrastructure_Configurations.REQUIRES_CREDENTIALS = requiresCredentialsResult.getData();
                
                // remote config
                ProcessingResult<Boolean> hasRemoteConfigResult = Parse_Tool.toBoolean("HAS_REMOTE_CONFIG", System.getenv("HAS_REMOTE_CONFIG"));
                if (hasRemoteConfigResult.getSuccess())
                    Infrastructure_Configurations.HAS_REMOTE_CONFIG = hasRemoteConfigResult.getData();
                
                if (Infrastructure_Configurations.HAS_REMOTE_CONFIG != null && Infrastructure_Configurations.HAS_REMOTE_CONFIG) {
                    
                    ProcessingResult<Boolean> remoteConfigAutoLoadResult = 
                    Parse_Tool.toBoolean("REMOTE_CONFIG_AUTO_LOAD", System.getenv("REMOTE_CONFIG_AUTO_LOAD"));
                    
                    ProcessingResult<String> remoteConfigNameResult = 
                    Parse_Tool.toString("REMOTE_CONFIG_NAME", System.getenv("REMOTE_CONFIG_NAME"));
                    
                    if (remoteConfigAutoLoadResult.getSuccess())
                        Infrastructure_Configurations.REMOTE_CONFIG_AUTO_LOAD = remoteConfigAutoLoadResult.getData();
                    if (remoteConfigNameResult.getSuccess())
                        Infrastructure_Configurations.REMOTE_CONFIG_NAME = remoteConfigNameResult.getData();

                }
                
                // service report
                ProcessingResult<Boolean> hasRemoteServiceReportResult = 
                Parse_Tool.toBoolean("HAS_REMOTE_SERVICE_REPORT", System.getenv("HAS_REMOTE_SERVICE_REPORT"));
                
                if (hasRemoteServiceReportResult.getSuccess())
                    Infrastructure_Configurations.HAS_REMOTE_SERVICE_REPORT = hasRemoteServiceReportResult.getData();
                
                if (Infrastructure_Configurations.HAS_REMOTE_SERVICE_REPORT != null && Infrastructure_Configurations.HAS_REMOTE_SERVICE_REPORT) {
                    ProcessingResult<String> remoteServiceReportNameResult = 
                    Parse_Tool.toString("REMOTE_SERVICE_REPORT_NAME", System.getenv("REMOTE_SERVICE_REPORT_NAME"));
                    
                    if (remoteServiceReportNameResult.getSuccess())
                        Infrastructure_Configurations.REMOTE_SERVICE_REPORT_NAME = remoteServiceReportNameResult.getData();
                }
            }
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
                Infrastructure_Configurations.INFRASTRUCTURE_SERVER_PORT;
            }
            // remote config
            if (Infrastructure_Configurations.HAS_REMOTE_CONFIG == null)
                result = false;
            else if (Infrastructure_Configurations.HAS_REMOTE_CONFIG){
                if (Infrastructure_Configurations.REMOTE_CONFIG_AUTO_LOAD == null)
                    result = false;
                if (Infrastructure_Configurations.REMOTE_CONFIG_NAME == null)
                    result = false;    
            }
            // service report
            if (Infrastructure_Configurations.HAS_REMOTE_SERVICE_REPORT == null)
                result = false;
            else if (Infrastructure_Configurations.HAS_REMOTE_SERVICE_REPORT) {
                if (Infrastructure_Configurations.REMOTE_SERVICE_REPORT_NAME == null)
                    result = false;
            }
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
