package io.github.dp3510.core.setters;
// java
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.TimeUnit;
// mvn
import org.apache.catalina.connector.Connector;
import org.apache.coyote.http11.AbstractHttp11Protocol;
import org.apache.coyote.http11.Http11NioProtocol;
import org.apache.tomcat.util.net.SSLHostConfig;
import org.apache.tomcat.util.net.SSLHostConfigCertificate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.tomcat.TomcatConnectorCustomizer;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
// own
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.network.CoreTlsSSLImplementation;
import io.github.dp3510.core.tools.network.CoreTlsSSLImplementation.CoreTlsCertificate;

/**
 * Contract test for the Spring Boot 4 / Tomcat 11 wiring produced by
 * {@link SslSetterModule}: the connector customizers registered on a
 * real {@link TomcatServletWebServerFactory} are applied to a real
 * Tomcat {@link Connector} backed by {@link Http11NioProtocol}, and the
 * resulting protocol handler / {@link SSLHostConfig} state is asserted.
 *
 * <p>Since secret-zero s5 there is intentionally NO
 * {@code org.springframework.boot.web.server.Ssl} bean: store passwords
 * never become {@code String}s. The TLS material reaches Tomcat as a
 * pre-built {@code SSLContext} inside a {@link CoreTlsCertificate}
 * served by {@link CoreTlsSSLImplementation}.
 */
public class SslSetterModuleBoot4ContractTest {

    private static final String STORE_TYPE = "PKCS12";
    private static final char[] KEY_STORE_PASSWORD = "unit-test-key-password".toCharArray();
    private static final char[] TRUST_STORE_PASSWORD = "unit-test-trust-password".toCharArray();

    private static Path keyStorePath;
    private static Path trustStorePath;

    private final NetworkModule originalNetworkModule = ModuleManager.getNetworkModule();
    private final LxSecretStoreInt originalSecretManager = ModuleManager.getSecretManager();

    @BeforeAll
    public static void generateStores() throws Exception {
        Path directory = Files.createTempDirectory("ssl-setter-boot4-contract-test");
        directory.toFile().deleteOnExit();
        keyStorePath = directory.resolve("keystore.p12");
        trustStorePath = directory.resolve("truststore.p12");

        generateStore(keyStorePath, "boot4-contract-alias", KEY_STORE_PASSWORD);
        generateStore(trustStorePath, "boot4-contract-ca", TRUST_STORE_PASSWORD);
    }

    private static void generateStore(Path store, String alias, char[] password) throws Exception {
        String keytool = System.getProperty("java.home") + "/bin/keytool";
        Process process = new ProcessBuilder(
            keytool,
            "-genkeypair",
            "-alias", alias,
            "-keyalg", "RSA",
            "-keysize", "2048",
            "-sigalg", "SHA256withRSA",
            "-dname", "CN=localhost",
            "-validity", "3650",
            "-keystore", store.toString(),
            "-storetype", STORE_TYPE,
            "-storepass", new String(password),
            "-keypass", new String(password)
        ).redirectErrorStream(true).start();

        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        boolean finished = process.waitFor(60L, TimeUnit.SECONDS);
        org.junit.jupiter.api.Assertions.assertTrue(finished && process.exitValue() == 0, "keytool failed: " + output);
    }

    @AfterEach
    public void restoreModules() {
        ModuleManager.setNetworkModule(originalNetworkModule);
        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
        if (secretManager != null) {
            secretManager.remove("KEY_STORE_PWD");
            secretManager.remove("TRUST_STORE_PWD");
        }
        if (secretManager == null && originalSecretManager != null)
            ModuleManager.addModule(LxSecretStoreInt.class, originalSecretManager);
    }

