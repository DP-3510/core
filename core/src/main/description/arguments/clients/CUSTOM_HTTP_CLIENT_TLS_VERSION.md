# CUSTOM_HTTP_CLIENT_TLS_VERSION

## Name

`CUSTOM_HTTP_CLIENT_TLS_VERSION`

## Type

**String** — TLS protocol version identifier. Must be non-empty.

## Category

HTTP clients configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true`.

## Purpose

TLS version string stored in clients configuration for the custom HTTP client. Note: the actual TLS version used by `CustomHttpClientBuilder` comes from `NetworkConfigurations.TLS_VERSION`, not this field. This variable is parsed and stored but may not be directly consumed by the builder.

## Example

```bash
export CUSTOM_HTTP_CLIENT_TLS_VERSION=TLSv1.3
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsConfigurationsBuilder` | `tryoToBuild()` |
| `ClientsStatusCommand` | Displays in status output |

## Stored in

`ClientsConfigurations.CUSTOM_HTTP_CLIENT_TLS_VERSION`

## Related variables

- [BUILD_CUSTOM_HTTP_CLIENT.md](BUILD_CUSTOM_HTTP_CLIENT.md)
- [TLS_VERSION.md](../network/TLS_VERSION.md) — actually used by the builder
