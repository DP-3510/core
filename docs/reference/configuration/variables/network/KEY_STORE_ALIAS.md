# KEY_STORE_ALIAS

## Name

`KEY_STORE_ALIAS`

## Type

**String** — alias entry inside the keystore.

## Category

Network configuration

## Required when

Required only when `SSL_ENABLED=true`.

## Default

`not-set`

## Purpose

Keystore entry alias applied by `SslSetterModule` (`ssl.setKeyAlias`) when Tomcat picks its
certificate.

## Example

```bash
export KEY_STORE_ALIAS=server
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkModuleBuilder` | `build()` — through `LxEnvironmentInt.parseString()` |
| `SslSetterModule` | `customize()` — `ssl.setKeyAlias()` |

## Stored in

`NetworkModule.KEY_STORE_ALIAS`

## Related variables

- [KEY_STORE_PATH.md](KEY_STORE_PATH.md), [KEY_STORE_TYPE.md](KEY_STORE_TYPE.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
