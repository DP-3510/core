package core.tools.http_requests;
// java
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpResponse.BodyHandlers;

import com.fasterxml.jackson.databind.node.ObjectNode;

// spring
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.clients.CustomClient;
import core.clients.TrustEveryOneClient;
import core.configs.EndPoint_Configurations;
import core.configs.Infrastructure_Configurations;
import core.configs.Main_Configurations;
import core.secrets.Infrastructure_Secrets;

public class InfrastructureServerHttpRequests_Tool {
    
    private static HttpClient client;

    public InfrastructureServerHttpRequests_Tool() {
        if (CustomClient.getWAS_BUILD()) client = CustomClient.getCUSTOM_HTTP_CLIENT();
        else client = TrustEveryOneClient.getTRUST_EVERY_ONE_HTTP_CLIENT();
    }

    private ProcessingResult<Boolean> checkBeforeProcessing() {
        
        if (!Infrastructure_Configurations.WERE_LOADED || !EndPoint_Configurations.WERE_LOADED)
            return ProcessingResult.error(LogStatus.WARNING, "Can`t make http requests to infrastructure server, cause " +
            "infrastructure or EndPoint configurations weren`t load yet.");

        if (!Infrastructure_Configurations.IS_CONNECTED_TO_INFRASTRUCTURE)
            return ProcessingResult.error(LogStatus.WARNING, "Can`t make http requests to infrastructure server, cause " + 
            "this application is not signed as connected to infrastructure.");

        if (Infrastructure_Configurations.INFRASTRUCTURE_SERVER_ADDR == null)
            return ProcessingResult.error(LogStatus.WARNING, "Can`t make http requests to infrastructure server, cause " +
            "infrastructure server addr is not set.");

        if (!Infrastructure_Secrets.getARE_SET())
            return ProcessingResult.error(LogStatus.WARNING, "Can`t make http requests to infrastructure server, cause" +
            "infrastructure secrets weren`t load yet.");

        return ProcessingResult.success(true);
    }

    public ProcessingResult<HttpResponse<String>> fetchOwnConfigById() {
        ProcessingResult<Boolean> checkBeforeProcessingResult = checkBeforeProcessing();
        if (!checkBeforeProcessingResult.getData())
            return ProcessingResult.error(checkBeforeProcessingResult.getLogStatus(), checkBeforeProcessingResult.getLog());

        if (!Infrastructure_Configurations.HAS_REMOTE_CONFIG || Infrastructure_Configurations.REMOTE_CONFIG_NAME == null)
            return ProcessingResult.error(LogStatus.WARNING, "Can`t fetch remote service config, cause this application doesn`t have it");


        String currentUri = Infrastructure_Configurations.INFRASTRUCTURE_SERVER_ADDR +
        EndPoint_Configurations.INFRASTRUCTURE_ROOT_END_POINT +
        EndPoint_Configurations.CONFIGS_ROOT_END_POINT +
        EndPoint_Configurations.FETCH_OWNED_CONFIG_BY_ID_END_POINT;

        try {
            HttpRequest request = HttpRequest.newBuilder()
                .uri(new URI(currentUri + "?id=" + Infrastructure_Configurations.REMOTE_CONFIG_NAME))
                .header("Request-Maker-Id", Main_Configurations.APP_NAME)
                .header("Auth-Clear-Key", new String(Infrastructure_Secrets.getAPP_AUTH_CLEAR_KEY()))
                .GET()
            .build();

            HttpResponse<String> response = client.send(request, BodyHandlers.ofString());            
        
            if (response.statusCode() != 200)
                return ProcessingResult.error(LogStatus.ERROR, "Failed make request to infrastructure server, status code [" + response.statusCode() + "].");
        
            return ProcessingResult.success(LogStatus.INFO, "Successfully made request to infrastructure server.", response);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching remote service config by id", e);
        }
    }

