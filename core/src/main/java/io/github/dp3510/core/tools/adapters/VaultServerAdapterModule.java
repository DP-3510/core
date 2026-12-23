package io.github.dp3510.core.tools.adapters;
// java
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Arrays;
import java.util.List;
// mvn
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
// own
import io.github.dp3510.core.interfaces.network.LxNetworkClientInt;
import io.github.dp3510.core.interfaces.environment.LxRemoteSecretsEntriesInt;
import io.github.dp3510.core.interfaces.environment.LxRemoteSecretsSourceInt;
import io.github.dp3510.core.interfaces.environment.RemoteSecretEntry;
import io.github.dp3510.core.interfaces.security.LxSecretHandleInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.network.NetworkRequestSenderModule;
import io.github.dp3510.core.modules.VaultModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;


public class VaultServerAdapterModule implements LxRemoteSecretsSourceInt, LxRemoteSecretsEntriesInt {

    // LEGACY contract (LxRemoteSecretsSourceInt): the JsonNode return type
    // is String-valued by definition — the tree's secret Strings are the
    // documented contract-forced residual for EXTERNAL callers only. Core's
    // own path uses fetchSecretEntries below and never builds this tree.
    @Override
    public ProcessingResult<JsonNode> fetchSecrets(
        HttpClient client,
        LxSecretStoreInt secretManager,
        String fullPathKey,
        String tokenKey
    ) {
        ProcessingResult<Boolean> contextResult = validateFetchContext(client, secretManager);
        if (!contextResult.getSuccess())
            return ProcessingResult.error(contextResult.getLogStatus(), contextResult.getMessage());

        ObjectMapper objectMapper = ModuleManager.getObjectMapper();

        ProcessingResult<byte[]> bodyResult = fetchResponseBytes(client, secretManager, fullPathKey, tokenKey);
        if (!bodyResult.getSuccess())
            // the inner result already emitted its log event — propagate
            // status+message without a second emission
            return ProcessingResult.errorWithoutOutput(bodyResult.getLogStatus(), bodyResult.getMessage());

        // the byte[] body is wiped on EVERY path after readTree — the
        // JsonNode Strings inside the returned tree are the contract-forced
        // residual described above
        byte[] body = bodyResult.getData();
        try {
            JsonNode dataNode = objectMapper.readTree(body).at("/data/data");
            return ProcessingResult.success(LogStatus.MESSAGE, "Secrets were fetched successfully.", dataNode);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while parsing the Vault response.", e);
        }
        finally {
            if (body != null)
                Arrays.fill(body, (byte) 0);
        }
    }

    // secret-zero s1 contract (LxRemoteSecretsEntriesInt): the response
    // body travels as byte[] and secret values are streaming-parsed
    // directly into caller-owned char[] — no JsonNode, no asString(), no
    // String copy of secret material anywhere in this path
    @Override
    public ProcessingResult<List<RemoteSecretEntry>> fetchSecretEntries(
        HttpClient client,
        LxSecretStoreInt secretManager,
        String fullPathKey,
        String tokenKey
    ) {
        ProcessingResult<Boolean> contextResult = validateFetchContext(client, secretManager);
        if (!contextResult.getSuccess())
            return ProcessingResult.error(contextResult.getLogStatus(), contextResult.getMessage());

        ObjectMapper objectMapper = ModuleManager.getObjectMapper();

        ProcessingResult<byte[]> bodyResult = fetchResponseBytes(client, secretManager, fullPathKey, tokenKey);
        if (!bodyResult.getSuccess())
            // the inner result already emitted its log event — propagate
            // status+message without a second emission
            return ProcessingResult.errorWithoutOutput(bodyResult.getLogStatus(), bodyResult.getMessage());

        byte[] body = bodyResult.getData();
        try {
            return VaultSecretEntriesParser.parseSecretEntries(objectMapper, body);
        }
        finally {
            if (body != null)
                Arrays.fill(body, (byte) 0);
        }
    }

    // shared guard for both fetch contracts — identical checks and
    // messages to the pre-s1 fetchSecrets preamble; failures are returned
    // WITHOUT log emission so the public method emits exactly once
    private ProcessingResult<Boolean> validateFetchContext(
        HttpClient client,
        LxSecretStoreInt secretManager
    ) {
        VaultModule vaultModule = ModuleManager.getVaultModule();
        ObjectMapper objectMapper = ModuleManager.getObjectMapper();

        if (client == null)
            return ProcessingResult.errorWithoutOutput(LogStatus.ERROR,
                    "Cannot fetch Vault secrets because [httpClient] is null.");

        if (objectMapper == null)
            return ProcessingResult.errorWithoutOutput(LogStatus.ERROR,
                    "Cannot fetch Vault secrets because [objectMapper] is null.");

        if (vaultModule == null)
            return ProcessingResult.errorWithoutOutput(LogStatus.SECURITY,
                    "Cannot fetch Vault secrets because the [VAULT_MODULE] module is null.");

        if (!vaultModule.VAULT_USE)
            return ProcessingResult.errorWithoutOutput(LogStatus.SECURITY,
                    "The current [VAULT_MODULE] module does not support Vault interaction.");

        if (secretManager == null)
            return ProcessingResult.errorWithoutOutput(LogStatus.SECURITY,
                    "Cannot fetch Vault secrets because [vaultSecretManager] is null.");

        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Vault fetch context validated.", true);
    }

