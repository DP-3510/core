# HTTP_CLIENT_WRITE_TIMEOUT_MS

## Name

`HTTP_CLIENT_WRITE_TIMEOUT_MS`

## Type

**Long** — non-negative integer (milliseconds), `<= Integer.MAX_VALUE`.

## Category

Clients configuration

## Required when

Optional. `0` disables the timeout (JDK-parity default).

## Default

`0` (disabled)

## Purpose

OkHttp `writeTimeout` for each of the three shared HTTP clients
(`DEFAULT_HTTP_CLIENT`, `CUSTOM_HTTP_CLIENT`, `TRUST_EVERY_ONE_HTTP_CLIENT`) —
the maximum interval between two consecutive write operations on a socket,
covering request headers and body chunks. Request bodies are drained into a
bounded buffer before the call is enqueued (see
`HTTP_CLIENT_REQUEST_MAX_BODY_BYTES`), so this timeout bounds the actual socket
write phase only. `0` disables it.

Reload: `$ env-edit` updates the runtime value; `$ rb-modules` rebuilds
`ClientsModule`; `$ rb-tools` rebuilds and re-places the HTTP clients, so the
new transport config takes effect without a restart.

## Example

```bash
export HTTP_CLIENT_WRITE_TIMEOUT_MS=30000
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — through `LxEnvironmentInt.parseLong()`; rejects negatives and `> Integer.MAX_VALUE` |
| `OkHttpClientConfigFactory` | `baseTransport()` — feeds `OkHttpHttpClientConfig.Builder.writeTimeoutMillis()` |
| `OkHttpHttpClientImpl` | constructor — `OkHttpClient.Builder.writeTimeout(...)` |

## Stored in

`ClientsModule.HTTP_CLIENT_WRITE_TIMEOUT_MS`

## Related variables

- [HTTP_CLIENT_READ_TIMEOUT_MS.md](HTTP_CLIENT_READ_TIMEOUT_MS.md) — socket read timeout
- [HTTP_CLIENT_CALL_TIMEOUT_MS.md](HTTP_CLIENT_CALL_TIMEOUT_MS.md) — whole-call timeout
- [HTTP_CLIENT_REQUEST_MAX_BODY_BYTES.md](HTTP_CLIENT_REQUEST_MAX_BODY_BYTES.md) — request-body drain cap

**Last verified:** 2.0.0 — 2026-12-23
