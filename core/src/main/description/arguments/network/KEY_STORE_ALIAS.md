# KEY_STORE_ALIAS

## Name

`KEY_STORE_ALIAS`

## Type

**String** — certificate alias name within the keystore. Must be non-empty.

## Category

Network configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true`.

## Purpose

The alias of the private key entry inside the keystore. Tomcat uses this alias to select which certificate to present during TLS handshake.

## Example

```bash
export KEY_STORE_ALIAS=my-app-cert
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkConfigurationsBuilder` | `tryToBuild()` |
| `SslSetter` | `ssl.setKeyAlias()` |

## Stored in

`NetworkConfigurations.KEY_STORE_ALIAS`

## Related variables

- [KEY_STORE_PATH.md](KEY_STORE_PATH.md)
- [KEY_STORE_TYPE.md](KEY_STORE_TYPE.md)
