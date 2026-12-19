# BUILD_TRUST_EVERY_ONE_HTTP_CLIENT

## Name

`BUILD_TRUST_EVERY_ONE_HTTP_CLIENT`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

Clients configuration

## Required when

Optional in Phase 2. Intended only for controlled local development.

## Default

`false`

## Purpose

Whether the trust-everything `HttpClient` (accepts any certificate from any host — chain **and** hostname/SAN verification are both bypassed via the OkHttp-backed `TrustEveryOneHttpClientImpl` adapter) is built. When enabled, Vault secret loading may use it as a final fallback after secure clients fail. Only use it on trusted networks; fetch it via `ModuleManager.getTrustEveryOneHttpClient()`.

This is only the first opt-in: the build is refused unless
`TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE=true` is also set (see
[TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE.md](TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE.md)).

## Example

```bash
export BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=false
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — via `Parse` |
| `ClientsStatusCommand` | displays in `$ cli-stats` |

## Stored in

`ClientsModule.BUILD_TRUST_EVERY_ONE_HTTP_CLIENT`

## Related variables

- [TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE.md](TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE.md) — second required opt-in for the insecure build
- [TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED.md](TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-19
