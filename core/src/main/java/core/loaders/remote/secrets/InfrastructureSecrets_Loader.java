package core.loaders.remote.secrets;
// java
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.URI;
// spring
import com.fasterxml.jackson.databind.JsonNode;
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.configs.Infrastructure_Configurations;
import core.configs.Vault_Configurations;
import core.secrets.Vault_Secrets;
import core.secrets.Infrastructure_Secrets;
import core.secrets.Network_Secrets;
import core.clients.*;
import core.tools.*;

public class InfrastructureSecrets_Loader {
    private static HttpResponse<String> response;
    private static JsonNode dataNode;

    private static HttpClient setClient() {
        if (Network_Secrets.getARE_SET() && CustomClient.getWAS_BUILD()) return CustomClient.getCUSTOM_HTTP_CLIENT();
        else return TrustEveryOneClient.getTRUST_EVERY_ONE_HTTP_CLIENT();
    }

    private static void httpRequest(HttpClient httpClient) {            
        try {
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(Vault_Configurations.VAULT_ADDR + "/v1/" + new String(Vault_Secrets.getINFR_VAULT_SECRET_PATH())))
                .header("X-Vault-Token", new String(Vault_Secrets.getINFR_VAULT_SECRET_TOKEN()))
                .GET()
            .build();

            Vault_Secrets.clearINFR_VAULT_SECRETS();
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,"Failed send an http request to Vault", e);
        }
    }

    private static void readResponse() {
        try {
            if (response.statusCode() != 200) {
                ProcessingResult.error(LogStatus.ERROR,"Failed retrive data from Vault.");
                return;
            }

            JsonNode root = Main_Tools.OBJECT_MAPPER.readTree(response.body());
            dataNode = root.at("/data/data");

            if (dataNode.isMissingNode()) {
                ProcessingResult.error(LogStatus.ERROR,"Vault response doesn't contain the [/data/data] node.");
                return;
            }
        } catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,"Failed read response from Vault", e);
        }
    }

    private static String requireText(JsonNode node, String key) {
        JsonNode value = node.get(key);
        if (value == null || value.isNull()) {
            ProcessingResult.error(LogStatus.ERROR,"Missing secret [" + key + "] in Vault response.");
            return "";
        }
        return value.asText();
    }

    private static void setSecrets() {
        Infrastructure_Secrets.setAPP_AUTH_CLEAR_KEY(Parse_Tools.toCharArray("APP_AUTH_CLEAR_KEY", requireText(dataNode, "APP_AUTH_CLEAR_KEY")).getData());
        Infrastructure_Secrets.setAPP_ACCESS_TOKEN(Parse_Tools.toCharArray("APP_ACCESS_TOKEN", requireText(dataNode, "APP_ACCESS_TOKEN")).getData());
    }

    private static void validate() {
        if (Infrastructure_Secrets.getARE_SET()) {
            ProcessingResult.success(LogStatus.INFO, "Infrastructure secrets were successfully set.");
        }
        else ProcessingResult.error(LogStatus.ERROR, "Failed set infrastructure secrets.");
    }

    public static void processing() {
        try {
            if (Vault_Configurations.WERE_LOADED && Vault_Configurations.VAULT_USE) {
                if (Infrastructure_Configurations.WERE_LOADED && 
                    Infrastructure_Configurations.IS_CONNECTED_TO_INFRASTRUCTURE != null && Infrastructure_Configurations.IS_CONNECTED_TO_INFRASTRUCTURE &&
                    Infrastructure_Configurations.REQUIRES_CREDENTIALS != null && Infrastructure_Configurations.REQUIRES_CREDENTIALS
                ) {
                    httpRequest(setClient());
                    readResponse();
                    setSecrets();
                    validate();
                }
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading infrastructure secrets.");
        }
    }    
}