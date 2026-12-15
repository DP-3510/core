package io.github.dp3510.core.setters;
// java
// mvn
import org.springframework.boot.web.server.Ssl;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Configuration;
// own
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.LxSecretStoreInt;

@Configuration
public class SslSetterModule implements WebServerFactoryCustomizer<TomcatServletWebServerFactory> {
    
    @Override
    public void customize(TomcatServletWebServerFactory factory) {
        NetworkModule networkModule = ModuleManager.getNetworkModule();
        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();

        if (networkModule == null)
            return;

        Ssl ssl = new Ssl();
        ssl.setEnabled(networkModule.SSL_ENABLED);

        if (networkModule.SSL_ENABLED) {
            
            ssl.setKeyStore(networkModule.KEY_STORE_PATH);
            ssl.setTrustStore(networkModule.TRUST_STORE_PATH);

            secretManager.use("KEY_STORE_PWD", new LxSecretStoreInt.SecretAction() {
                @Override
                public void execute(char[] keyStorePwd) {
                    ssl.setKeyStorePassword(new String(keyStorePwd));
                }
            });

            secretManager.use("TRUST_STORE_PWD", new LxSecretStoreInt.SecretAction() {
                @Override
                public void execute(char[] trustStorePWD) {
                    ssl.setTrustStorePassword(new String(trustStorePWD));
                }
            });

            ssl.setKeyStoreType(networkModule.KEY_STORE_TYPE);
            ssl.setTrustStoreType(networkModule.TRUST_STORE_TYPE);

            ssl.setKeyAlias(networkModule.KEY_STORE_ALIAS);
            ssl.setEnabledProtocols(new String[] { networkModule.TLS_VERSION });

            if (networkModule.mTLS_ENABLED)
                ssl.setClientAuth(Ssl.ClientAuth.NEED);

            factory.setSsl(ssl);
        }
        
        factory.setPort(networkModule.APP_PORT);
    }    
}

