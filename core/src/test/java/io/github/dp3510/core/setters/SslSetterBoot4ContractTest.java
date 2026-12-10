package io.github.dp3510.core.setters;
// java
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.Ssl;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
// core
// sdk
// own
import io.github.dp3510.core.configs.NetworkConfigurations;
import io.github.dp3510.core.main.ModuleManager;

public class SslSetterBoot4ContractTest {

    @AfterEach
    public void cleanUp() {
        ModuleManager.getSecretManager().remove("KEY_STORE_PWD");
        ModuleManager.getSecretManager().remove("TRUST_STORE_PWD");
        ModuleManager.setNetworkConfigurations(null);
    }

    @Test
    public void testBoot4FactoryReceivesFullSslContract() {
        ModuleManager.setNetworkConfigurations(createNetworkConfigurations(true));
        installDummyStorePasswords();

        TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory();
        new SslSetter().customize(factory);

        Ssl ssl = factory.getSsl();
        assertNotNull(ssl);
        assertEquals(18443, factory.getPort());
        assertTrue(ssl.isEnabled());
        assertEquals("test-key-store.p12", ssl.getKeyStore());
        assertEquals("PKCS12", ssl.getKeyStoreType());
        assertEquals("boot4-contract-alias", ssl.getKeyAlias());
        assertEquals("test-trust-store.p12", ssl.getTrustStore());
        assertEquals("PKCS12", ssl.getTrustStoreType());
        assertEquals("unit-test-key-password", ssl.getKeyStorePassword());
        assertEquals("unit-test-trust-password", ssl.getTrustStorePassword());
        assertArrayEquals(new String[] { "TLSv1.3" }, ssl.getEnabledProtocols());
        assertEquals(Ssl.ClientAuth.NEED, ssl.getClientAuth());
    }

    @Test
    public void testBoot4FactoryDoesNotRequireClientAuthenticationWhenMtlsDisabled() {
        ModuleManager.setNetworkConfigurations(createNetworkConfigurations(false));
        installDummyStorePasswords();

        TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory();
        new SslSetter().customize(factory);

        Ssl ssl = factory.getSsl();
        assertNotNull(ssl);
        assertTrue(ssl.isEnabled());
        assertNull(ssl.getClientAuth());
    }

    private NetworkConfigurations createNetworkConfigurations(
        boolean mtlsEnabled
    ) {
        return new NetworkConfigurations(
            18443,
            true,
            "TLS",

            "TLSv1.3",
            mtlsEnabled,

            "test-key-store.p12",
            "PKCS12",

            "test-trust-store.p12",
            "PKCS12",

            "boot4-contract-alias"
        );
    }

    private void installDummyStorePasswords() {
        ModuleManager.getSecretManager().put("KEY_STORE_PWD", "unit-test-key-password".toCharArray());
        ModuleManager.getSecretManager().put("TRUST_STORE_PWD", "unit-test-trust-password".toCharArray());
    }
}
