# HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES

## Name

`HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES`

## Type

**String** — comma-separated list of `NetworkRequestStage` tags.

## Category

Clients configuration

## Required when

Optional. Empty means every classified failure stage stays retryable — the
historical retry-everything behavior.

## Default

empty (all stages retryable)

## Purpose

Allowlist of failure stages eligible for retry by `NetworkRequestSenderModule`
(`LxNetworkClientInt`, accessed via `ModuleManager.getNetworkClient()`). Every
classified failure carries a stage tag; when the allowlist is non-empty only
matching stages are retried — all others fail fast on the first attempt even
when attempts remain. Tags are matched case-insensitively and may be written
with underscores or hyphens (`TLS_HANDSHAKE` and `tls-handshake` are
equivalent).

Valid stage tags (see `NetworkRequestStage`):

| Tag | Failure class |
|-----|---------------|
| `validation` | request precondition failures |
| `admission` | OkHttp async-admission saturation — `sendAsync` rejected before the request left this JVM (`HttpClientAdmissionSaturatedException`); provably pre-send, so non-idempotent retries follow the standard pre-send opt-in rule |
| `dns-resolve` | `UnknownHostException`, `UnresolvedAddressException`, `ConnectException` caused by `UnresolvedAddressException` |
| `connect` | `ConnectException` (without an `UnresolvedAddressException` cause), `NoRouteToHostException`, `PortUnreachableException` |
| `tls-handshake` | `SSLException`, `CertificateException` |
| `request-write` | request transmission failures |
| `response-headers` | response header reception failures |
| `body-read` | response body stream read/stall/size-limit failures |
| `timeout` | request/future timeouts |
| `interrupted` | thread interruption (never retried regardless of the allowlist) |
| `unknown` | unclassified or context-stage failures |

An unknown tag fails the module build with an error naming the offending
value. A missing `CLIENTS_MODULE` or a non-`ARE_SET` module behaves as if the
allowlist were empty (everything retryable).

## Example

```bash
# retry only transient connect and timeout failures
export HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES="connect,timeout"
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — through `LxEnvironmentInt.parseString()`; validates every tag against `NetworkRequestStage` |
| `NetworkRequestSenderModule` | `resolveRetryPolicy()` / `isRetryableStage()` — consulted by the retry loop and by failure classification |

## Stored in

`ClientsModule.HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES` (normalized lowercase-hyphen tag set)

## Related variables

- [HTTP_REQUESTS_RETRY_DELAY_MS.md](HTTP_REQUESTS_RETRY_DELAY_MS.md) — fixed delay between retries
- [HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS.md](HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS.md) — exponential backoff base
- [HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS.md](HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS.md) — exponential backoff cap
- [HTTP_REQUESTS_RETRY_JITTER_MS.md](HTTP_REQUESTS_RETRY_JITTER_MS.md) — random jitter added to the retry delay

**Last verified:** 2.0.0 — 2026-12-23