    public ProcessingResult<HttpResponse<String>> fetchOwnServiceReportById() {
        ProcessingResult<Boolean> checkBeforeProcessingResult = checkBeforeProcessing();
        if (!checkBeforeProcessingResult.getData())
            return ProcessingResult.error(checkBeforeProcessingResult.getLogStatus(), checkBeforeProcessingResult.getLog());

        if (!Infrastructure_Configurations.HAS_REMOTE_SERVICE_REPORT || Infrastructure_Configurations.REMOTE_SERVICE_REPORT_NAME == null)
            return ProcessingResult.error(LogStatus.WARNING, "Can`t fetch remote service report, cause this application doesn`t have it");

        String currentUri = Infrastructure_Configurations.INFRASTRUCTURE_SERVER_ADDR +
        EndPoint_Configurations.INFRASTRUCTURE_ROOT_END_POINT +
        EndPoint_Configurations.CONFIGS_ROOT_END_POINT +
        EndPoint_Configurations.SERVICE_REPORTS_FETCH_OWNED_BY_ID_END_POINT;

        try {
            HttpRequest request = HttpRequest.newBuilder()
                .uri(new URI(currentUri + "?id=" + Infrastructure_Configurations.REMOTE_SERVICE_REPORT_NAME))
                .header("Request-Maker-Id", Main_Configurations.APP_NAME)
                .header("Auth-Clear-Key", new String(Infrastructure_Secrets.getAPP_AUTH_CLEAR_KEY()))
                .GET()
            .build();

            HttpResponse<String> response = client.send(request, BodyHandlers.ofString());            
            
            if (response.statusCode() != 200)
                return ProcessingResult.error(LogStatus.ERROR, "Failed make request to infrastructure server, status code [" + response.statusCode() + "].");
        
            return ProcessingResult.success(LogStatus.INFO, "Successfully made request to infrastructure server.", response);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching remote service report by id", e);
        }
    }

    public ProcessingResult<HttpResponse<String>> replaceOwnServiceReportContentById(ObjectNode content) {
        ProcessingResult<Boolean> checkBeforeProcessingResult = checkBeforeProcessing();
        if (!checkBeforeProcessingResult.getData())
            return ProcessingResult.error(checkBeforeProcessingResult.getLogStatus(), checkBeforeProcessingResult.getLog());

        if (!Infrastructure_Configurations.HAS_REMOTE_SERVICE_REPORT || Infrastructure_Configurations.REMOTE_SERVICE_REPORT_NAME == null)
            return ProcessingResult.error(LogStatus.WARNING, "Can`t replace remote service report, cause this application doesn`t have it");

        String currentUri = Infrastructure_Configurations.INFRASTRUCTURE_SERVER_ADDR +
        EndPoint_Configurations.INFRASTRUCTURE_ROOT_END_POINT +
        EndPoint_Configurations.CONFIGS_ROOT_END_POINT +
        EndPoint_Configurations.SERVICE_REPORTS_REPLACE_OWNED_CONTENT_BY_ID_END_POINT;

        try {
            HttpRequest request = HttpRequest.newBuilder()
                .uri(new URI(currentUri + "?id=" + Infrastructure_Configurations.REMOTE_SERVICE_REPORT_NAME))
                .header("Request-Maker-Id", Main_Configurations.APP_NAME)
                .header("Auth-Clear-Key", new String(Infrastructure_Secrets.getAPP_AUTH_CLEAR_KEY()))
                .PUT(HttpRequest.BodyPublishers.ofString(content.toString()))
            .build();

            HttpResponse<String> response = client.send(request, BodyHandlers.ofString());            
            
            if (response.statusCode() != 200)
                return ProcessingResult.error(LogStatus.ERROR, "Failed make request to infrastructure server, status code [" + response.statusCode() + "].");
        
            return ProcessingResult.success(LogStatus.INFO, "Successfully made request to infrastructure server.", response);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while replacing remote service report by id", e);
        }
    }

    public ProcessingResult<HttpResponse<String>> checkExistanceOfAnyDataById(String id, String dataBaseName, String collectionName) {
        ProcessingResult<Boolean> checkBeforeProcessingResult = checkBeforeProcessing();
        if (!checkBeforeProcessingResult.getData())
            return ProcessingResult.error(checkBeforeProcessingResult.getLogStatus(), checkBeforeProcessingResult.getLog());

        if (id == null)
            return ProcessingResult.error(LogStatus.WARNING, "Variable [id] is null.");
        if (dataBaseName == null)
            return ProcessingResult.error(LogStatus.WARNING, "Varable [dataBaseName] is null.");
        if (collectionName == null)
            return ProcessingResult.error(LogStatus.WARNING, "Varaible [collectionName] is null.");

        String currentUri = Infrastructure_Configurations.INFRASTRUCTURE_SERVER_ADDR +
        EndPoint_Configurations.INFRASTRUCTURE_ROOT_END_POINT +
        EndPoint_Configurations.UNIVERSAL_ROOT_END_POINT +
        EndPoint_Configurations.UNIVERSAL_EXIST_DATA_BY_ID_END_POINT +
        "?id=" + id +
        "&dataBaseName=" + dataBaseName +
        "&collectionName=" + collectionName;

        try {
            HttpRequest request = HttpRequest.newBuilder()
                .uri(new URI(currentUri))
                .header("Request-Maker-Id", Main_Configurations.APP_NAME)
                .header("Auth-Clear-Key", new String(Infrastructure_Secrets.getAPP_AUTH_CLEAR_KEY()))
                .GET()
            .build();

            HttpResponse<String> response = client.send(request, BodyHandlers.ofString());            
            
            if (response.statusCode() != 200)
                return ProcessingResult.error(LogStatus.ERROR, "Failed make request to infrastructure server, status code [" + response.statusCode() + "].");
        
            return ProcessingResult.success(LogStatus.INFO, "Successfully made request to infrastructure server.", response);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking data existance by id", e);
        }            
    }

