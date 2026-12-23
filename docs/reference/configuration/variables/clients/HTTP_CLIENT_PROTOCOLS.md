# HTTP_CLIENT_PROTOCOLS

## Name

`HTTP_CLIENT_PROTOCOLS`

## Type

**String** — comma-separated protocol tokens.

## Category

Clients configuration

## Required when

Optional. Every token must be `h2` or `http/1.1` (case-insensitive); blank
tokens are skipped, duplicates are removed keeping first-seen order, and the
canonical lowercase comma-joined form is stored. The value must not be empty.

## Default

`h2,http/1.1`

## Purpose

Allowed application-layer protocols for the shared OkHttp transport behind all
three `java.net.http.HttpClient` instances (`DEFAULT_HTTP_CLIENT`,
`CUSTOM_HTTP_CLIENT`, `TRUST_EVERY_ONE_HTTP_CLIENT` — all are
`OkHttpHttpClientImpl`-backed adapters). The list maps to OkHttp's
`protocols(...)`:

- `h2` negotiates HTTP/2 **only via TLS ALPN**. Cleartext `http://` URLs are
  always HTTP/1.1 — OkHttp performs no h2c upgrade, a semantic difference from
  the previous JDK client whose `version=HTTP_2` could issue an h2c upgrade
  request.
- An `h2`-only list leaves **no** usable protocol for cleartext URLs, so every
  `http://` exchange fails; include `http/1.1` when cleartext traffic must work.
- `HttpClient.version()` reports `HTTP_2` when `h2` is in the list.

Reload: `$ env-edit` updates the runtime value; `$ rb-modules` rebuilds
`ClientsModule`; `$ rb-tools` rebuilds and re-places the HTTP clients, so the
new transport config takes effect without a restart.

## Example

```bash
export HTTP_CLIENT_PROTOCOLS="h2,http/1.1"
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — token allowlist validation, dedup keeping first-seen order, canonical lowercase storage |
| `OkHttpClientConfigFactory` | `baseTransport()` — feeds `OkHttpHttpClientConfig.Builder.protocols()` |
| `OkHttpHttpClientConfig` | `parseProtocols()` — the single token parser shared by all transport consumers |

## Stored in

`ClientsModule.HTTP_CLIENT_PROTOCOLS` (canonical lowercase comma-joined form)

## Related variables

- [HTTP_CLIENT_MAX_REQUESTS.md](HTTP_CLIENT_MAX_REQUESTS.md) — async admission bound and dispatcher cap

**Last verified:** 2.0.0 — 2026-12-23
