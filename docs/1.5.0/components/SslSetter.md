# SslSetter

`io.github.dp3510.core.setters.SslSetter` — Spring `@Configuration` implementing
`WebServerFactoryCustomizer<TomcatServletWebServerFactory>`. Applies
`NetworkConfigurations` (port, SSL, stores, alias, protocols) and the
`SecretManager` passwords to the embedded Tomcat.

Consuming applications must include `core` in the component scan:

```java
@SpringBootApplication(scanBasePackages = {"your.app", "io.github.dp3510.core"})
```

or `@Import(io.github.dp3510.core.setters.SslSetter.class)`. Without it Tomcat starts on its default port with
SSL off — this is the most common integration mistake.

When `NetworkConfigurations` is `null` (module not built) the customizer returns without
touching the factory.
