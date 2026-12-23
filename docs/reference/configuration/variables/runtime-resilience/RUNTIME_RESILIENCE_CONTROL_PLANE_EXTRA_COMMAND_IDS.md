# RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS

## Name

`RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS`

## Type

**String** — comma-separated command ids; missing or empty values fall back to the default.

## Category

Runtime resilience configuration (`RuntimeResilienceConfigurationsModule`, env prefix `RUNTIME_RESILIENCE_`).

## Required when

Optional.

## Default

(empty — no extra ids)

## Purpose

Embedder extension of the built-in control-plane command allowlist
(`ControlPlaneCommandIds`, lifecycle-hardening c-03). Ids listed here — trimmed, blank
entries ignored — are classified as control-plane work and therefore admitted even while
the degraded state is EMERGENCY, alongside the built-in ids (gc, `*-stats`,
shutdown/stop/help/usage and similar). Use it for embedder operations commands that must
stay reachable during an outage. Read-only `*-status` ids are deliberately NOT
control-plane by default; list them here explicitly if they must survive EMERGENCY.

Consumers resolve the value lazily through `ModuleManager.getRuntimeResilienceConfigurations()`;
an absent module reproduces the documented default exactly. An `$ env-edit` takes effect after
`$ rb-modules` rebuilds the module — no process restart is required.

## Example

```bash
export RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS=my-ops-command,my-healthcheck
```

## Used by

| Class | Method |
|-------|--------|
| `RuntimeResilienceConfigurationsModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |
| `ControlPlaneCommandIds` | `isControlPlaneCommand()` — extra ids extend the static allowlist |
| `TerminalCommandControllerModule` | command admission classification under EMERGENCY |

## Stored in

`RuntimeResilienceConfigurationsModule.RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS`

## Related variables

- [RUNTIME_RESILIENCE_ADMISSION_ENABLED.md](RUNTIME_RESILIENCE_ADMISSION_ENABLED.md)
- [RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS.md](RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS.md)

**Last verified:** 2.0.0 — 2026-12-23
