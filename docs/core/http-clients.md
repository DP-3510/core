# HTTP clients (DEFAULT / CUSTOM / TRUST_EVERY_ONE)

**Source:** `io.github.dp3510.core.builders.clients`, `io.github.dp3510.core.modules`, `io.github.dp3510.core.builders.env.modules` — `DefaultHttpClientBuilder`, `CustomHttpClientBuilder`, `TrustEveryOneHttpClientBuilder`, `ClientsModule`, `ClientsModuleBuilder`
**API surface:** internal — clients are shared `java.net.http.HttpClient` instances held by `ModuleManagerModule.HttpClientModules`; consumers fetch them via `ModuleManager.get{Custom,Default,TrustEveryOne,Preferred}HttpClient()`
**Audience:** consumers, operators, contributors

## Purpose

`CLIENTS_MODULE` configures up to three shared `java.net.http.HttpClient`
instances, built during bootstrap by `ModuleBuilderControllerModule` under the
registry keys `default-http-client`, `custom-http-client`, and
`trust-every-one-http-client`. Each client has its own build flag, connect
timeout, and TLS version; the custom client additionally binds the
keystore/truststore material from `NETWORK_MODULE` + the secret store. The
insecure trust-every-one client exists only as an explicit opt-in fallback.
Per-class page:
[network/HttpClients.md](network/HttpClients.md); per-var
pages under [reference/configuration/variables/clients/](../reference/configuration/variables/clients/).

## The three clients

| Client | Builder | TLS material | Build default (`BUILD_*`) |
|--------|---------|--------------|---------------------------|
| `DEFAULT_HTTP_CLIENT` | `DefaultHttpClientBuilder` | JVM-default truststore; `SSLParameters` pins `DEFAULT_HTTP_CLIENT_TLS_VERSION` and sets endpoint identification `HTTPS` | `true` |
| `CUSTOM_HTTP_CLIENT` | `CustomHttpClientBuilder` | `NETWORK_MODULE_TRUST_STORE_PATH`/`NETWORK_MODULE_TRUST_STORE_TYPE` truststore + optional mTLS key managers (`KEY_STORE_*`) via `SSLContext(NETWORK_MODULE_SSL_CONTEXT_NAME)`; `HTTP_2` version; endpoint identification `HTTPS` | `false` |
| `TRUST_EVERY_ONE_HTTP_CLIENT` | `TrustEveryOneHttpClientBuilder` | trust-all `X509TrustManager` **and** always-true OkHttp `HostnameVerifier` via `TrustEveryOneHttpClientImpl` (an OkHttp-backed `java.net.http.HttpClient` adapter) — chain **and** hostname/SAN verification OFF | `false` |

`CustomHttpClientBuilder` prerequisites (any failure → `WARNING` error result,
client stays `null`): `CLIENTS_MODULE` + `NETWORK_MODULE` built,
`BUILD_CUSTOM_HTTP_CLIENT`, `NETWORK_MODULE_SSL_ENABLED`, `LxSecretStoreInt` registered,
`NETWORK_MODULE_TRUST_STORE_PWD` present, and `NETWORK_MODULE_KEY_STORE_PWD` present when `NETWORK_MODULE_MTLS_ENABLED`.
Keystore passwords are `char[]` fetched via `secretManager.get` and zeroed in
`finally`. `TrustEveryOneHttpClientBuilder` logs its success at
`LogStatus.SECURITY` with an explicit "must never be used in production"
warning.

## Usage

Clients are shared `java.net.http.HttpClient` instances — fetch the preferred
one (or a specific client) and hand it to code that needs raw HTTP access,
e.g. a pinned `NetworkRequestSenderModule`:

```java
import io.github.dp3510.core.core.ModuleManager;
import java.net.http.HttpClient;

HttpClient preferred = ModuleManager.getPreferredHttpClient(); // CUSTOM → DEFAULT → TRUST_EVERY_ONE → null
HttpClient custom    = ModuleManager.getCustomHttpClient();    // null unless BUILD_CUSTOM_HTTP_CLIENT built it
```

