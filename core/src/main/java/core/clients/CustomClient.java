package core.clients;
// java
import java.net.http.HttpClient;
import javax.net.ssl.*;
import java.io.FileInputStream;
import java.net.http.HttpClient.Version;
import java.security.KeyStore;
import java.time.Duration;
// own
import core.configs.Network_Configurations;
import core.configs.Clients_Configurations;
import core.secrets.not_env.Network_Secrets;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class CustomClient {
    private static HttpClient CUSTOM_HTTP_CLIENT;
    
    public static ProcessingResult tryToBuild() {
        ProcessingResult result;

        if (CUSTOM_HTTP_CLIENT == null)
            result = build();
        else 
            result = ProcessingResult.success(LogStatus.INFO, "[CUSTOM_HTTP_CLIENT] is alredy build.");
        
        return result;
    }

    public HttpClient getCUSTOM_HTTP_CLIENT() { return this.CUSTOM_HTTP_CLIENT; };
    
    private static ProcessingResult build() {
        ProcessingResult result;
        try {
            if (!Network_Configurations.SSL_ENABLED) {
                CUSTOM_HTTP_CLIENT = HttpClient.newBuilder()
                .version(Version.HTTP_2)
                .connectTimeout(Duration.ofMillis(Clients_Configurations.CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS))
                .build();
            }
            else {
                KeyStore trustStore = KeyStore.getInstance(Network_Configurations.TRUST_STORE_TYPE);
                try (FileInputStream fis = new FileInputStream(Network_Configurations.TRUST_STORE_PATH)) {
                    trustStore.load(fis, Network_Secrets.getTRUST_STORE_PWD());
                }
                TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
                tmf.init(trustStore);

                KeyManager[] keyManagers = null;
                if (Network_Configurations.mTLS_ENABLED) {
                    KeyStore keyStore = KeyStore.getInstance(Network_Configurations.KEY_STORE_TYPE);
                    try (FileInputStream fis = new FileInputStream(Network_Configurations.KEY_STORE_PATH)) {
                        keyStore.load(fis, Network_Secrets.getKEY_STORE_PWD());
                    }
                    KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
                    kmf.init(keyStore, Network_Secrets.getKEY_STORE_PWD());
                    keyManagers = kmf.getKeyManagers();
                }

                // SSL conext
                SSLContext SSL_CONTEXT = SSLContext.getInstance(Network_Configurations.SSL_CONTEXT_NAME);
                SSL_CONTEXT.init(keyManagers, tmf.getTrustManagers(), null);

                // SSL params
                SSLParameters SSL_PARAMETERS = new SSLParameters();
                SSL_PARAMETERS.setProtocols(new String[]{Network_Configurations.TLS_VERSION});

                // HTTP client + SSL configurations (rebuild in case of SSL_ENABLED).
                CUSTOM_HTTP_CLIENT = HttpClient.newBuilder()
                    .version(Version.HTTP_2)
                    .connectTimeout(Duration.ofMillis(Clients_Configurations.CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS))
                    .sslContext(SSL_CONTEXT)
                    .sslParameters(SSL_PARAMETERS)
                .build();
            }
            
            result = ProcessingResult.success(LogStatus.INFO, "CUSTOM_HTTP_CLIENT was build successfully.");
            return result;
        }
        catch (Exception e) {
            result = ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building custom CUSTOM_HTTP_CLIENT ", e);
            System.out.println(result.getLog() + ", " + result.getStackTrace());
            return result;
        }
    }
    // add http request functions in future 
}
