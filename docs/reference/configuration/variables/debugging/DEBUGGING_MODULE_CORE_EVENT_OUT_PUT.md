# DEBUGGING_MODULE_CORE_EVENT_OUT_PUT

## Name

`DEBUGGING_MODULE_CORE_EVENT_OUT_PUT`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

Debugging configuration

## Required when

Optional in Phase 1.

## Default

`true`

## Purpose

Enables or disables printing of `LogEventCategory.CORE` events to the console.
CORE-category events are core-infrastructure management/security audit events —
registry operations, root-protection mode selection, module-registry management
operations, lifecycle state changes, shutdown steps, and token lifecycle events —
emitted through `RegistryOperationEventEmitter`, `CoreOperationEventEmitter`, and
`TokenOperationEventEmitter`.

This toggle is **orthogonal to the per-status `*_OUT_PUT` toggles**: a
CORE-category `WARNING` or `SECURITY` event is gated only by this variable, never
by `DEBUGGING_MODULE_WARNING_OUT_PUT` or `DEBUGGING_MODULE_SECURITY_OUT_PUT`. It is
the category counterpart of `DEBUGGING_MODULE_CORE_OUT_PUT`, which gates the
`LogStatus.CORE` *severity* — the two `CORE` names are separate dimensions (see
[../../../conventions/result-statuses.md](../../../conventions/result-statuses.md)).

CORE-category events are created regardless of display config: with every toggle
off the event still traverses the interceptor chain; this variable only decides
whether the formatted line reaches the console.

An invalid non-empty value fails the debugging configuration build.

## Example

```bash
export DEBUGGING_MODULE_CORE_EVENT_OUT_PUT=false
```

## Used by

| Class | Method |
|-------|--------|
| `DebuggingModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseBoolean()` |
| `DebuggingModule` | `CORE_EVENT_OUT_PUT` field |
| `LogEventRouterModule` | `isCoreEventConsoleOutputEnabled()` — console route gate |

## Stored in

`DebuggingModule.CORE_EVENT_OUT_PUT`

## Related variables

- [DEBUGGING_MODULE_CORE_OUT_PUT.md](DEBUGGING_MODULE_CORE_OUT_PUT.md) — `LogStatus.CORE` severity toggle
- [FILE_LOGGING_CORE_EVENT_OUT_PUT.md](../file-logging/FILE_LOGGING_CORE_EVENT_OUT_PUT.md) — file-side category toggle
- [FILE_LOGGING_CORE_EVENT_FILE_NAME.md](../file-logging/FILE_LOGGING_CORE_EVENT_FILE_NAME.md) — dedicated audit file name

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-17
