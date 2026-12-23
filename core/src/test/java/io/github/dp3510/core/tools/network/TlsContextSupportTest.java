package io.github.dp3510.core.tools.network;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.KeyManager;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509KeyManager;
import javax.net.ssl.X509TrustManager;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

public class TlsContextSupportTest {

    private static final char[] STORE_PASSWORD = "tls-context-support-test-pass".toCharArray();

    private static Path storePath;

    @BeforeAll
    public static void generateStore() throws Exception {
        // PKCS12 store generated via the JDK-bundled keytool (same
        // approach as HttpClientBuildersTest)
        Path directory = Files.createTempDirectory("tls-context-support-test");
        directory.toFile().deleteOnExit();
        storePath = directory.resolve("store.p12");

        String keytool = System.getProperty("java.home") + "/bin/keytool";
        Process process = new ProcessBuilder(
            keytool,
            "-genkeypair",
            "-alias", "tls-test",
            "-keyalg", "RSA",
            "-keysize", "2048",
            "-sigalg", "SHA256withRSA",
            "-dname", "CN=localhost",
            "-validity", "3650",
            "-keystore", storePath.toString(),
            "-storetype", "PKCS12",
            "-storepass", new String(STORE_PASSWORD),
            "-keypass", new String(STORE_PASSWORD)
        ).redirectErrorStream(true).start();

        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        boolean finished = process.waitFor(60L, TimeUnit.SECONDS);
        assertTrue(finished && process.exitValue() == 0, "keytool failed: " + output);
    }

    @Test
    public void testLoadKeyStoreWithCharArrayPassword() throws Exception {
        KeyStore keyStore = TlsContextSupport.loadKeyStore(
            storePath.toString(), "PKCS12", STORE_PASSWORD);

        assertNotNull(keyStore);
        assertTrue(keyStore.isKeyEntry("tls-test"));
    }

    @Test
    public void testLoadKeyStoreRejectsWrongPassword() {
        try {
            TlsContextSupport.loadKeyStore(
                storePath.toString(), "PKCS12", "wrong-password".toCharArray());
        }
        catch (Exception expected) {
            return;
        }
        throw new AssertionError("loadKeyStore must reject a wrong password");
    }

    @Test
    public void testLoadKeyStoreRejectsMissingFile() {
        try {
            TlsContextSupport.loadKeyStore(
                storePath.resolveSibling("missing.p12").toString(), "PKCS12", STORE_PASSWORD);
        }
        catch (Exception expected) {
            return;
        }
        throw new AssertionError("loadKeyStore must reject a missing file");
    }

    @Test
    public void testBuildManagersAndSslContext() throws Exception {
        KeyStore keyStore = TlsContextSupport.loadKeyStore(
            storePath.toString(), "PKCS12", STORE_PASSWORD);

        javax.net.ssl.TrustManager[] trustManagers = TlsContextSupport.buildTrustManagers(keyStore);
        assertNotNull(trustManagers);
        assertTrue(trustManagers.length > 0);

        javax.net.ssl.KeyManager[] keyManagers = TlsContextSupport.buildKeyManagers(keyStore, STORE_PASSWORD);
        assertNotNull(keyManagers);
        assertTrue(keyManagers.length > 0);

        // PKCS12 kmf.init requires the real key password — proves the
        // char[] path works where a null/String path could not
        javax.net.ssl.SSLContext sslContext = TlsContextSupport.buildSslContext(
            "TLS", keyManagers, trustManagers);
        assertNotNull(sslContext);
        assertNotNull(sslContext.getSocketFactory());
    }

    @Test
    public void testSelectX509TrustManagerContract() {
        X509TrustManager first = x509TrustManager();
        X509TrustManager second = x509TrustManager();

        assertTrue(TlsContextSupport.selectX509TrustManager(
            new TrustManager[] { first, new TrustManager() {} }).getSuccess());
        assertSame(first, TlsContextSupport.selectX509TrustManager(
            new TrustManager[] { first, first }).getData());
        assertFalse(TlsContextSupport.selectX509TrustManager(new TrustManager[0]).getSuccess());
        assertFalse(TlsContextSupport.selectX509TrustManager(null).getSuccess());
        assertFalse(TlsContextSupport.selectX509TrustManager(
            new TrustManager[] { new TrustManager() {} }).getSuccess());
        assertFalse(TlsContextSupport.selectX509TrustManager(
            new TrustManager[] { first, second }).getSuccess());
    }

    @Test
    public void testSelectX509KeyManagerContract() {
        X509KeyManager first = x509KeyManager();
        X509KeyManager second = x509KeyManager();

        assertTrue(TlsContextSupport.selectX509KeyManager(
            new KeyManager[] { first, new KeyManager() {} }).getSuccess());
        assertSame(first, TlsContextSupport.selectX509KeyManager(
            new KeyManager[] { first, first }).getData());
        assertFalse(TlsContextSupport.selectX509KeyManager(new KeyManager[0]).getSuccess());
        assertFalse(TlsContextSupport.selectX509KeyManager(null).getSuccess());
        assertFalse(TlsContextSupport.selectX509KeyManager(
            new KeyManager[] { new KeyManager() {} }).getSuccess());
        assertFalse(TlsContextSupport.selectX509KeyManager(
            new KeyManager[] { first, second }).getSuccess());
    }

    private static X509TrustManager x509TrustManager() {
        return new X509TrustManager() {
            @Override
            public X509Certificate[] getAcceptedIssuers() {
                return new X509Certificate[0];
            }

            @Override
            public void checkClientTrusted(X509Certificate[] chain, String authType) {
            }

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String authType) {
            }
        };
    }

    private static X509KeyManager x509KeyManager() {
        return new X509KeyManager() {
            @Override
            public String[] getClientAliases(String keyType, java.security.Principal[] issuers) {
                return null;
            }

            @Override
            public String chooseClientAlias(String[] keyType, java.security.Principal[] issuers, java.net.Socket socket) {
                return null;
            }

            @Override
            public String[] getServerAliases(String keyType, java.security.Principal[] issuers) {
                return null;
            }

            @Override
            public String chooseServerAlias(String keyType, java.security.Principal[] issuers, java.net.Socket socket) {
                return null;
            }

            @Override
            public java.security.PrivateKey getPrivateKey(String alias) {
                return null;
            }

            @Override
            public X509Certificate[] getCertificateChain(String alias) {
                return null;
            }
        };
    }
}
