# EXECUTION_MODULE_MAX_CYCLES

## Name

`EXECUTION_MODULE_MAX_CYCLES`

## Type

**Long**.

## Category

Execution engine configuration (`ExecutionModule`) — safety ceiling.

## Required when

Optional.

## Default

`-1` (unlimited)

## Purpose

Global cap on cycle-loop iterations. When set to a value `>= 0`, it clamps
every resolved `maxCycles` — including consumer requests for `-1`
(unbounded). `-1` here means no global cap; per-task `maxCycles` then applies
unbounded. The cycle controller re-checks the cap defensively at run time.

## Example

```bash
export EXECUTION_MODULE_MAX_CYCLES=10000
```

## Used by

| Class | Method |
|-------|--------|
| `ExecutionModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseLong()` |
| `ExecutionProfileResolverModule` / `CycleControllerModule` | `maxCycles` clamp and defensive re-check |

## Stored in

`ExecutionModule.EXECUTION_MODULE_MAX_CYCLES`

## Related variables

- [core/execution/configuration.md](../../../../core/execution/configuration.md) — `LxCycleConfigurationInt` aspect

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
