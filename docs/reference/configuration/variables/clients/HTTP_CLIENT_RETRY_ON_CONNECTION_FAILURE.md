# HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE

## Name

`HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE`

## Type

**Boolean** — `true` / `false`.

## Category

Clients configuration

## Required when

Optional.

## Default

`false`

## Purpose

OkHttp `retryOnConnectionFailure` for each of the three shared HTTP clients
(`DEFAULT_HTTP_CLIENT`, `CUSTOM_HTTP_CLIENT`, `TRUST_EVERY_ONE_HTTP_CLIENT`).
When `true`, OkHttp retries a call after a recoverable connection failure —
e.g. a stale pooled keep-alive connection or a failure before the request was
fully transmitted — subject to OkHttp's own idempotency rules. `false` (the
default, JDK-parity) makes connection failures surface immediately to the
caller; the sender's own retry policy (`HTTP_REQUESTS_RETRY_*`) is the
operator-facing retry mechanism on top.

Reload: `$ env-edit` updates the runtime value; `$ rb-modules` rebuilds
`ClientsModule`; `$ rb-tools` rebuilds and re-places the HTTP clients, so the
new transport config takes effect without a restart.

## Example

```bash
export HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE=true
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — through `LxEnvironmentInt.parseBoolean()` |
| `OkHttpClientConfigFactory` | `baseTransport()` — feeds `OkHttpHttpClientConfig.Builder.retryOnConnectionFailure()` |
| `OkHttpHttpClientImpl` | constructor — `OkHttpClient.Builder.retryOnConnectionFailure(...)` |

## Stored in

`ClientsModule.HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE`

## Related variables

- [HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES.md](HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES.md) — sender-level retry stage allowlist (includes `connect`)
- [HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS.md](HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS.md) — sender-level non-idempotent retry opt-in

**Last verified:** 2.0.0 — 2026-12-23
