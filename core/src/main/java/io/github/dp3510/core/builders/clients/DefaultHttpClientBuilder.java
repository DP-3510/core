package io.github.dp3510.core.builders.clients;
// java
import java.net.http.HttpClient;
import javax.net.ssl.SSLContext;
// mvn
// own
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.network.OkHttpHttpClientConfig;
import io.github.dp3510.core.tools.network.OkHttpHttpClientImpl;

public class DefaultHttpClientBuilder implements LxBuildableInt<HttpClient> {

    @Override
    public ProcessingResult<HttpClient> build() {
        ClientsModule clientsModule = ModuleManager.getClientsModule();

        if (clientsModule == null) {
            return ProcessingResult.error(LogStatus.WARNING, "Cannot build DEFAULT_HTTP_CLIENT because the client modules have not been built yet.");
        }

        if (!clientsModule.BUILD_DEFAULT_HTTP_CLIENT) {
            return ProcessingResult.error(LogStatus.WARNING, "DEFAULT_HTTP_CLIENT is not configured to be built.");
        }

        try {
            // platform default TLS trust material: the (SSLSocketFactory,
            // X509TrustManager) pair stays NULL so OkHttp uses the same
            // trust material the JDK client used. sslContext() still
            // reports the default context; the documented caveat is that
            // the accessor can diverge from the actual trust material if
            // the application calls SSLContext.setDefault() after the
            // build (see OkHttpHttpClientConfig javadoc)
            SSLContext sslContext = SSLContext.getDefault();

            OkHttpHttpClientConfig config = OkHttpClientConfigFactory.baseTransport(clientsModule)
                .sslContext(sslContext)
                .tlsVersion(clientsModule.DEFAULT_HTTP_CLIENT_TLS_VERSION)
                .endpointIdentificationAlgorithm("HTTPS")
                .connectTimeoutMillis(clientsModule.DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS)
                .threadNamePrefix("default-http-client-async")
                .build();

            HttpClient defaultHttpClient = new OkHttpHttpClientImpl(config);

            return ProcessingResult.success(LogStatus.INFO, "DEFAULT_HTTP_CLIENT was built successfully.", defaultHttpClient);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building DEFAULT_HTTP_CLIENT.", e);
        }
    }
}
