package core.tools.adapters;
// java
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
// mvn
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.tools.other.HttpRequestSender;
import core.configs.VaultConfigurations;
import core.main.ModuleManager;
import core.secrets.SecretManager;


public class VaultServerAddapter {

    public ProcessingResult<JsonNode> fetchSecrets(
        HttpClient client,
        SecretManager secretManager,
        String fullPathKey,
        String tokenKey
    ) {

        VaultConfigurations vaultConfigurations = ModuleManager.getVaultConfigurations();
        ObjectMapper objectMapper = ModuleManager.getObjectMapper();

        if (client == null)
            return ProcessingResult.error(LogStatus.ERROR,
                    "Can`t fetch vault secrets, [httpClient] is null.");

        if (objectMapper == null)
            return ProcessingResult.error(LogStatus.ERROR,
                    "Can`t fetch vault secret, [objectMapper] is null.");

        if (vaultConfigurations == null)
            return ProcessingResult.error(LogStatus.SECURITY,
                    "Can`t fetch vault secret, [VAULT_CONFIGURATIONS] module is null.");

        if (!vaultConfigurations.VAULT_USE)
            return ProcessingResult.error(LogStatus.SECURITY,
                    "Current [VAULT_CONFIGURATIONS] module doesn`t support vault interaction.");

        if (secretManager == null)
            return ProcessingResult.error(LogStatus.SECURITY,
                    "Can`t fetch vault secret, [vaultSecretManager] is null.");
        
        try {            
            String currentUri =
            vaultConfigurations.VAULT_ADDR + "/v1/" + new String(secretManager.get(fullPathKey));

            HttpRequestSender requestsSender = new HttpRequestSender(client);

            HttpRequest request = HttpRequest.newBuilder()
                .uri(new URI(currentUri))
                .header("X-Vault-Token", new String(secretManager.get(tokenKey)))
                .GET()
            .build();
            
            ProcessingResult<HttpResponse<String>> responseResult = requestsSender.trySend(request);
            if (!responseResult.getSuccess())
                return ProcessingResult.error(LogStatus.SECURITY, "Failed send request to vault.");

            
            if (responseResult.getData().statusCode() != 200) {
                return ProcessingResult.error(LogStatus.SECURITY, "Failed send request to vault, status code [" + responseResult.getData().statusCode() + "].");
            }
            
            JsonNode dataNode = objectMapper.readTree(responseResult.getData().body()).at("/data/data");
            return ProcessingResult.success(LogStatus.MESSAGE, "Secrets were fetched successfully.", dataNode);

        } catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while sending request to vault ", e);
        }        
    }
}