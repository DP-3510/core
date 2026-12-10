package io.github.dp3510.core.loaders.remote.secrets;
// java
import java.net.http.HttpClient;
// mvn
import com.fasterxml.jackson.databind.JsonNode;
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.adapters.VaultServerAdapter;
import io.github.dp3510.core.configs.NetworkConfigurations;
import io.github.dp3510.core.configs.VaultConfigurations;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.secrets.SecretManager;

public class NetworkSecretsLoader {

    private JsonNode dataNode;

    private ProcessingResult<JsonNode> fetchSecrets(SecretManager secretManager) {
        VaultServerAdapter vaultServerAdapter = new VaultServerAdapter();

        HttpClient customHttpClient = ModuleManager.getCustomHttpClient();
        HttpClient defaultHttpClient = ModuleManager.getDefaultHttpClient();
        HttpClient trustEveryOneHttpClient = ModuleManager.getTrustEveryOneHttpClient();

        HttpClient[] httpClients = new HttpClient[3];
        String[] clientNames = new String[3];
        int clientCount = 0;

        if (customHttpClient != null) {
            httpClients[clientCount] = customHttpClient;
            clientNames[clientCount] = "CUSTOM_HTTP_CLIENT";
            clientCount++;
        }

        if (defaultHttpClient != null && defaultHttpClient != customHttpClient) {
            httpClients[clientCount] = defaultHttpClient;
            clientNames[clientCount] = "DEFAULT_HTTP_CLIENT";
            clientCount++;
        }

        if (trustEveryOneHttpClient != null && trustEveryOneHttpClient != customHttpClient && trustEveryOneHttpClient != defaultHttpClient) {
            httpClients[clientCount] = trustEveryOneHttpClient;
            clientNames[clientCount] = "TRUST_EVERY_ONE_HTTP_CLIENT";
            clientCount++;
        }

        if (clientCount == 0)
            return ProcessingResult.error(LogStatus.ERROR, "Cannot load remote network secrets because no HTTP client is available.");

        ProcessingResult<JsonNode> fetchSecretResult = null;

        for (int i = 0; i < clientCount; i++) {
            fetchSecretResult = vaultServerAdapter.fetchSecrets(httpClients[i], secretManager, "NTW_VAULT_SECRET_PATH", "NTW_VAULT_SECRET_TOKEN");

            if (fetchSecretResult.getSuccess()) {
                if ("TRUST_EVERY_ONE_HTTP_CLIENT".equals(clientNames[i]))
                    ProcessingResult.success(LogStatus.SECURITY, "Remote network secrets were fetched through the insecure TRUST_EVERY_ONE_HTTP_CLIENT fallback.", true);

                return fetchSecretResult;
            }
        }

        return ProcessingResult.error(LogStatus.ERROR, "Vault request failed through every available HTTP client.");
    }

    private ProcessingResult<Boolean> readResponse(JsonNode dataNode) {
        try {
            if (dataNode == null || dataNode.isMissingNode()) {
                return ProcessingResult.error(LogStatus.ERROR, "The Vault response does not contain the [/data/data] node.");
            }

            this.dataNode = dataNode;
            return ProcessingResult.success(LogStatus.INFO, "The Vault response contains secret data.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reading the response from Vault.", e);
        }
    }

    private String requireText(JsonNode node, String key) {
        JsonNode value = node.get(key);
        if (value == null || value.isNull() || value.asText().isEmpty()) {
            ProcessingResult.error(LogStatus.ERROR, "Missing secret [" + key + "] in the Vault response.");
            return null;
        }
        return value.asText();
    }

    private ProcessingResult<Boolean> putSecrets() {
        SecretManager secretManager = ModuleManager.getSecretManager();

        String keyStorePassword = requireText(this.dataNode, "KEY_STORE_PWD");
        String trustStorePassword = requireText(this.dataNode, "TRUST_STORE_PWD");

        if (keyStorePassword == null || trustStorePassword == null)
            return ProcessingResult.error(LogStatus.ERROR, "Failed to store network secrets because the Vault response is incomplete.");

        secretManager.put("KEY_STORE_PWD", keyStorePassword.toCharArray());
        secretManager.put("TRUST_STORE_PWD", trustStorePassword.toCharArray());

        return ProcessingResult.success(LogStatus.INFO, "Network secrets were stored successfully.", true);
    }

    @Deprecated(since = "1.4.5", forRemoval = true)
    public void processing() {
        processingWithResult();
    }

    public ProcessingResult<Boolean> processingWithResult() {
        try {
            NetworkConfigurations networkConfigurations = ModuleManager.getNetworkConfigurations();
            VaultConfigurations vaultConfigurations = ModuleManager.getVaultConfigurations();

            if (networkConfigurations == null || !networkConfigurations.SSL_ENABLED)
                return ProcessingResult.success(LogStatus.INFO, "Loading remote network secrets was skipped because SSL is disabled.", true);

            if (vaultConfigurations == null || !vaultConfigurations.VAULT_USE)
                return ProcessingResult.success(LogStatus.INFO, "Loading remote network secrets was skipped because Vault is disabled.", true);

            SecretManager secretManager = ModuleManager.getSecretManager();

            if (!secretManager.exist("NTW_VAULT_SECRET_PATH") || !secretManager.exist("NTW_VAULT_SECRET_TOKEN"))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot load remote network secrets because Vault coordinates are missing.");

            ProcessingResult<JsonNode> fetchSecretResult = fetchSecrets(secretManager);

            if (!fetchSecretResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot load remote network secrets because the Vault request failed.");

            ProcessingResult<Boolean> readResponseResult = readResponse(fetchSecretResult.getData());
            if (!readResponseResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot load remote network secrets because the Vault response is invalid.");

            ProcessingResult<Boolean> putSecretsResult = putSecrets();
            if (!putSecretsResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot load remote network secrets because storing them failed.");

            secretManager.remove("NTW_VAULT_SECRET_PATH");
            secretManager.remove("NTW_VAULT_SECRET_TOKEN");

            return ProcessingResult.success(LogStatus.MESSAGE, "Remote network secrets were loaded successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading network secrets.", e);
        }
    }
}
