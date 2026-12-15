package io.github.dp3510.core.builders.clients;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.net.http.HttpClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

public class HttpClientBuildersTest {

    private final ClientsModule originalModule = ModuleManager.getClientsModule();

    @AfterEach
    public void restoreModules() {
        ModuleManager.setClientsModule(originalModule);
    }

    @Test
    public void testDefaultHttpClientUsesConfiguredTlsVersionAndHostnameVerification() {
        ModuleManager.setClientsModule(module("TLSv1.2", true, false));

        ProcessingResult<HttpClient> result = new DefaultHttpClientBuilder().build();

        assertTrue(result.getSuccess());
        assertArrayEquals(new String[] {"TLSv1.2"}, result.getData().sslParameters().getProtocols());
        assertEquals("HTTPS", result.getData().sslParameters().getEndpointIdentificationAlgorithm());
    }

    @Test
    public void testTrustEveryOneHttpClientUsesConfiguredTlsVersionAndDisablesHostnameVerification() {
        ModuleManager.setClientsModule(module("TLSv1.3", false, true));

        ProcessingResult<HttpClient> result = new TrustEveryOneHttpClientBuilder().build();

        assertTrue(result.getSuccess());
        assertArrayEquals(new String[] {"TLSv1.3"}, result.getData().sslParameters().getProtocols());
        assertEquals("", result.getData().sslParameters().getEndpointIdentificationAlgorithm());
    }

    @Test
    public void testDisabledDefaultHttpClientIsNotBuilt() {
        ModuleManager.setClientsModule(module("TLSv1.3", false, false));

        ProcessingResult<HttpClient> result = new DefaultHttpClientBuilder().build();

        assertFalse(result.getSuccess());
    }

    private ClientsModule module(
        String tlsVersion,
        boolean buildDefault,
        boolean buildTrustEveryOne
    ) {
        return new ClientsModule(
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