    // shared transport leg for both fetch contracts: opens the two secret
    // handles, builds the request and sends it with an ofByteArray()
    // response handler so the body never materializes as a String. On
    // success the returned byte[] ownership transfers to the caller (the
    // caller wipes it after parsing); on every other path the body is
    // wiped here in finally — including non-200 responses whose error
    // bodies can still carry Vault detail
    private ProcessingResult<byte[]> fetchResponseBytes(
        HttpClient client,
        LxSecretStoreInt secretManager,
        String fullPathKey,
        String tokenKey
    ) {
        // lifecycle-hardening c-07: the coordinates cross the module
        // boundary as LxSecretHandleInt handles (owned containers with an
        // explicit destroy()) and are copied into wipeable char[] buffers
        // only at the String-based HttpRequest boundary — the narrowest
        // scope the API allows. Each handle is assigned right after its
        // own openHandle() returns so the finally block covers partial
        // state: a throwable from the second open wipes/destroys the
        // first secret's material too.
        LxSecretHandleInt secretPathHandle = null;
        LxSecretHandleInt secretTokenHandle = null;
        char[] secretPath = null;
        char[] secretToken = null;
        byte[] body = null;

        try {
            ProcessingResult<LxSecretHandleInt> secretPathHandleResult = secretManager.openHandle(fullPathKey);
            secretPathHandle = secretPathHandleResult.getSuccess() ? secretPathHandleResult.getData() : null;

            ProcessingResult<LxSecretHandleInt> secretTokenHandleResult = secretManager.openHandle(tokenKey);
            secretTokenHandle = secretTokenHandleResult.getSuccess() ? secretTokenHandleResult.getData() : null;

            secretPath = copyHandleSecret(secretPathHandle);
            secretToken = copyHandleSecret(secretTokenHandle);

            if (secretPath == null || secretPath.length == 0)
                return ProcessingResult.error(LogStatus.SECURITY, "Cannot fetch Vault secrets because the secret path is missing.");

            if (secretToken == null || secretToken.length == 0)
                return ProcessingResult.error(LogStatus.SECURITY, "Cannot fetch Vault secrets because the secret token is missing.");

            // the immutable String copies of the secrets exist only inside
            // buildVaultRequest — the narrowest scope the String-based
            // HttpRequest API allows
            VaultModule vaultModule = ModuleManager.getVaultModule();
            ProcessingResult<HttpRequest> requestResult =
                buildVaultRequest(vaultModule, secretPath, secretToken);

            if (!requestResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot fetch Vault secrets because the Vault request could not be built.");

            LxNetworkClientInt requestsSender = new NetworkRequestSenderModule(client);

            // the built HttpRequest is consumed IMMEDIATELY by trySend in
            // this same expression scope — it is never stored in a field,
            // collection, ProcessingResult or retry structure that
            // outlives the call (the URI + X-Vault-Token header Strings it
            // carries are the documented minimal residual)
            ProcessingResult<HttpResponse<byte[]>> responseResult = requestsSender.trySend(requestResult.getData(), HttpResponse.BodyHandlers.ofByteArray());
            if (!responseResult.getSuccess())
                return ProcessingResult.error(LogStatus.SECURITY, "The request to Vault could not be sent.");

            body = responseResult.getData().body();

            if (responseResult.getData().statusCode() != 200) {
                // non-200 bodies can still carry Vault error details —
                // wipe before dropping the reference
                if (body != null)
                    Arrays.fill(body, (byte) 0);
                body = null;

                return ProcessingResult.error(LogStatus.SECURITY, "The Vault request failed with status code [" + responseResult.getData().statusCode() + "].");
            }

            byte[] resultBody = body;
            body = null;

            // suppressed: the caller emits the user-facing result for its
            // contract — this intermediate must not double-log
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The Vault response body was fetched.", resultBody);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while sending the request to Vault.", e);
        }
        finally {
            if (secretPath != null)
                Arrays.fill(secretPath, '\0');
            if (secretToken != null)
                Arrays.fill(secretToken, '\0');
            // destroy() is idempotent — covers every exit path including
            // the early error returns above
            if (secretPathHandle != null)
                secretPathHandle.destroy();
            if (secretTokenHandle != null)
                secretTokenHandle.destroy();
            // body is non-null here only when ownership was NOT
            // transferred to the caller — wipe it on every such path
            if (body != null)
                Arrays.fill(body, (byte) 0);
        }
    }

    // copies a handle's material into a caller-owned char[] buffer sized
    // exactly to the secret; returns null when the handle is absent,
    // destroyed, empty, or the copy is rejected — the wiped buffer is
    // never handed out
    private char[] copyHandleSecret(
        LxSecretHandleInt handle
    ) {
        if (handle == null || handle.isDestroyed() || handle.length() <= 0)
            return null;

        char[] buffer = new char[handle.length()];
        ProcessingResult<Boolean> copyResult = handle.copyTo(buffer);
        if (!copyResult.getSuccess()) {
            Arrays.fill(buffer, '\0');
            return null;
        }

        return buffer;
    }

    // HttpRequest URI/header APIs only accept String, so the char[] secrets
    // must be copied into immutable Strings for request construction. Strings
    // cannot be wiped: residual copies stay reachable through the built
    // HttpRequest (URI + header values) until it is garbage-collected — this
    // exposure cannot be fully eliminated with String-based APIs. Both String
    // references are nulled right after use, and the caller consumes the
    // built request immediately inside the trySend call scope — the Strings
    // are never stored in any field or collection. NO throwable propagates
    // from this method: every value handled here is secret-adjacent and
    // exception messages can embed them verbatim — URISyntaxException
    // .getMessage() carries the full URI (secret path) and
    // IllegalArgumentException from header() echoes an illegal header value
    // (the token) — and ProcessingResult would route the throwable into
    // console/file logs via LogEvent.stackTrace, so only a static message is
    // emitted and no secret value reaches any ProcessingResult message,
    // stack trace, or log line from this method.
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
