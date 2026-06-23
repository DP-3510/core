package core.loaders.env.configurations;
// java
// spring
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.configs.EndPoint_Configurations;
import core.configs.Infrastructure_Configurations;
import core.tools.Parse_Tools;

public class EndPointConfigurations_EnvLoader {
    private static void tryToLoad() {
        // root
        ProcessingResult<String> infrastructureRootEndPointResult = 
        Parse_Tools.toString("INFRASTRUCTURE_ROOT_END_POINT", System.getenv("INFRASTRUCTURE_ROOT_END_POINT"));
        
        // configs
        ProcessingResult<String> configsRootEndPointResult = 
        Parse_Tools.toString("CONFIGS_ROOT_END_POINT", System.getenv("CONFIGS_ROOT_END_POINT"));
        
        ProcessingResult<String> getOwnedConfigByIdResult = 
        Parse_Tools.toString("GET_OWNED_CONFIG_BY_ID_END_POINT", System.getenv("GET_OWNED_CONFIG_BY_ID_END_POINT"));
        ProcessingResult<String> getOwnedConfigsListResult = 
        Parse_Tools.toString("GET_OWNED_CONFIGS_LIST_END_POINT", System.getenv("GET_OWNED_CONFIGS_LIST_END_POINT"));
        
        // tokens
        ProcessingResult<String> tokensRootEndPointResult = 
        Parse_Tools.toString("TOKENS_ROOT_END_POINT", System.getenv("TOKENS_ROOT_END_POINT"));
        
        ProcessingResult<String> approveAccessToEndPointResult = 
        Parse_Tools.toString("APPROVE_ACCESS_TO_END_POINT_END_POINT", System.getenv("APPROVE_ACCESS_TO_END_POINT_END_POINT"));
        
        // universal
        ProcessingResult<String> universalRootEndPointResult = 
        Parse_Tools.toString("UNIVERSAL_ROOT_END_POINT", System.getenv("UNIVERSAL_ROOT_END_POINT"));
        
        ProcessingResult<String> universalExisDataByIdResult = 
        Parse_Tools.toString("UNIVERSAL_EXIST_DATA_BY_ID_END_POINT", System.getenv("UNIVERSAL_EXIST_DATA_BY_ID_END_POINT"));
        ProcessingResult<String> universalGetDataByIdResult = 
        Parse_Tools.toString("UNIVERSAL_GET_DATA_BY_ID_END_POINT", System.getenv("UNIVERSAL_GET_DATA_BY_ID_END_POINT"));
        ProcessingResult<String> universalGetAllDataEndPointResult = 
        Parse_Tools.toString("UNIVERSAL_GET_ALL_DATA_END_POINT", System.getenv("UNIVERSAL_GET_ALL_DATA_END_POINT"));
        
        ProcessingResult<String> universalSaveDataEndPointResult = 
        Parse_Tools.toString("UNIVERSAL_SAVE_DATA_END_POINT", System.getenv("UNIVERSAL_SAVE_DATA_END_POINT"));
        ProcessingResult<String> universalUpdateDataByIdEndPointResult = 
        Parse_Tools.toString("UNIVERSAL_UPDATE_DATA_BY_ID_END_POINT", System.getenv("UNIVERSAL_UPDATE_DATA_BY_ID_END_POINT"));
        
        ProcessingResult<String> universalDeleteDataByIdEndPointResult = 
        Parse_Tools.toString("UNIVERSAL_DELETE_DATA_BY_ID_END_POINT", System.getenv("UNIVERSAL_DELETE_DATA_BY_ID_END_POINT"));
        
        // root 
        if (infrastructureRootEndPointResult.getSuccess())
            EndPoint_Configurations.INFRASTRUCTURE_ROOT_END_POINT = infrastructureRootEndPointResult.getData();

        // configs
        if (configsRootEndPointResult.getSuccess())
            EndPoint_Configurations.CONFIGS_ROOT_END_POINT = configsRootEndPointResult.getData();
        
        if (getOwnedConfigByIdResult.getSuccess())
            EndPoint_Configurations.GET_OWNED_CONFIG_BY_ID_END_POINT = getOwnedConfigByIdResult.getData();
        if (getOwnedConfigsListResult.getSuccess())
            EndPoint_Configurations.GET_OWNED_CONFIGS_LIST_END_POINT = getOwnedConfigsListResult.getData();

        // tokens
        if (tokensRootEndPointResult.getSuccess())
            EndPoint_Configurations.TOKENS_ROOT_END_POINT = tokensRootEndPointResult.getData();

        if (approveAccessToEndPointResult.getSuccess())
            EndPoint_Configurations.APPROVE_ACCESS_TO_END_POINT_END_POINT = approveAccessToEndPointResult.getData();

        // universal
        if (universalRootEndPointResult.getSuccess())
            EndPoint_Configurations.UNIVERSAL_ROOT_END_POINT = universalRootEndPointResult.getData();
        
        if (universalExisDataByIdResult.getSuccess())
            EndPoint_Configurations.UNIVERSAL_EXIST_DATA_BY_ID_END_POINT = universalExisDataByIdResult.getData();
        if (universalGetDataByIdResult.getSuccess())
            EndPoint_Configurations.UNIVERSAL_GET_DATA_BY_ID_END_POINT = universalGetDataByIdResult.getData();
        if (universalGetAllDataEndPointResult.getSuccess())
            EndPoint_Configurations.UNIVERSAL_GET_ALL_DATA_END_POINT = universalGetAllDataEndPointResult.getData();
        
        if (universalSaveDataEndPointResult.getSuccess())
            EndPoint_Configurations.UNIVERSAL_SAVE_DATA_END_POINT = universalSaveDataEndPointResult.getData();
        if (universalUpdateDataByIdEndPointResult.getSuccess())
            EndPoint_Configurations.UNIVERSAL_UPDATE_DATA_BY_ID_END_POINT = universalUpdateDataByIdEndPointResult.getData();

        if (universalDeleteDataByIdEndPointResult.getSuccess())
            EndPoint_Configurations.UNIVERSAL_DELETE_DATA_BY_ID_END_POINT = universalDeleteDataByIdEndPointResult.getData();

    }

