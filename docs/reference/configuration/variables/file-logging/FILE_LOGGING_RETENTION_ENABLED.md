# FILE_LOGGING_RETENTION_ENABLED

## Name

`FILE_LOGGING_RETENTION_ENABLED`

## Type

**Boolean** — `true` or `false` (parsed via `LxVariablesInt.parseBoolean`).

## Category

File-logging configuration — log retention

## Required when

Optional. Retention is opt-in: with the default `false` core never deletes any
log-session directory.

## Default

`false`

## Purpose

Master switch for automatic pruning of old app-session directories (one per
application run) below `FILE_LOGGING_BASE_DIRECTORY`. When enabled, a bounded
retention pass runs at file-logging start and again whenever the effective
retention policy changes through `$ rb-modules`, and on demand through
`$ log-retention`. A session survives when EITHER bound spares it: the newest
`FILE_LOGGING_RETENTION_KEEP_RUNS` sessions always survive, and sessions not
older than `FILE_LOGGING_RETENTION_KEEP_DAYS` days survive; with both bounds at
`0` every session is kept even when retention is enabled. Only sessions that
positively match the app-session shape are ever candidates — foreign
directories, regular files, symlinks, and the `orphaned-flat-layout`
quarantine are never deleted — and a session containing an active run is
always protected. See
[core/logging/FileLogging.md](../../../../core/logging/FileLogging.md#log-retention)
for the full deletion contract.

## Example

```bash
export FILE_LOGGING_RETENTION_ENABLED=true
export FILE_LOGGING_RETENTION_KEEP_RUNS=10
```

## Used by

| Class | Method |
|-------|--------|
| `FileLoggingModuleBuilder` | `build()` — reads through `LxVariablesInt.parseBoolean()` |
| `LogRetentionPolicy` | `fromModule()` — resolves the effective policy |
| `LogRetentionHousekeeper` | `apply()` — no-ops with `SKIPPED=DISABLED` when off |
| `FileLoggingControllerModule` | `start()` / `updateModule()` — runs the pass |
| `LogRetentionCommand` | `$ log-retention` — prints the effective policy |

## Stored in

`FileLoggingModule.FILE_LOGGING_RETENTION_ENABLED`

## Related variables

- [FILE_LOGGING_RETENTION_KEEP_RUNS.md](FILE_LOGGING_RETENTION_KEEP_RUNS.md)
- [FILE_LOGGING_RETENTION_KEEP_DAYS.md](FILE_LOGGING_RETENTION_KEEP_DAYS.md)
- [FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS.md](FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS.md)
- [FILE_LOGGING_RETENTION_SCAN_LIMIT.md](FILE_LOGGING_RETENTION_SCAN_LIMIT.md)

**Last verified:** 2.1.0-SNAPSHOT — 2026-12-30
