package io.github.dp3510.core.builders.clients;
// java
import java.net.http.HttpClient;
import javax.net.ssl.*;
import java.security.KeyStore;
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
import io.github.dp3510.core.tools.network.OkHttpHttpClientConfig;
import io.github.dp3510.core.tools.network.OkHttpHttpClientImpl;
import io.github.dp3510.core.tools.network.TlsContextSupport;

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

            // TLS material assembly is shared with SslSetterModule via
            // TlsContextSupport (secret-zero s5); passwords stay char[]
            // and the finally-block wipes below are unchanged
            KeyStore trustStore = TlsContextSupport.loadKeyStore(
                networkModule.TRUST_STORE_PATH, networkModule.TRUST_STORE_TYPE, trustStorePassword);
            TrustManager[] trustManagers = TlsContextSupport.buildTrustManagers(trustStore);

            KeyManager[] keyManagers = null;
            if (networkModule.mTLS_ENABLED) {
                ProcessingResult<char[]> keyStorePasswordResult = secretManager.get("KEY_STORE_PWD");
                if (!keyStorePasswordResult.getSuccess())
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot build CUSTOM_HTTP_CLIENT because [KEY_STORE_PWD] could not be fetched.");

                keyStorePassword = keyStorePasswordResult.getData();

                KeyStore keyStore = TlsContextSupport.loadKeyStore(
                    networkModule.KEY_STORE_PATH, networkModule.KEY_STORE_TYPE, keyStorePassword);

                keyManagers = TlsContextSupport.buildKeyManagers(keyStore, keyStorePassword);
            }

            // SSL context
            SSLContext sslContext  = TlsContextSupport.buildSslContext(
                networkModule.SSL_CONTEXT_NAME, keyManagers, trustManagers);

            // OkHttp requires the (SSLSocketFactory, X509TrustManager) pair:
            // which trust manager validates the peer chain is a security
            // decision, so the selection is explicit — exactly one DISTINCT
            // X509TrustManager must be present; zero or several fail the
            // build instead of silently picking one
            ProcessingResult<X509TrustManager> trustManagerResult = selectX509TrustManager(trustManagers);
            if (!trustManagerResult.getSuccess())
                return ProcessingResult.error(trustManagerResult.getLogStatus(), "Cannot build CUSTOM_HTTP_CLIENT because " + trustManagerResult.getMessage());

            X509TrustManager trustManager = trustManagerResult.getData();

            // HTTP client on the OkHttp transport; the pinned
            // (sslContext.getSocketFactory(), trustManager) pair carries
            // BOTH the truststore chain validation AND the mTLS client
            // certificates (the same SSLSocketFactory is backed by the
            // key managers above)
            OkHttpHttpClientConfig config = OkHttpClientConfigFactory.baseTransport(clientsModule)
                .sslContext(sslContext)
                .sslSocketFactory(sslContext.getSocketFactory())
                .trustManager(trustManager)
                .tlsVersion(clientsModule.CUSTOM_HTTP_CLIENT_TLS_VERSION)
                .endpointIdentificationAlgorithm("HTTPS")
                .connectTimeoutMillis(clientsModule.CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS)
                .threadNamePrefix("custom-http-client-async")
                .build();

            HttpClient customHttpClient = new OkHttpHttpClientImpl(config);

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

    // delegates to the shared TlsContextSupport selection (identical
    // contract); kept as a package-visible seam for the existing tests
    static ProcessingResult<X509TrustManager> selectX509TrustManager(
        TrustManager[] trustManagers
    ) {
        return TlsContextSupport.selectX509TrustManager(trustManagers);
    }
}
