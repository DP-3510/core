package io.github.dp3510.core.setters;
// java
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.Arrays;
import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509KeyManager;
import javax.net.ssl.X509TrustManager;
// mvn
import org.apache.coyote.http11.AbstractHttp11Protocol;
import org.apache.tomcat.util.net.SSLHostConfig;
import org.apache.tomcat.util.net.jsse.JSSEKeyManager;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Configuration;
// own
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.network.CoreTlsSSLImplementation;
import io.github.dp3510.core.tools.network.CoreTlsSSLImplementation.CoreTlsCertificate;
import io.github.dp3510.core.tools.network.TlsContextSupport;

/**
 * Configures SSL/TLS for the embedded Tomcat server described by
 * {@link NetworkModule}.
 *
 * <p>Secret-zero s5: this module NO LONGER uses Spring Boot's
 * {@code Ssl} bean — its {@code setKeyStorePassword(String)}/
 * {@code setTrustStorePassword(String)} API forces keystore and
 * truststore passwords into unwipeable {@code String}s retained by the
 * bean and Tomcat for the process lifetime. Instead this module:
 *
 * <ol>
 *   <li>fetches the passwords as {@code char[]} from
 *       {@link LxSecretStoreInt} (defensive copies owned and wiped by
 *       this method),</li>
 *   <li>loads the stores and builds key/trust managers plus the
 *       {@code SSLContext} itself via {@link TlsContextSupport} —
 *       password material exists only as {@code char[]} inside
 *       {@code KeyStore.load}/{@code KeyManagerFactory.init},</li>
 *   <li>registers a connector customizer that enables HTTPS on the
 *       protocol handler, installs an {@link SSLHostConfig} carrying a
 *       {@link CoreTlsCertificate}, and points the connector at
 *       {@link CoreTlsSSLImplementation} so Tomcat consumes the
 *       pre-built context instead of opening stores itself.</li>
 * </ol>
 *
 * <p>Remaining residuals (documented, JVM/TLS floor): the JDK's own
 * internal copies during {@code KeyStore.load} and the TLS stack, and —
 * when secrets arrive via environment variables — the JVM
 * {@code ProcessEnvironment} Strings, are outside core's control.
 */
@Configuration
public class SslSetterModule implements WebServerFactoryCustomizer<TomcatServletWebServerFactory> {

