# HTTP clients

`io.github.dp3510.core.builders.clients` — three builders, all gated by `ClientsConfigurations` build flags.

| Builder | Product | Needs |
|---------|---------|-------|
| `CustomHttpClientBuilder` | mTLS `HttpClient` with client certificate | `BUILD_CUSTOM_HTTP_CLIENT=true`, `SSL_ENABLED=true`, valid stores + passwords in `SecretManager`; protocol from `CUSTOM_HTTP_CLIENT_TLS_VERSION` |
| `DefaultHttpClientBuilder` | standard secure JDK `HttpClient` | `BUILD_DEFAULT_HTTP_CLIENT=true`; protocol from `DEFAULT_HTTP_CLIENT_TLS_VERSION` |
| `TrustEveryOneHttpClientBuilder` | development-only `HttpClient` trusting **any** certificate | `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=true`; protocol from `TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION` |

Fetch them through `ModuleManager.getCustomHttpClient()`, `getDefaultHttpClient()`, and
`getTrustEveryOneHttpClient()` — `null` when not built. Disabled clients are cleared when
`buildHttpClients()` runs.

TLS versions are validated (`TLSv1.2` or `TLSv1.3`) and are honored by the builders. Secure custom
and default clients use the default JDK endpoint identification; the trust-all builder explicitly
disables hostname verification and must not be used in production.
