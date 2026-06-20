package core.clients;
// java
import java.net.http.HttpClient;
import javax.net.ssl.*;
import java.security.cert.X509Certificate;
import java.time.Duration;
// spring
// own
import core.configs.Clients_Configurations;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class TrustEveryOneClient {
    private static HttpClient TRUST_EVERY_ONE_HTTP_CLIENT;
    private static boolean WAS_BUILD = false;

    public static SSLContext TRUST_EVERY_ONE_SSL_CONTEXT;
    public static SSLParameters TRUST_EVERY_ONE_SSL_PARAMETERS;

    public static SSLContext getTrsustEveryOneSslContext() { return TRUST_EVERY_ONE_SSL_CONTEXT; }
    public static SSLParameters getTrustEveryOneSslParameters() { return TRUST_EVERY_ONE_SSL_PARAMETERS; }

    public static HttpClient getTRUST_EVERY_ONE_HTTP_CLIENT() { return TRUST_EVERY_ONE_HTTP_CLIENT; }
    public static boolean getWAS_BUILD() { return WAS_BUILD; }

    public static void tryToBuild() {
        if (WAS_BUILD) {
            ProcessingResult.error(LogStatus.INFO, "TRUST_EVERY_ONE_HTTP_CLIENT was alredy build.");
            return;
        }

        if (!Clients_Configurations.WERE_LOADED) {
            ProcessingResult.error(LogStatus.INFO, "Can`t build TRUST_EVERY_ONE_HTTP_CLIENT, cause client configurations weren`t load yet.");
            return;
        }

        try {
            TrustManager[] trustAll = new TrustManager[]{
                new X509TrustManager() {
                    public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                    public void checkClientTrusted(X509Certificate[] certs, String authType) {}
                    public void checkServerTrusted(X509Certificate[] certs, String authType) {}
                }
            };
            
            TRUST_EVERY_ONE_SSL_CONTEXT = SSLContext.getInstance(Clients_Configurations.TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION);
            TRUST_EVERY_ONE_SSL_CONTEXT.init(null, trustAll, null);

            TRUST_EVERY_ONE_SSL_PARAMETERS = new SSLParameters();
            TRUST_EVERY_ONE_SSL_PARAMETERS.setProtocols(new String[] {Clients_Configurations.TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION});
            TRUST_EVERY_ONE_SSL_PARAMETERS.setEndpointIdentificationAlgorithm("");        

            TRUST_EVERY_ONE_HTTP_CLIENT = HttpClient.newBuilder()
                .sslContext(TRUST_EVERY_ONE_SSL_CONTEXT)
                .sslParameters(TRUST_EVERY_ONE_SSL_PARAMETERS)
                .connectTimeout(Duration.ofMillis(Clients_Configurations.TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS))
            .build();

            WAS_BUILD = true;
            ProcessingResult.success(LogStatus.INFO, "TRUST_EVERY_ONE_HTTP_CLIENT was build successfully.");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building TRUST_EVERY_ONE_HTTP_CLIENT", e);
        }
    }
}
