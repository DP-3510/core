# HTTP clients (DEFAULT / CUSTOM / TRUST_EVERY_ONE)

**Source:** `io.github.dp3510.core.builders.clients`, `io.github.dp3510.core.modules`, `io.github.dp3510.core.builders.variables.modules` — `DefaultHttpClientBuilder`, `CustomHttpClientBuilder`, `TrustEveryOneHttpClientBuilder`, `ClientsModule`, `ClientsModuleBuilder`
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
**All three clients are OkHttp-backed adapters** (`OkHttpHttpClientImpl` — the
public contract stays `java.net.http.HttpClient`; callers never see OkHttp
types). Per-class page:
[network/HttpClients.md](network/HttpClients.md); per-var
pages under [reference/configuration/variables/clients/](../reference/configuration/variables/clients/).

## The three clients

| Client | Builder | TLS material | Build default (`BUILD_*`) |
|--------|---------|--------------|---------------------------|
| `DEFAULT_HTTP_CLIENT` | `DefaultHttpClientBuilder` | OkHttp platform default trust material (the `(SSLSocketFactory, X509TrustManager)` pair stays null); `*_TLS_VERSION` pins the OkHttp `ConnectionSpec`; endpoint identification `HTTPS` is an accessor value only | `true` |
| `CUSTOM_HTTP_CLIENT` | `CustomHttpClientBuilder` | `NETWORK_MODULE_TRUST_STORE_PATH`/`NETWORK_MODULE_TRUST_STORE_TYPE` truststore + optional mTLS key managers (`KEY_STORE_*`) via `SSLContext(NETWORK_MODULE_SSL_CONTEXT_NAME)`; the pinned `(sslContext.getSocketFactory(), trustManager)` pair carries both chain validation and client certs; `*_TLS_VERSION` pins the `ConnectionSpec` | `false` |
| `TRUST_EVERY_ONE_HTTP_CLIENT` | `TrustEveryOneHttpClientBuilder` | trust-all `X509TrustManager` **and** always-true OkHttp `HostnameVerifier` via `TrustEveryOneHttpClientImpl` (a thin `java.net.http.HttpClient` wrapper over `OkHttpHttpClientImpl`) — chain **and** hostname/SAN verification OFF | `false` |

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

All knobs parsed by `builders/variables/modules/ClientsModuleBuilder.java` into
`modules/ClientsModule.java`. Per-client columns share the same three var
families (`CUSTOM_HTTP_CLIENT_*`, `DEFAULT_HTTP_CLIENT_*`,
`TRUST_EVERY_ONE_HTTP_CLIENT_*`):

| Variable family | Default | Since | Notes |
|-----------------|---------|-------|-------|
| `*_CONNECTION_TIME_OUT_MS` | `5000` | 2.0 | `HttpClient.connectTimeout`. |
| `*_TLS_VERSION` | `TLSv1.3` | 2.0 | Pinned via the OkHttp `ConnectionSpec` on all three clients (`sslParameters()` also reports it). |
| `BUILD_*_HTTP_CLIENT` | custom `false`, default `true`, trust-every-one `false` | 2.0 | Gates whether the client is built at all. |
| `TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE` | `false` | 2.0 | Second explicit opt-in (SEC-001): the trust-every-one build is refused unless **both** `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT` and this flag are `true`, in every variables. |
| `*_HTTP_CLIENT_FALLBACK_ENABLED` | custom `true`, default `true`, trust-every-one `false` | 2.0 | Consumed by `NetworkSecretsLoaderModule`'s Vault fetch chain, not by the builders. |

Shared request knobs (same builder):

| Variable | Default | Since | Notes |
|----------|---------|-------|-------|
| `HTTP_REQUESTS_TIME_OUT_MS` | `30000` | 2.0 | Default `trySend` timeout (headers window). |
| `HTTP_RESPONSE_MAX_BODY_BYTES` | `1073741824` (1 GiB) | 2.0 | Body cap — see [network-request-sender.md](network-request-sender.md). |
| `HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES` | `1073741824` (1 GiB) | 2.0 | Aggregate in-flight body budget across all concurrent reads — see [network-request-sender.md](network-request-sender.md). |
| `HTTP_REQUESTS_RETRY_DELAY_MS` / `_BACKOFF_BASE_MS` / `_BACKOFF_MAX_MS` / `_JITTER_MS` | `0` | 2.0 | Retry timing; all-zero = historical fixed-delay behavior. |
| `HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES` | empty | 2.0 | Stage-tag allowlist; empty = all retryable. Includes the `admission` tag for OkHttp async-saturation rejections. |

Shared OkHttp transport knobs (same builder; apply to **all three** clients —
parsed into `ClientsModule.HTTP_CLIENT_*` fields, printed by `$ cli-stats` under
"OkHttp transport", and reloadable via `$ var-set` → `$ rb-modules` →
`$ rb-tools`, which rebuilds and re-places the clients):

