package io.github.dp3510.core.builders.clients;
// java
import java.net.http.HttpClient;
import javax.net.ssl.*;
import java.io.FileInputStream;
import java.net.http.HttpClient.Version;
import java.security.KeyStore;
import java.time.Duration;
import java.util.Arrays;
// mvn
// own
import io.github.dp3510.core.configs.NetworkConfigurations;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.secrets.SecretManager;
import io.github.dp3510.core.configs.ClientsConfigurations;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class CustomHttpClientBuilder {

    public ProcessingResult<HttpClient> tryToBuild() {
        ClientsConfigurations clientsConfigurations = ModuleManager.getClientsConfigurations();
        NetworkConfigurations networkConfigurations = ModuleManager.getNetworkConfigurations();

        SecretManager secretManager = ModuleManager.getSecretManager();

        if (clientsConfigurations == null || networkConfigurations == null) {
            return ProcessingResult.error(LogStatus.WARNING, "Cannot build CUSTOM_HTTP_CLIENT because the client or network configurations have not been built yet.");
        }

        if (!clientsConfigurations.BUILD_CUSTOM_HTTP_CLIENT) {
            return ProcessingResult.error(LogStatus.WARNING, "CUSTOM_HTTP_CLIENT is not configured to be built.");
        }

        if (!networkConfigurations.SSL_ENABLED) {
            return ProcessingResult.error(LogStatus.WARNING, "Cannot build CUSTOM_HTTP_CLIENT because SSL_ENABLED is false.");
        }

        if (!secretManager.exist("TRUST_STORE_PWD")) {
            return ProcessingResult.error(LogStatus.WARNING, "Cannot build CUSTOM_HTTP_CLIENT because [TRUST_STORE_PWD] is not set.");
        }

        if (networkConfigurations.mTLS_ENABLED && !secretManager.exist("KEY_STORE_PWD")) {
            return ProcessingResult.error(LogStatus.WARNING, "Cannot build CUSTOM_HTTP_CLIENT because [KEY_STORE_PWD] is not set.");
        }

        char[] trustStorePassword = null;
        char[] keyStorePassword = null;

        try {
            trustStorePassword = secretManager.get("TRUST_STORE_PWD");

            KeyStore trustStore = KeyStore.getInstance(networkConfigurations.TRUST_STORE_TYPE);
            try (FileInputStream fis = new FileInputStream(networkConfigurations.TRUST_STORE_PATH)) {
                trustStore.load(fis, trustStorePassword);
            }

            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init(trustStore);

            KeyManager[] keyManagers = null;
            if (networkConfigurations.mTLS_ENABLED) {
                keyStorePassword = secretManager.get("KEY_STORE_PWD");

                KeyStore keyStore = KeyStore.getInstance(networkConfigurations.KEY_STORE_TYPE);
                try (FileInputStream fis = new FileInputStream(networkConfigurations.KEY_STORE_PATH)) {
                    keyStore.load(fis, keyStorePassword);
                }

                KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
                kmf.init(keyStore, keyStorePassword);

                keyManagers = kmf.getKeyManagers();
            }

            // SSL context
            SSLContext sslContext  = SSLContext.getInstance(networkConfigurations.SSL_CONTEXT_NAME);
            sslContext.init(keyManagers, tmf.getTrustManagers(), null);

            // SSL params
            SSLParameters sslParameters = new SSLParameters();
            sslParameters.setProtocols(new String[]{clientsConfigurations.CUSTOM_HTTP_CLIENT_TLS_VERSION});
            sslParameters.setEndpointIdentificationAlgorithm("HTTPS");

            // HTTP client + SSL configurations (rebuild in case of SSL_ENABLED).
            HttpClient customHttpClient = HttpClient.newBuilder()
                .version(Version.HTTP_2)
                .connectTimeout(Duration.ofMillis(clientsConfigurations.CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS))
                .sslContext(sslContext)
                .sslParameters(sslParameters)
            .build();

            return ProcessingResult.success(LogStatus.INFO, "CUSTOM_HTTP_CLIENT was built successfully.", customHttpClient);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building CUSTOM_HTTP_CLIENT.", e);
        }
        finally {
            if (trustStorePassword != null)
                Arrays.fill(trustStorePassword, '\0');
            if (keyStorePassword != null)
                Arrays.fill(keyStorePassword, '\0');
        }
    }
}
