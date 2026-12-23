# HTTP_CLIENT_REDIRECT_POLICY

## Name

`HTTP_CLIENT_REDIRECT_POLICY`

## Type

**String** — `NEVER`, `NORMAL`, or `ALWAYS` (case-insensitive; stored uppercase).

## Category

Clients configuration

## Required when

Optional. Any other value fails the module build.

## Default

`NEVER` (JDK-parity — redirects are not followed)

## Purpose

Redirect handling for each of the three shared HTTP clients
(`DEFAULT_HTTP_CLIENT`, `CUSTOM_HTTP_CLIENT`, `TRUST_EVERY_ONE_HTTP_CLIENT`),
mapped onto OkHttp's `followRedirects`/`followSslRedirects`:

| Value | OkHttp mapping | Effect |
|-------|----------------|--------|
| `NEVER` | `followRedirects=false`, `followSslRedirects=false` | Redirect responses are returned to the caller untouched. |
| `NORMAL` | `followRedirects=true`, `followSslRedirects=false` | Follows redirects except HTTPS→HTTP downgrades. |
| `ALWAYS` | `followRedirects=true`, `followSslRedirects=true` | Follows all redirects including HTTPS→HTTP downgrades — insecure; use only on trusted networks. |

`HttpClient.followRedirects()` reports the configured policy.

Reload: `$ env-edit` updates the runtime value; `$ rb-modules` rebuilds
`ClientsModule`; `$ rb-tools` rebuilds and re-places the HTTP clients, so the
new transport config takes effect without a restart.

## Example

```bash
export HTTP_CLIENT_REDIRECT_POLICY=NORMAL
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — case-insensitive allowlist validation, stored uppercase |
| `OkHttpClientConfigFactory` | `baseTransport()` — `Redirect.valueOf` feeds `OkHttpHttpClientConfig.Builder.redirectPolicy()` |
| `OkHttpHttpClientImpl` | constructor — `followRedirects`/`followSslRedirects` switch; `followRedirects()` accessor |

## Stored in

`ClientsModule.HTTP_CLIENT_REDIRECT_POLICY`

## Related variables

- [HTTP_CLIENT_PROTOCOLS.md](HTTP_CLIENT_PROTOCOLS.md) — protocol allowlist for the same transport

**Last verified:** 2.0.0 — 2026-12-23
