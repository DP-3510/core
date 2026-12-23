# RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH

## Name

`RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH`

## Type

**Int** — missing or empty values fall back to the default.

## Category

Runtime resilience configuration (`RuntimeResilienceConfigurationsModule`, env prefix `RUNTIME_RESILIENCE_`).

## Required when

Optional.

## Default

`1024`

## Purpose

Maximum buffer length in characters for the masked terminal secret-input lane (lifecycle-hardening c-05). Must be >= 1. Enforced DURING accumulation in `SecretInputModule.readSecret` and again at queue time in `CommandInputStreamModule.writeSecret` — over-length input is rejected, never truncated. The name contains `SECRET`, so `Output.isSensitiveName` redacts its value in `$ env`, `$ env-var`, and `*-stats` listings.

Consumers resolve the value lazily through `ModuleManager.getRuntimeResilienceConfigurations()`;
an absent module reproduces the documented default exactly. An `$ env-edit` takes effect after
`$ rb-modules` rebuilds the module — no process restart is required.

## Example

```bash
export RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH=1024
```

## Used by

| Class | Method |
|-------|--------|
| `RuntimeResilienceConfigurationsModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |
| `SecretInputModule` | `readSecret(char[], int)` — accumulation cap (via `TerminalModule.processPendingSecretInput`) |
| `CommandInputStreamModule` | `writeSecret(char[])` — queue-time length gate |

## Stored in

`RuntimeResilienceConfigurationsModule.RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH`

## Related variables

- [RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED.md](RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED.md)
- [RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS.md](RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS.md)

**Last verified:** 2.0.0 — 2026-12-23
