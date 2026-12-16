# NetworkRequestSenderModule

`io.github.dp3510.core.tools.network.NetworkRequestSenderModule` — the fixed-root
universal egress module. Implements `LxNetworkClientInt` and wraps
`java.net.http.HttpClient` with a retry loop, per-call timeouts, stream-body
buffering, stage-classified failures, and step-progress reporting. Consumer
documentation lives in [../network/README.md](../network/README.md); the failure
contract in [../network/error-model.md](../network/error-model.md).

## Constructors

```java
new NetworkRequestSenderModule()                          // resolves the preferred shared HttpClient per send
new NetworkRequestSenderModule(client)                     // pinned client, 5 attempts, 0 ms retry delay
new NetworkRequestSenderModule(client, maxAttempts)        // pinned client, explicit attempts
new NetworkRequestSenderModule(client, maxAttempts, retryDelayMs) // full control
```

- The **no-arg** constructor leaves the client unset: every send resolves
  `ModuleManager.getPreferredHttpClient()` (`CUSTOM` → `DEFAULT` →
  `TRUST_EVERY_ONE`, first non-null), so the fixed-root instance always tracks
  rebuilt HTTP clients.
- `retryDelayMs` is clamped to `>= 0`; `maxAttempts <= 0` and `timeout <= 0` are
  rejected by validation.

## Contract (`LxNetworkClientInt`)

```java
<T> ProcessingResult<HttpResponse<T>> trySend(HttpRequest request, BodyHandler<T> bodyHandler);
<T> ProcessingResult<HttpResponse<T>> trySend(HttpRequest request, BodyHandler<T> bodyHandler, long timeout);
```

- The two-arg overload uses `ModuleManager.getClientsModule().HTTP_REQUESTS_TIME_OUT_MS`
  (env `HTTP_REQUESTS_TIME_OUT_MS`, default `30000` ms) and errors when the
  `CLIENTS_MODULE` module is absent.
- The request timeout covers response headers; the future timeout covers headers
  **and** stream-body buffering. A body read is aborted only after a full
  timeout window with zero bytes received.
- `InputStream` bodies are buffered into a replayable `BufferedHttpResponse`
  (body becomes a `ByteArrayInputStream`) before the result returns. Buffering
  is bounded by `HTTP_RESPONSE_MAX_BODY_BYTES`
  (`ClientsModule`, env-configurable, default 1 GiB): exceeding the cap fails
  the request with a `body-read`-stage `response-body-size-limit` error, the
  reader thread is cleaned up like the stall path, and the partial body is
  discarded — never returned as a truncated success.
- The URI is sanitized (userinfo/query/fragment stripped) before appearing in
  messages or the progress name `http-request-<host>`.
- One step-progress session per request: `maxAttempts` steps, `advanceStep()`
  per attempt, finalized `complete` / `completeInterrupted` / `completeFailed`.
  Best-effort — silently skipped without a progress controller.

## Failure model

No `catch (Exception)` on network paths. Failures are classified through
`NetworkRequestStage` (see [NetworkRequestStage](NetworkRequestStage.md)) into
stage-tagged `ProcessingResult` messages of the form
`HTTP request failed at stage [<tag>], attempt [N/M], target [<sanitized>].
<Local|Remote|Unclassified> cause [...]. <retry note>` — full grammar in
[../network/error-model.md](../network/error-model.md). Interrupted sends never
retry and restore the interrupt flag.

## Registration

Fixed root under `LxNetworkClientInt.class` + key `network-request-sender`:
`ModuleManager.getNetworkClient()` / `setNetworkClient(...)` /
`initNetworkClient()` on the facade; typed or keyed replace/remove through the
generic registry is rejected. Core bootstrap calls `initNetworkClient()` after
the HTTP clients are built.
