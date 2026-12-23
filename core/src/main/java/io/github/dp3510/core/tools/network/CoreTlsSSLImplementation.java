package io.github.dp3510.core.tools.network;
// java
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSessionContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509KeyManager;
import javax.net.ssl.X509TrustManager;
// mvn
import org.apache.tomcat.util.net.SSLHostConfig;
import org.apache.tomcat.util.net.SSLHostConfigCertificate;
import org.apache.tomcat.util.net.SSLImplementation;
import org.apache.tomcat.util.net.SSLSupport;
import org.apache.tomcat.util.net.SSLUtil;
import org.apache.tomcat.util.net.jsse.JSSEImplementation;
// own

/**
 * Tomcat {@link SSLImplementation} that serves TLS material core built
 * itself with {@code char[]} passwords ({@link TlsContextSupport}).
 *
 * <p>Why this exists (secret-zero s5): Tomcat's own store-opening path
 * only accepts {@code String} passwords
 * ({@code SSLHostConfigCertificate.setCertificateKeystorePassword},
 * {@code SSLHostConfig.setTruststorePassword}), and its
 * {@code KeyManagerFactory.init} key password is derived from those same
 * {@code String} fields — a pre-loaded {@code java.security.KeyStore}
 * alone is NOT sufficient because {@code kmf.init(keyStore, null)} fails
 * for PKCS12 stores whose key password equals the store password
 * (verified against Tomcat 11.0.27 {@code SSLUtilBase.getKeyManagers}
 * and the JDK). Handing Tomcat a pre-built
 * {@code javax.net.ssl.SSLContext} through a custom {@link SSLUtil} keeps
 * every password as {@code char[]} inside {@code KeyStore.load} /
 * {@code KeyManagerFactory.init} and out of every {@code String} Tomcat
 * retains.
 *
 * <p>Installed per connector via
 * {@code AbstractHttp11Protocol.setSslImplementationName(
 * CoreTlsSSLImplementation.class.getName())}; Tomcat instantiates it
 * reflectively with a public no-arg constructor.
 *
 * <p>Certificates that are NOT {@link CoreTlsCertificate} (e.g. added by
 * other customizers) fall back to the standard {@link JSSEImplementation}
 * behavior, so this implementation is safe to install connector-wide.
 */
public class CoreTlsSSLImplementation extends SSLImplementation {

    private final JSSEImplementation jsseDelegate = new JSSEImplementation();

    @Override
    public SSLSupport getSSLSupport(
        SSLSession session,
        Map<String, List<String>> socketWrapper
    ) {
        return jsseDelegate.getSSLSupport(session, socketWrapper);
    }

    @Override
    public SSLUtil getSSLUtil(
        SSLHostConfigCertificate certificate
    ) {
        if (certificate instanceof CoreTlsCertificate coreTlsCertificate)
            return new CoreTlsSSLUtil(coreTlsCertificate);

        return jsseDelegate.getSSLUtil(certificate);
    }

    /**
     * {@link SSLHostConfigCertificate} carrying the core-built TLS
     * material. {@link CoreTlsSSLImplementation#getSSLUtil} recognizes
     * this type and returns {@link CoreTlsSSLUtil} instead of letting
     * Tomcat re-open stores or re-derive key passwords.
     *
     * <p>The certificate deliberately leaves every Tomcat password/store
     * FILE field unset: nothing here is a {@code String} secret, and
     * Tomcat never consults them for this certificate type.
     */
    public static final class CoreTlsCertificate extends SSLHostConfigCertificate {

        private static final long serialVersionUID = 1L;

        // transient: SSLContext and the manager implementations are not
        // Serializable; the certificate only needs them in-VM
        private final transient SSLContext sslContext;
        private final transient X509KeyManager keyManager;
        private final transient X509TrustManager trustManager;

        public CoreTlsCertificate(
            SSLHostConfig sslHostConfig,
            SSLContext sslContext,
            X509KeyManager keyManager,
            X509TrustManager trustManager
        ) {
            super(sslHostConfig, SSLHostConfigCertificate.DEFAULT_TYPE);
            // Tomcat's SSLHostConfigCertificate constructor defaults
            // certificateKeystorePassword to the public "changeit"
            // placeholder and certificateKeystoreFile to
            // "$user.home/.keystore"; null both out so this certificate
            // literally carries no Tomcat String password/store-file
            // field. Neither is ever consulted on the CoreTls path —
            // CoreTlsSSLUtil serves the pre-built SSLContext — this is
            // contract hygiene, not secret handling.
            setCertificateKeystorePassword(null);
            setCertificateKeystoreFile(null);
            this.sslContext = sslContext;
            this.keyManager = keyManager;
            this.trustManager = trustManager;
        }

