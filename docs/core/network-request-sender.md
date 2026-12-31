# Network request sender and response body reader

**Source:** `io.github.dp3510.core.tools.network` — `NetworkRequestSenderModule`, `HttpResponseBodyReaderModule`, `BufferedHttpResponse`, `NetworkRequestStage`
**API surface:** `LxNetworkClientInt` (`io.github.dp3510.core.interfaces.network`); `NetworkRequestStage` is an internal enum
**Audience:** consumers, contributors

## Purpose

`NetworkRequestSenderModule` is core's **fixed-root universal egress module** —
the single `LxNetworkClientInt` instance every outbound HTTP call in core goes
through (Vault secret loading today, any consumer tomorrow). It wraps
`java.net.http.HttpClient` with a bounded retry loop, per-attempt failure
classification into the `NetworkRequestStage` vocabulary, response-body
streaming with a stall timeout and a hard size cap, URI sanitization for logs,
and a nested progress session per request. Deep per-class coverage:
[network/README.md](network/README.md),
[network/error-model.md](network/error-model.md),
[network/NetworkRequestSenderModule.md](network/NetworkRequestSenderModule.md),
[network/NetworkRequestStage.md](network/NetworkRequestStage.md).

## Fixed-root wiring

The sender is registered under `LxNetworkClientInt` + key
`network-request-sender` via `storeFixedRootModule` — typed/keyed
replace/remove are rejected like every fixed root (see
[module-registry.md](module-registry.md)). Consumers take it from the registry:

```java
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.network.LxNetworkClientInt;

LxNetworkClientInt networkClient = ModuleManager.getNetworkClient(); // lazy-inits if absent
```

`getNetworkClient()` lazily installs a no-arg `NetworkRequestSenderModule`;
the no-arg constructor leaves the `HttpClient` unset so **each send resolves
the preferred shared client** (`ModuleManager.getPreferredHttpClient()`:
CUSTOM → DEFAULT → TRUST_EVERY_ONE, see [http-clients.md](http-clients.md)) —
the sender always tracks rebuilt clients. Passing an explicit `HttpClient` to
the constructor pins that client instead.

## Usage

Fetch the fixed-root sender from the registry and send a request; always check
the `ProcessingResult` before reading `getData()`:

```java
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.network.LxNetworkClientInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

LxNetworkClientInt sender = ModuleManager.getNetworkClient();

HttpRequest request = HttpRequest.newBuilder(URI.create("https://example.com/health")).GET().build();
ProcessingResult<HttpResponse<String>> result = sender.trySend(request, HttpResponse.BodyHandlers.ofString());

if (!result.getSuccess())
    return; // ERROR/EXCEPTION result already emitted; inspect getMessage()/getStackTrace()

HttpResponse<String> response = result.getData();
```

Variants: pass an explicit timeout via `trySend(request, bodyHandler,
timeoutMs)`; pin a specific `HttpClient` by constructing
`new NetworkRequestSenderModule(client, maxAttempts, ...)` instead of using
the registry instance.

## Send contract

```java
ProcessingResult<HttpResponse<T>> result = sender.trySend(request, bodyHandler);        // CLIENTS_MODULE timeout
ProcessingResult<HttpResponse<T>> result = sender.trySend(request, bodyHandler, timeoutMs);
```

- `trySend(request, bodyHandler)` fails fast (`ERROR`) when `CLIENTS_MODULE` is
  absent; the 3-arg overload works without it.
- Validation failures (`null` request/uri/client, `maxAttempts <= 0`,
  `timeout <= 0`) return `ERROR` "Cannot proceed because validations did not
  pass."
- The request timeout covers **response headers only**; stream bodies are read
  separately under the same stall budget (below).

## Configuration

Constructor fields use `-1` = "not configured"; resolution order per send is
**constructor value → `CLIENTS_MODULE` var value → historical default**.
Var vars are parsed by `builders/variables/modules/ClientsModuleBuilder.java`.

