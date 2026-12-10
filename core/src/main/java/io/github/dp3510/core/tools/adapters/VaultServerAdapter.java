package io.github.dp3510.core.tools.adapters;
// java
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Arrays;
// mvn
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.other.HttpRequestSender;
import io.github.dp3510.core.configs.VaultConfigurations;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.secrets.SecretManager;


public class VaultServerAdapter {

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
                    "Cannot fetch Vault secrets because [httpClient] is null.");

        if (objectMapper == null)
            return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot fetch Vault secrets because [objectMapper] is null.");

        if (vaultConfigurations == null)
            return ProcessingResult.error(LogStatus.SECURITY,
                    "Cannot fetch Vault secrets because the [VAULT_CONFIGURATIONS] module is null.");

        if (!vaultConfigurations.VAULT_USE)
            return ProcessingResult.error(LogStatus.SECURITY,
                    "The current [VAULT_CONFIGURATIONS] module does not support Vault interaction.");

        if (secretManager == null)
            return ProcessingResult.error(LogStatus.SECURITY,
                    "Cannot fetch Vault secrets because [vaultSecretManager] is null.");

        char[] secretPath = null;
        char[] secretToken = null;

        try {
            secretPath = secretManager.get(fullPathKey);
            secretToken = secretManager.get(tokenKey);

            if (secretPath == null || secretPath.length == 0)
                return ProcessingResult.error(LogStatus.SECURITY, "Cannot fetch Vault secrets because the secret path is missing.");

            if (secretToken == null || secretToken.length == 0)
                return ProcessingResult.error(LogStatus.SECURITY, "Cannot fetch Vault secrets because the secret token is missing.");

            String currentUri =
            vaultConfigurations.VAULT_ADDR + "/v1/" + new String(secretPath);

            HttpRequestSender requestsSender = new HttpRequestSender(client);

            HttpRequest request = HttpRequest.newBuilder()
                .uri(new URI(currentUri))
                .header("X-Vault-Token", new String(secretToken))
                .GET()
            .build();

            ProcessingResult<HttpResponse<String>> responseResult = requestsSender.trySend(request, HttpResponse.BodyHandlers.ofString());
            if (!responseResult.getSuccess())
                return ProcessingResult.error(LogStatus.SECURITY, "The request to Vault could not be sent.");


            if (responseResult.getData().statusCode() != 200) {
                return ProcessingResult.error(LogStatus.SECURITY, "The Vault request failed with status code [" + responseResult.getData().statusCode() + "].");
            }

            JsonNode dataNode = objectMapper.readTree(responseResult.getData().body()).at("/data/data");
            return ProcessingResult.success(LogStatus.MESSAGE, "Secrets were fetched successfully.", dataNode);

        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while sending the request to Vault.", e);
        }
        finally {
            if (secretPath != null)
                Arrays.fill(secretPath, '\0');
            if (secretToken != null)
                Arrays.fill(secretToken, '\0');
        }
    }
}
