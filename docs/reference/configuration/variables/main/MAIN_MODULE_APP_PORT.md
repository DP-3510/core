# MAIN_MODULE_APP_PORT

## Name

`MAIN_MODULE_APP_PORT`

## Type

**Port (Integer)** — a number between **1** and **65535** inclusive.

## Category

Network configuration

## Required when

Optional in Phase 2. Valid values are ports 1-65535.

## Default

`8080`

## Purpose

The TCP port the embedded Tomcat server listens on. Applied by `SslSetterModule` when Spring Boot
starts. If the whole `NetworkModule` module fails to build, this value is lost and
Tomcat quietly starts on its default port.

## Example

```bash
export MAIN_MODULE_APP_PORT=8443
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkModuleBuilder` | `build()` — through `LxEnvironmentInt.parsePort()` |
| `SslSetterModule` | `customize()` — `factory.setPort()` |
| `NetworkStatusCommand` | displays in `$ ntw-stats` |

## Stored in

`NetworkModule.APP_PORT`

## Related variables

- [network/NETWORK_MODULE_SSL_ENABLED.md](../network/NETWORK_MODULE_SSL_ENABLED.md) — whether SSL is active on this port

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
