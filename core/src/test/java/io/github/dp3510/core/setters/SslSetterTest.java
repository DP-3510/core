package io.github.dp3510.core.setters;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.Ssl;

import io.github.dp3510.core.configs.NetworkConfigurations;
import io.github.dp3510.core.main.ModuleManager;

public class SslSetterTest {

    @AfterEach
    public void cleanUp() {
        ModuleManager.getSecretManager().remove("KEY_STORE_PWD");
        ModuleManager.getSecretManager().remove("TRUST_STORE_PWD");
        ModuleManager.setNetworkConfigurations(null);
    }

    @Test
    public void testMtlsEnabledRequiresClientAuthentication() {
        NetworkConfigurations networkConfigurations = new NetworkConfigurations(
            8443,
            true,
            "TLS",

            "TLSv1.3",
            true,

            "server-keystore.p12",
            "PKCS12",

            "ca-truststore.p12",
            "PKCS12",

            "mtls-server"
        );

        ModuleManager.setNetworkConfigurations(networkConfigurations);
        ModuleManager.getSecretManager().put("KEY_STORE_PWD", "key-secret".toCharArray());
        ModuleManager.getSecretManager().put("TRUST_STORE_PWD", "trust-secret".toCharArray());

        TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory();
        new SslSetter().customize(factory);

        assertEquals(Ssl.ClientAuth.NEED, factory.getSsl().getClientAuth());
    }
}
