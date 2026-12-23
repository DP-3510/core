# HTTP_CLIENT_REQUEST_MAX_BODY_BYTES

## Name

`HTTP_CLIENT_REQUEST_MAX_BODY_BYTES`

## Type

**Long** — positive integer (bytes), `<= Integer.MAX_VALUE`.

## Category

Clients configuration

## Required when

Optional.

## Default

`1073741824` (1 GiB — reuses `ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES`)

## Purpose

Maximum size of a request body the OkHttp adapter will drain for each of the
three shared HTTP clients (`DEFAULT_HTTP_CLIENT`, `CUSTOM_HTTP_CLIENT`,
`TRUST_EVERY_ONE_HTTP_CLIENT`). The adapter buffers every `HttpRequest`
`BodyPublisher` into a `byte[]` before the call is enqueued (the JDK client
streamed publishers), so this cap bounds the new heap exposure: a publisher
that declares or produces more than the cap fails the send before anything is
transmitted. Bodies within the cap are unaffected. This knob applies to every
request kind uniformly — `ofString`, `ofByteArray`, `ofInputStream`, `ofFile`,
and custom publishers all drain through the same capped subscriber.

**Backward-compatibility note:** request bodies larger than the cap now fail
where the JDK client previously streamed them — this is an intentional
tightening, not a transport bug. Raise the limit for legitimately large
uploads; lower it under memory pressure.

Reload: `$ env-edit` updates the runtime value; `$ rb-modules` rebuilds
`ClientsModule`; `$ rb-tools` rebuilds and re-places the HTTP clients, so the
new transport config takes effect without a restart.

## Example

```bash
export HTTP_CLIENT_REQUEST_MAX_BODY_BYTES=268435456
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — through `LxEnvironmentInt.parseLong()`; rejects non-positive values and `> Integer.MAX_VALUE` |
| `OkHttpClientConfigFactory` | `baseTransport()` — feeds `OkHttpHttpClientConfig.Builder.maxRequestBodyBytes()` |
| `OkHttpHttpClientImpl` | `drainBodyPublisher()` — fail-fast on declared `contentLength` over the cap plus a running-total check chunk by chunk |

## Stored in

`ClientsModule.HTTP_CLIENT_REQUEST_MAX_BODY_BYTES`

## Related variables

- [HTTP_RESPONSE_MAX_BODY_BYTES.md](HTTP_RESPONSE_MAX_BODY_BYTES.md) — per-response body cap enforced during adapter materialization
- [HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES.md](HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES.md) — aggregate in-flight response body budget
- [HTTP_CLIENT_ASYNC_POOL_SIZE.md](HTTP_CLIENT_ASYNC_POOL_SIZE.md) — bounds the resident drain buffers of in-flight async calls

**Last verified:** 2.0.0 — 2026-12-23
