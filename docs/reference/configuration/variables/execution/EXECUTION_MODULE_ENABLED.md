# EXECUTION_MODULE_ENABLED

## Name

`EXECUTION_MODULE_ENABLED`

## Type

**Boolean** — `true`/`false`; missing or empty values fall back to the default.

## Category

Execution engine configuration (`ExecutionModule`).

## Required when

Optional. When `false`, `LxExecutionManagerInt.runWorkload`/`runWorkloadSync`
reject every run — the engine stays registered but inert.

## Default

`true`

## Purpose

Master switch for the execution engine. Disable it to keep core booted without
accepting workload runs (e.g. maintenance mode, tests that must not spawn
worker threads).

## Example

```bash
export EXECUTION_MODULE_ENABLED=false
```

## Used by

| Class | Method |
|-------|--------|
| `ExecutionModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseBoolean()` |
| `ExecutionManagerModule` | `runWorkload`/`runWorkloadSync` — rejects runs when `false` |

## Stored in

`ExecutionModule.EXECUTION_MODULE_ENABLED`

## Related variables

- [EXECUTION_MODULE_MAX_CONCURRENCY.md](EXECUTION_MODULE_MAX_CONCURRENCY.md) — worker ceiling
- [core/execution/configuration.md](../../../../core/execution/configuration.md) — full configuration model

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