| Knob | Var var | Default | Since | Notes |
|------|---------|---------|-------|-------|
| Attempts | — (constructor `maxAttempts`, field default `5`) | `5` | 2.0 | constructor-only |
| Fixed delay | `HTTP_REQUESTS_RETRY_DELAY_MS` | `0` ms | 2.0 | |
| Backoff base | `HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS` | `0` (disabled → fixed delay) | 2.0 | |
| Backoff max | `HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS` | `0` (uncapped) | 2.0 | |
| Jitter | `HTTP_REQUESTS_RETRY_JITTER_MS` | `0` ms | 2.0 | |
| Retryable stages | `HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES` | empty set = **every** stage retryable | 2.0 | stage-tag allowlist |
| Request timeout | `HTTP_REQUESTS_TIME_OUT_MS` | `30000` ms | 2.0 | used by the 2-arg `trySend` |
| Body size cap | `HTTP_RESPONSE_MAX_BODY_BYTES` | `1073741824` (1 GiB) | 2.0 | `ClientsModule` field; sender falls back to `DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES` |
| Aggregate body budget | `HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES` | `1073741824` (1 GiB) | 2.0 | `ClientsModule` field (ur-15 / DEV-003); shared `HttpResponseBodyBudgetModule` counter bounds concurrently buffered bodies; exhausted budget rejects at `[body-read]` with WARNING; sender falls back to `DEFAULT_HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES` |

### Retry semantics

Backoff is exponential (`base * 2^(failedAttempt-1)`, saturated, capped by
max); jitter is added at sleep time via `ThreadLocalRandom`. A configured
allowlist retries only matching stage tags; an empty allowlist keeps the
historical retry-everything behavior. Interrupted threads never retry —
`INTERRUPTED` is terminal and the interrupt flag is preserved.

## Failure classification

`java.net.http` exposes no phase hooks, so stages are **inferred** from the
exception type plus operational context (send window vs body-read window);
ambiguous cases report the caller's context stage. `ExecutionException`/
`CompletionException` wrappers are unwrapped (cause walk depth-capped at 8) and
never reported as the cause.

| `NetworkRequestStage` (tag) | Inferred from |
|-----------------------------|---------------|
| `INTERRUPTED` | `InterruptedException` |
| `TIMEOUT` | `TimeoutException`, `HttpTimeoutException`, `SocketTimeoutException`, OkHttp `InterruptedIOException` timeout signals (`"timeout"` message or `SocketTimeoutException`/`TimeoutException` cause); every other `InterruptedIOException` stays unmatched |
| `ADMISSION` | `HttpClientAdmissionSaturatedException` — the OkHttp adapter's bounded `sendAsync` queue rejected the call before it was enqueued (provably pre-send) |
| `DNS_RESOLVE` | `UnknownHostException`, `UnresolvedAddressException`, `ConnectException` whose cause chain contains `UnresolvedAddressException` (the real `java.net.http` DNS signature) |
| `TLS_HANDSHAKE` | `SSLException`, `CertificateException` |
| `CONNECT` | `ConnectException` (any other cause), `NoRouteToHostException`, `PortUnreachableException` |
| `BODY_READ` | body-window context (stall, size cap, stream errors) **or** `HttpResponseBodyReadException` — ANY post-header body-materialization failure inside the OkHttp adapter (transport read errors and per-response/aggregate cap rejections alike) |
| `UNKNOWN` / context stage | unmatched `IOException` subtypes and unclassified failures |

Per-attempt results are built **quiet** (`errorWithoutOutput`) so retries do
not spam the sinks; the loop emits one `WARNING` "Retrying the HTTP request…"
per retry and promotes a single consolidated final result via
`toFinalResult`. Failure messages follow the §1.3 contract: stage tag,
`attempt [N/max]`, sanitized target, local-vs-remote cause, exception
class+message, retry notice.

## Response body handling (post-fix-05 cap)

`HttpClient.sendAsync` + `future.get(timeout)` covers headers; an
`InputStream` body is then read on a daemon thread
(`http-body-reader-thread`) by `HttpResponseBodyReaderModule`:

- **Stall guard:** the reader is joined in `timeout` slices; if no bytes arrive
  for a whole `timeout` window the body is aborted as a `BODY_READ` failure
  ("body-stall").
- **Size cap (fix-05):** `maxBodyBytes` resolves from
  `CLIENTS_MODULE.HTTP_RESPONSE_MAX_BODY_BYTES`, falling back to
  `ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES` = **1 GiB**
  (`1073741824`) when the module is absent or the value is non-positive. The
  cap is enforced **inside the read loop** so a fast peer cannot grow the
  buffer past the limit within one stall window. On exceed, the reader closes
  the stream, sets `sizeLimitExceeded`, and the sender returns a `BODY_READ`
  error — the partial body is **never** returned as a truncated success.
