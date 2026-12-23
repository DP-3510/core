# RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT

## Name

`RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT`

## Type

**Int** — missing or empty values fall back to the default.

## Category

Runtime resilience configuration (`RuntimeResilienceConfigurationsModule`, env prefix `RUNTIME_RESILIENCE_`).

## Required when

Optional.

## Default

`3`

## Purpose

Number of consecutive qualifying recovery evaluations required before the degraded-state controller steps the state down one level. Any non-qualifying evaluation resets the streak; an epoch invalidation (a new `OutOfMemoryError` latch) discards a partial streak entirely. Must be >= 1.

Consumers resolve the value lazily through `ModuleManager.getRuntimeResilienceConfigurations()`;
an absent module reproduces the documented default exactly. An `$ env-edit` takes effect after
`$ rb-modules` rebuilds the module — no process restart is required.

## Example

```bash
export RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT=3
```

## Used by

| Class | Method |
|-------|--------|
| `RuntimeResilienceConfigurationsModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |
| `RuntimeDegradedModeControllerModule` recovery streak — resolved per probe tick | |

## Stored in

`RuntimeResilienceConfigurationsModule.RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT`

## Related variables

- [RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT.md](RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT.md)
- [RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS.md](RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS.md)
- [RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT.md](RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT.md)

**Last verified:** 2.0.0 — 2026-12-23
