# Example — HTTP client configuration

`CLIENTS_MODULE` builds up to three shared `java.net.http.HttpClient` instances
— `DEFAULT`, `CUSTOM`, and `TRUST_EVERY_ONE` — plus the request/retry/body
knobs consumed by `NetworkRequestSenderModule`. This page configures them via
env vars and shows the consumer call path. Contract:
[http-clients.md](../../http-clients.md),
[network/README.md](../README.md).

## The three clients

| Client | `BUILD_*` default | TLS material | Fallback flag default |
|--------|-------------------|--------------|-----------------------|
| `DEFAULT_HTTP_CLIENT` | `true` | JVM-default truststore, pinned TLS version, HTTPS endpoint identification | `true` |
| `CUSTOM_HTTP_CLIENT` | `false` | `TRUST_STORE_*` truststore + optional mTLS `KEY_STORE_*` via `SSLContext(NETWORK_MODULE_SSL_CONTEXT_NAME)`; requires `NETWORK_MODULE_SSL_ENABLED`, `NETWORK_MODULE_TRUST_STORE_PWD` in the secret store, and `NETWORK_MODULE_KEY_STORE_PWD` when `NETWORK_MODULE_MTLS_ENABLED` | `true` |
| `TRUST_EVERY_ONE_HTTP_CLIENT` | `false` | trust-all `X509TrustManager`, **hostname verification off** — logs `SECURITY` "must never be used in production" | `false` |

Client selection per send: `CUSTOM → DEFAULT → TRUST_EVERY_ONE → null`
(`ModuleManager.getPreferredHttpClient()`); `null` makes the sender fail
validation before any send.

## Configuration

Per-client families share the same shape — `CONNECTION_TIME_OUT_MS` (default
`5000`), `NETWORK_MODULE_TLS_VERSION` (default `TLSv1.3`, only `TLSv1.2`/`TLSv1.3` accepted),
`BUILD_*` flag, and `*_HTTP_CLIENT_FALLBACK_ENABLED` (consumed by
`NetworkSecretsLoaderModule`'s Vault fetch chain, not the builders):

```bash
# default client — built unless disabled; tighten its connect timeout
export BUILD_DEFAULT_HTTP_CLIENT=true
export DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS=3000
export DEFAULT_HTTP_CLIENT_TLS_VERSION=TLSv1.3
export DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED=true

# custom client — opt-in; needs the SSL/mTLS vars from mtls-ssl-setup.md
export BUILD_CUSTOM_HTTP_CLIENT=true
export CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS=5000
export CUSTOM_HTTP_CLIENT_TLS_VERSION=TLSv1.3
export CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED=true

# trust-every-one — dev/self-signed only; never enable in production
export BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=false
export TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS=5000
export TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION=TLSv1.3
export TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED=false
```

Shared request knobs (`ClientsModuleBuilder`):

```bash
export HTTP_REQUESTS_TIME_OUT_MS=30000              # default; 2-arg trySend timeout, must be > 0
export HTTP_RESPONSE_MAX_BODY_BYTES=1073741824     # 1 GiB per-body cap; > 0
export HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES=1073741824  # 1 GiB aggregate in-flight budget; > 0

# retry timing — all default 0 (immediate retry, historical behavior)
export HTTP_REQUESTS_RETRY_DELAY_MS=500            # fixed delay between attempts
export HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS=1000    # exponential backoff base; 0 disables backoff
export HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS=30000    # backoff cap; 0 = uncapped
export HTTP_REQUESTS_RETRY_JITTER_MS=100           # random jitter added per retry; >= 0

# retryable-stage allowlist — empty (default) retries every classified stage;
# comma-separated NetworkRequestStage tags, case-insensitive ("tls-handshake")
export HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES=connect,tls-handshake
```

All long vars must parse and respect their range rules (`> 0` for timeouts and
body caps, `>= 0` for retry timing) or the `CLIENTS_MODULE` build fails.
`maxAttempts` (default `5`) is **constructor-only** — see
[network-request-sender.md](../../network-request-sender.md).

## Sending a request

```java
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.network.LxNetworkClientInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

LxNetworkClientInt sender = ModuleManager.getNetworkClient(); // fixed root, lazily initialized

HttpRequest request = HttpRequest.newBuilder(URI.create("https://example.com/health")).GET().build();

// module-level default timeout (HTTP_REQUESTS_TIME_OUT_MS)
ProcessingResult<HttpResponse<String>> result = sender.trySend(request, HttpResponse.BodyHandlers.ofString());

// per-call timeout override (milliseconds, must be > 0)
ProcessingResult<HttpResponse<String>> result2 = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), 10_000);

if (!result.getSuccess()) {
    // classified failure: inspect getMessage()/getLogStatus(); see error-model.md
    return;
}
HttpResponse<String> response = result.getData(); // InputStream bodies arrive replayable
```

To pin a specific client instead of the per-send preferred resolution, construct
a sender instance: `new NetworkRequestSenderModule(customHttpClient, maxAttempts, …)`.

## Rebuilds and verification

- `$ rb-tools` (`RebuildToolsCommand` → `buildHttpClientsWithResult()`) rebuilds
  the shared clients after env changes; the no-arg sender resolves the
  preferred client **per send**, so it always tracks rebuilt clients.
- Bootstrap ordering: `DEFAULT` and `TRUST_EVERY_ONE` build right after
  `loadEnvSecrets`; `CUSTOM` may build **early** when its prerequisites are
  already in the secret store so Vault itself can be fetched through it; see
  [http-clients.md](../../http-clients.md#bootstrap-ordering).
- `TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED=false` (default) keeps the
  insecure client out of the remote-secret fetch chain even when the client
  itself is built.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
