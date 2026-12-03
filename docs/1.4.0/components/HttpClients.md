# HTTP clients

`core.builders.clients` — three builders, all gated by `ClientsConfigurations` build flags.

| Builder | Product | Needs |
|---------|---------|-------|
| `CustomHttpClientBuilder` | mTLS `HttpClient` with client certificate | `BUILD_CUSTOM_HTTP_CLIENT=true`, `SSL_ENABLED=true`, valid stores + both passwords in `SecretManager`; protocols from network `TLS_VERSION` |
| `DefaultHttpClientBuilder` | plain JDK `HttpClient` | `BUILD_DEFAULT_HTTP_CLIENT=true` |
| `TrustEveryOneHttpClientBuilder` | `HttpClient` trusting **any** certificate | `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=true`; protocol from `TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION` |

Fetch them via `ModuleManager.getCustomHttpClient()`, `getDefaultHttpClient()`,
`getTrustEveryOneHttpClient()` — `null` when not built.

`CUSTOM_HTTP_CLIENT_TLS_VERSION` and `DEFAULT_HTTP_CLIENT_TLS_VERSION` are parsed and stored
but not consumed by the builders — see [known-issues](../known-issues.md).
