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
import core.tools.Main_Tools;
import core.configs.Network_Configurations;
import core.configs.Vault_Configurations;
import core.secrets.Vault_Secrets;
import core.secrets.Network_Secrets;
import core.clients.*;
import core.tools.*;

public class NetworkSecrets_Loader {
    private static HttpResponse<String> response;
    private static JsonNode dataNode;

    private static void httpRequest(HttpClient httpClient) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(Vault_Configurations.VAULT_ADDR + "/v1/" + new String(Vault_Secrets.getNTW_VAULT_SECRET_PATH())))
                .header("X-Vault-Token", new String(Vault_Secrets.getNTW_VAULT_SECRET_TOKEN()))
                .GET()
            .build();

            Vault_Secrets.clearNTW_VAULT_SECRETS();
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,"Failed send an http request to Vault", e);
        }
    }

    private static void readResponse() {
        try {
            if (response == null) {
                ProcessingResult.error(LogStatus.ERROR,"Failed retrive data from Vault.");
                return;
            }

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
        Network_Secrets.setKEY_STORE_PWD(Parse_Tools.toCharArray("KEY_STORE_PWD", requireText(dataNode, "KEY_STORE_PWD")).getData());
        Network_Secrets.setTRUST_STORE_PWD(Parse_Tools.toCharArray("TRUST_STORE_PWD", requireText(dataNode, "TRUST_STORE_PWD")).getData());
    }

    private static void validate() {
        if (Network_Secrets.getARE_SET()) {
            ProcessingResult.success(LogStatus.INFO, "Network secrets were successfully set.");
        }
        else ProcessingResult.error(LogStatus.ERROR, "Failed set network secrets.");
    }

    public static void processing() {
        try {
            if (Vault_Configurations.WERE_LOADED && Vault_Configurations.VAULT_USE) {
                if (Network_Configurations.WERE_LOADED && Network_Configurations.SSL_ENABLED) {
                    httpRequest(TrustEveryOneClient.getTRUST_EVERY_ONE_HTTP_CLIENT());
                    readResponse();
                    setSecrets();
                    validate();
                    Main_Tools.tryToBuildHttpClients();
                }
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading network secrets.");
        }
    }    
}