package io.github.dp3510.core.setters;
// java
// mvn
import org.springframework.boot.web.server.Ssl;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Configuration;
// own
import io.github.dp3510.core.configs.NetworkConfigurations;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.secrets.SecretManager;

@Configuration
public class SslSetter implements WebServerFactoryCustomizer<TomcatServletWebServerFactory>{
    
    @Override
    public void customize(TomcatServletWebServerFactory factory) {
        NetworkConfigurations networkConfigurations = ModuleManager.getNetworkConfigurations();
        SecretManager secretManager = ModuleManager.getSecretManager();

        if (networkConfigurations == null)
            return;

        Ssl ssl = new Ssl();
        ssl.setEnabled(networkConfigurations.SSL_ENABLED);

        if (networkConfigurations.SSL_ENABLED) {
            
            ssl.setKeyStore(networkConfigurations.KEY_STORE_PATH);
            ssl.setTrustStore(networkConfigurations.TRUST_STORE_PATH);

            secretManager.use("KEY_STORE_PWD", new SecretManager.SecretAction() {
                @Override
                public void execute(char[] keyStorePwd) {
                    ssl.setKeyStorePassword(new String(keyStorePwd));
                }
            });

            secretManager.use("TRUST_STORE_PWD", new SecretManager.SecretAction() {
                @Override
                public void execute(char[] trustStorePWD) {
                    ssl.setTrustStorePassword(new String(trustStorePWD));
                }
            });

            ssl.setKeyStoreType(networkConfigurations.KEY_STORE_TYPE);
            ssl.setTrustStoreType(networkConfigurations.TRUST_STORE_TYPE);

            ssl.setKeyAlias(networkConfigurations.KEY_STORE_ALIAS);
            ssl.setEnabledProtocols(new String[] { networkConfigurations.TLS_VERSION });

            if (networkConfigurations.mTLS_ENABLED)
                ssl.setClientAuth(Ssl.ClientAuth.NEED);

            factory.setSsl(ssl);
        }
        
        factory.setPort(networkConfigurations.APP_PORT);
    }    
}

