# VAULT_MODULE_IS_CUSTOM

## Name

`VAULT_MODULE_IS_CUSTOM`

## Type

**Boolean** — `true`/`false`; missing or empty values fall back to the default.

## Category

Vault configuration (`VaultModuleBuilder`).

## Required when

Optional.

## Default

`true` — an absent or empty variable behaves exactly like `true`.

## Purpose

Controls whether `VaultModuleBuilder` parses the module's custom environment
variables (`VAULT_MODULE_USE`, `VAULT_MODULE_PROTOCOL`, `VAULT_MODULE_HOST`, `VAULT_MODULE_PORT`). When
set to `false`, every custom variable is ignored and the module is built
with pure defaults — Vault disabled (`VAULT_MODULE_USE=false`), exactly as if none
of them were set. An invalid non-empty value fails the module build.

## Example

```bash
export VAULT_MODULE_IS_CUSTOM=false
```

## Used by

| Class | Method |
|-------|--------|
| `VaultModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseBoolean()`; `false` rebuilds against an empty environment so every module variable falls back to its default |

## Stored in

Not stored — consumed only at build time; the built `VaultModule` carries the resolved values.

## Related variables

- [VAULT_MODULE_USE.md](VAULT_MODULE_USE.md) — Vault master switch
- [README.md](README.md) — vault variable index
- [../README.md](../README.md) — consolidated configuration reference

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
