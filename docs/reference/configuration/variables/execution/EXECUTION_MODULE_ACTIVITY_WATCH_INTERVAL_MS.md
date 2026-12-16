# EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS

## Name

`EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS`

## Type

**Long** — must be greater than or equal to `50`.

## Category

Execution engine configuration (`ExecutionModule`) — behavior knob.

## Required when

Optional.

## Default

`250`

## Purpose

Poll interval of the `app-activity-watchdog` daemon thread inside
`AppActivityControllerModule`. The watchdog catches `IS_APP_ACTIVE` flag writes
that bypass the prompt `requestActivation`/`requestDeactivation` path (legacy or
consumer code) and propagates them to execution listeners — including the
manager's global workload cancellation.

## Example

```bash
export EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS=100
```

## Used by

| Class | Method |
|-------|--------|
| `ExecutionModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseLong()` |
| `AppActivityControllerModule` | watchdog thread poll cadence |

## Stored in

`ExecutionModule.EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS`

## Related variables

- [main/MAIN_MODULE_IS_APP_ACTIVE.md](../main/MAIN_MODULE_IS_APP_ACTIVE.md) — the flag being watched
- [core/execution/multi-task-and-cancellation.md](../../../../core/execution/multi-task-and-cancellation.md#is_app_active-propagation) — propagation paths

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
