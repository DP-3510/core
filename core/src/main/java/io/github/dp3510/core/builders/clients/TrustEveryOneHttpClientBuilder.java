package io.github.dp3510.core.builders.clients;
// java
import java.net.http.HttpClient;
import javax.net.ssl.*;
import java.security.cert.X509Certificate;
import java.time.Duration;
// mvn
// own
import io.github.dp3510.core.configs.ClientsConfigurations;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class TrustEveryOneHttpClientBuilder {
    
    public ProcessingResult<HttpClient> tryToBuild() {
        ClientsConfigurations clientsConfigurations = ModuleManager.getClientsConfigurations();
        
        if (clientsConfigurations == null) {
            return ProcessingResult.error(LogStatus.WARNING, "Cannot build TRUST_EVERY_ONE_HTTP_CLIENT because the client configurations have not been built yet.");
        }

        if (!clientsConfigurations.BUILD_TRUST_EVERY_ONE_HTTP_CLIENT) {
            return ProcessingResult.error(LogStatus.WARNING, "TRUST_EVERY_ONE_HTTP_CLIENT is not configured to be built.");
        }

        try {
            TrustManager[] trustAll = new TrustManager[]{
                new X509TrustManager() {
                    public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                    public void checkClientTrusted(X509Certificate[] certs, String authType) {}
                    public void checkServerTrusted(X509Certificate[] certs, String authType) {}
                }
            };
            
            SSLContext sslContext = SSLContext.getInstance(clientsConfigurations.TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION);
            sslContext.init(null, trustAll, null);

            SSLParameters sslParameters = new SSLParameters();
            sslParameters.setProtocols(new String[] {clientsConfigurations.TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION});
            sslParameters.setEndpointIdentificationAlgorithm("");        

            HttpClient trustEveryOnehttpClient  = HttpClient.newBuilder()
                .sslContext(sslContext)
                .sslParameters(sslParameters)
                .connectTimeout(Duration.ofMillis(clientsConfigurations.TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS))
            .build();

            return ProcessingResult.success(LogStatus.SECURITY, "INSECURE TRUST_EVERY_ONE_HTTP_CLIENT was built successfully. It trusts every certificate and must never be used in production.", trustEveryOnehttpClient);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building TRUST_EVERY_ONE_HTTP_CLIENT.", e);
        }
    }
}