| Variable | Default | Since | Notes |
|----------|---------|-------|-------|
| `HTTP_CLIENT_PROTOCOLS` | `h2,http/1.1` | 2.0 | Comma-separated allowlist (`h2`/`http/1.1`, case-insensitive, duplicates removed). `h2` negotiates via TLS ALPN only — cleartext `http://` is always HTTP/1.1 (no h2c upgrade). |
| `HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS` | `5` | 2.0 | OkHttp `ConnectionPool` idle cap; `0` disables idle reuse. `>= 0`, `<= Integer.MAX_VALUE`. |
| `HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS` | `300000` | 2.0 | Idle keep-alive ms; **must be `> 0`** (OkHttp rejects `<= 0`) — use `MAX_IDLE_CONNECTIONS=0` to disable reuse. |
| `HTTP_CLIENT_MAX_REQUESTS` | `64` | 2.0 | Dispatcher `maxRequests` **and** the `sendAsync` admission bound (semaphore permits = queue capacity = dispatcher cap). `> 0`, `<= Integer.MAX_VALUE`. |
| `HTTP_CLIENT_MAX_REQUESTS_PER_HOST` | `5` | 2.0 | Dispatcher per-host cap; effectively `min(value, HTTP_CLIENT_MAX_REQUESTS)`. `> 0`, `<= Integer.MAX_VALUE`. |
| `HTTP_CLIENT_ASYNC_POOL_SIZE` | `16` | 2.0 | Bounded daemon-thread pool for `sendAsync` (threads named `<client>-http-client-async-N`). `> 0`, `<= 1024`. |
| `HTTP_CLIENT_READ_TIMEOUT_MS` | `0` (disabled) | 2.0 | OkHttp socket read timeout; `0` disables (JDK parity). `>= 0`, `<= Integer.MAX_VALUE`. |
| `HTTP_CLIENT_WRITE_TIMEOUT_MS` | `0` (disabled) | 2.0 | OkHttp socket write timeout; `0` disables. `>= 0`, `<= Integer.MAX_VALUE`. |
| `HTTP_CLIENT_CALL_TIMEOUT_MS` | `0` (disabled) | 2.0 | OkHttp whole-call timeout (enqueue → body materialization); per-request `HttpRequest.timeout()` wins. `>= 0`, `<= Integer.MAX_VALUE`. |
| `HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE` | `false` | 2.0 | OkHttp `retryOnConnectionFailure`; `false` = JDK parity — the sender's `HTTP_REQUESTS_RETRY_*` policy is the operator-facing retry. |
| `HTTP_CLIENT_REDIRECT_POLICY` | `NEVER` | 2.0 | `NEVER`/`NORMAL`/`ALWAYS`; `ALWAYS` also follows HTTPS→HTTP downgrades. |
| `HTTP_CLIENT_REQUEST_MAX_BODY_BYTES` | `1073741824` (1 GiB) | 2.0 | Cap on the request-body drain buffer — the adapter buffers every `BodyPublisher` (the JDK client streamed them); oversized bodies now fail (BC note). `> 0`, `<= Integer.MAX_VALUE`. |

The adapter's response-body caps are **not** new knobs — `OkHttpHttpClientConfig`
is fed from the existing `HTTP_RESPONSE_MAX_BODY_BYTES` /
`HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES` fields, so the same values bound the
adapter's materialization read and the sender's downstream re-buffer.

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
`loadVarSecrets`, may build `CUSTOM` **early** when `BUILD_CUSTOM_HTTP_CLIENT`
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
  (`tools/network`) — a `java.net.http.HttpClient` subclass backed by
  `OkHttpHttpClientImpl` — because the stock JDK client always enforced HTTPS
  SAN/hostname verification even with endpoint identification disabled, so the
  previous implementation was never actually trust-all. The SEC-001 double
  opt-in (`BUILD_TRUST_EVERY_ONE_HTTP_CLIENT` **and**
  `TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE`) is unchanged, the `SECURITY`-level
  build/use logs are unchanged, and the `DEFAULT`/`CUSTOM` clients are
  unaffected (still HTTPS endpoint-identification `HTTPS`). Its use is always
  logged at `SECURITY` level by consumers (e.g. `NetworkSecretsLoaderModule`
  logs when Vault secrets arrive through it).
