package io.github.dp3510.core.builders.clients;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.configs.ClientsConfigurations;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.net.http.HttpClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

public class HttpClientBuildersTest {

    private final ClientsConfigurations originalConfigurations = ModuleManager.getClientsConfigurations();

    @AfterEach
    public void restoreConfigurations() {
        ModuleManager.setClientsConfigurations(originalConfigurations);
    }

    @Test
    public void testDefaultHttpClientUsesConfiguredTlsVersionAndHostnameVerification() {
        ModuleManager.setClientsConfigurations(configurations("TLSv1.2", true, false));

        ProcessingResult<HttpClient> result = new DefaultHttpClientBuilder().tryToBuild();

        assertTrue(result.getSuccess());
        assertArrayEquals(new String[] {"TLSv1.2"}, result.getData().sslParameters().getProtocols());
        assertEquals("HTTPS", result.getData().sslParameters().getEndpointIdentificationAlgorithm());
    }

    @Test
    public void testTrustEveryOneHttpClientUsesConfiguredTlsVersionAndDisablesHostnameVerification() {
        ModuleManager.setClientsConfigurations(configurations("TLSv1.3", false, true));

        ProcessingResult<HttpClient> result = new TrustEveryOneHttpClientBuilder().tryToBuild();

        assertTrue(result.getSuccess());
        assertArrayEquals(new String[] {"TLSv1.3"}, result.getData().sslParameters().getProtocols());
        assertEquals("", result.getData().sslParameters().getEndpointIdentificationAlgorithm());
    }

    @Test
    public void testDisabledDefaultHttpClientIsNotBuilt() {
        ModuleManager.setClientsConfigurations(configurations("TLSv1.3", false, false));

        ProcessingResult<HttpClient> result = new DefaultHttpClientBuilder().tryToBuild();

        assertFalse(result.getSuccess());
    }

    private ClientsConfigurations configurations(
        String tlsVersion,
        boolean buildDefault,
        boolean buildTrustEveryOne
    ) {
        return new ClientsConfigurations(
            5000,
            tlsVersion,
            false,

            5000,
            tlsVersion,
            buildDefault,

            5000,
            tlsVersion,
            buildTrustEveryOne,

            30000
        );
    }
}
