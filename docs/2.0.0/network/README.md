# Network adapter

`io.github.dp3510.core.tools.network` — the universal egress module every core
consumer uses for outbound HTTP. It wraps `java.net.http.HttpClient` in a
retrying, stage-classified sender (`NetworkRequestSenderModule`) plus two small
helpers (`HttpResponseBodyReaderModule`, `BufferedHttpResponse`) and the
`NetworkRequestStage` failure vocabulary.

Sources live in `core/src/main/java/io/github/dp3510/core/tools/network/` —
there is no separate adapter layer; the sender *is* the adapter.

The sender is a **fixed-root module**: core registers exactly one instance under
the `LxNetworkClientInt` interface, and typed or keyed replace/remove operations
on it are rejected like every other fixed root. All network traffic in core —
Vault secret loading today, any consumer tomorrow — goes through this contract.

## Components

| Class | Package | Role |
|-------|---------|------|
| [NetworkRequestSenderModule](../components/NetworkRequestSenderModule.md) | `io.github.dp3510.core.tools.network` | `LxNetworkClientInt` implementation — retry loop, timeout enforcement, failure classification, progress wiring |
| [NetworkRequestStage](../components/NetworkRequestStage.md) | `io.github.dp3510.core.tools.network` | Fixed stage vocabulary (`VALIDATION` … `UNKNOWN`) used in classified error messages |
| `HttpResponseBodyReaderModule` | `io.github.dp3510.core.tools.network` | Daemon-thread stream body reader used internally during body buffering |
| `BufferedHttpResponse` | `io.github.dp3510.core.tools.network` | `HttpResponse` decorator that swaps an `InputStream` body for a replayable `ByteArrayInputStream` |

## Consumer contract

Consumers never construct the fixed-root instance for normal use — they take it
from the registry:

```java
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.network.LxNetworkClientInt;

LxNetworkClientInt networkClient = ModuleManager.getNetworkClient();
```

`getNetworkClient()` lazily initializes the module on first call (and core's
bootstrap initializes it during startup), so the returned client always tracks
the shared `HttpClient` built from `CUSTOM_HTTP_CLIENT_*`,
`DEFAULT_HTTP_CLIENT_*`, and `TRUST_EVERY_ONE_HTTP_CLIENT_*` configuration —
including rebuilds via `$ rb-tools` (`RebuildToolsCommand` → `buildHttpClientsWithResult()`).

```java
// module-level default timeout: HTTP_REQUESTS_TIME_OUT_MS (default 30000 ms)
ProcessingResult<HttpResponse<String>> result =
    networkClient.trySend(request, HttpResponse.BodyHandlers.ofString());

// per-call timeout override
ProcessingResult<HttpResponse<String>> result =
    networkClient.trySend(request, HttpResponse.BodyHandlers.ofString(), 10_000);
```

Both overloads return `ProcessingResult<HttpResponse<T>>` — never throw for
network failures. Check `result.getSuccess()` and read `result.getMessage()` /
`result.getLogStatus()` for the classified failure; see
[error-model.md](error-model.md) for the exact contract.

`ModuleManager.setNetworkClient(LxNetworkClientInt)` stores a consumer-supplied
implementation under the same fixed-root key — the supported way to substitute a
different egress (for example a test double or a corporate-proxy client).

## Configuration surface

The sender itself is not env-configured; it is composed from existing boot
configuration:

| Setting | Source | Effect |
|---------|--------|--------|
| `HTTP_REQUESTS_TIME_OUT_MS` | env → `CLIENTS_MODULE` | Default timeout for the two-argument `trySend` (default `30000` ms) — see [arguments/clients/HTTP_REQUESTS_TIME_OUT_MS.md](../arguments/clients/HTTP_REQUESTS_TIME_OUT_MS.md) |
| `HTTP_RESPONSE_MAX_BODY_BYTES` | env → `CLIENTS_MODULE` | Cap on buffered `InputStream` response bodies (default `1073741824` = 1 GiB); exceeding it fails the attempt at stage `[body-read]` — see [arguments/clients/HTTP_RESPONSE_MAX_BODY_BYTES.md](../arguments/clients/HTTP_RESPONSE_MAX_BODY_BYTES.md) |
| `CUSTOM_HTTP_CLIENT_*` / `DEFAULT_HTTP_CLIENT_*` / `TRUST_EVERY_ONE_HTTP_CLIENT_*` | env → `CLIENTS_MODULE` | Which shared `HttpClient` the no-arg sender resolves per send, in that priority order |
| `SSL_ENABLED`, `TLS_VERSION`, `mTLS_ENABLED`, `KEY_STORE_*`, `TRUST_STORE_*` | env → `NETWORK_MODULE` | TLS/mTLS material applied to the shared clients — see [arguments/network/](../arguments/network/) |
| `maxAttempts`, `retryDelayMs` | constructor only | Retry budget (default `5`, delay default `0` ms) — see [components/NetworkRequestSenderModule.md](../components/NetworkRequestSenderModule.md) |

## Behaviour notes

- **Timeouts.** The `HttpRequest` timeout covers response headers; the
  `CompletableFuture.get(timeout)` covers headers *and* stream-body buffering.
  A stream body is aborted only when **no bytes arrive** for a whole timeout
  window — slow-but-progressing downloads keep their budget.
- **Retries.** Every classified failure retries until `maxAttempts` is
  exhausted, sleeping `retryDelayMs` between attempts (`0` = immediate). An
  interrupted send never retries; the thread interrupt flag is restored before
  the `[interrupted]` result returns.
- **Bodies.** `InputStream` bodies are fully buffered into a replayable
  `BufferedHttpResponse` before the result is returned, so consumers can read
  the body without holding the connection open.
- **Sanitization.** Userinfo, query strings, and fragments are stripped from
  the request URI before it appears in any message or progress name — secrets
  in URLs never reach logs.
- **Progress.** Each request opens one step-progress session named
  `http-request-<host>` with `maxAttempts` steps (one `advanceStep()` per
  attempt), finalized as completed / interrupted / failed. Progress is
  best-effort: headless runs without a `LxProgressControllerInt` skip it
  silently. See [components/TerminalProgress.md](../components/TerminalProgress.md)
  for the progress contract.

## Error model

Failures are reported exclusively through `ProcessingResult` — the module
contains no `catch (Exception)` on network paths. Every terminal failure
message identifies **stage**, **attempt N/maxAttempts**, **sanitized target**,
**local vs remote** cause, and the **retry note**:

```text
HTTP request failed at stage [connect], attempt [2/5], target [https://vault.example:8200/v1/sys/health].
Remote cause [ConnectException: Connection refused]. Retry scheduled in [500] ms.
```

The full stage vocabulary, exception-to-stage mapping, message grammar, and
retry/progress semantics are documented in
[error-model.md](error-model.md).