    public ProcessingResult<HttpResponse<String>> fetchAnyDataById(String id, String dataBaseName, String collectionName) {
        ProcessingResult<Boolean> checkBeforeProcessingResult = checkBeforeProcessing();
        if (!checkBeforeProcessingResult.getData())
            return ProcessingResult.error(checkBeforeProcessingResult.getLogStatus(), checkBeforeProcessingResult.getLog());

        if (id == null)
            return ProcessingResult.error(LogStatus.WARNING, "Variable [id] is null.");
        if (dataBaseName == null)
            return ProcessingResult.error(LogStatus.WARNING, "Varable [dataBaseName] is null.");
        if (collectionName == null)
            return ProcessingResult.error(LogStatus.WARNING, "Varaible [collectionName] is null.");

        String currentUri = Infrastructure_Configurations.INFRASTRUCTURE_SERVER_ADDR +
        EndPoint_Configurations.INFRASTRUCTURE_ROOT_END_POINT +
        EndPoint_Configurations.UNIVERSAL_ROOT_END_POINT +
        EndPoint_Configurations.UNIVERSAL_FETCH_DATA_BY_ID_END_POINT +
        "?id=" + id +
        "&dataBaseName=" + dataBaseName +
        "&collectionName=" + collectionName;

        try {
            HttpRequest request = HttpRequest.newBuilder()
                .uri(new URI(currentUri))
                .header("Request-Maker-Id", Main_Configurations.APP_NAME)
                .header("Auth-Clear-Key", new String(Infrastructure_Secrets.getAPP_AUTH_CLEAR_KEY()))
                .GET()
            .build();

            HttpResponse<String> response = client.send(request, BodyHandlers.ofString());            
            
            if (response.statusCode() != 200)
                return ProcessingResult.error(LogStatus.ERROR, "Failed make request to infrastructure server, status code [" + response.statusCode() + "].");
        
            return ProcessingResult.success(LogStatus.INFO, "Successfully made request to infrastructure server.", response);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching data by id", e);
        }            
    }

    public ProcessingResult<HttpResponse<String>> placeAnyData(ObjectNode body, String dataBaseName, String collectionName) {
        ProcessingResult<Boolean> checkBeforeProcessingResult = checkBeforeProcessing();
        if (!checkBeforeProcessingResult.getData())
            return ProcessingResult.error(checkBeforeProcessingResult.getLogStatus(), checkBeforeProcessingResult.getLog());

        if (body == null)
            return ProcessingResult.error(LogStatus.WARNING, "Variable [body] is null.");
        if (dataBaseName == null)
            return ProcessingResult.error(LogStatus.WARNING, "Varable [dataBaseName] is null.");
        if (collectionName == null)
            return ProcessingResult.error(LogStatus.WARNING, "Varaible [collectionName] is null.");

        String currentUri = Infrastructure_Configurations.INFRASTRUCTURE_SERVER_ADDR +
        EndPoint_Configurations.INFRASTRUCTURE_ROOT_END_POINT +
        EndPoint_Configurations.UNIVERSAL_ROOT_END_POINT +
        EndPoint_Configurations.UNIVERSAL_PLACE_DATA_END_POINT +
        "?dataBaseName=" + dataBaseName +
        "&collectionName=" + collectionName;

        try {
            HttpRequest request = HttpRequest.newBuilder()
                .uri(new URI(currentUri))
                .header("Request-Maker-Id", Main_Configurations.APP_NAME)
                .header("Auth-Clear-Key", new String(Infrastructure_Secrets.getAPP_AUTH_CLEAR_KEY()))
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
            .build();

            HttpResponse<String> response = client.send(request, BodyHandlers.ofString());            
            
            if (response.statusCode() != 200)
                return ProcessingResult.error(LogStatus.ERROR, "Failed make request to infrastructure server, status code [" + response.statusCode() + "].");
        
            return ProcessingResult.success(LogStatus.INFO, "Successfully made request to infrastructure server.", response);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while placing data by id", e);
        }    
    }

