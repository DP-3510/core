package io.github.dp3510.core.loaders.remote.secrets;
// java
import java.net.http.HttpClient;
// mvn
import tools.jackson.databind.JsonNode;
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.adapters.VaultServerAdapterModule;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.modules.VaultModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.lifecycle.LxExecutableInt;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;

public class NetworkSecretsLoaderModule implements LxExecutableInt {

    private ProcessingResult<JsonNode> fetchSecrets(LxSecretStoreInt secretManager) {
        VaultServerAdapterModule vaultServerAdapter = new VaultServerAdapterModule();

        HttpClient customHttpClient = ModuleManager.getCustomHttpClient();
        HttpClient defaultHttpClient = ModuleManager.getDefaultHttpClient();
        HttpClient trustEveryOneHttpClient = ModuleManager.getTrustEveryOneHttpClient();

        // a missing or unconfigured CLIENTS_MODULE applies the secure defaults:
        // custom+default enabled, the insecure trust-every-one fallback disabled
        ClientsModule clientsModule = ModuleManager.getClientsModule();

        boolean customFallbackEnabled = true;
        boolean defaultFallbackEnabled = true;
        boolean trustEveryOneFallbackEnabled = false;

        if (clientsModule != null && clientsModule.ARE_SET) {
            customFallbackEnabled = clientsModule.CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED;
            defaultFallbackEnabled = clientsModule.DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED;
            trustEveryOneFallbackEnabled = clientsModule.TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED;
        }

        HttpClient[] httpClients = new HttpClient[3];
        String[] clientNames = new String[3];
        int clientCount = 0;

        if (customFallbackEnabled && customHttpClient != null) {
            httpClients[clientCount] = customHttpClient;
            clientNames[clientCount] = "CUSTOM_HTTP_CLIENT";
            clientCount++;
        }

        if (defaultFallbackEnabled && defaultHttpClient != null && !isClientQueued(httpClients, clientCount, defaultHttpClient)) {
            httpClients[clientCount] = defaultHttpClient;
            clientNames[clientCount] = "DEFAULT_HTTP_CLIENT";
            clientCount++;
        }

        if (trustEveryOneFallbackEnabled && trustEveryOneHttpClient != null && !isClientQueued(httpClients, clientCount, trustEveryOneHttpClient)) {
            httpClients[clientCount] = trustEveryOneHttpClient;
            clientNames[clientCount] = "TRUST_EVERY_ONE_HTTP_CLIENT";
            clientCount++;
        }

        // SEC-A6 residual risk (documented, not "fixed"): when the
        // trust-every-one client is queued, the Vault token
        // (NTW_VAULT_SECRET_TOKEN) and the returned keystore/truststore
        // passwords traverse a TLS channel that accepts ANY certificate —
        // a network MITM can impersonate Vault and steal both the token
        // and the secrets. The fallback exists for legacy/intranet Vault
        // endpoints; it is OFF by default (ClientsModule
        // TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED=false) and every
        // successful fetch through it emits a LogStatus.SECURITY line
        // below so the exposure is never silent.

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

    private boolean isClientQueued(
        HttpClient[] httpClients,
        int clientCount,
        HttpClient httpClient
    ) {
        for (int i = 0; i < clientCount; i++) {
            if (httpClients[i] == httpClient)
                return true;
        }

        return false;
    }

    // validates the [/data/data] node only; the JsonNode stays method-local in
    // execute() so the secret-bearing Vault response never outlives the call
    private ProcessingResult<Boolean> readResponse(JsonNode dataNode) {
        try {
            if (dataNode == null || dataNode.isMissingNode()) {
                return ProcessingResult.error(LogStatus.ERROR, "The Vault response does not contain the [/data/data] node.");
            }

            return ProcessingResult.success(LogStatus.INFO, "The Vault response contains secret data.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reading the response from Vault.", e);
        }
    }

    private String requireText(JsonNode node, String key) {
        JsonNode value = node.get(key);
        if (value == null || value.isNull() || value.asString().isEmpty()) {
            ProcessingResult.error(LogStatus.ERROR, "Missing secret [" + key + "] in the Vault response.");
            return null;
        }
        // SEC residual (S3): JsonNode.asString() and the String locals in
        // putSecrets are immutable copies that CANNOT be wiped — only the
        // char[] handed to LxSecretStoreInt.put is zeroable. These String
        // copies live until GC; they are never logged. HttpRequest-forced
        // String headers are the same accepted residual class.
        return value.asString();
    }

    // stores every Vault secret and reports failure per key; when a later put
    // fails, the secrets stored by the earlier puts are removed again so no
    // partial state remains — Vault coordinates are deleted by execute() only
    // after this method reports success
    private ProcessingResult<Boolean> putSecrets(
        JsonNode dataNode
    ) {
        try {
            LxSecretStoreInt secretManager = ModuleManager.getSecretManager();

            String keyStorePassword = requireText(dataNode, "KEY_STORE_PWD");
            String trustStorePassword = requireText(dataNode, "TRUST_STORE_PWD");

            if (keyStorePassword == null || trustStorePassword == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to store network secrets because the Vault response is incomplete.");

            // keyStorePassword/trustStorePassword Strings (from
            // requireText) stay live until GC alongside the JsonNode —
            // the wipeable secret material is only the char[] produced by
            // toCharArray() for the secret store (SEC residual S3)
            ProcessingResult<Boolean> putKeyStoreResult = secretManager.put("KEY_STORE_PWD", keyStorePassword.toCharArray());

            if (!putKeyStoreResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Failed to store the network secret [KEY_STORE_PWD].");

            ProcessingResult<Boolean> putTrustStoreResult = secretManager.put("TRUST_STORE_PWD", trustStorePassword.toCharArray());

            if (!putTrustStoreResult.getSuccess()) {
                // best-effort rollback of the secret stored by the first put
                ProcessingResult<Boolean> rollbackResult = secretManager.remove("KEY_STORE_PWD");

                if (!rollbackResult.getSuccess())
                    ProcessingResult.error(LogStatus.ERROR, "Failed to roll back the network secret [KEY_STORE_PWD] after [TRUST_STORE_PWD] could not be stored.");

                return ProcessingResult.error(LogStatus.ERROR, "Failed to store the network secret [TRUST_STORE_PWD].");
            }

            return ProcessingResult.success(LogStatus.INFO, "Network secrets were stored successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while storing network secrets.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> execute() {
        try {
            NetworkModule networkModule = ModuleManager.getNetworkModule();
            VaultModule vaultModule = ModuleManager.getVaultModule();

            if (networkModule == null || !networkModule.SSL_ENABLED)
                return ProcessingResult.success(LogStatus.INFO, "Loading remote network secrets was skipped because SSL is disabled.", true);

            if (vaultModule == null || !vaultModule.VAULT_USE)
                return ProcessingResult.success(LogStatus.INFO, "Loading remote network secrets was skipped because Vault is disabled.", true);

            LxSecretStoreInt secretManager = ModuleManager.getSecretManager();

            if (secretManager == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot load remote network secrets because the seeded module [LxSecretStoreInt] is not registered.");

            if (!secretManager.exist("NTW_VAULT_SECRET_PATH") || !secretManager.exist("NTW_VAULT_SECRET_TOKEN"))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot load remote network secrets because Vault coordinates are missing.");

            ProcessingResult<JsonNode> fetchSecretResult = fetchSecrets(secretManager);

            if (!fetchSecretResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot load remote network secrets because the Vault request failed.");

            ProcessingResult<Boolean> readResponseResult = readResponse(fetchSecretResult.getData());
            if (!readResponseResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot load remote network secrets because the Vault response is invalid.");

            ProcessingResult<Boolean> putSecretsResult = putSecrets(fetchSecretResult.getData());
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
