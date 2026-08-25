package core.builders.clients;
// java
import java.net.http.HttpClient;
import javax.net.ssl.*;
import java.io.FileInputStream;
import java.net.http.HttpClient.Version;
import java.security.KeyStore;
import java.time.Duration;
// mvn
// own
import core.configs.NetworkConfigurations;
import core.main.ModuleManager;
import core.secrets.SecretManager;
import core.configs.ClientsConfigurations;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class CustomHttpClientBuilder {

    public ProcessingResult<HttpClient> tryToBuild() {
        ClientsConfigurations clientsConfigurations = ModuleManager.getClientsConfigurations();
        NetworkConfigurations networkConfigurations = ModuleManager.getNetworkConfigurations();
        
        SecretManager secretManager = ModuleManager.getSecretManager();

        if (clientsConfigurations == null || networkConfigurations == null) {
            return ProcessingResult.error(LogStatus.WARNING, "Not all modules were build yet to build CUSTOM_HTTP_CLIENT");
        }

        if (!clientsConfigurations.BUILD_CUSTOM_HTTP_CLIENT) {
            return ProcessingResult.error(LogStatus.WARNING, "CUSTOM_HTTP_CLIENT is not signed to be build.");
        }

        if (!networkConfigurations.SSL_ENABLED) {
            return ProcessingResult.error(LogStatus.WARNING, "Can`t build CUSTOM_HTTP_CLIENT, cause SLL_ENABLED is false.");            
        }

        if (!secretManager.exist("KEY_STORE_PWD") || !secretManager.exist("TRUST_STORE_PWD")) {
            return ProcessingResult.error(LogStatus.WARNING, "Can`t build CUSTOM_HTTP_CLIENT, cause network secrets are not set.");
        }

        try {
            KeyStore trustStore = KeyStore.getInstance(networkConfigurations.TRUST_STORE_TYPE);
            try (FileInputStream fis = new FileInputStream(networkConfigurations.TRUST_STORE_PATH)) {
                try {
                    trustStore.load(fis, secretManager.get("TRUST_STORE_PWD"));
                }
                catch (Exception e) {
                    return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building CUSTOM_HTTP_CLIENT", e);
                }
            }

            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init(trustStore);
            
            KeyManager[] keyManagers = null;
            if (networkConfigurations.mTLS_ENABLED) {
                                
                KeyStore keyStore = KeyStore.getInstance(networkConfigurations.KEY_STORE_TYPE);
                try (FileInputStream fis = new FileInputStream(networkConfigurations.KEY_STORE_PATH)) {                    
                    try {
                        keyStore.load(fis, secretManager.get("KEY_STORE_PWD"));
                    }
                    catch (Exception e) {
                        return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building CUSTOM_HTTP_CLIENT", e);
                    }
                }
                
                KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
                try {
                    kmf.init(keyStore, secretManager.get("KEY_STORE_PWD"));
                }
                catch (Exception e) {
                    return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building CUSTOM_HTTP_CLIENT", e);                  
                }

                keyManagers = kmf.getKeyManagers();
            }
            
            // SSL conext
            SSLContext sslContext  = SSLContext.getInstance(networkConfigurations.SSL_CONTEXT_NAME);
            sslContext.init(keyManagers, tmf.getTrustManagers(), null);
            
            // SSL params
            SSLParameters sslParameters = new SSLParameters();
            sslParameters.setProtocols(new String[]{networkConfigurations.TLS_VERSION});
            
            // HTTP client + SSL configurations (rebuild in case of SSL_ENABLED).
            HttpClient customHttpClient = HttpClient.newBuilder()
                .version(Version.HTTP_2)
                .connectTimeout(Duration.ofMillis(clientsConfigurations.CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS))
                .sslContext(sslContext)
                .sslParameters(sslParameters)
            .build();

            return ProcessingResult.success(LogStatus.INFO, "CUSTOM_HTTP_CLIENT was build successfully.", customHttpClient);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building CUSTOM_HTTP_CLIENT", e);
        }
    }
}
