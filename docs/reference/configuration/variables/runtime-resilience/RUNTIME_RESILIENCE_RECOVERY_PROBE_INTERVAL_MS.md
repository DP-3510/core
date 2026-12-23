# RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS

## Name

`RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS`

## Type

**Long** — missing or empty values fall back to the default.

## Category

Runtime resilience configuration (`RuntimeResilienceConfigurationsModule`, env prefix `RUNTIME_RESILIENCE_`).

## Required when

Optional.

## Default

`30000`

## Purpose

Tick interval in milliseconds of the degraded-mode heap-pressure probe daemon. The probe starts at module registration and ticks while the state is NORMAL — it is the sole automatic PRESSURE producer. Must be >= 1000. Re-resolved every tick, so an `$ env-edit` plus `$ rb-modules` rebuild applies on the next tick without a restart.

Consumers resolve the value lazily through `ModuleManager.getRuntimeResilienceConfigurations()`;
an absent module reproduces the documented default exactly. An `$ env-edit` takes effect after
`$ rb-modules` rebuilds the module — no process restart is required.

## Example

```bash
export RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS=30000
```

## Used by

| Class | Method |
|-------|--------|
| `RuntimeResilienceConfigurationsModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |
| `RuntimeDegradedModeControllerModule` probe daemon — resolved per tick | |

## Stored in

`RuntimeResilienceConfigurationsModule.RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS`

## Related variables

- [RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT.md](RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT.md)
- [RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT.md](RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT.md)
- [RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT.md](RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT.md)

**Last verified:** 2.0.0 — 2026-12-23
