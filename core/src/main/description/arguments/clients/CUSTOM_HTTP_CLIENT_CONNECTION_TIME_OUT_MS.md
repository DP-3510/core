# CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS

## Name

`CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS`

## Type

**Long** (integer number) — milliseconds. Parsed via `Long.parseLong()`.

## Category

HTTP clients configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true`.

## Purpose

Connection timeout in milliseconds for the custom HTTP client. Applied via `HttpClient.newBuilder().connectTimeout(Duration.ofMillis(...))`.

## Example

```bash
export CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS=5000
```

This sets a 5-second connection timeout.

## Used by

| Class | Method |
|-------|--------|
| `ClientsConfigurationsBuilder` | `tryoToBuild()` |
| `CustomHttpClientBuilder` | `tryToBuild()` |

## Stored in

`ClientsConfigurations.CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS`

## Related variables

- [BUILD_CUSTOM_HTTP_CLIENT.md](BUILD_CUSTOM_HTTP_CLIENT.md)
- [CUSTOM_HTTP_CLIENT_TLS_VERSION.md](CUSTOM_HTTP_CLIENT_TLS_VERSION.md)
