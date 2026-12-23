# HTTP clients

`io.github.dp3510.core.builders.clients` — three builders, all gated by `ClientsModule` build flags.

| Builder | Product | Needs |
|---------|---------|-------|
| `CustomHttpClientBuilder` | TLS `HttpClient` on the shared OkHttp transport; one-way TLS by default or mTLS when `NETWORK_MODULE_MTLS_ENABLED=true` | `BUILD_CUSTOM_HTTP_CLIENT=true`, `NETWORK_MODULE_SSL_ENABLED=true`, a valid truststore and `TRUST_STORE_PWD` in `SecretManagerModule`; a valid keystore and `KEY_STORE_PWD` are additionally required only for mTLS; protocol from `CUSTOM_HTTP_CLIENT_TLS_VERSION` |
| `DefaultHttpClientBuilder` | standard secure `HttpClient` on the shared OkHttp transport (platform trust material) | `BUILD_DEFAULT_HTTP_CLIENT=true`; protocol from `DEFAULT_HTTP_CLIENT_TLS_VERSION` |
| `TrustEveryOneHttpClientBuilder` | development-only `HttpClient` trusting **any** certificate **and** any hostname — an OkHttp-backed `java.net.http.HttpClient` adapter (`TrustEveryOneHttpClientImpl`) that genuinely bypasses both chain and SAN/hostname verification | `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=true` **and** `TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE=true` (double opt-in, SEC-001); protocol from `TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION` |

Fetch them through `ModuleManager.getCustomHttpClient()`, `getDefaultHttpClient()`, and
`getTrustEveryOneHttpClient()` — `null` when not built. Disabled clients are cleared when
`buildHttpClientsWithResult()` runs.

## Custom-client TLS requirement matrix

The custom client builder uses this matrix after `BUILD_CUSTOM_HTTP_CLIENT=true` is requested:

| `NETWORK_MODULE_SSL_ENABLED` | `NETWORK_MODULE_MTLS_ENABLED` | `NETWORK_MODULE_TRUST_STORE_PWD` | `NETWORK_MODULE_KEY_STORE_PWD` | Builder result |
|---------------|----------------|-------------------|-----------------|----------------|
| `false` | any | any | any | not built; SSL is required |
| `true` | `false` | missing | any | not built; truststore password is required |
| `true` | `false` | present | any | one-way TLS client; no client-certificate key managers are installed |
| `true` | `true` | missing | any | not built; truststore password is required |
| `true` | `true` | present | missing | not built; keystore password is required for mTLS |
| `true` | `true` | present | present | mTLS client with client-certificate key managers |

A readable truststore file is required in every successful custom-client case. A readable keystore file
is required only in the mTLS rows. `NETWORK_MODULE_SSL_CONTEXT_NAME` selects the `SSLContext` name used by the custom
client and defaults to `TLS`; it must name a context supported by the JVM when the client is built.

This matrix describes `CustomHttpClientBuilder` itself. Network configuration parsing still reads both
store path values whenever `NETWORK_MODULE_SSL_ENABLED=true`, the environment network-secret loader attempts to load
both store passwords when SSL is enabled and Vault is disabled, and `SslSetterModule` uses both stores for
server-side SSL wiring. Do not interpret one-way custom-client behavior as removing those separate
server/bootstrap requirements.

TLS versions are validated (`TLSv1.2` or `TLSv1.3`) and are honored by the builders. All three
clients are OkHttp-backed `java.net.http.HttpClient` adapters (`OkHttpHttpClientImpl`, shared
`HTTP_CLIENT_*` transport knobs — see [../http-clients.md](../http-clients.md)); secure custom
and default clients report HTTPS endpoint identification via `sslParameters()` while OkHttp
performs its own hostname verification. The trust-all builder produces a
`java.net.http.HttpClient` adapter (`TrustEveryOneHttpClientImpl`) whose always-true
`HostnameVerifier` genuinely disables hostname/SAN verification — the stock JDK client always
enforced it, so the previous trust-all build was never actually trust-all. The SEC-001 double
opt-in and `SECURITY` logs are unchanged; the client must not be used in production.

**Last verified:** 2.0.0 — 2026-12-23
