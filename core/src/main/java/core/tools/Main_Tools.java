package core.tools;
// java
import java.util.Scanner;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
// spring
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
// own
import core.clients.*;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class Main_Tools {
    public static ObjectMapper OBJECT_MAPPER;
    public static Scanner SCANNER;
    
    public static void tryTobuildBasicTools() {
        try {
            OBJECT_MAPPER = new ObjectMapper();
            SCANNER = new Scanner(System.in);

            ProcessingResult.success(LogStatus.INFO, "Basic tools were build successfully.");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building basic tools, ", e);
        }
    }

    public static void tryToBuildHttpClients() {
        try {
            CustomClient.tryToBuild();
            DefaultClient.tryToBuild();
            TrustEveryOneClient.tryToBuild();

            ProcessingResult.success(LogStatus.INFO, "Http clients were build successfully.");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while http clients, ", e);
        }
    }

    public static ProcessingResult<JsonNode> makeHttpRequest(HttpClient httpClient, String fullUri, HttpHeaders headers, String requestType, String body) {
        ProcessingResult result;
        try {
            if (httpClient == null) {
                result = ProcessingResult.error(LogStatus.ERROR, "Can`t build http request, cause variable [httpClient] is null.");
                return result;
            }
            if (fullUri == null || fullUri.isEmpty()) {
                result = ProcessingResult.error(LogStatus.ERROR, "Can`t build http request, cause variable [fullUri] is null or empty");
                return result;
            }
            if (requestType == null || (!requestType.equals("GET") && !requestType.equals("POST") && !requestType.equals("PUT") && !requestType.equals("DELETE"))) {
                result = ProcessingResult.error(LogStatus.ERROR, "Can`t build http request, cause variable [requestType] doesn`t have a valid value.");
                return result;
            }
            if (headers == null) {
                result = ProcessingResult.error(LogStatus.ERROR, "Can`t build http request, cause variable [headers] is null.");
                return result;
            }
            if ((requestType.equals("POST") || requestType.equals("PUT")) && body == null) {
                result = ProcessingResult.error(LogStatus.ERROR, "Can`t build http request, cause variable [body] is null.");
                return result;
            }

            HttpRequest.BodyPublisher bodyPublisher = BodyPublishers.noBody();
            if ((requestType.equals("POST") || requestType.equals("PUT")) && body != null) {
                bodyPublisher = BodyPublishers.ofString(body);
            }

            HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
            .uri(new URI(fullUri))
            .method(requestType, bodyPublisher);
            

            Map<String, List<String>> headerMap = headers.map();
            List<String> keys = new ArrayList<>(headerMap.keySet());
            
            for (int j = 0; j < keys.size(); j++) {
                List<String> values = headerMap.get(keys.get(j));
                for (int k = 0; k < values.size(); k++) {
                    requestBuilder.header(keys.get(j), values.get(k));
                }
            }

            HttpResponse<String> response = httpClient.send(requestBuilder.build(), BodyHandlers.ofString());

            if (response == null || response.statusCode() != 200) {
                result = ProcessingResult.error(LogStatus.ERROR, "Response from [" + fullUri + "], is null or not 200 status code.");
                return result;
            }
            
            JsonNode responseBody = OBJECT_MAPPER.readTree(response.body());

            if (responseBody == null || responseBody.isNull() || responseBody.isMissingNode()) {
                result = ProcessingResult.error(LogStatus.INFO, "Response body from [" + fullUri + "] is null or has missing node.");
                return result;
            }

            result = ProcessingResult.success(LogStatus.INFO, "Request was successfully send and response was successfully retrived.", responseBody);
            return result;
        }
        catch (Exception e) {
            result = ProcessingResult.error(LogStatus.EXCEPTION, 
                "Failed make http request to [" + fullUri + "].", e);
            return result;
        }
    }
}
