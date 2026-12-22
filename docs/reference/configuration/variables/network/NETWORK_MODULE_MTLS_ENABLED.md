# NETWORK_MODULE_MTLS_ENABLED

## Name

`NETWORK_MODULE_MTLS_ENABLED`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

Network configuration

## Required when

Optional in Phase 2.

## Default

`false`

## Purpose

Marks the application as mutual-TLS capable. The custom HTTP client uses this flag to decide
whether client-certificate key managers are installed. Spring Boot server SSL wiring uses the same
flag to require a client certificate during the TLS handshake.

## Example

```bash
export NETWORK_MODULE_MTLS_ENABLED=true
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkModuleBuilder` | `build()` — through `LxEnvironmentInt.parseBoolean()` |
| `CustomHttpClientBuilder` | `build()` — installs client-certificate key managers |
| `SslSetterModule` | `customize()` — sets Tomcat client authentication to `NEED` |
| `NetworkStatusCommand` | displays in `$ ntw-stats` |

## Stored in

`NetworkModule.NETWORK_MODULE_MTLS_ENABLED`

## Related variables

- [NETWORK_MODULE_SSL_ENABLED.md](NETWORK_MODULE_SSL_ENABLED.md), [NETWORK_MODULE_KEY_STORE_ALIAS.md](NETWORK_MODULE_KEY_STORE_ALIAS.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
