package io.github.dp3510.core.builders.clients;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.net.http.HttpClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

public class HttpClientBuildersTest {

    private final ClientsModule originalModule = ModuleManager.getClientsModule();
    private final NetworkModule originalNetworkModule = ModuleManager.getNetworkModule();

    @AfterEach
    public void restoreModules() {
        ModuleManager.setClientsModule(originalModule);
        ModuleManager.setNetworkModule(originalNetworkModule);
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

    // mat-08: CustomHttpClientBuilder guard branches — every precondition
    // failure must surface as an error ProcessingResult, not an exception
    // or a half-built client.
    @Test
    public void testCustomHttpClientNotBuiltWhenModulesMissing() {
        ModuleManager.setClientsModule(null);
        ModuleManager.setNetworkModule(null);

        ProcessingResult<HttpClient> result = new CustomHttpClientBuilder().build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testCustomHttpClientNotBuiltWhenFlagDisabled() {
        ModuleManager.setClientsModule(module("TLSv1.3", true, false));
        ModuleManager.setNetworkModule(networkModule(true));

        ProcessingResult<HttpClient> result = new CustomHttpClientBuilder().build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testCustomHttpClientNotBuiltWhenSslDisabled() {
        ModuleManager.setClientsModule(moduleWithCustomBuild("TLSv1.3"));
        ModuleManager.setNetworkModule(networkModule(false));

        ProcessingResult<HttpClient> result = new CustomHttpClientBuilder().build();

        assertFalse(result.getSuccess());
    }

    private NetworkModule networkModule(
        boolean sslEnabled
    ) {
        return new NetworkModule(
            8080,
            sslEnabled,
            "TLS",

            "TLSv1.3",
            false,

            "not-set",
            "PKCS12",

            "not-set",
            "PKCS12",

            "not-set"
        );
    }

    private ClientsModule moduleWithCustomBuild(
        String tlsVersion
    ) {
        return new ClientsModule(
            5000,
            tlsVersion,
            true,

            5000,
            tlsVersion,
            true,

            5000,
            tlsVersion,
            false,

            30000,
            ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,

            true,
            true,
            false
        );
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
