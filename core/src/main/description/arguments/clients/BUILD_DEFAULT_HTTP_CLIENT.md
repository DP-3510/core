# BUILD_DEFAULT_HTTP_CLIENT

## Name

`BUILD_DEFAULT_HTTP_CLIENT`

## Type

**Boolean** — must be exactly `true` or `false` (case-insensitive).

## Category

HTTP clients configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true`.

## Purpose

Controls whether the **default HTTP client** (plain, no custom SSL) is built.

**Important:** The builder logic is inverted — the client is built when this value is `false`, and skipped when `true`. This appears to be a bug in the current implementation.

| Value | Current behavior |
|-------|-----------------|
| `false` | Default HTTP client **is built** |
| `true` | Default HTTP client build is **skipped** with message "not signed to be build" |

## Example

```bash
export BUILD_DEFAULT_HTTP_CLIENT=false
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsConfigurationsBuilder` | `tryoToBuild()` |
| `DefaultHttpClientBuilder` | `tryToBuild()` |

## Stored in

`ClientsConfigurations.BUILD_DEFAULT_HTTP_CLIENT`

## Related variables

- [DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md](DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md)
- [DEFAULT_HTTP_CLIENT_TLS_VERSION.md](DEFAULT_HTTP_CLIENT_TLS_VERSION.md)
