# Network error model

How `NetworkRequestSenderModule` reports failures. There are **no typed
exceptions** on the network path — every failure is a `ProcessingResult` whose
`LogStatus`, message, and (when available) stack trace identify exactly what
failed, where, and whether a retry follows. This page is the contract consumers
should parse or display; the implementing code is
`tools/network/NetworkRequestSenderModule.java` +
`tools/network/NetworkRequestStage.java`.

## Stage vocabulary

`NetworkRequestStage` is a fixed enum. Each constant has a kebab-case tag used
inside `[...]` in messages:

| Stage | Tag | Meaning |
|-------|-----|---------|
| `VALIDATION` | `validation` | Input validation failed before any network I/O |
| `DNS_RESOLVE` | `dns-resolve` | Host name resolution failed |
| `CONNECT` | `connect` | TCP connect refused / unreachable |
| `TLS_HANDSHAKE` | `tls-handshake` | SSL/TLS negotiation or certificate failure |
| `REQUEST_WRITE` | `request-write` | Sending the request bytes failed |
| `RESPONSE_HEADERS` | `response-headers` | Reading the response status/headers failed |
| `BODY_READ` | `body-read` | Streaming or buffering the response body failed |
| `TIMEOUT` | `timeout` | A deadline elapsed (connect, headers, future, or body stall) |
| `INTERRUPTED` | `interrupted` | The calling thread was interrupted; no retry follows |
| `UNKNOWN` | `unknown` | Failure could not be attributed to a finer stage |

### Stage inference limits

`java.net.http` exposes **no phase hooks** — the JDK does not tell the sender
which pipeline stage was active when an exception was thrown. Stages are
therefore *inferred*: the classifier walks the cause chain (depth-capped at 8)
and matches exception types; the send window vs body-read window supplies the
fallback context stage.

Consequence: `VALIDATION`, `REQUEST_WRITE`, and `RESPONSE_HEADERS` are part of
the vocabulary but are **never inferred** today — ambiguous send-window
failures surface as `[unknown]` (or `[timeout]`/`[interrupted]`/`[connect]` etc.
when the exception type is specific). Treat stage tags as *best-effort
attribution*, not a guarantee of pipeline position.

## Exception taxonomy

The send loop catches only specific types — there is no blanket
`catch (Exception)` on network paths. `ExecutionException` /
`CompletionException` from `sendAsync` are **transport wrappers**: the
classifier unwraps the cause chain and never reports the wrapper itself.

Note on the real DNS signature: `java.net.http` resolves host names inside
its selector manager, so an unresolvable host surfaces as
`ConnectException` **caused by** `java.nio.channels.UnresolvedAddressException`
rather than `UnknownHostException`. A `ConnectException` is therefore
classified `dns-resolve` only when `UnresolvedAddressException` is actually
present in its cause chain (depth-capped like the outer walk); every other
`ConnectException` stays `connect`.

| Exception type(s) | Inferred stage | Scope |
|-------------------|----------------|-------|
| `InterruptedException` | `interrupted` | local |
| `java.util.concurrent.TimeoutException` (the `future.get` deadline) | `timeout` | local |
| `HttpTimeoutException`, `SocketTimeoutException` | `timeout` | remote |
| `UnknownHostException`, `UnresolvedAddressException` | `dns-resolve` | remote |
| `SSLException`, `CertificateException` (incl. `SSLHandshakeException`, `SSLPeerUnverifiedException`, `SSLProtocolException`) | `tls-handshake` | remote |
| `ConnectException` **caused by** `UnresolvedAddressException` anywhere in its cause chain | `dns-resolve` | remote |
| `ConnectException` (any other cause), `NoRouteToHostException`, `PortUnreachableException` | `connect` | remote |
| Other `IOException` (`EOFException`, `ProtocolException`, `CharConversionException`, `SocketException`, `ClosedChannelException`, …) | caller context: `[unknown]` in the send window, `[body-read]` in the body window | remote |
| Anything else | `[unknown]` (send) / `[body-read]` (body) with `LogStatus.EXCEPTION` | unclassified |

**Local vs remote:** causes produced by this JVM — thread interruption and the
local `future.get(timeout)` deadline — are reported as `Local cause`. Causes
from the network stack or the peer are `Remote cause`. Failures matching no
taxonomy entry are reported as `Unclassified cause` at `LogStatus.EXCEPTION`.

## Message contract

Every classified terminal failure message has exactly this shape:

```text
HTTP request failed at stage [<stage-tag>], attempt [<N>/<maxAttempts>], target [<sanitized-target>].
<Local|Remote|Unclassified> cause [<ExceptionClass>: <exception message>].
<retry note>
```

Real example (connect refused on the second of five attempts):

```text
HTTP request failed at stage [connect], attempt [2/5], target [https://vault.example:8200/v1/sys/health].
Remote cause [ConnectException: Connection refused]. Retry scheduled in [500] ms.
```

- **Target** is sanitized before use: userinfo, query string, and fragment are
  stripped (`scheme://host[:port]/path` survives), so credentials embedded in
  URLs never appear in logs or progress names.
