# SslSetterModule

`io.github.dp3510.core.setters.SslSetterModule` — Spring `@Configuration` implementing
`WebServerFactoryCustomizer<TomcatServletWebServerFactory>`. Applies
`NetworkModule` (port, SSL, stores, alias, protocols) and the
`SecretManagerModule` passwords to the embedded Tomcat. When `NETWORK_MODULE_MTLS_ENABLED=true`, the
connector's certificate verification is set to `required`, so a client certificate is required
during the TLS handshake.

Since secret-zero s5 the module no longer uses Spring Boot's `Ssl` bean (its `String` password
setters forced unwipeable `String` copies): it loads the keystores and builds the `SSLContext`
itself via `tools.network.TlsContextSupport` with `char[]` password material, then registers a
connector customizer that enables HTTPS and hands Tomcat the pre-built context through
`tools.network.CoreTlsSSLImplementation` — no password `String` reaches Tomcat. Remaining
residuals are JVM/TLS-internal copies outside core's control.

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
