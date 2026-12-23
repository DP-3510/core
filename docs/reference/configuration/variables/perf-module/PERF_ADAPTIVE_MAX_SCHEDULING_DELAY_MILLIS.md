# PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS

## Name

`PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS`

## Type

**Long** — missing or empty values fall back to the default.

## Category

Performance tuning configuration (`PerformanceTuningModule`, env prefix `PERF_`).

## Required when

Optional. Must be greater than or equal to `100` (the `SCHEDULING_DELAY`
seed) — validated **independently of `PERF_ADAPTIVE_ENABLED`**, so an invalid
value fails the module build even when the adaptive engine is off.

## Default

`30000`

## Purpose

Upper bound in milliseconds for adaptive `SCHEDULING_DELAY` suggestions. It is
the single source of truth for two clamps: the engine's emission ceiling
(`AdaptivePolicyEngine` reads it live off the tuning module per evaluation)
and the applied clamp (`AdaptiveDirectiveApplierModule` reads it per
directive application and per delay read through
`LxPerformanceConstraintsInt.getAdaptiveMaxSchedulingDelayMillis()`, which
re-reads the **registered** tuning module per call). A value of `100` makes
the seed equal the ceiling — near-no-op throttling. See
[core/performance/adaptive-policy.md](../../../../core/performance/adaptive-policy.md).

## Example

```bash
export PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS=15000
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceTuningModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseLong()` |
| `AdaptivePolicyEngine` | `resolveSchedulingDelayCeilingMillis()` — emission ceiling |
| `PerformanceConstraintsModule` | `getAdaptiveMaxSchedulingDelayMillis()` — live contract read |
| `AdaptiveDirectiveApplierModule` | apply/read clamp of the `SCHEDULING_DELAY` target |

## Stored in

`PerformanceTuningModule.PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS`

## Related variables

- [PERF_ADAPTIVE_ENABLED.md](PERF_ADAPTIVE_ENABLED.md)
- [PERF_ADAPTIVE_CHECK_INTERVAL_MS.md](PERF_ADAPTIVE_CHECK_INTERVAL_MS.md)
- [PERF_ADAPTIVE_MAX_STEP_PERCENT.md](PERF_ADAPTIVE_MAX_STEP_PERCENT.md)
- [PERF_ADAPTIVE_COOLDOWN_MS.md](PERF_ADAPTIVE_COOLDOWN_MS.md)
- [PERF_ADAPTIVE_STABILIZATION_SAMPLES.md](PERF_ADAPTIVE_STABILIZATION_SAMPLES.md)

**Last verified:** 2.0.0 — 2026-12-23
