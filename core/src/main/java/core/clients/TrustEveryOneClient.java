package core.clients;
// java
import java.net.http.HttpClient;
import javax.net.ssl.*;
import java.security.cert.X509Certificate;
import java.time.Duration;
// own
import core.configs.Clients_Configurations;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class TrustEveryOneClient {
    private static HttpClient TRUST_EVERY_ONE_HTTP_CLIENT;
    
    private static SSLContext SSL_CONTEXT;
    private static SSLParameters SSL_PARAMETERS;

    public static ProcessingResult tryToBuild() {
        ProcessingResult result;

        if (TRUST_EVERY_ONE_HTTP_CLIENT == null)
            result = build();
        else 
            result = ProcessingResult.success(LogStatus.INFO, "[TRUST_EVERY_ONE_HTTP_CLIENT] is alredy build.");
        
        return result;
    }

    private static ProcessingResult build() {
        ProcessingResult result;
        try {
            TrustManager[] trustAll = new TrustManager[]{
                new X509TrustManager() {
                    public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                    public void checkClientTrusted(X509Certificate[] certs, String authType) {}
                    public void checkServerTrusted(X509Certificate[] certs, String authType) {}
                }
            };
            
            SSL_CONTEXT = SSLContext.getInstance(Clients_Configurations.TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION);
            SSL_CONTEXT.init(null, trustAll, null);

            SSL_PARAMETERS = new SSLParameters();
            SSL_PARAMETERS.setProtocols(new String[] {Clients_Configurations.TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION});

            HttpClient client = HttpClient.newBuilder()
                .sslContext(SSL_CONTEXT)
                .sslParameters(SSL_PARAMETERS)
                .connectTimeout(Duration.ofMillis(Clients_Configurations.TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS))
            .build();

            result = ProcessingResult.success(LogStatus.INFO, "TRUST_EVERY_ONE_HTTP_CLIENT was build successfully.");
            return result;
        }
        catch (Exception e) {
            result = ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building TRUST_EVERY_ONE_HTTP_CLIENT", e);
            System.out.println(result.getLog() + ", " + result.getStackTrace());
            return result;
        }
    }
}
