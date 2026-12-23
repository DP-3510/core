# RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS

## Name

`RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS`

## Type

**Long** — missing or empty values fall back to the default.

## Category

Runtime resilience configuration (`RuntimeResilienceConfigurationsModule`, env prefix `RUNTIME_RESILIENCE_`).

## Required when

Optional.

## Default

`0`

## Purpose

Defer budget in milliseconds for workload and task admission while the degraded state is PRESSURE; `0` rejects immediately instead of deferring. Must be >= 0. Consumed by the lifecycle-hardening c-03 admission policy (`DefaultAdmissionPolicyModule.evaluateWithDefer`): while PRESSURE the gate polls for recovery up to this budget, re-checking lifecycle state, interruption, and degraded state; expiry or EMERGENCY rejects.

Consumers resolve the value lazily through `ModuleManager.getRuntimeResilienceConfigurations()`;
an absent module reproduces the documented default exactly. An `$ env-edit` takes effect after
`$ rb-modules` rebuilds the module — no process restart is required.

## Example

```bash
export RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS=0
```

## Used by

| Class | Method |
|-------|--------|
| `RuntimeResilienceConfigurationsModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |
| `DefaultAdmissionPolicyModule` | `evaluateWithDefer()` — PRESSURE defer budget, resolved live |

## Stored in

`RuntimeResilienceConfigurationsModule.RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS`

## Related variables

- [RUNTIME_RESILIENCE_ADMISSION_ENABLED.md](RUNTIME_RESILIENCE_ADMISSION_ENABLED.md)
- [RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS.md](RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS.md)
- [RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES.md](RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES.md)
- [RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS.md](RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS.md)

**Last verified:** 2.0.0 — 2026-12-23
