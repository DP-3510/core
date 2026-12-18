# EXECUTION_MODULE_IS_CUSTOM

## Name

`EXECUTION_MODULE_IS_CUSTOM`

## Type

**Boolean** — `true`/`false`; missing or empty values fall back to the default.

## Category

Execution engine configuration (`ExecutionModuleBuilder`).

## Required when

Optional.

## Default

`true` — an absent or empty variable behaves exactly like `true`.

## Purpose

Controls whether `ExecutionModuleBuilder` parses the module's custom
environment variables (every `EXECUTION_MODULE_*` ceiling, toggle, and
metrics knob). When set to `false`, every custom variable is ignored and the
module is built with pure defaults — the same result as bootstrapping with
none of them set. An invalid non-empty value fails the module build.

## Example

```bash
export EXECUTION_MODULE_IS_CUSTOM=false
```

## Used by

| Class | Method |
|-------|--------|
| `ExecutionModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseBoolean()`; `false` rebuilds against an empty environment so every module variable falls back to its default |

## Stored in

Not stored — consumed only at build time; the built `ExecutionModule` carries the resolved values.

## Related variables

- [EXECUTION_MODULE_ENABLED.md](EXECUTION_MODULE_ENABLED.md) — engine master switch
- [README.md](README.md) — execution module variable index
- [../README.md](../README.md) — consolidated configuration reference

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
