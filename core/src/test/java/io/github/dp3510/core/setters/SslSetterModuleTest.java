package io.github.dp3510.core.setters;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.X509TrustManager;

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

import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.network.CoreTlsSSLImplementation;
import io.github.dp3510.core.tools.network.CoreTlsSSLImplementation.CoreTlsCertificate;

public class SslSetterModuleTest {

    private static final String STORE_TYPE = "PKCS12";
    private static final char[] KEY_STORE_PASSWORD = "unit-test-key-password".toCharArray();
    private static final char[] TRUST_STORE_PASSWORD = "unit-test-trust-password".toCharArray();

    private static Path keyStorePath;
    private static Path trustStorePath;

    private final NetworkModule originalNetworkModule = ModuleManager.getNetworkModule();
    private final LxSecretStoreInt originalSecretManager = ModuleManager.getSecretManager();

    @BeforeAll
    public static void generateStores() throws Exception {
        // PKCS12 stores generated via the JDK-bundled keytool (same
        // approach as HttpClientBuildersTest / TrustEveryOneHttpClientImplTest)
        Path directory = Files.createTempDirectory("ssl-setter-module-test");
        directory.toFile().deleteOnExit();
        keyStorePath = directory.resolve("keystore.p12");
        trustStorePath = directory.resolve("truststore.p12");

        generateStore(keyStorePath, "ssl-test-alias", KEY_STORE_PASSWORD);
        generateStore(trustStorePath, "ssl-test-ca", TRUST_STORE_PASSWORD);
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
    public void testMtlsEnabledRequiresClientAuthentication() {
        ModuleManager.setNetworkModule(createNetworkModule(8443, true, true));
        installStorePasswords();

        TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory();
        new SslSetterModule().customize(factory);

        Connector connector = applyConnectorCustomizers(factory);
        SSLHostConfig sslHostConfig = findDefaultSslHostConfig(connector);

        // parity with the old Ssl.ClientAuth.NEED mapping
        assertEquals(SSLHostConfig.CertificateVerification.REQUIRED, sslHostConfig.getCertificateVerification());
    }

    @Test
    public void testClientAuthenticationNotRequiredWhenMtlsDisabled() {
        ModuleManager.setNetworkModule(createNetworkModule(8443, true, false));
        installStorePasswords();

        TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory();
        new SslSetterModule().customize(factory);

        Connector connector = applyConnectorCustomizers(factory);
        SSLHostConfig sslHostConfig = findDefaultSslHostConfig(connector);

        assertTrue(sslHostConfig.getCertificateVerification() == null
            || sslHostConfig.getCertificateVerification() == SSLHostConfig.CertificateVerification.NONE
            || !sslHostConfig.getCertificateVerification().name().equals("REQUIRED"));
    }

    @Test
    public void testConnectorIsWiredForHttpsWithCoreTlsImplementation() {
        ModuleManager.setNetworkModule(createNetworkModule(18443, true, false));
        installStorePasswords();

        TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory();
        new SslSetterModule().customize(factory);

        assertEquals(18443, factory.getPort());
        // no Spring Ssl bean anymore — and therefore no String passwords
        assertNull(factory.getSsl());

        Connector connector = applyConnectorCustomizers(factory);
        AbstractHttp11Protocol<?> protocol = (AbstractHttp11Protocol<?>) connector.getProtocolHandler();

        assertTrue(protocol.isSSLEnabled());
        assertTrue(protocol.getSecure());
        assertTrue(connector.getSecure());
        assertEquals("https", connector.getScheme());
        assertEquals(CoreTlsSSLImplementation.class.getName(), protocol.getSslImplementationName());

        // wipe-observability (review M-1/L-3): customize() uses
        // secretManager.get() — non-destructive — so the stored secrets
        // must still be present afterwards; the char[] copies handed to
        // KeyStore.load/KMF.init are wiped by the finally block (verified
        // by code review; the store itself is untouched either way)
        assertTrue(ModuleManager.getSecretManager().exist("KEY_STORE_PWD"));
        assertTrue(ModuleManager.getSecretManager().exist("TRUST_STORE_PWD"));
    }

    @Test
    public void testSslHostConfigCarriesCoreTlsCertificateAndProtocols() {
        ModuleManager.setNetworkModule(createNetworkModule(18443, true, true));
        installStorePasswords();

        TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory();
        new SslSetterModule().customize(factory);

        Connector connector = applyConnectorCustomizers(factory);
        SSLHostConfig sslHostConfig = findDefaultSslHostConfig(connector);

        assertNotNull(sslHostConfig);
        assertEquals(protocolDefaultName(connector), sslHostConfig.getHostName());
        assertArrayEquals(new String[] { "TLSv1.3" }, sslHostConfig.getEnabledProtocols());

        java.util.Set<SSLHostConfigCertificate> certificates = sslHostConfig.getCertificates(true);
        assertNotNull(certificates);
        assertEquals(1, certificates.size());
        SSLHostConfigCertificate certificate = certificates.iterator().next();
        assertTrue(certificate instanceof CoreTlsCertificate);

        CoreTlsCertificate coreTlsCertificate = (CoreTlsCertificate) certificate;
        assertNotNull(coreTlsCertificate.getCoreSslContext());
        assertNotNull(coreTlsCertificate.getCoreKeyManager());
        assertNotNull(coreTlsCertificate.getCoreTrustManager());
        assertTrue(coreTlsCertificate.getCoreTrustManager() instanceof X509TrustManager);

        // no Tomcat String password material anywhere on the host config
        // or the certificate — the whole point of the KeyStore/SSLContext
        // hand-off
        assertNull(sslHostConfig.getTruststorePassword());
        assertNull(sslHostConfig.getTruststoreFile());
        assertNull(certificate.getCertificateKeystorePassword());
        assertNull(certificate.getCertificateKeyPassword());
        assertNull(certificate.getCertificateKeystoreFile());
    }

    @Test
    public void testSslDisabledSetsPortOnly() {
        ModuleManager.setNetworkModule(createNetworkModule(9090, false, false));

        TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory();
        new SslSetterModule().customize(factory);

        assertEquals(9090, factory.getPort());
        assertNull(factory.getSsl());
        assertTrue(factory.getConnectorCustomizers().isEmpty());
    }

    @Test
    public void testSslEnabledWithoutSecretManagerLogsErrorAndDoesNotThrow() {
        ModuleManager.setNetworkModule(createNetworkModule(18443, true, false));
        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
        assertNotNull(secretManager);
        ModuleManager.removeModule(LxSecretStoreInt.class);
        try {
            TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory();
            new SslSetterModule().customize(factory);

            // parity with the pre-s5 Ssl bean path: the
            // secretManager-null error returns BEFORE
            // factory.setPort(networkModule.APP_PORT), so the factory
            // keeps its default port and no TLS customizer is
            // registered — only the ERROR is logged, nothing throws
            assertEquals(8080, factory.getPort());
            assertTrue(factory.getConnectorCustomizers().isEmpty());
        }
        finally {
            ModuleManager.addModule(LxSecretStoreInt.class, secretManager);
        }
    }

    private NetworkModule createNetworkModule(
        int port,
        boolean sslEnabled,
        boolean mtlsEnabled
    ) {
        return new NetworkModule(
            port,
            sslEnabled,
            "TLS",

            "TLSv1.3",
            mtlsEnabled,

            keyStorePath.toString(),
            STORE_TYPE,

            trustStorePath.toString(),
            STORE_TYPE,

            "ssl-test-alias"
        );
    }

    private void installStorePasswords() {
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

    private SSLHostConfig findDefaultSslHostConfig(Connector connector) {
        AbstractHttp11Protocol<?> protocol = (AbstractHttp11Protocol<?>) connector.getProtocolHandler();
        String defaultName = protocol.getDefaultSSLHostConfigName();
        for (SSLHostConfig candidate : protocol.findSslHostConfigs()) {
            if (defaultName.equals(candidate.getHostName()))
                return candidate;
        }
        return null;
    }

    private String protocolDefaultName(Connector connector) {
        return ((AbstractHttp11Protocol<?>) connector.getProtocolHandler()).getDefaultSSLHostConfigName();
    }
}
