package io.github.dp3510.core.tools.adapters;

import static org.junit.jupiter.api.Assertions.*;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxRemoteSecretsEntriesInt;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.interfaces.environment.RemoteSecretEntry;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.VaultModule;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import java.lang.reflect.Field;
import java.net.ConnectException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLSession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// mat-09b: behavioral coverage for MOD-TOOL-02 — fetch failure paths
// (connect/DNS/TLS/timeout via scripted client), non-2xx handling, malformed
// payloads, the X-Vault-Token header contract, ki-04 retry counting and the
// ki-13 wipe/redaction assertions on the secret coordinates
public class VaultServerAdapterModuleTest {

    private static final String PATH_KEY = "NTW_VAULT_SECRET_PATH";
    private static final String TOKEN_KEY = "NTW_VAULT_SECRET_TOKEN";
    private static final String VALID_VAULT_BODY =
        "{\"data\":{\"data\":{\"KEY_STORE_PWD\":\"key-secret\",\"TRUST_STORE_PWD\":\"trust-secret\"}}}";

    private DebuggingModule originalDebuggingModule;
    private final StringBuilder captured = new StringBuilder();

    @BeforeEach
    public void resetRegistryBefore() {
        ModuleManager.resetForTests();
        this.originalDebuggingModule = ModuleManager.getDebuggingModule();
        installVaultPrerequisites();
    }

    @AfterEach
    public void restoreRuntimeState() {
        LogOutputModule.getInstance().resetSink();
        ModuleManager.setDebuggingModule(this.originalDebuggingModule);
        ModuleManager.resetForTests();
    }

