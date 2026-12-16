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
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class CustomHttpClientBuilder implements LxBuildableInt<HttpClient> {

    @Override
    public ProcessingResult<HttpClient> build() {
        ClientsModule clientsModule = ModuleManager.getClientsModule();
        NetworkModule networkModule = ModuleManager.getNetworkModule();

        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();

        if (clientsModule == null || networkModule == null) {
            return ProcessingResult.error(LogStatus.WARNING, "Cannot build CUSTOM_HTTP_CLIENT because the client or network modules have not been built yet.");
        }

        if (!clientsModule.BUILD_CUSTOM_HTTP_CLIENT) {
            return ProcessingResult.error(LogStatus.WARNING, "CUSTOM_HTTP_CLIENT is not configured to be built.");
        }

        if (!networkModule.SSL_ENABLED) {
            return ProcessingResult.error(LogStatus.WARNING, "Cannot build CUSTOM_HTTP_CLIENT because SSL_ENABLED is false.");
        }

        if (secretManager == null) {
            return ProcessingResult.error(LogStatus.WARNING, "Cannot build CUSTOM_HTTP_CLIENT because the seeded module [LxSecretStoreInt] is not registered.");
        }

        if (!secretManager.exist("TRUST_STORE_PWD")) {
            return ProcessingResult.error(LogStatus.WARNING, "Cannot build CUSTOM_HTTP_CLIENT because [TRUST_STORE_PWD] is not set.");
        }

        if (networkModule.mTLS_ENABLED && !secretManager.exist("KEY_STORE_PWD")) {
            return ProcessingResult.error(LogStatus.WARNING, "Cannot build CUSTOM_HTTP_CLIENT because [KEY_STORE_PWD] is not set.");
        }

        char[] trustStorePassword = null;
        char[] keyStorePassword = null;

        try {
            ProcessingResult<char[]> trustStorePasswordResult = secretManager.get("TRUST_STORE_PWD");
            if (!trustStorePasswordResult.getSuccess())
                return ProcessingResult.error(LogStatus.WARNING, "Cannot build CUSTOM_HTTP_CLIENT because [TRUST_STORE_PWD] could not be fetched.");

            trustStorePassword = trustStorePasswordResult.getData();

            KeyStore trustStore = KeyStore.getInstance(networkModule.TRUST_STORE_TYPE);
            try (FileInputStream fis = new FileInputStream(networkModule.TRUST_STORE_PATH)) {
                trustStore.load(fis, trustStorePassword);
            }

            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init(trustStore);

            KeyManager[] keyManagers = null;
            if (networkModule.mTLS_ENABLED) {
                ProcessingResult<char[]> keyStorePasswordResult = secretManager.get("KEY_STORE_PWD");
                if (!keyStorePasswordResult.getSuccess())
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot build CUSTOM_HTTP_CLIENT because [KEY_STORE_PWD] could not be fetched.");

                keyStorePassword = keyStorePasswordResult.getData();

                KeyStore keyStore = KeyStore.getInstance(networkModule.KEY_STORE_TYPE);
                try (FileInputStream fis = new FileInputStream(networkModule.KEY_STORE_PATH)) {
                    keyStore.load(fis, keyStorePassword);
                }

                KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
                kmf.init(keyStore, keyStorePassword);

                keyManagers = kmf.getKeyManagers();
            }

            // SSL context
            SSLContext sslContext  = SSLContext.getInstance(networkModule.SSL_CONTEXT_NAME);
            sslContext.init(keyManagers, tmf.getTrustManagers(), null);

            // SSL params
            SSLParameters sslParameters = new SSLParameters();
            sslParameters.setProtocols(new String[]{clientsModule.CUSTOM_HTTP_CLIENT_TLS_VERSION});
            sslParameters.setEndpointIdentificationAlgorithm("HTTPS");

            // HTTP client + SSL modules (rebuild in case of SSL_ENABLED).
            HttpClient customHttpClient = HttpClient.newBuilder()
                .version(Version.HTTP_2)
                .connectTimeout(Duration.ofMillis(clientsModule.CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS))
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
