# PERFORMANCE_MODULE_IS_CUSTOM

## Name

`PERFORMANCE_MODULE_IS_CUSTOM`

## Type

**Boolean** — `true`/`false`; missing or empty values fall back to the default.

## Category

Performance configuration (`PerformanceModuleBuilder`).

## Required when

Optional.

## Default

`true` — an absent or empty variable behaves exactly like `true`.

## Purpose

Controls whether `PerformanceModuleBuilder` parses the module's custom
environment variables (`PERFORMANCE_MODULE_STATS_LOG_ENABLED` and
`PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS`). When set to `false`, every
custom variable is ignored and the module is built with pure defaults — the
same result as bootstrapping with none of them set. An invalid non-empty
value fails the module build. This flag is distinct from
`PERF_MODULE_IS_CUSTOM`, which gates the `PERF_*` tuning surface.

## Example

```bash
export PERFORMANCE_MODULE_IS_CUSTOM=false
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseBoolean()`; `false` rebuilds against an empty environment so every module variable falls back to its default |

## Stored in

Not stored — consumed only at build time; the built `PerformanceModule` carries the resolved values.

## Related variables

- [PERFORMANCE_MODULE_STATS_LOG_ENABLED.md](PERFORMANCE_MODULE_STATS_LOG_ENABLED.md) — stats-log master switch
- [README.md](README.md) — performance monitor variable index
- [../README.md](../README.md) — consolidated configuration reference

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
