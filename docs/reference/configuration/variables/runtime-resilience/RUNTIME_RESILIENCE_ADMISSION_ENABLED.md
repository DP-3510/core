# RUNTIME_RESILIENCE_ADMISSION_ENABLED

## Name

`RUNTIME_RESILIENCE_ADMISSION_ENABLED`

## Type

**Boolean** — missing or empty values fall back to the default.

## Category

Runtime resilience configuration (`RuntimeResilienceConfigurationsModule`, env prefix `RUNTIME_RESILIENCE_`).

## Required when

Optional.

## Default

`true`

## Purpose

Master escape hatch for the lifecycle-hardening c-03 admission policy
(`DefaultAdmissionPolicyModule`, resolved through `LxAdmissionPolicyInt`). When `false`,
every admission evaluation returns ADMIT — degraded-state (PRESSURE/EMERGENCY) and
lifecycle shedding is disabled without a code change. When `true` (default), the policy
applies: control-plane work is always admitted, PRESSURE defers bounded by
`RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS`, and EMERGENCY rejects non-control-plane
work.

Consumers resolve the value lazily through `ModuleManager.getRuntimeResilienceConfigurations()`;
an absent module reproduces the documented default exactly. An `$ env-edit` takes effect after
`$ rb-modules` rebuilds the module — no process restart is required.

## Example

```bash
export RUNTIME_RESILIENCE_ADMISSION_ENABLED=false
```

## Used by

| Class | Method |
|-------|--------|
| `RuntimeResilienceConfigurationsModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |
| `DefaultAdmissionPolicyModule` | admission evaluation — `false` short-circuits to ADMIT |

## Stored in

`RuntimeResilienceConfigurationsModule.RUNTIME_RESILIENCE_ADMISSION_ENABLED`

## Related variables

- [RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS.md](RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS.md)
- [RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS.md](RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS.md)

**Last verified:** 2.0.0 — 2026-12-23
