# NETWORK_MODULE_IS_CUSTOM

## Name

`NETWORK_MODULE_IS_CUSTOM`

## Type

**Boolean** — `true`/`false`; missing or empty values fall back to the default.

## Category

Network configuration (`NetworkModuleBuilder`).

## Required when

Optional.

## Default

`true` — an absent or empty variable behaves exactly like `true`.

## Purpose

Controls whether `NetworkModuleBuilder` parses the module's custom
environment variables (`MAIN_MODULE_APP_PORT`, `NETWORK_MODULE_SSL_ENABLED`, `NETWORK_MODULE_MTLS_ENABLED`,
`NETWORK_MODULE_TLS_VERSION`, `NETWORK_MODULE_SSL_CONTEXT_NAME`, and every `NETWORK_MODULE_KEY_STORE_*`/`NETWORK_MODULE_TRUST_STORE_*`
knob). When set to `false`, every custom variable is ignored and the module
is built with pure defaults — plain HTTP on the default port, exactly as if
none of them were set. An invalid non-empty value fails the module build.

## Example

```bash
export NETWORK_MODULE_IS_CUSTOM=false
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseBoolean()`; `false` rebuilds against an empty environment so every module variable falls back to its default |

## Stored in

Not stored — consumed only at build time; the built `NetworkModule` carries the resolved values.

## Related variables

- [NETWORK_MODULE_SSL_ENABLED.md](NETWORK_MODULE_SSL_ENABLED.md) — TLS master switch
- [README.md](README.md) — network variable index
- [../README.md](../README.md) — consolidated configuration reference

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
