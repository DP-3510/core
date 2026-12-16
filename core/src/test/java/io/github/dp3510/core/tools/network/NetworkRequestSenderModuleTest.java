package io.github.dp3510.core.tools.network;
// java
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.fault.http.EndlessBodyInputStream;
import io.github.dp3510.core.fault.http.ScriptedHttpClient;
import io.github.dp3510.core.fault.http.StubHttpResponse;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.interfaces.network.LxNetworkClientInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class NetworkRequestSenderModuleTest {

    private final ClientsModule originalClientsModule = ModuleManager.getClientsModule();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setClientsModule(this.originalClientsModule);
    }

    // TESTS
    @Test
    public void testTrySendWithNullRequestReturnsErrorResult() {
        ModuleManager.setClientsModule(new ClientsModule());

        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(HttpClient.newHttpClient());

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(null, HttpResponse.BodyHandlers.ofString());

        assertFalse(sendResult.getSuccess());
    }

    @Test
    public void testTrySendWithExplicitTimeoutAndNullRequestReturnsErrorResult() {
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(HttpClient.newHttpClient());

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(null, HttpResponse.BodyHandlers.ofString(), 1000);

        assertFalse(sendResult.getSuccess());
    }

    @Test
    public void testTrySendWithoutClientsModuleReturnsErrorResult() {
        ModuleManager.setClientsModule(null);

        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1/")).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(HttpClient.newHttpClient());

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString());

        assertFalse(sendResult.getSuccess());
    }

    @Test
    public void testTrySendWithUnsetRequestsTimeoutReturnsErrorResult() {
        // the no-arg module leaves HTTP_REQUESTS_TIME_OUT_MS at 0
        ModuleManager.setClientsModule(new ClientsModule());

        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1/")).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(HttpClient.newHttpClient());

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString());

        assertFalse(sendResult.getSuccess());
    }

    @Test
    public void testFixedRootNetworkClientIsRegisteredAsInterface() {
        LxNetworkClientInt networkClient = ModuleManager.getNetworkClient();

        assertNotNull(networkClient);
        assertTrue(networkClient instanceof NetworkRequestSenderModule);
        assertSame(networkClient, ModuleManager.getNetworkClient());
        assertSame(networkClient, ModuleManager.getModule(LxNetworkClientInt.class));
        assertSame(networkClient, ModuleManager.getAdditionalModules(ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY));
        assertTrue(ModuleManager.existModule(LxNetworkClientInt.class));
        assertTrue(ModuleManager.existAdditionalModules(ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY));
    }

    @Test
    public void testFixedRootNetworkClientRejectsMutation() {
        LxNetworkClientInt networkClient = ModuleManager.getNetworkClient();
        assertNotNull(networkClient);

        assertFalse(ModuleManager.addAdditionalModule(ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY, new Object()));
        assertFalse(ModuleManager.replaceAdditionalModule(ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY, new Object()));
        assertFalse(ModuleManager.removeAdditionalModule(ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY));

        assertFalse(ModuleManager.replaceModule(LxNetworkClientInt.class, new NetworkRequestSenderModule(HttpClient.newHttpClient())));
        assertFalse(ModuleManager.removeModule(LxNetworkClientInt.class));

        assertSame(networkClient, ModuleManager.getNetworkClient());
        assertSame(networkClient, ModuleManager.getAdditionalModules(ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY));
    }

    // fix-05: the response-body size cap (D10) is enforced inside the body-reader
    // thread; exceeding it fails the request at [body-read] and the partial body
    // is discarded — never returned as a truncated success
    @Test
    public void testResponseBodyExceedingConfiguredCapIsRejected() {
        ModuleManager.setClientsModule(new ClientsModule(
            5000, "TLSv1.3", false,
            5000, "TLSv1.3", true,
            5000, "TLSv1.3", false,
            30000, 1024));

        EndlessBodyInputStream bodyStream = new EndlessBodyInputStream();
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1/")).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(ScriptedHttpClient.responding(new StubHttpResponse(bodyStream)), 1, 0);

        ProcessingResult<HttpResponse<InputStream>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 5000);

        assertFalse(sendResult.getSuccess());
        String message = sendResult.getMessage();
        assertTrue(message.contains("[body-read]"), message);
        assertTrue(message.contains("response-body-size-limit"), message);
        assertTrue(message.contains("[1024]"), message);
        assertTrue(message.contains("Local cause"), message);
        assertTrue(bodyStream.isClosed(), "the reader thread must close the body stream on the size-limit path");
    }

    @Test
    public void testResponseBodyWithinConfiguredCapIsBuffered() throws Exception {
        ModuleManager.setClientsModule(new ClientsModule(
            5000, "TLSv1.3", false,
            5000, "TLSv1.3", true,
            5000, "TLSv1.3", false,
            30000, 1024));

        byte[] payload = "hello world".getBytes(StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1/")).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(
            ScriptedHttpClient.responding(new StubHttpResponse(new ByteArrayInputStream(payload))), 1, 0);

        ProcessingResult<HttpResponse<InputStream>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 5000);

        assertTrue(sendResult.getSuccess(), sendResult.getMessage());
        assertArrayEquals(payload, sendResult.getData().body().readAllBytes());
    }

    @Test
    public void testResponseBodyCapDefaultsToOneGiBWhenUnset() throws Exception {
        // the safe default is a named constant: 1 GiB, generous for all realistic responses
        assertEquals(1073741824L, ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES);

        // the legacy 10-arg constructor keeps source compatibility and resolves to the default
        ClientsModule legacyModule = new ClientsModule(
            5000, "TLSv1.3", false,
            5000, "TLSv1.3", true,
            5000, "TLSv1.3", false,
            30000);
        assertEquals(ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES, legacyModule.HTTP_RESPONSE_MAX_BODY_BYTES);

        // an unset module (cap field 0) falls back to the same default at send time
        ModuleManager.setClientsModule(new ClientsModule());

        byte[] payload = "hello world".getBytes(StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1/")).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(
            ScriptedHttpClient.responding(new StubHttpResponse(new ByteArrayInputStream(payload))), 1, 0);

        ProcessingResult<HttpResponse<InputStream>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 5000);

        assertTrue(sendResult.getSuccess(), sendResult.getMessage());
        assertArrayEquals(payload, sendResult.getData().body().readAllBytes());
    }

    // ur-15 / DEV-003: the aggregate in-flight body budget bounds the sum of
    // concurrently buffered bodies; a body that cannot reserve its bytes under
    // the configured ceiling fails at [body-read] with WARNING status
    @Test
    public void testAggregateBodyBudgetRejectionFailsSendWithWarning() {
        ModuleManager.setClientsModule(new ClientsModule(
            5000, "TLSv1.3", false,
            5000, "TLSv1.3", true,
            5000, "TLSv1.3", false,
            30000,
            ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,
            true, true, false,
            0, 0, 0, 0, null,
            16));

        byte[] payload = new byte[512];
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1/")).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(
            ScriptedHttpClient.responding(new StubHttpResponse(new ByteArrayInputStream(payload))), 1, 0);

        ProcessingResult<HttpResponse<InputStream>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 5000);

        assertFalse(sendResult.getSuccess());
        assertEquals(LogStatus.WARNING, sendResult.getLogStatus());
        String message = sendResult.getMessage();
        assertTrue(message.contains("[body-read]"), message);
        assertTrue(message.contains("aggregate-body-budget"), message);
        assertTrue(message.contains("[16]"), message);
    }

    // ur-15 / DEV-003: bodies within the aggregate ceiling are unaffected
    @Test
    public void testResponseBodyWithinAggregateBudgetIsBuffered() throws Exception {
        ModuleManager.setClientsModule(new ClientsModule(
            5000, "TLSv1.3", false,
            5000, "TLSv1.3", true,
            5000, "TLSv1.3", false,
            30000,
            ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,
            true, true, false,
            0, 0, 0, 0, null,
            4096));

        byte[] payload = "hello aggregate budget".getBytes(StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1/")).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(
            ScriptedHttpClient.responding(new StubHttpResponse(new ByteArrayInputStream(payload))), 1, 0);

        ProcessingResult<HttpResponse<InputStream>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 5000);

        assertTrue(sendResult.getSuccess(), sendResult.getMessage());
        assertArrayEquals(payload, sendResult.getData().body().readAllBytes());
    }

    // ki-13/D13: a request carrying the Vault token header addresses a
    // secret-store coordinate — the URI path is redacted from the sanitized
    // log target while scheme, host and port are kept for diagnostics
    @Test
    public void testVaultTokenRequestRedactsPathInLogTarget() {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:8080/v1/secret/data/prod"))
        .header("X-Vault-Token", "vault-token")
        .GET()
        .build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(
            ScriptedHttpClient.responding(new StubHttpResponse(new ByteArrayInputStream("ok".getBytes(StandardCharsets.UTF_8)))), 1, 0);

        ProcessingResult<HttpResponse<InputStream>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 5000);

        assertTrue(sendResult.getSuccess(), sendResult.getMessage());
        String message = sendResult.getMessage();
        assertTrue(message.contains("target [http://127.0.0.1:8080/***]"), message);
        assertFalse(message.contains("secret/data"), message);
        assertFalse(message.contains("vault-token"), message);
    }

    @Test
    public void testRequestWithoutVaultTokenKeepsFullPathInLogTarget() {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:8080/v1/secret/data/prod")).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(
            ScriptedHttpClient.responding(new StubHttpResponse(new ByteArrayInputStream("ok".getBytes(StandardCharsets.UTF_8)))), 1, 0);

        ProcessingResult<HttpResponse<InputStream>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 5000);

        assertTrue(sendResult.getSuccess(), sendResult.getMessage());
        assertTrue(sendResult.getMessage().contains("target [http://127.0.0.1:8080/v1/secret/data/prod]"), sendResult.getMessage());
    }

}
