package core.setters;
// java
// spring
import org.springframework.boot.web.server.Ssl;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Configuration;
// own
import core.configs.Network_Configurations;
import core.secrets.Network_Secrets;

@Configuration
public class SslSetter implements WebServerFactoryCustomizer<TomcatServletWebServerFactory>{
    @Override
    public void customize(TomcatServletWebServerFactory factory) {
        Ssl ssl = new Ssl();

        ssl.setEnabled(Network_Configurations.SSL_ENABLED);

        if (Network_Configurations.SSL_ENABLED) {
            ssl.setKeyStore(Network_Configurations.KEY_STORE_PATH);
            ssl.setTrustStore(Network_Configurations.TRUST_STORE_PATH);

            ssl.setKeyStorePassword(new String(Network_Secrets.getKEY_STORE_PWD()));
            ssl.setTrustStorePassword(new String(Network_Secrets.getTRUST_STORE_PWD()));

            ssl.setKeyStoreType(Network_Configurations.KEY_STORE_TYPE);
            ssl.setTrustStoreType(Network_Configurations.TRUST_STORE_TYPE);

            ssl.setKeyAlias(Network_Configurations.KEY_STORE_ALIAS);
            ssl.setEnabledProtocols(new String[] { Network_Configurations.TLS_VERSION });

            factory.setSsl(ssl);
        }
        
        factory.setPort(Network_Configurations.APP_PORT);
    }    
}

