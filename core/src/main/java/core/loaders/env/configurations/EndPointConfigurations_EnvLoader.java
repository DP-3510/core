package core.loaders.env.configurations;
// java
// spring
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.configs.EndPoint_Configurations;
import core.configs.Infrastructure_Configurations;
import core.tools.Parse_Tool;

public class EndPointConfigurations_EnvLoader {
    private static void tryToLoad() {
        // root
        ProcessingResult<String> infrastructureRootEndPointResult = 
        Parse_Tool.toString("INFRASTRUCTURE_ROOT_END_POINT", System.getenv("INFRASTRUCTURE_ROOT_END_POINT"));
        
        // configs
        ProcessingResult<String> configsRootEndPointResult = 
        Parse_Tool.toString("CONFIGS_ROOT_END_POINT", System.getenv("CONFIGS_ROOT_END_POINT"));
        
        ProcessingResult<String> fetchOwnedConfigByIdResult = 
        Parse_Tool.toString("FETCH_OWNED_CONFIG_BY_ID_END_POINT", System.getenv("FETCH_OWNED_CONFIG_BY_ID_END_POINT"));
        ProcessingResult<String> fetchOwnedConfigsListResult = 
        Parse_Tool.toString("FETCH_OWNED_CONFIGS_LIST_END_POINT", System.getenv("FETCH_OWNED_CONFIGS_LIST_END_POINT"));
        // service report
        ProcessingResult<String> serviceReportsRootEndPoint =
        Parse_Tool.toString("SERVICE_REPORTS_ROOT_END_POINT", System.getenv("SERVICE_REPORTS_ROOT_END_POINT"));

        ProcessingResult<String> serviceReportsFetchOwnedByIdEndPoint =
        Parse_Tool.toString("SERVICE_REPORTS_FETCH_OWNED_BY_ID_END_POINT", System.getenv("SERVICE_REPORTS_FETCH_OWNED_BY_ID_END_POINT"));

        ProcessingResult<String> serviceReportsReplaceOwnedContentByIdEndPoint =
        Parse_Tool.toString("SERVICE_REPORTS_REPLACE_OWNED_CONTENT_BY_ID_END_POINT", System.getenv("SERVICE_REPORTS_REPLACE_OWNED_CONTENT_BY_ID_END_POINT"));

        // tokens
        ProcessingResult<String> tokensRootEndPointResult = 
        Parse_Tool.toString("TOKENS_ROOT_END_POINT", System.getenv("TOKENS_ROOT_END_POINT"));
        
        ProcessingResult<String> approveAccessToEndPointResult = 
        Parse_Tool.toString("APPROVE_ACCESS_TO_END_POINT_END_POINT", System.getenv("APPROVE_ACCESS_TO_END_POINT_END_POINT"));
        
        // universal
        ProcessingResult<String> universalRootEndPointResult = 
        Parse_Tool.toString("UNIVERSAL_ROOT_END_POINT", System.getenv("UNIVERSAL_ROOT_END_POINT"));
        
        ProcessingResult<String> universalExisDataByIdResult = 
        Parse_Tool.toString("UNIVERSAL_EXIST_DATA_BY_ID_END_POINT", System.getenv("UNIVERSAL_EXIST_DATA_BY_ID_END_POINT"));
        ProcessingResult<String> universalFetchDataByIdResult = 
        Parse_Tool.toString("UNIVERSAL_FETCH_DATA_BY_ID_END_POINT", System.getenv("UNIVERSAL_FETCH_DATA_BY_ID_END_POINT"));
        ProcessingResult<String> universalFetchAllDataEndPointResult = 
        Parse_Tool.toString("UNIVERSAL_FETCH_ALL_DATA_END_POINT", System.getenv("UNIVERSAL_FETCH_ALL_DATA_END_POINT"));
        
        ProcessingResult<String> universalPlaceDataEndPointResult = 
        Parse_Tool.toString("UNIVERSAL_PLACE_DATA_END_POINT", System.getenv("UNIVERSAL_PLACE_DATA_END_POINT"));
        ProcessingResult<String> universalReplaceDataByIdEndPointResult = 
        Parse_Tool.toString("UNIVERSAL_REPLACE_DATA_BY_ID_END_POINT", System.getenv("UNIVERSAL_REPLACE_DATA_BY_ID_END_POINT"));
        
        ProcessingResult<String> universalRemoveDataByIdEndPointResult = 
        Parse_Tool.toString("UNIVERSAL_REMOVE_DATA_BY_ID_END_POINT", System.getenv("UNIVERSAL_REMOVE_DATA_BY_ID_END_POINT"));
        
        // root 
        if (infrastructureRootEndPointResult.getSuccess())
            EndPoint_Configurations.INFRASTRUCTURE_ROOT_END_POINT = infrastructureRootEndPointResult.getData();

        // configs
        if (configsRootEndPointResult.getSuccess())
            EndPoint_Configurations.CONFIGS_ROOT_END_POINT = configsRootEndPointResult.getData();
        
        if (fetchOwnedConfigByIdResult.getSuccess())
            EndPoint_Configurations.FETCH_OWNED_CONFIG_BY_ID_END_POINT = fetchOwnedConfigByIdResult.getData();
        if (fetchOwnedConfigsListResult.getSuccess())
            EndPoint_Configurations.FETCH_OWNED_CONFIGS_LIST_END_POINT = fetchOwnedConfigsListResult.getData();
        // service reports
        if (serviceReportsRootEndPoint.getSuccess())
            EndPoint_Configurations.SERVICE_REPORTS_ROOT_END_POINT = serviceReportsRootEndPoint.getData();

        if (serviceReportsFetchOwnedByIdEndPoint.getSuccess())
            EndPoint_Configurations.SERVICE_REPORTS_FETCH_OWNED_BY_ID_END_POINT = serviceReportsFetchOwnedByIdEndPoint.getData();
        if (serviceReportsReplaceOwnedContentByIdEndPoint.getSuccess())
            EndPoint_Configurations.SERVICE_REPORTS_REPLACE_OWNED_CONTENT_BY_ID_END_POINT = serviceReportsReplaceOwnedContentByIdEndPoint.getData();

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
        if (universalFetchDataByIdResult.getSuccess())
            EndPoint_Configurations.UNIVERSAL_FETCH_DATA_BY_ID_END_POINT = universalFetchDataByIdResult.getData();
        if (universalFetchAllDataEndPointResult.getSuccess())
            EndPoint_Configurations.UNIVERSAL_FETCH_ALL_DATA_END_POINT = universalFetchAllDataEndPointResult.getData();
        
        if (universalPlaceDataEndPointResult.getSuccess())
            EndPoint_Configurations.UNIVERSAL_PLACE_DATA_END_POINT = universalPlaceDataEndPointResult.getData();
        if (universalReplaceDataByIdEndPointResult.getSuccess())
            EndPoint_Configurations.UNIVERSAL_REPLACE_DATA_BY_ID_END_POINT = universalReplaceDataByIdEndPointResult.getData();

        if (universalRemoveDataByIdEndPointResult.getSuccess())
            EndPoint_Configurations.UNIVERSAL_REMOVE_DATA_BY_ID_END_POINT = universalRemoveDataByIdEndPointResult.getData();

    }

