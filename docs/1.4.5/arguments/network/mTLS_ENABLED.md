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

Marks the application as mutual-TLS capable. The custom HTTP client (client certificate mTLS)
is intended to be built only with this flag enabled.

## Example

```bash
export mTLS_ENABLED=true
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkConfigurationsBuilder` | `tryToBuild()` — through `Environment.parseBoolean()` |
| `NetworkStatusCommand` | displays in `$ network-stats` / `$ ntw-stats` |

## Stored in

`NetworkConfigurations.mTLS_ENABLED`

## Related variables

- [SSL_ENABLED.md](SSL_ENABLED.md), [KEY_STORE_ALIAS.md](KEY_STORE_ALIAS.md)
