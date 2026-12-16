# mTLS_ENABLED

## Name

`mTLS_ENABLED`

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
export mTLS_ENABLED=true
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkModuleBuilder` | `build()` — through `LxEnvironmentInt.parseBoolean()` |
| `CustomHttpClientBuilder` | `build()` — installs client-certificate key managers |
| `SslSetterModule` | `customize()` — sets Tomcat client authentication to `NEED` |
| `NetworkStatusCommand` | displays in `$ ntw-stats` |

## Stored in

`NetworkModule.mTLS_ENABLED`

## Related variables

- [SSL_ENABLED.md](SSL_ENABLED.md), [KEY_STORE_ALIAS.md](KEY_STORE_ALIAS.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
