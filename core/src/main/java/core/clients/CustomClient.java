package core.clients;
// java
import java.net.http.HttpClient;
import javax.net.ssl.*;
import java.io.FileInputStream;
import java.net.http.HttpClient.Version;
import java.security.KeyStore;
import java.time.Duration;
// spring
// own
import core.configs.Network_Configurations;
import core.configs.Clients_Configurations;
import core.secrets.Network_Secrets;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class CustomClient {
    private static HttpClient CUSTOM_HTTP_CLIENT;
    private static boolean WAS_BUILD = false;

    private static SSLContext CUSTOM_SSL_CONTEXT;
    private static SSLParameters CUSTOM_SSL_PARAMETERS;

    public static SSLContext getCustomSSLContext() { return CUSTOM_SSL_CONTEXT; }
    public static SSLParameters getCustomSSLParameters() { return CUSTOM_SSL_PARAMETERS; }
    
    public static HttpClient getCUSTOM_HTTP_CLIENT() { return CUSTOM_HTTP_CLIENT; };
    public static boolean getWAS_BUILD() { return WAS_BUILD; }

    public static void tryToBuild() {
        if (WAS_BUILD) {
            ProcessingResult.error(LogStatus.INFO, "CUSTOM_HTTP_CLIENT was alredy build.");
            return;
        }

        
        if (!Clients_Configurations.WERE_LOADED) {
            ProcessingResult.error(LogStatus.INFO, "Can`t build CUSTOM_HTTP_CLIENT, cause client configurations weren`t load yet.");
            return;
        }

        if (Network_Configurations.SSL_ENABLED == null || !Network_Configurations.SSL_ENABLED) {
            ProcessingResult.error(LogStatus.INFO, "Can`t build CUSTOM_HTTP_CLIENT, cause SLL_ENABLED is false or not set.");
            return;
        }

        if (!Network_Secrets.getARE_SET()) {
            ProcessingResult.error(LogStatus.INFO, "Can`t build CUSTOM_HTTP_CLIENT, cause network secrets are not set.");
            return;
        }

        try {
            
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
            CUSTOM_SSL_CONTEXT = SSLContext.getInstance(Network_Configurations.SSL_CONTEXT_NAME);
            CUSTOM_SSL_CONTEXT.init(keyManagers, tmf.getTrustManagers(), null);
            
            // SSL params
            CUSTOM_SSL_PARAMETERS = new SSLParameters();
            CUSTOM_SSL_PARAMETERS.setProtocols(new String[]{Network_Configurations.TLS_VERSION});
            
            // HTTP client + SSL configurations (rebuild in case of SSL_ENABLED).
            CUSTOM_HTTP_CLIENT = HttpClient.newBuilder()
                .version(Version.HTTP_2)
                .connectTimeout(Duration.ofMillis(Clients_Configurations.CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS))
                .sslContext(CUSTOM_SSL_CONTEXT)
                .sslParameters(CUSTOM_SSL_PARAMETERS)
            .build();

            WAS_BUILD = true;
            ProcessingResult.success(LogStatus.INFO, "CUSTOM_HTTP_CLIENT was build successfully.");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building custom CUSTOM_HTTP_CLIENT", e); 
        }
    }
}
