# RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED

## Name

`RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED`

## Type

**Boolean** — missing or empty values fall back to the default.

## Category

Runtime resilience configuration (`RuntimeResilienceConfigurationsModule`, env prefix `RUNTIME_RESILIENCE_`).

## Required when

Optional.

## Default

`true`

## Purpose

Master toggle for the structured log-redaction pipeline. Must parse as a boolean; missing or empty values fall back to `true`. Consumed by the lifecycle-hardening c-06 redaction pipeline: `SecretRedactionInterceptor` (the built-in first `LxLogInterceptorInt` of the `LogEvent` pipeline) and the flattened `print()`/stream-failure scrub paths in `LogOutputModule` resolve it live per emission through `ModuleManager.getRuntimeResilienceConfigurations()` — `false` passes every message verbatim. The name contains `SECRET`, so `Output.isSensitiveName` redacts its value in `$ env`, `$ env-var`, and `*-stats` listings — set it via the environment, not by reading it back.

Consumers resolve the value lazily through `ModuleManager.getRuntimeResilienceConfigurations()`;
an absent module reproduces the documented default exactly. An `$ env-edit` takes effect after
`$ rb-modules` rebuilds the module — no process restart is required.

## Example

```bash
export RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED=false
```

## Used by

| Class | Method |
|-------|--------|
| `RuntimeResilienceConfigurationsModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |
| `SecretRedactionInterceptor` / `LogOutputModule` | live per-event/per-print resolution via `ModuleManager.getRuntimeResilienceConfigurations()` |

## Stored in

`RuntimeResilienceConfigurationsModule.RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED`

## Related variables

- [RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH.md](RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH.md)
- [RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS.md](RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS.md)

**Last verified:** 2.0.0 — 2026-12-23
