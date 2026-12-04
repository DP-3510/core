# APP_PORT

## Name

`APP_PORT`

## Type

**Port (Integer)** — a number between **1** and **65535** inclusive.

## Category

Network configuration

## Required when

Optional in Phase 2. Valid values are ports 1-65535.

## Default

`8080`

## Purpose

The TCP port the embedded Tomcat server listens on. Applied by `SslSetter` when Spring Boot
starts. If the whole `NetworkConfigurations` module fails to build, this value is lost and
Tomcat quietly starts on its default port.

## Example

```bash
export APP_PORT=8443
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkConfigurationsBuilder` | `tryToBuild()` — through `Environment.parsePort()` |
| `SslSetter` | `customize()` — `factory.setPort()` |
| `NetworkStatusCommand` | displays in `$ network-stats` / `$ ntw-stats` |

## Stored in

`NetworkConfigurations.APP_PORT`

## Related variables

- [SSL_ENABLED.md](SSL_ENABLED.md) — whether SSL is active on this port
