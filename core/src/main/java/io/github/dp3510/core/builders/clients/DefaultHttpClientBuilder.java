package io.github.dp3510.core.builders.clients;
// java
import java.net.http.HttpClient;
import java.time.Duration;
import javax.net.ssl.SSLParameters;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.configs.ClientsConfigurations;
import io.github.dp3510.core.main.ModuleManager;

public class DefaultHttpClientBuilder {

    public ProcessingResult<HttpClient> tryToBuild() {
        ClientsConfigurations clientsConfigurations = ModuleManager.getClientsConfigurations();

        if (clientsConfigurations == null) {
            return ProcessingResult.error(LogStatus.WARNING, "Cannot build DEFAULT_HTTP_CLIENT because the client configurations have not been built yet.");
        }

        if (!clientsConfigurations.BUILD_DEFAULT_HTTP_CLIENT) {
            return ProcessingResult.error(LogStatus.WARNING, "DEFAULT_HTTP_CLIENT is not configured to be built.");
        }

        try {
            SSLParameters sslParameters = new SSLParameters();
            sslParameters.setProtocols(new String[] { clientsConfigurations.DEFAULT_HTTP_CLIENT_TLS_VERSION });
            sslParameters.setEndpointIdentificationAlgorithm("HTTPS");

            HttpClient defaultHttpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(clientsConfigurations.DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS))
                .sslParameters(sslParameters)
            .build();

            return ProcessingResult.success(LogStatus.INFO, "DEFAULT_HTTP_CLIENT was built successfully.", defaultHttpClient);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building DEFAULT_HTTP_CLIENT.", e);
        }
    }
}
