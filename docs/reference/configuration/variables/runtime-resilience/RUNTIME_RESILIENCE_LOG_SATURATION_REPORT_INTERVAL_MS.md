# RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS

## Name

`RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS`

## Type

**Long** — missing or empty values fall back to the default.

## Category

Runtime resilience configuration (`RuntimeResilienceConfigurationsModule`, env prefix `RUNTIME_RESILIENCE_`).

## Required when

Optional.

## Default

`60000`

## Purpose

Report cadence in milliseconds for aggregated log-saturation counters. Must be >= 1. Consumed by lifecycle-hardening c-04: `LogOutputModule.reportThrottledStreamFailure` emits at most one human-readable drop report per kind per interval while the `LxLogSaturationMetricsInt` counters (visible via `CoreRuntimeStatus` and `$ res-stats`) carry the truth. Read live per report — a configurations-module rebuild reloads it without a restart.

Consumers resolve the value lazily through `ModuleManager.getRuntimeResilienceConfigurations()`;
an absent module reproduces the documented default exactly. An `$ env-edit` takes effect after
`$ rb-modules` rebuilds the module — no process restart is required.

## Example

```bash
export RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS=60000
```

## Used by

| Class | Method |
|-------|--------|
| `RuntimeResilienceConfigurationsModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |
| `LogOutputModule` | `reportThrottledStreamFailure()` — per-kind report throttle interval |

## Stored in

`RuntimeResilienceConfigurationsModule.RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS`

## Related variables

- [RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS.md](RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS.md)
- [RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS.md](RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS.md)

**Last verified:** 2.0.0 — 2026-12-23