    // TESTS — argument and seed guards
    @Test
    public void testFetchSecretsFailsWhenHttpClientIsNull() {
        ProcessingResult<JsonNode> result = new VaultServerAdapterModule().fetchSecrets(
            null, ModuleManager.getSecretManager(), PATH_KEY, TOKEN_KEY);

        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("httpClient"), result.getMessage());
    }

    @Test
    public void testFetchSecretsFailsWhenObjectMapperIsMissing() {
        ModuleManager.removeModule(ObjectMapper.class);

        ProcessingResult<JsonNode> result = new VaultServerAdapterModule().fetchSecrets(
            new StubVaultHttpClient(), ModuleManager.getSecretManager(), PATH_KEY, TOKEN_KEY);

        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("objectMapper"), result.getMessage());
    }

    @Test
    public void testFetchSecretsFailsWhenVaultModuleIsMissing() {
        ModuleManager.removeModule(VaultModule.class);

        ProcessingResult<JsonNode> result = new VaultServerAdapterModule().fetchSecrets(
            new StubVaultHttpClient(), ModuleManager.getSecretManager(), PATH_KEY, TOKEN_KEY);

        assertFalse(result.getSuccess());
    }

    @Test
    public void testFetchSecretsFailsWhenVaultIsDisabled() {
        ModuleManager.setVaultModule(new VaultModule());

        ProcessingResult<JsonNode> result = new VaultServerAdapterModule().fetchSecrets(
            new StubVaultHttpClient(), ModuleManager.getSecretManager(), PATH_KEY, TOKEN_KEY);

        assertFalse(result.getSuccess());
    }

    @Test
    public void testFetchSecretsFailsWhenSecretManagerIsMissing() {
        ModuleManager.removeModule(LxSecretStoreInt.class);

        ProcessingResult<JsonNode> result = new VaultServerAdapterModule().fetchSecrets(
            new StubVaultHttpClient(), null, PATH_KEY, TOKEN_KEY);

        assertFalse(result.getSuccess());
    }

    @Test
    public void testFetchSecretsFailsWhenSecretPathIsMissing() {
        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
        secretManager.remove(PATH_KEY);
        secretManager.remove(TOKEN_KEY);
        secretManager.put(TOKEN_KEY, "token".toCharArray());

        ProcessingResult<JsonNode> result = new VaultServerAdapterModule().fetchSecrets(
            new StubVaultHttpClient(), secretManager, PATH_KEY, TOKEN_KEY);

        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("secret path"), result.getMessage());
    }

    @Test
    public void testFetchSecretsFailsWhenSecretTokenIsMissing() {
        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
        secretManager.remove(PATH_KEY);
        secretManager.remove(TOKEN_KEY);
        secretManager.put(PATH_KEY, "secret/data/test".toCharArray());

        ProcessingResult<JsonNode> result = new VaultServerAdapterModule().fetchSecrets(
            new StubVaultHttpClient(), secretManager, PATH_KEY, TOKEN_KEY);

        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("secret token"), result.getMessage());
    }

    // TESTS — scripted transport failures (DNS/connect/TLS/timeout)
    @Test
    public void testFetchSecretsFailsOnConnectRefusedAndRetriesDefaultAttempts() {
        StubVaultHttpClient client = new StubVaultHttpClient();
        client.sendFailure = new ConnectException("connection refused");

        ProcessingResult<JsonNode> result = new VaultServerAdapterModule().fetchSecrets(
            client, ModuleManager.getSecretManager(), PATH_KEY, TOKEN_KEY);

        assertFalse(result.getSuccess());
        // ki-04: the sender's default policy retries every retryable stage —
        // five attempts before the consolidated failure reaches the adapter
        assertEquals(5, client.getSendCount());
    }

    @Test
    public void testFetchSecretsFailsOnDnsResolution() {
        StubVaultHttpClient client = new StubVaultHttpClient();
        client.sendFailure = new UnknownHostException("vault.test");

        ProcessingResult<JsonNode> result = new VaultServerAdapterModule().fetchSecrets(
            client, ModuleManager.getSecretManager(), PATH_KEY, TOKEN_KEY);

        assertFalse(result.getSuccess());
        assertEquals(5, client.getSendCount());
    }

    @Test
    public void testFetchSecretsFailsOnTlsHandshake() {
        StubVaultHttpClient client = new StubVaultHttpClient();
        client.sendFailure = new SSLException("handshake failure");

        ProcessingResult<JsonNode> result = new VaultServerAdapterModule().fetchSecrets(
            client, ModuleManager.getSecretManager(), PATH_KEY, TOKEN_KEY);

        assertFalse(result.getSuccess());
        assertEquals(5, client.getSendCount());
    }

    @Test
    public void testFetchSecretsFailsOnTimeout() {
        // hanging future + a small CLIENTS_MODULE request timeout: the
        // sender's future.get deadline fires on every attempt
        ModuleManager.setClientsModule(new ClientsModule(
            5000, "TLSv1.3", false,
            5000, "TLSv1.3", false,
            5000, "TLSv1.3", false,
            60));
        StubVaultHttpClient client = new StubVaultHttpClient();
        client.hang = true;

        ProcessingResult<JsonNode> result = new VaultServerAdapterModule().fetchSecrets(
            client, ModuleManager.getSecretManager(), PATH_KEY, TOKEN_KEY);

        assertFalse(result.getSuccess());
        assertEquals(5, client.getSendCount());
    }

    // TESTS — response handling
    @Test
    public void testFetchSecretsFailsOnNonSuccessStatusCode() {
        StubVaultHttpClient client = new StubVaultHttpClient();
        client.statusCode = 403;
        client.body = "{\"errors\":[\"permission denied\"]}";

        ProcessingResult<JsonNode> result = new VaultServerAdapterModule().fetchSecrets(
            client, ModuleManager.getSecretManager(), PATH_KEY, TOKEN_KEY);

        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("[403]"), result.getMessage());
    }

    @Test
    public void testFetchSecretsFailsOnMalformedVaultJson() {
        StubVaultHttpClient client = new StubVaultHttpClient();
        client.body = "this-is-not-json";

        ProcessingResult<JsonNode> result = new VaultServerAdapterModule().fetchSecrets(
            client, ModuleManager.getSecretManager(), PATH_KEY, TOKEN_KEY);

        assertFalse(result.getSuccess());
    }

    @Test
    public void testFetchSecretsReturnsMissingNodeWhenDataNodeIsAbsent() {
        // characterization of the current contract: the adapter validates
        // only transport+status; [/data/data] absence surfaces downstream in
        // NetworkSecretsLoaderModule.readResponse, not here
        StubVaultHttpClient client = new StubVaultHttpClient();
        client.body = "{\"data\":{}}";

        ProcessingResult<JsonNode> result = new VaultServerAdapterModule().fetchSecrets(
            client, ModuleManager.getSecretManager(), PATH_KEY, TOKEN_KEY);

        assertTrue(result.getSuccess(), result.getMessage());
        assertTrue(result.getData().isMissingNode());
    }

    // TESTS — success path, token header and ki-13 wipe/redaction
    @Test
    public void testFetchSecretsSucceedsAndSendsVaultTokenHeader() {
        TrackingSecretStore trackingStore = installTrackingSecretStore();
        StubVaultHttpClient client = new StubVaultHttpClient();

        ProcessingResult<JsonNode> result = new VaultServerAdapterModule().fetchSecrets(
            client, trackingStore, PATH_KEY, TOKEN_KEY);

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("key-secret", result.getData().get("KEY_STORE_PWD").asString());
        assertEquals("trust-secret", result.getData().get("TRUST_STORE_PWD").asString());

        assertEquals(1, client.getSendCount());
        HttpRequest sentRequest = client.getRequests().get(0);
        assertEquals("token-value", sentRequest.headers().firstValue("X-Vault-Token").orElse(null));
        assertTrue(sentRequest.uri().toString().contains("/v1/secret/data/test"), sentRequest.uri().toString());
    }

    @Test
    public void testFetchSecretsWipesSecretCopiesOnEveryExitPath() {
        // ki-13: the adapter hands the finally-block Arrays.fill the arrays
        // returned by secretManager.get — a store that returns its live
        // arrays exposes the wipe directly
        TrackingSecretStore trackingStore = installTrackingSecretStore();

        StubVaultHttpClient failingClient = new StubVaultHttpClient();
        failingClient.statusCode = 500;
        ProcessingResult<JsonNode> failureResult = new VaultServerAdapterModule().fetchSecrets(
            failingClient, trackingStore, PATH_KEY, TOKEN_KEY);
        assertFalse(failureResult.getSuccess());
        assertArrayIsWiped(trackingStore.pathChars);
        assertArrayIsWiped(trackingStore.tokenChars);

        // re-arm the store for the success leg: the wipe consumed the arrays
        trackingStore.pathChars = "secret/data/test".toCharArray();
        trackingStore.tokenChars = "token-value".toCharArray();
        StubVaultHttpClient successClient = new StubVaultHttpClient();
        ProcessingResult<JsonNode> successResult = new VaultServerAdapterModule().fetchSecrets(
            successClient, trackingStore, PATH_KEY, TOKEN_KEY);
        assertTrue(successResult.getSuccess(), successResult.getMessage());
        assertArrayIsWiped(trackingStore.pathChars);
        assertArrayIsWiped(trackingStore.tokenChars);
    }

    @Test
    public void testFetchSecretsRedactsSecretPathInSanitizedLogTarget() {
        // ki-13/D13: requests carrying X-Vault-Token address a secret-store
        // coordinate — the sender must log the target with the path redacted
        ModuleManager.setDebuggingModule(TestSupport.allOutputEnabledModule());
        TestSupport.installCaptureSink(this.captured);
        installTrackingSecretStore();
        StubVaultHttpClient client = new StubVaultHttpClient();

        ProcessingResult<JsonNode> result = new VaultServerAdapterModule().fetchSecrets(
            client, ModuleManager.getSecretManager(), PATH_KEY, TOKEN_KEY);

        assertTrue(result.getSuccess(), result.getMessage());
        String capturedText = TestSupport.fetchCapturedText(this.captured);
        assertTrue(capturedText.contains("/***"), capturedText);
        assertFalse(capturedText.contains("secret/data/test"), capturedText);
        assertFalse(capturedText.contains("token-value"), capturedText);
    }

    @Test
    public void testAdapterRetainsNoVaultJsonNode() {
        // ki-13: the secret-bearing response node must stay method-local —
        // the adapter keeps no JsonNode field beyond the call
        for (Field field : VaultServerAdapterModule.class.getDeclaredFields()) {
            assertNotEquals(JsonNode.class, field.getType(),
                "VaultServerAdapterModule must not retain the Vault JsonNode in field [" + field.getName() + "].");
        }
    }

    @Test
    public void testFetchSecretsErrorResultsNeverContainSecretValues() {
        // SEC-003/F-04: no failure leg may echo the secret path or token into
        // the result message — the immutable String copies are confined to
        // buildVaultRequest and must never reach ProcessingResult text
        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();

        // missing token leg
        secretManager.remove(TOKEN_KEY);
        ProcessingResult<JsonNode> missingTokenResult = new VaultServerAdapterModule().fetchSecrets(
            new StubVaultHttpClient(), secretManager, PATH_KEY, TOKEN_KEY);
        assertFalse(missingTokenResult.getSuccess());
        assertResultHidesSecrets(missingTokenResult, "secret/data/test", "token-value");

        // restore the token, then exercise transport, status and parse legs
        secretManager.put(TOKEN_KEY, "token-value".toCharArray());

        StubVaultHttpClient sendFailureClient = new StubVaultHttpClient();
        sendFailureClient.sendFailure = new ConnectException("connection refused");
        ProcessingResult<JsonNode> sendFailureResult = new VaultServerAdapterModule().fetchSecrets(
            sendFailureClient, secretManager, PATH_KEY, TOKEN_KEY);
        assertFalse(sendFailureResult.getSuccess());
        assertResultHidesSecrets(sendFailureResult, "secret/data/test", "token-value");

        StubVaultHttpClient statusClient = new StubVaultHttpClient();
        statusClient.statusCode = 403;
        statusClient.body = "{\"errors\":[\"permission denied\"]}";
        ProcessingResult<JsonNode> statusResult = new VaultServerAdapterModule().fetchSecrets(
            statusClient, secretManager, PATH_KEY, TOKEN_KEY);
        assertFalse(statusResult.getSuccess());
        assertResultHidesSecrets(statusResult, "secret/data/test", "token-value");

        StubVaultHttpClient malformedClient = new StubVaultHttpClient();
        malformedClient.body = "this-is-not-json";
        ProcessingResult<JsonNode> malformedResult = new VaultServerAdapterModule().fetchSecrets(
            malformedClient, secretManager, PATH_KEY, TOKEN_KEY);
        assertFalse(malformedResult.getSuccess());
        assertResultHidesSecrets(malformedResult, "secret/data/test", "token-value");

        // request-build leg: an illegal URI character fails inside
        // buildVaultRequest — URISyntaxException.getMessage() embeds the full
        // URI (secret path), so the adapter must emit only a static message:
        // the secret path must reach neither the result nor the routed logs
        ModuleManager.setDebuggingModule(TestSupport.allOutputEnabledModule());
        TestSupport.installCaptureSink(this.captured);
        secretManager.put(PATH_KEY, "bad path/with space".toCharArray());
        ProcessingResult<JsonNode> buildFailureResult = new VaultServerAdapterModule().fetchSecrets(
            new StubVaultHttpClient(), secretManager, PATH_KEY, TOKEN_KEY);
        assertFalse(buildFailureResult.getSuccess());
        assertResultHidesSecrets(buildFailureResult, "bad path/with space", "token-value");
        String capturedText = TestSupport.fetchCapturedText(this.captured);
        assertFalse(capturedText.contains("bad path/with space"),
            "routed log output leaks the secret path: [" + capturedText + "]");
        assertFalse(capturedText.contains("token-value"),
            "routed log output leaks the secret token: [" + capturedText + "]");

        // header-value leg: a token containing an illegal header character
        // makes HttpRequest.Builder.header throw IllegalArgumentException
        // whose message echoes the value verbatim — the throwable must be
        // dropped so the credential reaches neither the result nor the logs
        secretManager.put(PATH_KEY, "secret/data/test".toCharArray());
        secretManager.put(TOKEN_KEY, "tok\nen-value".toCharArray());
        ProcessingResult<JsonNode> headerFailureResult = new VaultServerAdapterModule().fetchSecrets(
            new StubVaultHttpClient(), secretManager, PATH_KEY, TOKEN_KEY);
        assertFalse(headerFailureResult.getSuccess());
        assertResultHidesSecrets(headerFailureResult, "secret/data/test", "tok\nen-value");
        String headerLegCapturedText = TestSupport.fetchCapturedText(this.captured);
        assertFalse(headerLegCapturedText.contains("tok\nen-value"),
            "routed log output leaks the secret token: [" + headerLegCapturedText + "]");
        assertFalse(headerLegCapturedText.contains("en-value"),
            "routed log output leaks a fragment of the secret token: [" + headerLegCapturedText + "]");
    }

    private void assertResultHidesSecrets(
        ProcessingResult<JsonNode> result,
        String secretPath,
        String secretToken
    ) {
        String message = result.getMessage() == null ? "" : result.getMessage();
        assertFalse(message.contains(secretPath), "result message leaks the secret path: [" + message + "]");
        assertFalse(message.contains(secretToken), "result message leaks the secret token: [" + message + "]");
    }

    // TESTS — secret-zero s1: fetchSecretEntries (LxRemoteSecretsEntriesInt)
    @Test
    public void testFetchSecretEntriesSucceedsWithWipeableCharArrays() {
        StubVaultHttpClient client = new StubVaultHttpClient();

        ProcessingResult<java.util.List<RemoteSecretEntry>> result =
            new VaultServerAdapterModule().fetchSecretEntries(
                client, ModuleManager.getSecretManager(), PATH_KEY, TOKEN_KEY);

        assertTrue(result.getSuccess(), result.getMessage());
        assertNotNull(result.getData());
        assertEquals(2, result.getData().size());

        RemoteSecretEntry keyEntry = findEntry(result.getData(), "KEY_STORE_PWD");
        RemoteSecretEntry trustEntry = findEntry(result.getData(), "TRUST_STORE_PWD");
        assertNotNull(keyEntry);
        assertNotNull(trustEntry);
        assertEquals("key-secret", new String(keyEntry.secret()));
        assertEquals("trust-secret", new String(trustEntry.secret()));

        // the request contract is unchanged: token header + vault URI
        assertEquals(1, client.getSendCount());
        HttpRequest sentRequest = client.getRequests().get(0);
        assertEquals("token-value", sentRequest.headers().firstValue("X-Vault-Token").orElse(null));
        assertTrue(sentRequest.uri().toString().contains("/v1/secret/data/test"), sentRequest.uri().toString());
    }

    @Test
    public void testFetchSecretEntriesWipesResponseBodyOnSuccessAndFailure() {
        // the stub hands the adapter the exact byte[] instance it returns
        // as the response body — the adapter must zero it after parsing
        // (success) and after a non-200 status (error bodies can still
        // carry Vault detail)
        StubVaultHttpClient successClient = new StubVaultHttpClient();
        ProcessingResult<java.util.List<RemoteSecretEntry>> successResult =
            new VaultServerAdapterModule().fetchSecretEntries(
                successClient, ModuleManager.getSecretManager(), PATH_KEY, TOKEN_KEY);
        assertTrue(successResult.getSuccess(), successResult.getMessage());
        assertBytesAreWiped(successClient.getLastBodyBytes(), "success-path body");

        StubVaultHttpClient failureClient = new StubVaultHttpClient();
        failureClient.statusCode = 500;
        ProcessingResult<java.util.List<RemoteSecretEntry>> failureResult =
            new VaultServerAdapterModule().fetchSecretEntries(
                failureClient, ModuleManager.getSecretManager(), PATH_KEY, TOKEN_KEY);
        assertFalse(failureResult.getSuccess());
        assertBytesAreWiped(failureClient.getLastBodyBytes(), "non-200 body");

        // malformed JSON leg — the body is still wiped after the parse failure
        StubVaultHttpClient malformedClient = new StubVaultHttpClient();
        malformedClient.body = "this-is-not-json";
        ProcessingResult<java.util.List<RemoteSecretEntry>> malformedResult =
            new VaultServerAdapterModule().fetchSecretEntries(
                malformedClient, ModuleManager.getSecretManager(), PATH_KEY, TOKEN_KEY);
        assertFalse(malformedResult.getSuccess());
        assertBytesAreWiped(malformedClient.getLastBodyBytes(), "malformed body");
    }

    @Test
    public void testFetchSecretEntriesReturnsNullDataWhenDataNodeIsAbsent() {
        StubVaultHttpClient client = new StubVaultHttpClient();
        client.body = "{\"data\":{}}";

        ProcessingResult<java.util.List<RemoteSecretEntry>> result =
            new VaultServerAdapterModule().fetchSecretEntries(
                client, ModuleManager.getSecretManager(), PATH_KEY, TOKEN_KEY);

        // [/data/data] absent mirrors the legacy MissingNode contract:
        // success with NULL data — distinct from a present-but-empty object
        assertTrue(result.getSuccess(), result.getMessage());
        assertNull(result.getData());
    }

    @Test
    public void testFetchSecretEntriesReturnsEmptyListForEmptyDataNode() {
        StubVaultHttpClient client = new StubVaultHttpClient();
        client.body = "{\"data\":{\"data\":{}}}";

        ProcessingResult<java.util.List<RemoteSecretEntry>> result =
            new VaultServerAdapterModule().fetchSecretEntries(
                client, ModuleManager.getSecretManager(), PATH_KEY, TOKEN_KEY);

        assertTrue(result.getSuccess(), result.getMessage());
        assertNotNull(result.getData());
        assertTrue(result.getData().isEmpty());
    }

    @Test
    public void testFetchSecretEntriesFailsOnMalformedVaultJson() {
        StubVaultHttpClient client = new StubVaultHttpClient();
        client.body = "this-is-not-json";

        ProcessingResult<java.util.List<RemoteSecretEntry>> result =
            new VaultServerAdapterModule().fetchSecretEntries(
                client, ModuleManager.getSecretManager(), PATH_KEY, TOKEN_KEY);

        assertFalse(result.getSuccess());
        // parser exceptions can embed document fragments — the result must
        // carry only a static message plus the exception class name
        String message = result.getMessage() == null ? "" : result.getMessage();
        assertFalse(message.contains("this-is-not-json"), message);
    }

    @Test
    public void testFetchSecretEntriesFailsOnSendFailure() {
        StubVaultHttpClient client = new StubVaultHttpClient();
        client.sendFailure = new ConnectException("connection refused");

        ProcessingResult<java.util.List<RemoteSecretEntry>> result =
            new VaultServerAdapterModule().fetchSecretEntries(
                client, ModuleManager.getSecretManager(), PATH_KEY, TOKEN_KEY);

        assertFalse(result.getSuccess());
        assertEquals(5, client.getSendCount());
    }

    @Test
    public void testFetchSecretEntriesFailsWhenHttpClientIsNull() {
        ProcessingResult<java.util.List<RemoteSecretEntry>> result =
            new VaultServerAdapterModule().fetchSecretEntries(
                null, ModuleManager.getSecretManager(), PATH_KEY, TOKEN_KEY);

        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("httpClient"), result.getMessage());
    }

    @Test
    public void testEntriesContractIsExposedOnAdapter() {
        // BC/additive contract: the adapter exposes BOTH the legacy
        // JsonNode contract and the wipeable entries contract
        assertTrue(LxRemoteSecretsEntriesInt.class.isAssignableFrom(VaultServerAdapterModule.class));
    }

    private static RemoteSecretEntry findEntry(
        java.util.List<RemoteSecretEntry> entries,
        String key
    ) {
        for (RemoteSecretEntry entry : entries) {
            if (key.equals(entry.key()))
                return entry;
        }
        return null;
    }

    private static void assertBytesAreWiped(
        byte[] array,
        String leg
    ) {
        assertNotNull(array, leg + " — the stub must have produced a body");
        for (int i = 0; i < array.length; i++)
            assertEquals((byte) 0, array[i], leg + " — body byte at index [" + i + "] must be wiped.");
    }

    // SUPPORT
    private void installVaultPrerequisites() {
        ModuleManager.setVaultModule(new VaultModule(true, "http", "vault.test", 8200));
        ModuleManager.setObjectMapper(new ObjectMapper());
        ModuleManager.setClientsModule(new ClientsModule(
            5000, "TLSv1.3", false,
            5000, "TLSv1.3", false,
            5000, "TLSv1.3", false,
            5000));

        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
        secretManager.put(PATH_KEY, "secret/data/test".toCharArray());
        secretManager.put(TOKEN_KEY, "token-value".toCharArray());
    }

    // installs a store whose get() returns the live tracked arrays so the
    // adapter's finally-block wipe is directly observable
    private TrackingSecretStore installTrackingSecretStore() {
        TrackingSecretStore trackingStore = new TrackingSecretStore();
        ModuleManager.replaceModule(LxSecretStoreInt.class, trackingStore);
        return trackingStore;
    }

    private void assertArrayIsWiped(
        char[] array
    ) {
        assertNotNull(array);
        for (int i = 0; i < array.length; i++)
            assertEquals('\0', array[i], "Secret material must be wiped at index [" + i + "].");
    }

    // minimal LxSecretStoreInt whose get() hands out the tracked live arrays;
    // every other operation is a no-op sufficient for the adapter contract
    private static class TrackingSecretStore implements LxSecretStoreInt {

        private char[] pathChars = "secret/data/test".toCharArray();
        private char[] tokenChars = "token-value".toCharArray();

        @Override
        public ProcessingResult<Boolean> put(
            String key,
            char[] secret
        ) {
            return ProcessingResult.success(LogStatus.INFO, "Stored.", true);
        }

        @Override
        public boolean exist(
            String key
        ) {
            return PATH_KEY.equals(key) || TOKEN_KEY.equals(key);
        }

        @Override
        public ProcessingResult<char[]> get(
            String key
        ) {
            if (PATH_KEY.equals(key))
                return ProcessingResult.success(LogStatus.INFO, "Fetched.", this.pathChars);
            if (TOKEN_KEY.equals(key))
                return ProcessingResult.success(LogStatus.INFO, "Fetched.", this.tokenChars);

            return ProcessingResult.error(LogStatus.WARNING, "Not stored.");
        }

        @Override
        public ProcessingResult<Boolean> remove(
            String key
        ) {
            return ProcessingResult.success(LogStatus.INFO, "Removed.", true);
        }

        @Override
        public Set<String> keySet() {
            Set<String> keys = new LinkedHashSet<>();
            keys.add(PATH_KEY);
            keys.add(TOKEN_KEY);
            return keys;
        }

        @Override
        public void clear() {
        }

        @Override
        public void use(
            String key,
            SecretAction action
        ) {
        }

        @Override
        public void useAndClear(
            String key,
            SecretAction action
        ) {
        }
    }

    // scripted HttpClient: one configured outcome per sendAsync — a canned
    // HttpResponse, a failed future carrying the configured throwable, or a
    // never-completing future for the timeout leg; every request is recorded.
    // secret-zero s1: the adapter now requests BodyHandlers.ofByteArray(),
    // so the canned response carries a byte[] body — lastBodyBytes keeps the
    // exact instance for post-call wipe assertions
    private static class StubVaultHttpClient extends HttpClient {

        private Throwable sendFailure;
        private int statusCode = 200;
        private String body = VALID_VAULT_BODY;
        private boolean hang;
        private byte[] lastBodyBytes;
        private final List<HttpRequest> requests = new ArrayList<>();

        public int getSendCount() {
            return this.requests.size();
        }

        public List<HttpRequest> getRequests() {
            return this.requests;
        }

        public byte[] getLastBodyBytes() {
            return this.lastBodyBytes;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
            HttpRequest request,
            HttpResponse.BodyHandler<T> responseBodyHandler
        ) {
            this.requests.add(request);
            if (this.hang)
                return new CompletableFuture<>();
            if (this.sendFailure != null)
                return CompletableFuture.failedFuture(this.sendFailure);

            this.lastBodyBytes = this.body.getBytes(StandardCharsets.UTF_8);
            return CompletableFuture.completedFuture(
                (HttpResponse<T>) new StubHttpResponse(this.statusCode, this.lastBodyBytes));
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
            HttpRequest request,
            HttpResponse.BodyHandler<T> responseBodyHandler,
            HttpResponse.PushPromiseHandler<T> pushPromiseHandler
        ) {
            return sendAsync(request, responseBodyHandler);
        }

        @Override
        public <T> HttpResponse<T> send(
            HttpRequest request,
            HttpResponse.BodyHandler<T> responseBodyHandler
        ) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<java.net.CookieHandler> cookieHandler() { return Optional.empty(); }
        @Override
        public Optional<java.time.Duration> connectTimeout() { return Optional.empty(); }
        @Override
        public Redirect followRedirects() { return Redirect.NEVER; }
        @Override
        public Optional<java.net.ProxySelector> proxy() { return Optional.empty(); }
        @Override
        public javax.net.ssl.SSLContext sslContext() { return null; }
        @Override
        public javax.net.ssl.SSLParameters sslParameters() { return null; }
        @Override
        public Optional<java.net.Authenticator> authenticator() { return Optional.empty(); }
        @Override
        public Version version() { return Version.HTTP_1_1; }
        @Override
        public Optional<Executor> executor() { return Optional.empty(); }
        @Override
        public java.net.http.WebSocket.Builder newWebSocketBuilder() { throw new UnsupportedOperationException(); }
    }

    private static class StubHttpResponse implements HttpResponse<byte[]> {

        private final int statusCode;
        private final byte[] body;

        StubHttpResponse(
            int statusCode,
            byte[] body
        ) {
            this.statusCode = statusCode;
            this.body = body;
        }

        @Override
        public int statusCode() { return this.statusCode; }
        @Override
        public HttpRequest request() { return null; }
        @Override
        public Optional<HttpResponse<byte[]>> previousResponse() { return Optional.empty(); }
        @Override
        public HttpHeaders headers() { return HttpHeaders.of(Map.of(), (a, b) -> true); }
        @Override
        public byte[] body() { return this.body; }
        @Override
        public Optional<SSLSession> sslSession() { return Optional.empty(); }
        @Override
        public URI uri() { return URI.create("http://vault.test:8200/"); }
        @Override
        public HttpClient.Version version() { return HttpClient.Version.HTTP_1_1; }
    }
}