    public ProcessingResult<HttpResponse<String>> replaceAnyDataById(ObjectNode body, String dataBaseName, String collectionName) {
        ProcessingResult<Boolean> checkBeforeProcessingResult = checkBeforeProcessing();
        if (!checkBeforeProcessingResult.getData())
            return ProcessingResult.error(checkBeforeProcessingResult.getLogStatus(), checkBeforeProcessingResult.getLog());

        if (body == null)
            return ProcessingResult.error(LogStatus.WARNING, "Variable [body] is null.");
        if (dataBaseName == null)
            return ProcessingResult.error(LogStatus.WARNING, "Varable [dataBaseName] is null.");
        if (collectionName == null)
            return ProcessingResult.error(LogStatus.WARNING, "Varaible [collectionName] is null.");

        String currentUri = Infrastructure_Configurations.INFRASTRUCTURE_SERVER_ADDR +
        EndPoint_Configurations.INFRASTRUCTURE_ROOT_END_POINT +
        EndPoint_Configurations.UNIVERSAL_ROOT_END_POINT +
        EndPoint_Configurations.UNIVERSAL_REPLACE_DATA_BY_ID_END_POINT +
        "?dataBaseName=" + dataBaseName +
        "&collectionName=" + collectionName;

        try {
            HttpRequest request = HttpRequest.newBuilder()
                .uri(new URI(currentUri))
                .header("Request-Maker-Id", Main_Configurations.APP_NAME)
                .header("Auth-Clear-Key", new String(Infrastructure_Secrets.getAPP_AUTH_CLEAR_KEY()))
                .PUT(HttpRequest.BodyPublishers.ofString(body.toString()))
            .build();

            HttpResponse<String> response = client.send(request, BodyHandlers.ofString());            
            
            if (response.statusCode() != 200)
                return ProcessingResult.error(LogStatus.ERROR, "Failed make request to infrastructure server, status code [" + response.statusCode() + "].");
        
            return ProcessingResult.success(LogStatus.INFO, "Successfully made request to infrastructure server.", response);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while replacing data by id", e);
        }    
    }

    public ProcessingResult<HttpResponse<String>> removeAnyDataById(String id, String dataBaseName, String collectionName) {
        ProcessingResult<Boolean> checkBeforeProcessingResult = checkBeforeProcessing();
        if (!checkBeforeProcessingResult.getData())
            return ProcessingResult.error(checkBeforeProcessingResult.getLogStatus(), checkBeforeProcessingResult.getLog());

        if (id == null)
            return ProcessingResult.error(LogStatus.WARNING, "Variable [id] is null.");
        if (dataBaseName == null)
            return ProcessingResult.error(LogStatus.WARNING, "Varable [dataBaseName] is null.");
        if (collectionName == null)
            return ProcessingResult.error(LogStatus.WARNING, "Varaible [collectionName] is null.");

        String currentUri = Infrastructure_Configurations.INFRASTRUCTURE_SERVER_ADDR +
        EndPoint_Configurations.INFRASTRUCTURE_ROOT_END_POINT +
        EndPoint_Configurations.UNIVERSAL_ROOT_END_POINT +
        EndPoint_Configurations.UNIVERSAL_REMOVE_DATA_BY_ID_END_POINT +
        "?id=" + id +
        "&dataBaseName=" + dataBaseName +
        "&collectionName=" + collectionName;

        try {
            HttpRequest request = HttpRequest.newBuilder()
                .uri(new URI(currentUri))
                .header("Request-Maker-Id", Main_Configurations.APP_NAME)
                .header("Auth-Clear-Key", new String(Infrastructure_Secrets.getAPP_AUTH_CLEAR_KEY()))
                .DELETE()
            .build();

            HttpResponse<String> response = client.send(request, BodyHandlers.ofString());            
            
            if (response.statusCode() != 200)
                return ProcessingResult.error(LogStatus.ERROR, "Failed make request to infrastructure server, status code [" + response.statusCode() + "].");
        
            return ProcessingResult.success(LogStatus.INFO, "Successfully made request to infrastructure server.", response);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while removing data by id", e);
        }    
    }
}
