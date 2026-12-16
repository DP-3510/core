package io.github.dp3510.core.builders.clients;
// java
import java.net.http.HttpClient;
import java.time.Duration;
import javax.net.ssl.SSLParameters;
// mvn
// own
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.core.ModuleManager;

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
            SSLParameters sslParameters = new SSLParameters();
            sslParameters.setProtocols(new String[] { clientsModule.DEFAULT_HTTP_CLIENT_TLS_VERSION });
            sslParameters.setEndpointIdentificationAlgorithm("HTTPS");

            HttpClient defaultHttpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(clientsModule.DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS))
                .sslParameters(sslParameters)
            .build();

            return ProcessingResult.success(LogStatus.INFO, "DEFAULT_HTTP_CLIENT was built successfully.", defaultHttpClient);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building DEFAULT_HTTP_CLIENT.", e);
        }
    }
}