- **OkHttp transport (all three clients).** `DefaultHttpClientBuilder` and
  `CustomHttpClientBuilder` now also produce `OkHttpHttpClientImpl` instances —
  every core HTTP client shares one adapter (`tools/network`), configured per
  client by `builders/clients/OkHttpClientConfigFactory`. Documented adapter
  contract:
  - **Body buffering, both directions, WITH enforced caps.** Request
    `BodyPublisher`s are drained into a `byte[]` capped by
    `HTTP_CLIENT_REQUEST_MAX_BODY_BYTES` (default 1 GiB) before the call is
    enqueued; response bodies are materialized through
    `HttpResponseBodyReaderModule`'s capped+budgeted loop over
    `response.body().byteStream()` — `HTTP_RESPONSE_MAX_BODY_BYTES` and
    `HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES` are enforced **during** the read
    for EVERY `BodyHandler` (this newly bounds `ofString`/`ofByteArray` too —
    previously only the sender's `ofInputStream` re-buffer was capped). Cap or
    budget breach surfaces as `HttpResponseBodyReadException` → `[body-read]`.
    `ofInputStream` therefore yields a replayable stream over already-buffered
    bytes. Declared residency bound per client:
    `O(asyncPoolSize × (2 × maxResponseBodyBytes + maxRequestBodyBytes)
    + maxRequests admitted calls + maxRequests queued executor slots)` — the
    `2 ×` term covers the adapter's materialized `byte[]` plus the sender's
    downstream re-buffer (transient ~2× body per in-flight response).
  - **Bounded async admission.** `sendAsync` is non-blocking on the caller
    thread: one `tryAcquire` on a semaphore of `HTTP_CLIENT_MAX_REQUESTS`
    permits, then a single hop task on the bounded executor
    (`HTTP_CLIENT_ASYNC_POOL_SIZE` daemon threads,
    `ArrayBlockingQueue(HTTP_CLIENT_MAX_REQUESTS)`, abort policy). The permit
    is released exactly once — in the OkHttp callback `finally`, or on any
    pre-enqueue failure/cancel path (`catch (Throwable)` around
    `newCall`/`ensureOpen`, `isCancelled` checks, `RejectedExecutionException`
    on the shutdown race). Saturation fails fast with
    `HttpClientAdmissionSaturatedException` → `[admission]` stage (provably
    pre-send) plus a rate-limited `WARNING` (first rejection + every 100th);
    there is no live saturation counter — `$ cli-stats` prints the configured
    knobs only (documented coverage gap). Sync `send` stays caller-threaded.
  - **Wire differences vs the JDK client.** OkHttp adds bridge headers when
    absent: `User-Agent: okhttp/5.5.1` and `Connection: Keep-Alive` on
    HTTP/1.1. `Accept-Encoding` is pinned to `identity` when the caller sets
    none (JDK-parity: no transparent gzip); a caller-set value passes through
    raw and is NOT transparently decompressed. Cleartext `http://` is ALWAYS
    HTTP/1.1 — OkHttp has no h2c upgrade (the JDK `version=HTTP_2` client could
    issue one). The JDK restricted-header `IllegalArgumentException`
    (`connection`/`expect`/`upgrade`/`host`/`content-length`) is NOT
    reproduced — the adapter only skips `Host`/`Content-Length` and lets the
    other restricted headers pass through to OkHttp. `Content-Type` moves onto
    the OkHttp `RequestBody` media type.
  - **Accessor/semantic gaps.** `HttpResponse.sslSession()` returns empty
    (OkHttp exposes no `SSLSession`); HTTP/2 push promises are ignored;
    `newWebSocketBuilder()` is unsupported (base `HttpClient` throws
    `UnsupportedOperationException`); `previousResponse()` is always empty
    (redirects are handled inside OkHttp). `cookieHandler()` is present only
    for the trust-every-one client (`exposeCookieHandler`) and is
    **inert** — `CookieJar.NO_COOKIES` means cookies are never applied to
    requests or stored from responses. `proxy()`/`authenticator()` are always
    empty. `sslContext()` reports the configured `SSLContext`, but when the
    `(SSLSocketFactory, X509TrustManager)` pair is null (the DEFAULT shape) the
    transport actually uses OkHttp platform trust material — the accessor
    diverges if the application calls `SSLContext.setDefault()` after the
    client is built.
  - **Rebuild shutdown.** `$ rb-tools`/`$ rb-modules` client rebuilds go
    through `placeHttpClient`, which atomically swaps the
    `ModuleManagerModule.HttpClientModules` slot and `shutdownNow()`s the
    displaced client (`cancelAll` + `evictAll` + executor shutdown) — a hung
    exchange cannot wedge the rebuild. In-flight requests on the displaced
    client are cancelled; a sender resolves the preferred client per send, so
    only the send that already grabbed the old reference is affected. A
    `null` build result (kind disabled) still displaces and shuts down the old
    client. Bootstrap rollback is symmetric:
    `BootstrapTransactionModule.restoreHttpClients` skips terminated snapshot
    refs (a dead client is never restored into a slot — the slot keeps the
    live bootstrap-built client) and `shutdownNow()`s any live client the
    restore displaces.
  - **No runtime transport rollback.** There is deliberately NO
    `HTTP_CLIENT_TRANSPORT` switch: once the OkHttp builders are deployed the
    transport cannot be flipped back by configuration. Rollback = redeploy
    the previous release (operator-signed-off decision).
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
- [reference/configuration/variables/clients/](../reference/configuration/variables/clients/) (40 per-var pages),
  [reference/configuration/variables/network/](../reference/configuration/variables/network/) (SSL/mTLS vars)
- [network-request-sender.md](network-request-sender.md),
  [secrets-management.md](secrets-management.md),
  [variables-and-module-builders.md](variables-and-module-builders.md)
- [`expl/` consumer examples](../../expl/) for mTLS client setups

---

**Last verified:** 2.0.0 — 2026-12-30
