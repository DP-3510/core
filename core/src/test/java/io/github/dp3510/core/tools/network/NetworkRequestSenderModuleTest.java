package io.github.dp3510.core.tools.network;
// java
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.interfaces.LxNetworkClientInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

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
}
