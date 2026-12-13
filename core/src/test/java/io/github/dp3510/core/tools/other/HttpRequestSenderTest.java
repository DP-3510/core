package io.github.dp3510.core.tools.other;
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
import io.github.dp3510.core.configs.ClientsConfigurations;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class HttpRequestSenderTest {

    private final ClientsConfigurations originalClientsConfigurations = ModuleManager.getClientsConfigurations();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setClientsConfigurations(this.originalClientsConfigurations);
    }

    // TESTS
    @Test
    public void testTrySendWithNullRequestReturnsErrorResult() {
        ModuleManager.setClientsConfigurations(new ClientsConfigurations());

        HttpRequestSender sender = new HttpRequestSender(HttpClient.newHttpClient());

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(null, HttpResponse.BodyHandlers.ofString());

        assertFalse(sendResult.getSuccess());
    }

    @Test
    public void testTrySendWithExplicitTimeoutAndNullRequestReturnsErrorResult() {
        HttpRequestSender sender = new HttpRequestSender(HttpClient.newHttpClient());

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(null, HttpResponse.BodyHandlers.ofString(), 1000);

        assertFalse(sendResult.getSuccess());
    }

    @Test
    public void testTrySendWithoutClientsConfigurationsReturnsErrorResult() {
        ModuleManager.setClientsConfigurations(null);

        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1/")).GET().build();
        HttpRequestSender sender = new HttpRequestSender(HttpClient.newHttpClient());

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString());

        assertFalse(sendResult.getSuccess());
    }

    @Test
    public void testTrySendWithUnsetRequestsTimeoutReturnsErrorResult() {
        // the no-arg configurations leave HTTP_REQUESTS_TIME_OUT_MS at 0
        ModuleManager.setClientsConfigurations(new ClientsConfigurations());

        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1/")).GET().build();
        HttpRequestSender sender = new HttpRequestSender(HttpClient.newHttpClient());

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString());

        assertFalse(sendResult.getSuccess());
    }
}
