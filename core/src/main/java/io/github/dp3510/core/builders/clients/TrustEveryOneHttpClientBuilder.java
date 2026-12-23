package io.github.dp3510.core.builders.clients;
// java
import java.net.http.HttpClient;
import javax.net.ssl.*;
import java.security.cert.X509Certificate;
// mvn
// own
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.network.TrustEveryOneHttpClientImpl;

public class TrustEveryOneHttpClientBuilder implements LxBuildableInt<HttpClient> {

    @Override
    public ProcessingResult<HttpClient> build() {
        ClientsModule clientsModule = ModuleManager.getClientsModule();
        
        if (clientsModule == null) {
            return ProcessingResult.error(LogStatus.WARNING, "Cannot build TRUST_EVERY_ONE_HTTP_CLIENT because the client modules have not been built yet.");
        }

        if (!clientsModule.BUILD_TRUST_EVERY_ONE_HTTP_CLIENT) {
            return ProcessingResult.error(LogStatus.WARNING, "TRUST_EVERY_ONE_HTTP_CLIENT is not configured to be built.");
        }

        // SEC-001 double opt-in: core has no production-environment indicator,
        // so the insecure trust-all client is refused in EVERY environment unless
        // BOTH BUILD_TRUST_EVERY_ONE_HTTP_CLIENT and
        // TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE are explicitly set to true
        if (!clientsModule.TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE) {
            return ProcessingResult.error(LogStatus.SECURITY, "TRUST_EVERY_ONE_HTTP_CLIENT build refused: the trust-all client requires BOTH environment variables [BUILD_TRUST_EVERY_ONE_HTTP_CLIENT] and [TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE] to be true. The override flag is a second explicit opt-in for controlled local development only and must never be enabled in production.");
        }

        try {
            TrustManager[] trustAll = new TrustManager[]{
                new X509TrustManager() {
                    public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                    public void checkClientTrusted(X509Certificate[] certs, String authType) {}
                    public void checkServerTrusted(X509Certificate[] certs, String authType) {}
                }
            };
            
            SSLContext sslContext = SSLContext.getInstance(clientsModule.TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION);
            sslContext.init(null, trustAll, null);

            // Bug 1 fix (core-survivable-liveness): the JDK HttpClient always
            // enforces HTTPS SAN/hostname verification, so setEndpointIdentificationAlgorithm("")
            // was a no-op and the client was never really trust-all. The OkHttp-backed
            // impl genuinely bypasses chain AND hostname verification; every guard
            // above (SEC-001 double opt-in) is unchanged. The shared HTTP_CLIENT_*
            // transport knobs are passed as tuning; the impl keeps the trust-all
            // TLS material, bypass, empty EIA, exposed cookie/executor accessors
            // and its own thread prefix authoritative inside the impl.
            HttpClient trustEveryOnehttpClient  = new TrustEveryOneHttpClientImpl(
                sslContext,
                (X509TrustManager) trustAll[0],
                clientsModule.TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION,
                clientsModule.TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS,
                OkHttpClientConfigFactory.baseTransport(clientsModule)
            );

            return ProcessingResult.success(LogStatus.SECURITY, "INSECURE TRUST_EVERY_ONE_HTTP_CLIENT was built successfully. It trusts every certificate and must never be used in production.", trustEveryOnehttpClient);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building TRUST_EVERY_ONE_HTTP_CLIENT.", e);
        }
    }
}