        public SSLContext getCoreSslContext() {
            return sslContext;
        }

        public X509KeyManager getCoreKeyManager() {
            return keyManager;
        }

        public X509TrustManager getCoreTrustManager() {
            return trustManager;
        }
    }

    /**
     * {@link SSLUtil} that hands Tomcat the already-initialized
     * {@code javax.net.ssl.SSLContext} via
     * {@code SSLUtil.createSSLContext(javax.net.ssl.SSLContext,
     * X509KeyManager, X509TrustManager)} — Tomcat's internal
     * {@code SSLContextWrapper}, whose {@code init(...)} is a no-op, so
     * the context core initialized with {@code char[]} passwords is used
     * exactly as built.
     *
     * <p>{@link #getEnabledProtocols()} and {@link #getEnabledCiphers()}
     * return the {@link SSLHostConfig}-configured values filtered to what
     * the context actually supports, mirroring JSSE behavior; the
     * endpoint writes them back onto the host config on first use, so the
     * round-trip is idempotent.
     */
    static final class CoreTlsSSLUtil implements SSLUtil {

        private final SSLHostConfig sslHostConfig;
        private final CoreTlsCertificate certificate;

        CoreTlsSSLUtil(
            CoreTlsCertificate certificate
        ) {
            this.certificate = certificate;
            this.sslHostConfig = certificate.getSSLHostConfig();
        }

        @Override
        public org.apache.tomcat.util.net.SSLContext createSSLContext(
            List<String> negotiableProtocols
        ) {
            return SSLUtil.createSSLContext(
                certificate.getCoreSslContext(),
                certificate.getCoreKeyManager(),
                certificate.getCoreTrustManager()
            );
        }

        @Override
        public KeyManager[] getKeyManagers() {
            return new KeyManager[] { certificate.getCoreKeyManager() };
        }

        @Override
        public TrustManager[] getTrustManagers() {
            return new TrustManager[] { certificate.getCoreTrustManager() };
        }

        @Override
        public void configureSessionContext(
            SSLSessionContext context
        ) {
            // mirrors SSLUtilBase.configureSessionContext
            if (sslHostConfig.getSessionCacheSize() >= 0)
                context.setSessionCacheSize(sslHostConfig.getSessionCacheSize());
            if (sslHostConfig.getSessionTimeout() >= 0)
                context.setSessionTimeout(sslHostConfig.getSessionTimeout());
        }

        @Override
        public String[] getEnabledProtocols() {
            // mirrors SSLUtilBase: the endpoint writes this result back
            // onto SSLHostConfig.enabledProtocols, so it MUST be the
            // resolved (configured ∩ implemented) list — never the raw
            // supported list, which would silently widen the restriction
            return getEnabled(
                "protocols",
                sslHostConfig.getProtocols(),
                java.util.Arrays.asList(
                    certificate.getCoreSslContext().getSupportedSSLParameters().getProtocols()));
        }

        @Override
        public String[] getEnabledCiphers() {
            // mirrors SSLUtilBase: JSSE cipher names derived from the
            // configured cipher string (Tomcat default
            // "HIGH:!aNULL:!eNULL:!DES:!RC4:!MD5:!kRSA" + the TLS 1.3
            // suite) intersected with what the context supports. Returning
            // the raw supported cipher suites here would re-enable the
            // RSA key-transport and legacy suites the default excludes.
            return getEnabled(
                "ciphers",
                sslHostConfig.getJsseCipherNames(),
                java.util.Arrays.asList(
                    certificate.getCoreSslContext().getSupportedSSLParameters().getCipherSuites()));
        }

        // faithful port of SSLUtilBase.getEnabled(name, log, warn,
        // configured, implemented): implemented empty -> configured
        // as-is; otherwise configured ∩ implemented; an empty
        // intersection fails loudly like the JSSE path
        // (sslUtilBase.noneSupported) instead of silently disabling the
        // restriction
        private static String[] getEnabled(
            String label,
            java.util.Collection<String> configured,
            java.util.Collection<String> implemented
        ) {
            if (implemented.isEmpty())
                return configured.toArray(new String[0]);

            List<String> enabled = new ArrayList<>(configured);
            enabled.retainAll(implemented);
            if (enabled.isEmpty())
                throw new IllegalArgumentException(
                    "None of the configured " + label + " are supported by the SSL context.");

            return enabled.toArray(new String[0]);
        }
    }
}
