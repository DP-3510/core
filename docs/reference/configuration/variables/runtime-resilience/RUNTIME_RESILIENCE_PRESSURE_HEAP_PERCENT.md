# RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT

## Name

`RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT`

## Type

**Int** — missing or empty values fall back to the default.

## Category

Runtime resilience configuration (`RuntimeResilienceConfigurationsModule`, env prefix `RUNTIME_RESILIENCE_`).

## Required when

Optional.

## Default

`85`

## Purpose

Heap-used percentage at or above which a probe tick escalates the degraded state NORMAL to PRESSURE. This is the only automatic escalation: EMERGENCY is reachable exclusively through an actual `OutOfMemoryError` report. Valid range is 1..99.

Consumers resolve the value lazily through `ModuleManager.getRuntimeResilienceConfigurations()`;
an absent module reproduces the documented default exactly. An `$ env-edit` takes effect after
`$ rb-modules` rebuilds the module — no process restart is required.

## Example

```bash
export RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT=85
```

## Used by

| Class | Method |
|-------|--------|
| `RuntimeResilienceConfigurationsModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |
| `RuntimeDegradedModeControllerModule` probe loop — resolved per tick | |

## Stored in

`RuntimeResilienceConfigurationsModule.RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT`

## Related variables

- [RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT.md](RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT.md)
- [RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT.md](RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT.md)
- [RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS.md](RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS.md)

**Last verified:** 2.0.0 — 2026-12-23
