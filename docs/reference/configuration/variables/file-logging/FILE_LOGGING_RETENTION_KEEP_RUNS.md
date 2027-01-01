# FILE_LOGGING_RETENTION_KEEP_RUNS

## Name

`FILE_LOGGING_RETENTION_KEEP_RUNS`

## Type

**Integer** — parsed via `LxVariablesInt.parseInt`; must be `>= 0`.

## Category

File-logging configuration — log retention

## Required when

Optional. Only meaningful when `FILE_LOGGING_RETENTION_ENABLED=true`.

## Default

`0` — the count bound is disabled (no floor on how many sessions are kept).

## Purpose

Count floor for the retention pass: the newest `N` recognized app-session
directories below `FILE_LOGGING_BASE_DIRECTORY` always survive, regardless of
age. `0` removes the count bound entirely. The bound combines with
`FILE_LOGGING_RETENTION_KEEP_DAYS` by union — a session survives when EITHER
bound spares it — so `KEEP_RUNS` alone prunes purely by count and `KEEP_DAYS`
alone prunes purely by age. Protected sessions (those containing an active
run) still occupy keep slots: they count as kept and are never deleted.
Deletions are additionally capped per pass by
`FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS`; overflow is deferred to the next
pass. See
[core/logging/FileLogging.md](../../../../core/logging/FileLogging.md#log-retention)
for the full deletion contract.

## Example

```bash
export FILE_LOGGING_RETENTION_ENABLED=true
export FILE_LOGGING_RETENTION_KEEP_RUNS=5
```

## Used by

| Class | Method |
|-------|--------|
| `FileLoggingModuleBuilder` | `build()` / `validateRetentionArgs()` — reads through `LxVariablesInt.parseInt()`, rejects negative values |
| `LogRetentionPolicy` | `fromModule()` — resolves the effective policy |
| `LogRetentionHousekeeper` | `apply()` — newest-N survivor selection |

## Stored in

`FileLoggingModule.FILE_LOGGING_RETENTION_KEEP_RUNS`

## Related variables

- [FILE_LOGGING_RETENTION_ENABLED.md](FILE_LOGGING_RETENTION_ENABLED.md)
- [FILE_LOGGING_RETENTION_KEEP_DAYS.md](FILE_LOGGING_RETENTION_KEEP_DAYS.md)
- [FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS.md](FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS.md)
- [FILE_LOGGING_RETENTION_SCAN_LIMIT.md](FILE_LOGGING_RETENTION_SCAN_LIMIT.md)

**Last verified:** 2.1.0-SNAPSHOT — 2026-12-30