- **Retry note** is one of:
  - `Retry scheduled in [<delayMs>] ms.` — another attempt follows after the
    configured delay (fixed `HTTP_REQUESTS_RETRY_DELAY_MS`, or the exponential
    backoff value when `HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS` is set);
  - `Retry scheduled in [<delayMs>] ms plus up to [<jitterMs>] ms jitter.` —
    same, with `HTTP_REQUESTS_RETRY_JITTER_MS` random jitter added at sleep time;
  - `Retrying immediately.` — another attempt follows with zero configured delay;
  - `No retry will follow; this was the last attempt.` — the attempt budget is
    spent **or** the failure's stage is outside the
    `HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES` allowlist (empty = every stage
    retryable).
- **Body stall** uses the same grammar with a synthetic local cause:

  ```text
  HTTP request failed at stage [body-read], attempt [1/5], target [https://example.com/big].
  Local cause [body-stall: no bytes received within [30000] ms; [1048576] bytes were received before the stall].
  Retrying immediately.
  ```

- **Body size limit** uses the same grammar with a synthetic local cause when
  the buffered body exceeds `HTTP_RESPONSE_MAX_BODY_BYTES` (default 1 GiB):

  ```text
  HTTP request failed at stage [body-read], attempt [1/5], target [https://example.com/big].
  Local cause [response-body-size-limit: the response body exceeded the configured maximum of [1073741824] bytes; [1200000000] bytes were received before the limit was hit].
  Retrying immediately.
  ```

- **Aggregate body budget** (ur-15 / DEV-003) uses the same grammar with a
  WARNING-status result when the shared in-flight budget
  (`HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES`, default 1 GiB) cannot reserve the
  next chunk:

  ```text
  HTTP request failed at stage [body-read], attempt [1/5], target [https://example.com/big].
  Local cause [aggregate-body-budget: the aggregate in-flight response-body budget of [1073741824] bytes was exhausted; [8192] bytes were received before the rejection].
  Retrying immediately.
  ```

  The partial body is always discarded — a truncated body is never returned as
  a success. Like other body-read failures this result carries no stack trace.

- **Interrupt during retry sleep** produces a plain error (no stage tag):
  `The thread was interrupted before retrying the HTTP request for target
  [<target>] at attempt [<N>/<maxAttempts>].`
- **Exhaustion** is normally unreachable — the last attempt always returns its
  classified result — but a defensive post-loop error exists:
  `All HTTP request attempts were exhausted; failed to send the request for
  target [<target>].`

## Result emission rules

- **Per-attempt results are quiet.** Inside the retry loop every failure is
  built with `errorWithoutOutput`/`successWithoutOutput` — intermediate attempts
  do not spam the log. The caller receives **one consolidated final result**:
  the last attempt's classified failure is promoted via `toFinalResult`, and an
  interrupt result keeps its `[interrupted]` tag.
- **Stack traces.** Send-window failures promoted with a cause keep the
  throwable stack trace (`LogStatus.ERROR`/`EXCEPTION` + `Throwable`).
  **Body-read failures carry no stack trace** — `errorWithoutOutput` has no
  `Throwable` overload, so body-window detail lives entirely in the message.
- **`LogStatus`.** Classified taxonomy matches → `ERROR`. Unmatched causes and
  unexpected `RuntimeException`s → `EXCEPTION`. Validation failures → `ERROR`.

## Validation failures

Before any network I/O, `checkBeforeProcessing` logs a specific `ERROR` naming
the offending variable (`request`, `uri`, `client` null; `maxAttempts <= 0`;
`timeout <= 0`) and the method returns the generic
`ProcessingResult.error(LogStatus.ERROR, "Cannot proceed because validations
did not pass.")`. A missing `CLIENTS_MODULE` returns
`Cannot send the HTTP request because the CLIENTS_MODULE module is null.`

## What the consumer receives

There is no exception to catch and no typed error subtype to `instanceof` —
the `ProcessingResult` **is** the error payload. For the connect-refused
example above, a consumer sees:

```java
ProcessingResult<HttpResponse<String>> result =
    networkClient.trySend(request, HttpResponse.BodyHandlers.ofString());

if (!result.getSuccess()) {
    // result.getLogStatus()  → LogStatus.ERROR  (classified taxonomy match)
    //                          or LogStatus.EXCEPTION (unclassified cause)
    // result.getMessage()    → the two-line classified message shown above
    // result.getStackTrace() → non-null for send-window failures (the caught
    //                          send exception is attached); null for body-read
    //                          failures, which carry no Throwable overload
    // result.getData()       → null
}
```

Programmatic consumers should branch on `result.getLogStatus()`
(`ERROR` vs `EXCEPTION`) and parse `result.getMessage()` for the `[stage]`
tag and `attempt [N/M]` — both are stable contract, not log decoration.

## Interaction with progress reporting

Each `trySend` call opens one step-progress session
(`http-request-<host>`, `maxAttempts` steps, one `advanceStep()` per attempt).
Finalization mirrors the terminal-progress rules:

| Outcome | Session finalization |
|---------|----------------------|
| Success | `complete()` |
| Failure | `completeFailed()` |
| Interrupt flag set, session state interrupted, **or** result message contains `[interrupted]` | `completeInterrupted()` |

Progress is best-effort: when no `LxProgressControllerInt` is available (or it
fails), the request proceeds silently — progress problems never fail a send.
See [progress conventions](../output-and-progress-conventions.md).

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
