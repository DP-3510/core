# SslSetter

`core.setters.SslSetter` — Spring `@Configuration` implementing
`WebServerFactoryCustomizer<TomcatServletWebServerFactory>`. Applies
`NetworkConfigurations` (port, SSL, stores, alias, protocols) and the
`SecretManager` passwords to the embedded Tomcat. When `mTLS_ENABLED=true`, it also maps the
connector client authentication mode to `ClientAuth.NEED`, so a client certificate is required
during the TLS handshake.

Consuming applications must include `core` in the component scan:

```java
@SpringBootApplication(scanBasePackages = {"your.app", "core"})
```

or `@Import(core.setters.SslSetter.class)`. Without it Tomcat starts on its default port with
SSL off — this is the most common integration mistake.

When `NetworkConfigurations` is `null` (module not built) the customizer returns without
touching the factory.
