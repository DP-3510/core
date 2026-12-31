# FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS

## Name

`FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS`

## Type

**Integer** — parsed via `LxVariablesInt.parseInt`; must be `>= 1`.

## Category

File-logging configuration — log retention

## Required when

Optional. Only meaningful when `FILE_LOGGING_RETENTION_ENABLED=true`.

## Default

`1000`

## Purpose

Hard cap on how many app-session directories one retention pass may delete.
Candidates beyond the cap are reported as `deferred` and picked up by the next
pass — at file-logging start, on a retention-policy change through
`$ rb-modules`, or on an explicit `$ log-retention` run — so a large backlog
is drained gradually instead of stalling one pass. The cap also bounds how
long the file-logging `start()` holds its lifecycle lock during the
start-time pass. A value below `1` fails the file-logging configuration
build. See
[core/logging/FileLogging.md](../../../../core/logging/FileLogging.md#log-retention)
for the full deletion contract.

## Example

```bash
export FILE_LOGGING_RETENTION_ENABLED=true
export FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS=50
```

## Used by

| Class | Method |
|-------|--------|
| `FileLoggingModuleBuilder` | `build()` / `validateRetentionArgs()` — reads through `LxVariablesInt.parseInt()`, rejects values below 1 |
| `LogRetentionPolicy` | `fromModule()` — resolves the effective policy |
| `LogRetentionHousekeeper` | `apply()` — per-pass delete budget |

## Stored in

`FileLoggingModule.FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS`

## Related variables

- [FILE_LOGGING_RETENTION_ENABLED.md](FILE_LOGGING_RETENTION_ENABLED.md)
- [FILE_LOGGING_RETENTION_KEEP_RUNS.md](FILE_LOGGING_RETENTION_KEEP_RUNS.md)
- [FILE_LOGGING_RETENTION_KEEP_DAYS.md](FILE_LOGGING_RETENTION_KEEP_DAYS.md)
- [FILE_LOGGING_RETENTION_SCAN_LIMIT.md](FILE_LOGGING_RETENTION_SCAN_LIMIT.md)

**Last verified:** 2.1.0-SNAPSHOT — 2026-12-30
