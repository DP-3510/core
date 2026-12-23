package io.github.dp3510.core.loaders.remote.secrets;
// java
import java.net.http.HttpClient;
import java.util.List;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.adapters.VaultServerAdapterModule;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.modules.VaultModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.lifecycle.LxExecutableInt;
import io.github.dp3510.core.interfaces.environment.LxRemoteSecretsEntriesInt;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.interfaces.environment.RemoteSecretEntry;

public class NetworkSecretsLoaderModule implements LxExecutableInt {

    // secret-zero s1: fetches through the entries contract — the Vault
    // response is parsed as wipeable char[] entries end-to-end; no
    // JsonNode/asString/String intermediates exist in this path
    private ProcessingResult<List<RemoteSecretEntry>> fetchSecretEntries(LxSecretStoreInt secretManager) {
        LxRemoteSecretsEntriesInt vaultServerAdapter = new VaultServerAdapterModule();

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

        ProcessingResult<List<RemoteSecretEntry>> fetchSecretResult = null;

        for (int i = 0; i < clientCount; i++) {
            fetchSecretResult = vaultServerAdapter.fetchSecretEntries(httpClients[i], secretManager, "NTW_VAULT_SECRET_PATH", "NTW_VAULT_SECRET_TOKEN");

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

    // last matching entry wins — mirrors the legacy JsonNode
    // duplicate-key semantics; returns null when the key is absent
    private RemoteSecretEntry findSecretEntry(
        List<RemoteSecretEntry> entries,
        String key
    ) {
        RemoteSecretEntry found = null;

        for (RemoteSecretEntry entry : entries) {
            if (entry != null && key.equals(entry.key()))
                found = entry;
        }

        return found;
    }

    // stores every Vault secret entry and reports failure per key; when a
    // later put fails, the secrets stored by the earlier puts are removed
    // again so no partial state remains — Vault coordinates are deleted by
    // execute() only after this method reports success. EVERY entry's
    // char[] is wiped in finally — including unused/extra entries —
    // because put() stores a defensive copy and the entry arrays are
    // caller-owned wipeable material (secret-zero s1: no JsonNode/String
    // intermediates exist in this path)
    private ProcessingResult<Boolean> storeSecretEntries(
        List<RemoteSecretEntry> entries
    ) {
        try {
            LxSecretStoreInt secretManager = ModuleManager.getSecretManager();

            RemoteSecretEntry keyStoreEntry = findSecretEntry(entries, "KEY_STORE_PWD");
            RemoteSecretEntry trustStoreEntry = findSecretEntry(entries, "TRUST_STORE_PWD");

            // an absent entry, a wiped entry or an empty value all map to
            // the legacy requireText rejection — empty secrets are never
            // stored
            boolean keyStoreMissing = keyStoreEntry == null
                || keyStoreEntry.secret() == null
                || keyStoreEntry.secret().length == 0;
            boolean trustStoreMissing = trustStoreEntry == null
                || trustStoreEntry.secret() == null
                || trustStoreEntry.secret().length == 0;

            if (keyStoreMissing)
                ProcessingResult.error(LogStatus.ERROR, "Missing secret [KEY_STORE_PWD] in the Vault response.");

            if (trustStoreMissing)
                ProcessingResult.error(LogStatus.ERROR, "Missing secret [TRUST_STORE_PWD] in the Vault response.");

            if (keyStoreMissing || trustStoreMissing)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to store network secrets because the Vault response is incomplete.");

            ProcessingResult<Boolean> putKeyStoreResult = secretManager.put("KEY_STORE_PWD", keyStoreEntry.secret());

            if (!putKeyStoreResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Failed to store the network secret [KEY_STORE_PWD].");

            ProcessingResult<Boolean> putTrustStoreResult = secretManager.put("TRUST_STORE_PWD", trustStoreEntry.secret());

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
        finally {
            // wipe EVERY entry — used, unused and extra — the secret
            // store kept defensive copies, so zeroing the entry arrays
            // never touches stored state
            if (entries != null) {
                for (RemoteSecretEntry entry : entries) {
                    if (entry != null)
                        entry.wipe();
                }
            }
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

            ProcessingResult<List<RemoteSecretEntry>> fetchSecretResult = fetchSecretEntries(secretManager);

            if (!fetchSecretResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot load remote network secrets because the Vault request failed.");

            List<RemoteSecretEntry> entries = fetchSecretResult.getData();

            if (entries == null) {
                // [/data/data] absent — the same two-step diagnostics the
                // JsonNode path produced (missing-node error, then the
                // invalid-response wrapper)
                ProcessingResult.error(LogStatus.ERROR, "The Vault response does not contain the [/data/data] node.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot load remote network secrets because the Vault response is invalid.");
            }

            ProcessingResult<Boolean> storeSecretEntriesResult = storeSecretEntries(entries);
            if (!storeSecretEntriesResult.getSuccess())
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
