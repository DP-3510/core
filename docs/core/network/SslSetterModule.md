# SslSetterModule

`io.github.dp3510.core.setters.SslSetterModule` — Spring `@Configuration` implementing
`WebServerFactoryCustomizer<TomcatServletWebServerFactory>`. Applies
`NetworkModule` (port, SSL, stores, alias, protocols) and the
`SecretManagerModule` passwords to the embedded Tomcat. When `NETWORK_MODULE_MTLS_ENABLED=true`, it sets the
connector's certificate verification to `required`, so a client certificate is required
during the TLS handshake.

**TLS wiring (secret-zero s5):** the module no longer uses Spring Boot's `Ssl` bean — its
`setKeyStorePassword(String)`/`setTrustStorePassword(String)` API forced keystore and
truststore passwords into unwipeable `String`s retained for the process lifetime. Instead it:

1. fetches `KEY_STORE_PWD`/`TRUST_STORE_PWD` as `char[]` from `LxSecretStoreInt` (defensive
   copies owned and wiped by `customize` in `finally` on every path);
2. loads the `KeyStore`s and builds key/trust managers plus the `SSLContext` itself via
   `tools.network.TlsContextSupport` — password material exists only as `char[]` inside
   `KeyStore.load`/`KeyManagerFactory.init` (a configured `NETWORK_MODULE_KEY_STORE_ALIAS`
   wraps the key manager in Tomcat's `JSSEKeyManager`, the same wrapper Tomcat applies for
   `certificateKeyAlias`);
3. registers a connector customizer that enables HTTPS on the protocol handler, installs an
   `SSLHostConfig` carrying a `CoreTlsSSLImplementation.CoreTlsCertificate`, and points the
   connector at `CoreTlsSSLImplementation` — Tomcat consumes the pre-built context and never
   opens the stores itself, so no password `String` reaches Tomcat.

Remaining residuals are the JVM/TLS floor: internal copies inside `KeyStore.load`,
`SSLContext` and Tomcat/JVM crypto are outside core's control (see
[core/secret-lifecycle.md](../secret-lifecycle.md)).

Consuming applications should prefer compile-time-safe import of the customizer:

```java
import io.github.dp3510.core.setters.SslSetterModule;
import org.springframework.context.annotation.Import;

@Import(SslSetterModule.class)
@SpringBootApplication
public class Application {
}
```

Component scanning can be used instead, but the core package string must be exactly
`io.github.dp3510.core`:

```java
@SpringBootApplication(scanBasePackages = {"your.app", "io.github.dp3510.core"})
```

A stale scan string such as `"core"` still compiles because it is only text, but it silently leaves
`SslSetterModule` unregistered, so core's port/SSL customization is not applied. Without other Spring
configuration, Tomcat starts on its default port with SSL off — this is the most common integration
mistake.

When `NetworkModule` is `null` (module not built) the customizer returns without
touching the factory.

**Last verified:** 2.0.0 — 2026-12-23