    private static void validate() {
        boolean result = true;
        // root
        if (EndPoint_Configurations.INFRASTRUCTURE_ROOT_END_POINT == null)
            result = false;
        
        // configs
        if (EndPoint_Configurations.CONFIGS_ROOT_END_POINT == null)
            result = false;
        
        if (EndPoint_Configurations.GET_OWNED_CONFIG_BY_ID_END_POINT == null)
            result = false;
        if (EndPoint_Configurations.GET_OWNED_CONFIGS_LIST_END_POINT == null)
            result = false;
        
        // tokens
        if (EndPoint_Configurations.TOKENS_ROOT_END_POINT == null)
            result = false;
        
        if (EndPoint_Configurations.APPROVE_ACCESS_TO_END_POINT_END_POINT == null)
            result = false;
        
        // universal
        if (EndPoint_Configurations.UNIVERSAL_ROOT_END_POINT == null)
            result = false;
        
        if (EndPoint_Configurations.UNIVERSAL_EXIST_DATA_BY_ID_END_POINT == null)
            result = false;
        if (EndPoint_Configurations.UNIVERSAL_GET_DATA_BY_ID_END_POINT == null)
            result = false;
        if (EndPoint_Configurations.UNIVERSAL_GET_ALL_DATA_END_POINT == null)
            result = false;
        
        if (EndPoint_Configurations.UNIVERSAL_SAVE_DATA_END_POINT == null)
            result = false;
        if (EndPoint_Configurations.UNIVERSAL_UPDATE_DATA_BY_ID_END_POINT == null)
            result = false;
        
        if (EndPoint_Configurations.UNIVERSAL_DELETE_DATA_BY_ID_END_POINT == null)
            result = false;
        

        EndPoint_Configurations.WERE_LOADED = result;
    }

    public static void processing() {
        try {
            if (Infrastructure_Configurations.WERE_LOADED && Infrastructure_Configurations.IS_CONNECTED_TO_INFRASTRUCTURE && 
                Infrastructure_Configurations.IS_SERVICE
            ) {
                tryToLoad();
                validate();
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading main configurations", e);
        }
    }
}
