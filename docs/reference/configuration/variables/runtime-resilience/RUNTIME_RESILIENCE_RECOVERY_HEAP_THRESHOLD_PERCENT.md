# RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT

## Name

`RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT`

## Type

**Int** — missing or empty values fall back to the default.

## Category

Runtime resilience configuration (`RuntimeResilienceConfigurationsModule`, env prefix `RUNTIME_RESILIENCE_`).

## Required when

Optional.

## Default

`70`

## Purpose

Heap-used percentage below which a recovery evaluation counts as qualifying evidence for a downward degraded-state transition (EMERGENCY to PRESSURE, or PRESSURE to NORMAL). Valid range is 1..99; the builder rejects any other value and fails the whole module build.

Consumers resolve the value lazily through `ModuleManager.getRuntimeResilienceConfigurations()`;
an absent module reproduces the documented default exactly. An `$ env-edit` takes effect after
`$ rb-modules` rebuilds the module — no process restart is required.

## Example

```bash
export RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT=70
```

## Used by

| Class | Method |
|-------|--------|
| `RuntimeResilienceConfigurationsModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |
| `RuntimeDegradedModeControllerModule` probe loop — resolves `ModuleManager.getRuntimeResilienceConfigurations()` on every tick | |

## Stored in

`RuntimeResilienceConfigurationsModule.RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT`

## Related variables

- [RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT.md](RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT.md)
- [RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS.md](RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS.md)
- [RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT.md](RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT.md)

**Last verified:** 2.0.0 — 2026-12-23
