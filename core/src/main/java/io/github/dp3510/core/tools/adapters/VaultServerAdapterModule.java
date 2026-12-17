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

            // the immutable String copies of the secrets exist only inside
            // buildVaultRequest — the narrowest scope the String-based
            // HttpRequest API allows
            ProcessingResult<HttpRequest> requestResult =
                buildVaultRequest(vaultModule, secretPath, secretToken);

            if (!requestResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot fetch Vault secrets because the Vault request could not be built.");

            LxNetworkClientInt requestsSender = new NetworkRequestSenderModule(client);

            ProcessingResult<HttpResponse<String>> responseResult = requestsSender.trySend(requestResult.getData(), HttpResponse.BodyHandlers.ofString());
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

    // HttpRequest URI/header APIs only accept String, so the char[] secrets
    // must be copied into immutable Strings for request construction. Strings
    // cannot be wiped: residual copies stay reachable through the built
    // HttpRequest (URI + header values) until it is garbage-collected — this
    // exposure cannot be fully eliminated with String-based APIs. Both String
    // references are nulled right after use. NO throwable propagates from this
    // method: every value handled here is secret-adjacent and exception
    // messages can embed them verbatim — URISyntaxException.getMessage()
    // carries the full URI (secret path) and IllegalArgumentException from
    // header() echoes an illegal header value (the token) — and ProcessingResult
    // would route the throwable into console/file logs via LogEvent.stackTrace,
    // so only a static message is emitted and no secret value reaches any
    // ProcessingResult message, stack trace, or log line from this method.
    private ProcessingResult<HttpRequest> buildVaultRequest(
        VaultModule vaultModule,
        char[] secretPath,
        char[] secretToken
    ) {
        String secretPathString = null;
        String secretTokenString = null;

        try {
            // path first: the URI is built and the String reference dropped
            // before the token copy is created, so the two immutable copies
            // are never held simultaneously longer than required
            secretPathString = new String(secretPath);
            URI vaultUri = new URI(vaultModule.VAULT_ADDR + "/v1/" + secretPathString);
            secretPathString = null;

            secretTokenString = new String(secretToken);

            HttpRequest request = HttpRequest.newBuilder()
                .uri(vaultUri)
                .header("X-Vault-Token", secretTokenString)
                .GET()
            .build();

            secretTokenString = null;

            return ProcessingResult.success(LogStatus.INFO, "The Vault request was built.", request);
        }
        catch (Exception e) {
            // the throwable is intentionally NOT propagated: every exception
            // reachable here can embed secret-adjacent text in its message
            // (URISyntaxException echoes the URI with the secret path;
            // IllegalArgumentException echoes an illegal header value — the
            // token), and ProcessingResult would route it into logs
            return ProcessingResult.error(LogStatus.ERROR, "Cannot build the Vault request because the Vault address or secrets produced an invalid request.");
        }
        finally {
            secretPathString = null;
            secretTokenString = null;
        }
    }
}