- **Aggregate body budget (ur-15 / DEV-003):** a second, aggregate bound caps
  the sum of concurrently buffered bodies across all readers:
  `CLIENTS_MODULE.HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES`, falling back to
  `ClientsModule.DEFAULT_HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES` = **1 GiB**.
  Each chunk is reserved in the shared `HttpResponseBodyBudgetModule`
  counter before buffering and released when the read ends (success, cap,
  error, interrupt, rejection); an exhausted budget rejects the read at
  `[body-read]` with local cause `aggregate-body-budget` and WARNING status.
- On success the byte array is wrapped back into an
  `InputStream` inside `BufferedHttpResponse`, an `HttpResponse` decorator
  that replays headers/status with the buffered body.

## URI sanitization

`sanitizeUri` strips userinfo, query, and fragment from every logged target —
secrets in query strings never reach logs or progress names. Requests carrying
`X-Vault-Token` additionally get their **path replaced by `/***`** (the path
embeds the Vault secret-store coordinate; `REDACTED_URI_PATH` in
`NetworkRequestSenderModule.java`). Unparseable URIs fall back to a
raw-scrub pass; total failure yields `<unsanitizable-uri>`.

## Progress integration

Each send opens one **step-progress session** (`http-request-<host>`,
`maxAttempts` steps) attached to the innermost live session — best-effort, so
headless runs without a progress controller are unaffected. The session is
finalized exactly once: `completeInterrupted` when the interrupt flag or an
`[interrupted]` stage tag is observed, `completeFailed` on failure,
`complete` on success (see
[output-and-progress-conventions.md](output-and-progress-conventions.md)).

## Behavior notes

- `maxAttempts`, retry fields, and the stage allowlist are **non-final instance
  fields** — safe because they are only set via constructors before use.
- A `null` client resolution returns `ERROR` before any send; a `null`
  `ModuleManager.getPreferredHttpClient()` is a validation failure, not an NPE.
- `SECURITY`-class results are produced by callers (e.g. Vault paths), not by
  the sender itself — the sender reports `INFO`/`WARNING`/`ERROR`/`EXCEPTION`.
- `BufferedHttpResponse` delegates every `HttpResponse` method except `body()`.

## Diagrams

Send pipeline (`tools/network/NetworkRequestSenderModule.java#trySend` —
verified against the retry loop and `HttpResponseBodyReaderModule`):

```mermaid
flowchart TD
    A["trySend(request, bodyHandler[, timeoutMs])"] --> B["validate args + resolve preferred HttpClient (CUSTOM to DEFAULT to TRUST_EVERY_ONE)"]
    B --> C["resolve retry policy: constructor value to CLIENTS_MODULE var to historical default"]
    C --> D["open http-request step-progress session"]
    D --> E["attempt loop: sendAsync + future.get(timeout) covers response headers"]
    E --> F{"outcome"}
    F -- "response headers OK" --> G["buffer body when body() is a stream: stall guard per timeout window + maxBodyBytes cap + aggregate budget"]
    G --> H{"body read"}
    H -- "ok" --> I["BufferedHttpResponse replays headers/status with buffered body -> success result"]
    H -- "stall / cap / budget exceeded" --> J["BODY_READ classified failure"]
    F -- "failure" --> J
    J --> K{"retryable stage + attempts left + not interrupted?"}
    K -- "yes" --> L["quiet per-attempt result + WARNING retry notice + backoff/jitter sleep"]
    L --> E
    K -- "no" --> M["toFinalResult: single consolidated result, stage tag + attempt N/max + sanitized target"]
    I --> N["finalize progress session exactly once"]
    M --> N
```

## Related

- [network/README.md](network/README.md),
  [network/error-model.md](network/error-model.md),
  [network/NetworkRequestSenderModule.md](network/NetworkRequestSenderModule.md),
  [network/NetworkRequestStage.md](network/NetworkRequestStage.md),
  [network/HttpClients.md](network/HttpClients.md)
- [http-clients.md](http-clients.md) (client selection + `CLIENTS_MODULE`),
  [secrets-management.md](secrets-management.md) (Vault consumer),
  [module-registry.md](module-registry.md) (fixed-root contract)
- [reference/configuration/variables/clients/HTTP_RESPONSE_MAX_BODY_BYTES.md](../reference/configuration/variables/clients/HTTP_RESPONSE_MAX_BODY_BYTES.md)

---

**Last verified:** 2.0.0 — 2026-12-30