    @Test
    public void testBoot4ConnectorReceivesFullTlsContract() {
        ModuleManager.setNetworkModule(createNetworkModule(18443, true));
        installDummyStorePasswords();

        TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory();
        new SslSetterModule().customize(factory);

        assertEquals(18443, factory.getPort());
        // the Ssl bean is gone entirely — no String password surface
        assertNull(factory.getSsl());

        Connector connector = applyConnectorCustomizers(factory);
        AbstractHttp11Protocol<?> protocol = (AbstractHttp11Protocol<?>) connector.getProtocolHandler();

        // HTTPS enablement parity with the removed Ssl bean wiring
        assertTrue(protocol.isSSLEnabled());
        assertTrue(protocol.getSecure());
        assertTrue(connector.getSecure());
        assertEquals("https", connector.getScheme());
        assertEquals(CoreTlsSSLImplementation.class.getName(), protocol.getSslImplementationName());

        SSLHostConfig sslHostConfig = findDefaultSslHostConfig(protocol);
        assertNotNull(sslHostConfig);
        assertEquals(protocol.getDefaultSSLHostConfigName(), sslHostConfig.getHostName());
        assertArrayEquals(new String[] { "TLSv1.3" }, sslHostConfig.getEnabledProtocols());
        // the OpenSSL-style protocols set is the channel SSLUtilBase (and
        // CoreTlsSSLUtil) resolves enabledProtocols from — parity with
        // Spring Boot's SslConnectorCustomizer.setProtocols call
        assertTrue(sslHostConfig.getProtocols().contains("TLSv1.3"));
        // mTLS enabled -> client certificate REQUIRED at host-config level
        // (parity with the old Ssl.ClientAuth.NEED)
        assertEquals(SSLHostConfig.CertificateVerification.REQUIRED, sslHostConfig.getCertificateVerification());

        Set<SSLHostConfigCertificate> certificates = sslHostConfig.getCertificates(true);
        assertEquals(1, certificates.size());
        SSLHostConfigCertificate certificate = certificates.iterator().next();
        assertTrue(certificate instanceof CoreTlsCertificate);

        CoreTlsCertificate coreTlsCertificate = (CoreTlsCertificate) certificate;
        assertNotNull(coreTlsCertificate.getCoreSslContext());
        assertNotNull(coreTlsCertificate.getCoreKeyManager());
        assertNotNull(coreTlsCertificate.getCoreTrustManager());

        // alias parity: the configured key alias reached the key manager
        // through the JSSEKeyManager wrapper applied by SslSetterModule —
        // the certificate itself carries no alias/password String fields
        assertNull(certificate.getCertificateKeyAlias());
        assertNull(certificate.getCertificateKeystorePassword());
        assertNull(certificate.getCertificateKeyPassword());
        assertNull(sslHostConfig.getTruststorePassword());
        assertNull(sslHostConfig.getTruststoreFile());
    }

    @Test
    public void testBoot4ConnectorDoesNotRequireClientAuthenticationWhenMtlsDisabled() {
        ModuleManager.setNetworkModule(createNetworkModule(18443, false));
        installDummyStorePasswords();

        TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory();
        new SslSetterModule().customize(factory);

        Connector connector = applyConnectorCustomizers(factory);
        SSLHostConfig sslHostConfig = findDefaultSslHostConfig(
            (AbstractHttp11Protocol<?>) connector.getProtocolHandler());

        assertNotNull(sslHostConfig);
        assertTrue(sslHostConfig.getCertificateVerification() == null
            || sslHostConfig.getCertificateVerification() != SSLHostConfig.CertificateVerification.REQUIRED);
    }

    private NetworkModule createNetworkModule(
        int port,
        boolean mtlsEnabled
    ) {
        return new NetworkModule(
            port,
            true,
            "TLS",

            "TLSv1.3",
            mtlsEnabled,

            keyStorePath.toString(),
            "PKCS12",

            trustStorePath.toString(),
            "PKCS12",

            "boot4-contract-alias"
        );
    }

    private void installDummyStorePasswords() {
        ModuleManager.getSecretManager().put("KEY_STORE_PWD", KEY_STORE_PASSWORD.clone());
        ModuleManager.getSecretManager().put("TRUST_STORE_PWD", TRUST_STORE_PASSWORD.clone());
    }

    private Connector applyConnectorCustomizers(
        TomcatServletWebServerFactory factory
    ) {
        Connector connector = new Connector(new Http11NioProtocol());
        Set<TomcatConnectorCustomizer> customizers = factory.getConnectorCustomizers();
        // not exactly-one: the contract is "SslSetterModule registered
        // its TLS customizer" — a future Boot/Tomcat default customizer
        // must not break this helper; ALL registered customizers are
        // applied so the connector sees the same state the container
        // would produce
        assertFalse(customizers.isEmpty(), "SslSetterModule must register at least one connector customizer.");
        for (TomcatConnectorCustomizer customizer : customizers)
            customizer.customize(connector);
        return connector;
    }

    private SSLHostConfig findDefaultSslHostConfig(
        AbstractHttp11Protocol<?> protocol
    ) {
        String defaultName = protocol.getDefaultSSLHostConfigName();
        for (SSLHostConfig candidate : protocol.findSslHostConfigs()) {
            if (defaultName.equals(candidate.getHostName()))
                return candidate;
        }
        return null;
    }
}