    @Override
    public void customize(TomcatServletWebServerFactory factory) {
        NetworkModule networkModule = ModuleManager.getNetworkModule();
        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();

        if (networkModule == null)
            return;

        if (networkModule.SSL_ENABLED && secretManager == null) {
            ProcessingResult.error(LogStatus.ERROR, "Cannot configure SSL because the seeded module [LxSecretStoreInt] is not registered.");
            return;
        }

        factory.setPort(networkModule.APP_PORT);

        // SSL disabled: port only. The previous implementation also built
        // a disabled Ssl bean here that was then discarded — dead code,
        // removed with the bean itself.
        if (!networkModule.SSL_ENABLED)
            return;

        // fetch BOTH secrets before taking ownership of either char[]:
        // every exit path after getData() is covered by the try/finally
        // wipe below, so no fetched password copy can leak unwiped
        ProcessingResult<char[]> trustStorePasswordResult = secretManager.get("TRUST_STORE_PWD");
        if (!trustStorePasswordResult.getSuccess()) {
            // defensive: wipe any char[] materialized inside the result
            // even on the failure path (null-safe no-op when absent)
            wipe(trustStorePasswordResult.getData());
            ProcessingResult.error(LogStatus.ERROR, "Cannot configure SSL because [TRUST_STORE_PWD] could not be fetched from the secret store.");
            return;
        }

        ProcessingResult<char[]> keyStorePasswordResult = secretManager.get("KEY_STORE_PWD");
        if (!keyStorePasswordResult.getSuccess()) {
            // the trust-store char[] copy was already materialized inside
            // secretManager.get() — wipe it before this early return
            wipe(trustStorePasswordResult.getData());
            wipe(keyStorePasswordResult.getData());
            ProcessingResult.error(LogStatus.ERROR, "Cannot configure SSL because [KEY_STORE_PWD] could not be fetched from the secret store.");
            return;
        }

        char[] trustStorePassword = trustStorePasswordResult.getData();
        char[] keyStorePassword = keyStorePasswordResult.getData();

        try {
            if (trustStorePassword == null || keyStorePassword == null) {
                ProcessingResult.error(LogStatus.ERROR, "Cannot configure SSL because a fetched secret is null.");
                return;
            }
            KeyStore keyStore = TlsContextSupport.loadKeyStore(
                networkModule.KEY_STORE_PATH, networkModule.KEY_STORE_TYPE, keyStorePassword);
            KeyStore trustStore = TlsContextSupport.loadKeyStore(
                networkModule.TRUST_STORE_PATH, networkModule.TRUST_STORE_TYPE, trustStorePassword);

            TrustManager[] trustManagers = TlsContextSupport.buildTrustManagers(trustStore);
            KeyManager[] keyManagers = TlsContextSupport.buildKeyManagers(keyStore, keyStorePassword);

            ProcessingResult<X509TrustManager> trustManagerResult = TlsContextSupport.selectX509TrustManager(trustManagers);
            if (!trustManagerResult.getSuccess()) {
                ProcessingResult.error(trustManagerResult.getLogStatus(),
                    "Cannot configure SSL because " + trustManagerResult.getMessage());
                return;
            }

            ProcessingResult<X509KeyManager> keyManagerResult = TlsContextSupport.selectX509KeyManager(keyManagers);
            if (!keyManagerResult.getSuccess()) {
                ProcessingResult.error(keyManagerResult.getLogStatus(),
                    "Cannot configure SSL because " + keyManagerResult.getMessage());
                return;
            }

            X509KeyManager keyManager = keyManagerResult.getData();
            // parity with Tomcat's own alias handling: when an alias is
            // configured the key manager is wrapped so only that alias is
            // ever selected (JSSEKeyManager is the same wrapper Tomcat's
            // SSLUtilBase applies for certificateKeyAlias)
            if (networkModule.KEY_STORE_ALIAS != null)
                keyManager = new JSSEKeyManager(keyManager, networkModule.KEY_STORE_ALIAS);

            SSLContext sslContext = TlsContextSupport.buildSslContext(
                networkModule.SSL_CONTEXT_NAME,
                new KeyManager[] { keyManager },
                new TrustManager[] { trustManagerResult.getData() }
            );

            X509KeyManager finalKeyManager = keyManager;
            X509TrustManager finalTrustManager = trustManagerResult.getData();
            SSLContext finalSslContext = sslContext;

            factory.addConnectorCustomizers(connector -> {
                try {
                    if (!(connector.getProtocolHandler() instanceof AbstractHttp11Protocol<?> protocol)) {
                        ProcessingResult.error(LogStatus.ERROR,
                            "Cannot configure SSL because the connector protocol handler [" + connector.getProtocolHandler() + "] is not an HTTP/1.1 protocol.");
                        return;
                    }

                    // parity with what factory.setSsl(ssl) wired
                    // implicitly through Spring Boot's
                    // SslConnectorCustomizer: HTTPS on protocol +
                    // connector level
                    protocol.setSSLEnabled(true);
                    protocol.setSecure(true);
                    connector.setScheme("https");
                    connector.setSecure(true);

                    // Tomcat consumes the core-built context through the
                    // custom SSL implementation; no password String ever
                    // reaches Tomcat
                    protocol.setSslImplementationName(CoreTlsSSLImplementation.class.getName());

                    SSLHostConfig sslHostConfig = findDefaultSslHostConfig(protocol);
                    // parity with Spring Boot's SslConnectorCustomizer,
                    // which configures protocols via the OpenSSL-style
                    // setProtocols(String) — that is the channel
                    // SSLUtilBase resolves enabledProtocols from; the
                    // setEnabledProtocols array alone would be
                    // overwritten by the endpoint write-back
                    sslHostConfig.setProtocols(networkModule.TLS_VERSION);
                    sslHostConfig.setEnabledProtocols(new String[] { networkModule.TLS_VERSION });
                    if (networkModule.mTLS_ENABLED)
                        sslHostConfig.setCertificateVerification("required");
                    sslHostConfig.addCertificate(new CoreTlsCertificate(
                        sslHostConfig, finalSslContext, finalKeyManager, finalTrustManager));
                    protocol.addSslHostConfig(sslHostConfig, true);
                }
                catch (RuntimeException e) {
                    ProcessingResult.error(LogStatus.EXCEPTION,
                        "Exception while configuring SSL on the embedded Tomcat connector.", e);
                }
            });
        }
        catch (GeneralSecurityException | IOException e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Cannot configure SSL for the embedded Tomcat connector.", e);
        }
        finally {
            wipe(trustStorePassword);
            wipe(keyStorePassword);
        }
    }

    // mirrors Spring Boot's SslConnectorCustomizer.findSslHostConfig:
    // reuse the host config registered under the protocol's default
    // SSL host config name ("_default_"), otherwise create and register
    // it with replace semantics
    private static SSLHostConfig findDefaultSslHostConfig(
        AbstractHttp11Protocol<?> protocol
    ) {
        String defaultName = protocol.getDefaultSSLHostConfigName();
        SSLHostConfig[] hostConfigs = protocol.findSslHostConfigs();
        if (hostConfigs != null) {
            for (int i = 0; i < hostConfigs.length; i++) {
                if (defaultName.equals(hostConfigs[i].getHostName()))
                    return hostConfigs[i];
            }
        }

        SSLHostConfig sslHostConfig = new SSLHostConfig();
        sslHostConfig.setHostName(defaultName);
        return sslHostConfig;
    }

    private static void wipe(char[] secret) {
        if (secret != null)
            Arrays.fill(secret, '\0');
    }
}