For ordinary outbound calls prefer `ModuleManager.getNetworkClient()`
(`LxNetworkClientInt`), which resolves the preferred client per send — see
[network-request-sender.md](network-request-sender.md).

## Configuration

All knobs parsed by `builders/env/modules/ClientsModuleBuilder.java` into
`modules/ClientsModule.java`. Per-client columns share the same three env
families (`CUSTOM_HTTP_CLIENT_*`, `DEFAULT_HTTP_CLIENT_*`,
`TRUST_EVERY_ONE_HTTP_CLIENT_*`):

| Variable family | Default | Since | Notes |
|-----------------|---------|-------|-------|
| `*_CONNECTION_TIME_OUT_MS` | `5000` | 2.0 | `HttpClient.connectTimeout`. |
| `*_TLS_VERSION` | `TLSv1.3` | 2.0 | Pinned via `SSLParameters.setProtocols` (custom/default) or the OkHttp `ConnectionSpec` (trust-every-one). |
| `BUILD_*_HTTP_CLIENT` | custom `false`, default `true`, trust-every-one `false` | 2.0 | Gates whether the client is built at all. |
| `TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE` | `false` | 2.0 | Second explicit opt-in (SEC-001): the trust-every-one build is refused unless **both** `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT` and this flag are `true`, in every environment. |
| `*_HTTP_CLIENT_FALLBACK_ENABLED` | custom `true`, default `true`, trust-every-one `false` | 2.0 | Consumed by `NetworkSecretsLoaderModule`'s Vault fetch chain, not by the builders. |

Shared request knobs (same builder):

| Variable | Default | Since | Notes |
|----------|---------|-------|-------|
| `HTTP_REQUESTS_TIME_OUT_MS` | `30000` | 2.0 | Default `trySend` timeout (headers window). |
| `HTTP_RESPONSE_MAX_BODY_BYTES` | `1073741824` (1 GiB) | 2.0 | Body cap — see [network-request-sender.md](network-request-sender.md). |
| `HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES` | `1073741824` (1 GiB) | 2.0 | Aggregate in-flight body budget across all concurrent reads — see [network-request-sender.md](network-request-sender.md). |
| `HTTP_REQUESTS_RETRY_DELAY_MS` / `_BACKOFF_BASE_MS` / `_BACKOFF_MAX_MS` / `_JITTER_MS` | `0` | 2.0 | Retry timing; all-zero = historical fixed-delay behavior. |
| `HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES` | empty | 2.0 | Stage-tag allowlist; empty = all retryable. |

Framework fallback when `CLIENTS_MODULE` is absent or `ARE_SET=false` (used by
`NetworkSecretsLoaderModule`): custom+default fallbacks enabled,
trust-every-one **disabled**.

## Client selection

`ModuleManager.getPreferredHttpClient()` resolves **CUSTOM → DEFAULT →
TRUST_EVERY_ONE → null** — the no-arg `NetworkRequestSenderModule` calls it per
send, so the sender always tracks rebuilt clients. Disabled clients are stored
as `null` (the build step still succeeds with "not configured to be built").

```java
HttpClient preferred = ModuleManager.getPreferredHttpClient();
HttpClient custom    = ModuleManager.getCustomHttpClient();   // null unless built
```

## Bootstrap ordering

`CoreStarterModule` builds `DEFAULT` and `TRUST_EVERY_ONE` right after
`loadEnvSecrets`, may build `CUSTOM` **early** when `BUILD_CUSTOM_HTTP_CLIENT`
+ SSL + `NETWORK_MODULE_TRUST_STORE_PWD` (+ `NETWORK_MODULE_KEY_STORE_PWD` under mTLS) are already in the
store — so Vault itself can be fetched through the custom client — then runs
`loadRemoteSecrets` (which consumes the client fallback chain), and finally
`buildHttpClientsWithResult()` builds whatever is enabled and not yet built.

## Behavior notes

