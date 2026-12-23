package io.github.dp3510.core.tools.network;
// java
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;
import javax.net.ssl.KeyManager;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509KeyManager;
import javax.net.ssl.X509TrustManager;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Shared TLS material assembly for core's TLS consumers
 * ({@code CustomHttpClientBuilder} client side, {@code SslSetterModule}
 * embedded-Tomcat server side).
 *
 * <p>Password material stays {@code char[]} end to end: keystore and
 * truststore passwords are handed to {@link KeyStore#load} and
 * {@link KeyManagerFactory#init} as {@code char[]} and are NEVER copied
 * into {@code String}. Callers keep ownership of every {@code char[]}
 * they pass in and MUST wipe them after the last use (the helpers retain
 * nothing).
 *
 * <p>The helpers throw {@link GeneralSecurityException} and
 * {@link IOException} — the unavoidable crypto/IO boundary — and callers
 * convert them into {@link ProcessingResult} at their own boundary,
 * exactly like the pre-extraction inline code did.
 */
public final class TlsContextSupport {

    private TlsContextSupport() {
    }

    /**
     * Loads a {@link KeyStore} from {@code path} using the
     * {@code char[]} {@code password}. The password array is not retained
     * and not wiped here — wipe ownership stays with the caller.
     *
     * @param path file system path of the store
     * @param type store type (e.g. {@code PKCS12}, {@code JKS})
     * @param password store password as {@code char[]}; may be
     *        {@code null} for stores that do not need one
     * @return the loaded key store
     * @throws GeneralSecurityException when the store type is unknown or
     *         the store cannot be parsed
     * @throws IOException when the store file cannot be read
     */
    public static KeyStore loadKeyStore(
        String path,
        String type,
        char[] password
    ) throws GeneralSecurityException, IOException {
        KeyStore keyStore = KeyStore.getInstance(type);
        try (InputStream in = new FileInputStream(path)) {
            keyStore.load(in, password);
        }
        return keyStore;
    }

    /**
     * Builds the trust managers for {@code trustStore} using the default
     * {@link TrustManagerFactory} algorithm.
     *
     * @param trustStore the loaded trust store; must not be {@code null}
     * @return the trust managers produced by the factory
     * @throws GeneralSecurityException when the factory cannot be created
     *         or initialized
     */
    public static TrustManager[] buildTrustManagers(
        KeyStore trustStore
    ) throws GeneralSecurityException {
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(trustStore);
        return tmf.getTrustManagers();
    }

    /**
     * Builds the key managers for {@code keyStore} using the default
     * {@link KeyManagerFactory} algorithm. {@code password} is the KEY
     * password (parity with the previous Spring/Tomcat wiring, where the
     * unset key password fell back to the keystore password) and stays
     * {@code char[]} — never converted to {@code String}.
     *
     * @param keyStore the loaded key store; must not be {@code null}
     * @param password key password as {@code char[]}
     * @return the key managers produced by the factory
     * @throws GeneralSecurityException when the factory cannot be created
     *         or initialized (including unrecoverable-key failures)
     */
    public static KeyManager[] buildKeyManagers(
        KeyStore keyStore,
        char[] password
    ) throws GeneralSecurityException {
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(keyStore, password);
        return kmf.getKeyManagers();
    }

    /**
     * Creates the {@link SSLContext} named {@code contextName} (typically
     * {@code "TLS"}) initialized with the given managers and no secure
     * random source (JVM default).
     *
     * @param contextName SSLContext protocol name
     * @param keyManagers key managers; may be {@code null} for a
     *        trust-only context
     * @param trustManagers trust managers; may be {@code null} for the
     *        JVM default trust managers
     * @return the initialized SSL context
     * @throws GeneralSecurityException when the context cannot be created
     *         or initialized
     */
    public static SSLContext buildSslContext(
        String contextName,
        KeyManager[] keyManagers,
        TrustManager[] trustManagers
    ) throws GeneralSecurityException {
        SSLContext sslContext = SSLContext.getInstance(contextName);
        sslContext.init(keyManagers, trustManagers, null);
        return sslContext;
    }

    /**
     * Selects the single DISTINCT {@link X509TrustManager} from the
     * {@link TrustManagerFactory} output. Zero X509 managers or more than
     * one distinct instance FAIL: silently picking one would make the
     * trust decision an implicit check-then-act. The same instance
     * appearing twice still counts as exactly one manager.
     *
     * <p>Identical contract to the historical
     * {@code CustomHttpClientBuilder.selectX509TrustManager}, which now
     * delegates here.
     */
    public static ProcessingResult<X509TrustManager> selectX509TrustManager(
        TrustManager[] trustManagers
    ) {
        List<X509TrustManager> distinct = new ArrayList<>();
        if (trustManagers != null) {
            for (int i = 0; i < trustManagers.length; i++) {
                if (!(trustManagers[i] instanceof X509TrustManager))
                    continue;

                X509TrustManager candidate = (X509TrustManager) trustManagers[i];
                boolean seen = false;
                for (int j = 0; j < distinct.size(); j++) {
                    if (distinct.get(j) == candidate) {
                        seen = true;
                        break;
                    }
                }

                if (!seen)
                    distinct.add(candidate);
            }
        }

        if (distinct.isEmpty()) {
            return ProcessingResult.error(LogStatus.WARNING,
                "the trust manager factory produced no X509TrustManager.");
        }

        if (distinct.size() > 1) {
            return ProcessingResult.error(LogStatus.WARNING,
                "the trust manager factory produced [" + distinct.size() + "] distinct X509TrustManager instances; exactly one is required so the trust decision is never implicit.");
        }

        return ProcessingResult.success(distinct.get(0));
    }

    /**
     * Selects the single DISTINCT {@link X509KeyManager} from the
     * {@link KeyManagerFactory} output, mirroring
     * {@link #selectX509TrustManager}: zero or several distinct X509 key
     * managers FAIL the selection so the credential choice is never
     * implicit.
     */
    public static ProcessingResult<X509KeyManager> selectX509KeyManager(
        KeyManager[] keyManagers
    ) {
        List<X509KeyManager> distinct = new ArrayList<>();
        if (keyManagers != null) {
            for (int i = 0; i < keyManagers.length; i++) {
                if (!(keyManagers[i] instanceof X509KeyManager))
                    continue;

                X509KeyManager candidate = (X509KeyManager) keyManagers[i];
                boolean seen = false;
                for (int j = 0; j < distinct.size(); j++) {
                    if (distinct.get(j) == candidate) {
                        seen = true;
                        break;
                    }
                }

                if (!seen)
                    distinct.add(candidate);
            }
        }

        if (distinct.isEmpty()) {
            return ProcessingResult.error(LogStatus.WARNING,
                "the key manager factory produced no X509KeyManager.");
        }

        if (distinct.size() > 1) {
            return ProcessingResult.error(LogStatus.WARNING,
                "the key manager factory produced [" + distinct.size() + "] distinct X509KeyManager instances; exactly one is required so the credential choice is never implicit.");
        }

        return ProcessingResult.success(distinct.get(0));
    }
}
