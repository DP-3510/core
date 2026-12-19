# MAIN_MODULE_IS_CUSTOM

## Name

`MAIN_MODULE_IS_CUSTOM`

## Type

**Boolean** — `true`/`false`; missing or empty values fall back to the default.

## Category

Main configuration (`MainModuleBuilder`).

## Required when

Optional.

## Default

`true` — an absent or empty variable behaves exactly like `true`.

## Purpose

Controls whether `MainModuleBuilder` parses the module's custom environment
variables (`MAIN_MODULE_CORE_AUTO_START`, `MAIN_MODULE_IS_APP_ACTIVE`,
`MAIN_MODULE_APP_NAME`, `MAIN_MODULE_FAILSAFE_MODE`). When set to `false`,
every custom variable is ignored and the module is built with pure defaults —
the same result as bootstrapping with none of them set. An invalid non-empty
value fails the module build. Note: `MAIN_MODULE_FAILSAFE_MODE` is also
re-read from the environment at bootstrap-failure time by
`CoreBootstrapModule` and at shutdown-call time by `ShutdownControllerModule`,
so the failsafe keep-alive and shutdown suppression still honor a set value
even when this switch builds `MainModule` with defaults — see
[MAIN_MODULE_FAILSAFE_MODE.md](MAIN_MODULE_FAILSAFE_MODE.md).

## Example

```bash
export MAIN_MODULE_IS_CUSTOM=false
```

## Used by

| Class | Method |
|-------|--------|
| `MainModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseBoolean()`; `false` rebuilds against an empty environment so every module variable falls back to its default |

## Stored in

Not stored — consumed only at build time; the built `MainModule` carries the resolved values.

## Related variables

- [MAIN_MODULE_CORE_AUTO_START.md](MAIN_MODULE_CORE_AUTO_START.md) — full-bootstrap gate
- [README.md](README.md) — main module variable index
- [../README.md](../README.md) — consolidated configuration reference

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-19
