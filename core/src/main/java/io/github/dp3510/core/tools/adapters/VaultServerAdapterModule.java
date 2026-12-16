package io.github.dp3510.core.tools.adapters;
// java
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Arrays;
// mvn
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
// own
import io.github.dp3510.core.interfaces.network.LxNetworkClientInt;
import io.github.dp3510.core.interfaces.environment.LxRemoteSecretsSourceInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.network.NetworkRequestSenderModule;
import io.github.dp3510.core.modules.VaultModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;


public class VaultServerAdapterModule implements LxRemoteSecretsSourceInt {

    @Override
    public ProcessingResult<JsonNode> fetchSecrets(
        HttpClient client,
        LxSecretStoreInt secretManager,
        String fullPathKey,
        String tokenKey
    ) {

        VaultModule vaultModule = ModuleManager.getVaultModule();
        ObjectMapper objectMapper = ModuleManager.getObjectMapper();

        if (client == null)
            return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot fetch Vault secrets because [httpClient] is null.");

        if (objectMapper == null)
            return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot fetch Vault secrets because [objectMapper] is null.");

        if (vaultModule == null)
            return ProcessingResult.error(LogStatus.SECURITY,
                    "Cannot fetch Vault secrets because the [VAULT_MODULE] module is null.");

        if (!vaultModule.VAULT_USE)
            return ProcessingResult.error(LogStatus.SECURITY,
                    "The current [VAULT_MODULE] module does not support Vault interaction.");

        if (secretManager == null)
            return ProcessingResult.error(LogStatus.SECURITY,
                    "Cannot fetch Vault secrets because [vaultSecretManager] is null.");

        char[] secretPath = null;
        char[] secretToken = null;

        try {
            // each local is assigned right after its own get() returns so the
            // finally-block wipe sees partial state: a throwable from the second
            // get() still leaves the first secret's char[] covered by Arrays.fill
            ProcessingResult<char[]> secretPathResult = secretManager.get(fullPathKey);
            secretPath = secretPathResult.getSuccess() ? secretPathResult.getData() : null;

            ProcessingResult<char[]> secretTokenResult = secretManager.get(tokenKey);
            secretToken = secretTokenResult.getSuccess() ? secretTokenResult.getData() : null;

            if (secretPath == null || secretPath.length == 0)
                return ProcessingResult.error(LogStatus.SECURITY, "Cannot fetch Vault secrets because the secret path is missing.");

            if (secretToken == null || secretToken.length == 0)
                return ProcessingResult.error(LogStatus.SECURITY, "Cannot fetch Vault secrets because the secret token is missing.");

            String currentUri =
            vaultModule.VAULT_ADDR + "/v1/" + new String(secretPath);

            LxNetworkClientInt requestsSender = new NetworkRequestSenderModule(client);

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
