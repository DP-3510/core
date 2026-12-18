# PERF_MODULE_IS_CUSTOM

## Name

`PERF_MODULE_IS_CUSTOM`

## Type

**Boolean** — `true`/`false`; missing or empty values fall back to the default.

## Category

Performance tuning configuration (`PerformanceTuningModuleBuilder`).

## Required when

Optional.

## Default

`true` — an absent or empty variable behaves exactly like `true`.

## Purpose

Controls whether `PerformanceTuningModuleBuilder` parses the module's custom
environment variables (every `PERF_*` ceiling, threshold, cleanup, GC,
adaptive, and metrics knob). When set to `false`, every custom variable is
ignored and the module is built with pure defaults — the same result as
bootstrapping with none of them set. An invalid non-empty value fails the
module build. This flag is distinct from `PERFORMANCE_MODULE_IS_CUSTOM`,
which gates the `PERFORMANCE_MODULE_*` stats-log surface.

## Example

```bash
export PERF_MODULE_IS_CUSTOM=false
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceTuningModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseBoolean()`; `false` rebuilds against an empty environment so every module variable falls back to its default |

## Stored in

Not stored — consumed only at build time; the built `PerformanceTuningModule` carries the resolved values.

## Related variables

- [PERF_ADAPTIVE_ENABLED.md](PERF_ADAPTIVE_ENABLED.md) — representative tuning knob
- [README.md](README.md) — performance tuning variable index
- [../README.md](../README.md) — consolidated configuration reference

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