    private static void validate() {
        boolean result = true;
        // root
        if (EndPoint_Configurations.INFRASTRUCTURE_ROOT_END_POINT == null)
            result = false;
        
        // configs
        if (EndPoint_Configurations.CONFIGS_ROOT_END_POINT == null)
            result = false;
        
        if (EndPoint_Configurations.FETCH_OWNED_CONFIG_BY_ID_END_POINT == null)
            result = false;
        if (EndPoint_Configurations.FETCH_OWNED_CONFIGS_LIST_END_POINT == null)
            result = false;
        // servie reports
        if (EndPoint_Configurations.SERVICE_REPORTS_ROOT_END_POINT == null)
            result = false;
        if (EndPoint_Configurations.SERVICE_REPORTS_FETCH_OWNED_BY_ID_END_POINT == null)
            result = false;
        if (EndPoint_Configurations.SERVICE_REPORTS_REPLACE_OWNED_CONTENT_BY_ID_END_POINT == null)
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
        if (EndPoint_Configurations.UNIVERSAL_FETCH_DATA_BY_ID_END_POINT == null)
            result = false;
        if (EndPoint_Configurations.UNIVERSAL_FETCH_ALL_DATA_END_POINT == null)
            result = false;
        
        if (EndPoint_Configurations.UNIVERSAL_PLACE_DATA_END_POINT == null)
            result = false;
        if (EndPoint_Configurations.UNIVERSAL_REPLACE_DATA_BY_ID_END_POINT == null)
            result = false;
        
        if (EndPoint_Configurations.UNIVERSAL_REMOVE_DATA_BY_ID_END_POINT == null)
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
