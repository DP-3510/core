# ROOT_PROTECTION_IS_CUSTOM

## Name

`ROOT_PROTECTION_IS_CUSTOM`

## Type

**Boolean** — `true`/`false`; missing or empty values fall back to the default.

## Category

Root protection configuration (`RootProtectionModuleBuilder`).

## Required when

Optional.

## Default

`true` — an absent or empty variable behaves exactly like `true`.

## Purpose

Controls whether `RootProtectionModuleBuilder` parses the module's custom
environment variables (`ROOT_PROTECTION_MODE` and
`ROOT_PROTECTION_MAX_ACTIVE_TOKENS`). When set to `false`, every custom
variable is ignored and the module is built with pure defaults —
`STRICT_PROTECTION` mode with the default token cap, exactly as if none of
them were set. An invalid non-empty value fails the module build.

## Example

```bash
export ROOT_PROTECTION_IS_CUSTOM=false
```

## Used by

| Class | Method |
|-------|--------|
| `RootProtectionModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseBoolean()`; `false` rebuilds against an empty environment so every module variable falls back to its default |

## Stored in

Not stored — consumed only at build time; the built `RootProtectionModule` carries the resolved values.

## Related variables

- [ROOT_PROTECTION_MODE.md](ROOT_PROTECTION_MODE.md) — protection-mode latch
- [README.md](README.md) — root protection variable index
- [../README.md](../README.md) — consolidated configuration reference

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
