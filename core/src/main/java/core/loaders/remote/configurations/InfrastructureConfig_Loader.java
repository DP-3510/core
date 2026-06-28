package core.loaders.remote.configurations;
import java.net.http.HttpClient;
// java
import java.net.http.HttpHeaders;
import java.util.HashMap;
import java.util.List;
import java.util.ArrayList;
// spring
import com.fasterxml.jackson.databind.JsonNode;
// own
import core.tools.Main_Tool;
import core.tools.debugging.ProcessingResult;
import core.configs.Infrastructure_Configurations;
import core.configs.Main_Configurations;
import core.secrets.Infrastructure_Secrets;
import core.configs.Clients_Configurations;
import core.configs.EndPoint_Configurations;
import core.clients.CustomClient;
import core.clients.TrustEveryOneClient;

public class InfrastructureConfig_Loader {
    
    private static JsonNode makeRequest() {
        if (Infrastructure_Secrets.getARE_SET()) {
            // http client
            HttpClient httpClient = null;
            if (CustomClient.getWAS_BUILD())
                httpClient = CustomClient.getCUSTOM_HTTP_CLIENT();
            else httpClient = TrustEveryOneClient.getTRUST_EVERY_ONE_HTTP_CLIENT();

            // full uri
            String fullUri = Infrastructure_Configurations.INFRASTRUCTURE_SERVER_ADDR + 
            EndPoint_Configurations.INFRASTRUCTURE_ROOT_END_POINT +
            EndPoint_Configurations.CONFIGS_ROOT_END_POINT +
            EndPoint_Configurations.FETCH_OWNED_CONFIG_BY_ID_END_POINT +
            "?id=" + Infrastructure_Configurations.REMOTE_CONFIG_NAME;

            // headers build
            HashMap<String, List<String>> headersMap = new HashMap<>();
            List<String> requestMakerList = new ArrayList<>();
            List<String> authClearKeyList = new ArrayList<>();

            String requestMakerKey = "Request-Maker-Id";
            requestMakerList.add(Main_Configurations.APP_NAME);

            String authClearKeyKey = "Auth-Clear-Key";
            authClearKeyList.add(new String(Infrastructure_Secrets.getAPP_AUTH_CLEAR_KEY()));
            
            headersMap.put(requestMakerKey, requestMakerList);
            headersMap.put(authClearKeyKey, authClearKeyList);
            
            HttpHeaders httpHeaders = HttpHeaders.of(headersMap, (name, value) -> true);
            
            // usage of universal http request function
            ProcessingResult<JsonNode> requestResult = 
            Main_Tool.makeHttpRequest(httpClient, fullUri, httpHeaders ,"GET", null);
                        
            return requestResult.getData();
        }
        return null;
    }

    public static JsonNode processing() {
        if (Infrastructure_Configurations.WERE_LOADED && Infrastructure_Configurations.IS_CONNECTED_TO_INFRASTRUCTURE &&
            Clients_Configurations.WERE_LOADED && EndPoint_Configurations.WERE_LOADED &&
            Infrastructure_Configurations.HAS_REMOTE_CONFIG != null && Infrastructure_Configurations.HAS_REMOTE_CONFIG            
        ) {
            return makeRequest();            
        }
        return null;
    }
}