- `ClientsModule` is not a seeded module — it only exists after
  `ClientsModuleBuilder` runs during `buildAdditionalModules`; the builders
  then read its `ARE_SET=true` fields. If the module is absent,
  `buildHttpClientsWithResult` fails bootstrap, while
  `NetworkSecretsLoaderModule` applies the documented secure defaults
  (custom+default on, trust-every-one off).
- The trust-every-one client disables **both** chain validation and hostname
  verification. The builder constructs `TrustEveryOneHttpClientImpl`
  (`tools/network`) — a `java.net.http.HttpClient` subclass backed by OkHttp —
  because the stock JDK client always enforced HTTPS SAN/hostname verification
  even with endpoint identification disabled, so the previous implementation was
  never actually trust-all. The SEC-001 double opt-in
  (`BUILD_TRUST_EVERY_ONE_HTTP_CLIENT` **and** `TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE`)
  is unchanged, the `SECURITY`-level build/use logs are unchanged, and the
  `DEFAULT`/`CUSTOM` clients are unaffected (still plain JDK clients with
  endpoint identification `HTTPS`). Adapter limitations: response bodies are
  fully buffered before the caller's `BodyHandler` sees them,
  `HttpResponse.sslSession()` returns empty, HTTP/2 push promises are
  unsupported, the returned `CookieManager` is not wired into the transport,
  and redirects are never followed (JDK `Redirect.NEVER` parity). Its use is
  always logged at `SECURITY` level by consumers
  (e.g. `NetworkSecretsLoaderModule` logs when Vault secrets arrive through it).
- `NETWORK_MODULE_SSL_CONTEXT_NAME` default is `"TLS"` (from `NetworkModuleBuilder`),
  `NETWORK_MODULE_KEY_STORE_TYPE`/`NETWORK_MODULE_TRUST_STORE_TYPE` default `"PKCS12"`.

## Diagrams

Build and selection wiring (verified against `ModuleBuilderControllerModule` and
`ModuleManager.getPreferredHttpClient`):

```mermaid
flowchart TD
    A["buildAdditionalModules registers builders for vault-module, network-module, clients-module"] --> B["buildDefaultHttpClient when BUILD_DEFAULT_HTTP_CLIENT (default true)"]
    B --> C["buildTrustEveryOneHttpClient when BUILD_TRUST_EVERY_ONE_HTTP_CLIENT + TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE (both default false)"]
    C --> D["early CUSTOM attempt: BUILD_CUSTOM_HTTP_CLIENT + NETWORK_MODULE_SSL_ENABLED + TRUST_STORE_PWD secret present (+ KEY_STORE_PWD when NETWORK_MODULE_MTLS_ENABLED)"]
    D --> E["loadRemoteSecrets consumes CUSTOM to DEFAULT to TRUST_EVERY_ONE fallback chain"]
    E --> F["buildHttpClientsWithResult builds every enabled client not yet built; CUSTOM needs full prerequisites"]
    F --> G["initNetworkClient registers the network-request-sender fixed root"]
    H["getPreferredHttpClient per send"] --> I{"CUSTOM built?"}
    I -- "yes" --> J["use CUSTOM_HTTP_CLIENT"]
    I -- "no" --> K{"DEFAULT built?"}
    K -- "yes" --> L["use DEFAULT_HTTP_CLIENT"]
    K -- "no" --> M{"TRUST_EVERY_ONE built?"}
    M -- "yes" --> N["use TRUST_EVERY_ONE_HTTP_CLIENT"]
    M -- "no" --> O["null — sender fails validation before any send"]
```

## Related

- [network/HttpClients.md](network/HttpClients.md),
  [network/SslSetterModule.md](network/SslSetterModule.md)
- [reference/configuration/variables/clients/](../reference/configuration/variables/clients/) (20 per-var pages),
  [reference/configuration/variables/network/](../reference/configuration/variables/network/) (SSL/mTLS vars)
- [network-request-sender.md](network-request-sender.md),
  [secrets-management.md](secrets-management.md),
  [environment-and-module-builders.md](environment-and-module-builders.md)
- [`expl/` consumer examples](../../expl/) for mTLS client setups

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-19
