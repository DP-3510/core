# DEBUGGING_MODULE_IS_CUSTOM

## Name

`DEBUGGING_MODULE_IS_CUSTOM`

## Type

**Boolean** — `true`/`false`; missing or empty values fall back to the default.

## Category

Debugging configuration (`DebuggingModuleBuilder`).

## Required when

Optional.

## Default

`true` — an absent or empty variable behaves exactly like `true`.

## Purpose

Controls whether `DebuggingModuleBuilder` parses the module's custom
environment variables (`DEBUGGING_MODULE_TOGGLE_TIME_HOURS` and every
`DEBUGGING_MODULE_*_OUT_PUT` console toggle). When set to `false`, every
custom variable is ignored and the module is built with pure defaults — the
same result as bootstrapping with none of them set. An invalid non-empty
value fails the module build.

## Example

```bash
export DEBUGGING_MODULE_IS_CUSTOM=false
```

## Used by

| Class | Method |
|-------|--------|
| `DebuggingModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseBoolean()`; `false` rebuilds against an empty environment so every module variable falls back to its default |

## Stored in

Not stored — consumed only at build time; the built `DebuggingModule` carries the resolved values.

## Related variables

- [DEBUGGING_MODULE_INFO_OUT_PUT.md](DEBUGGING_MODULE_INFO_OUT_PUT.md) — representative console toggle
- [README.md](README.md) — debugging module variable index
- [../README.md](../README.md) — consolidated configuration reference

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
