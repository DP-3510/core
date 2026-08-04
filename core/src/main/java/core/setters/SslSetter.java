package core.setters;
// java
// mvn
import org.springframework.boot.web.server.Ssl;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Configuration;
// own
import core.configs.NetworkConfigurations;
import core.main.ModuleManager;
import core.secrets.SecretManager;

@Configuration
public class SslSetter implements WebServerFactoryCustomizer<TomcatServletWebServerFactory>{
    
    @Override
    public void customize(TomcatServletWebServerFactory factory) {
        NetworkConfigurations networkConfigurations = ModuleManager.getNetworkConfigurations();
        SecretManager secretManager = ModuleManager.getSecreManager();

        System.out.println("Sets ssl.");

        if (networkConfigurations == null)
            return;

        Ssl ssl = new Ssl();
        ssl.setEnabled(networkConfigurations.SSL_ENABLED);

        if (networkConfigurations.SSL_ENABLED) {
            System.out.println("Ssl is enabled.");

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

            factory.setSsl(ssl);
        }
        
        System.out.println("Ssl setting is finished.");

        factory.setPort(networkConfigurations.APP_PORT);
    }    
}

