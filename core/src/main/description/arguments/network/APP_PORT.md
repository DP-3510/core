# APP_PORT

## Name

`APP_PORT`

## Type

**Port (Integer)** — must be a number between **1** and **65535** inclusive.

## Category

Network configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true`.

## Purpose

The TCP port on which the embedded Tomcat server listens. Applied by `SslSetter` when Spring Boot starts.

## Example

```bash
export APP_PORT=8443
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkConfigurationsBuilder` | `tryToBuild()` — via `Parse.toPort()` |
| `SslSetter` | `customize()` — calls `factory.setPort()` |
| `NetworkStatusCommand` | Displays in `$ network-stats` |

## Stored in

`NetworkConfigurations.APP_PORT`

## Related variables

- [SSL_ENABLED.md](SSL_ENABLED.md) — whether SSL is active on this port
