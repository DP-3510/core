# SslSetterModule

`io.github.dp3510.core.setters.SslSetterModule` — Spring `@Configuration` implementing
`WebServerFactoryCustomizer<TomcatServletWebServerFactory>`. Applies
`NetworkModule` (port, SSL, stores, alias, protocols) and the
`SecretManagerModule` passwords to the embedded Tomcat. When `NETWORK_MODULE_MTLS_ENABLED=true`, it also maps the
connector client authentication mode to `ClientAuth.NEED`, so a client certificate is required
during the TLS handshake.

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

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
