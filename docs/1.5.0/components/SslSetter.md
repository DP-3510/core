# SslSetter

`io.github.dp3510.core.setters.SslSetter` — Spring `@Configuration` implementing
`WebServerFactoryCustomizer<TomcatServletWebServerFactory>`. Applies
`NetworkConfigurations` (port, SSL, stores, alias, protocols) and the
`SecretManager` passwords to the embedded Tomcat. When `mTLS_ENABLED=true`, it also maps the
connector client authentication mode to `ClientAuth.NEED`, so a client certificate is required
during the TLS handshake.

Consuming applications should prefer compile-time-safe import of the customizer:

```java
import io.github.dp3510.core.setters.SslSetter;
import org.springframework.context.annotation.Import;

@Import(SslSetter.class)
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
`SslSetter` unregistered, so core's port/SSL customization is not applied. Without other Spring
configuration, Tomcat starts on its default port with SSL off — this is the most common integration
mistake.

When `NetworkConfigurations` is `null` (module not built) the customizer returns without
touching the factory.
