# BUILD_TRUST_EVERY_ONE_HTTP_CLIENT

## Name

`BUILD_TRUST_EVERY_ONE_HTTP_CLIENT`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

Clients configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true`.

## Purpose

Whether the trust-everything `HttpClient` (accepts any certificate from any host) is built. Only use it on trusted networks; fetch it via `ModuleManager.getTrustEveryOneHttpClient()`.

## Example

```bash
export BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=false
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsConfigurationsBuilder` | `processing()` — via `Parse` |
| `ClientsStatusCommand` | displays in `$ clients-stats` / `$ clnt-stats` |

## Stored in

`ClientsConfigurations.BUILD_TRUST_EVERY_ONE_HTTP_CLIENT`
