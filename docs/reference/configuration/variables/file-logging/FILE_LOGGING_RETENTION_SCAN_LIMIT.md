# FILE_LOGGING_RETENTION_SCAN_LIMIT

## Name

`FILE_LOGGING_RETENTION_SCAN_LIMIT`

## Type

**Integer** — parsed via `LxVariablesInt.parseInt`; must be `>= 1`.

## Category

File-logging configuration — log retention

## Required when

Optional. Only meaningful when `FILE_LOGGING_RETENTION_ENABLED=true`.

## Default

`10000`

## Purpose

Hard cap on how many level-1 entries one retention pass inspects below
`FILE_LOGGING_BASE_DIRECTORY`. When the bound is hit the pass reports
`scanTruncated=true` and selects deletions only from the scanned prefix — a
truncated scan can under-delete but never over-delete relative to what was
seen. A value below `1` fails the file-logging configuration build. See
[core/logging/FileLogging.md](../../../../core/logging/FileLogging.md#log-retention)
for the full deletion contract.

## Example

```bash
export FILE_LOGGING_RETENTION_ENABLED=true
export FILE_LOGGING_RETENTION_SCAN_LIMIT=5000
```

## Used by

| Class | Method |
|-------|--------|
| `FileLoggingModuleBuilder` | `build()` / `validateRetentionArgs()` — reads through `LxVariablesInt.parseInt()`, rejects values below 1 |
| `LogRetentionPolicy` | `fromModule()` — resolves the effective policy |
| `LogRetentionHousekeeper` | `apply()` — bounded level-1 enumeration |

## Stored in

`FileLoggingModule.FILE_LOGGING_RETENTION_SCAN_LIMIT`

## Related variables

- [FILE_LOGGING_RETENTION_ENABLED.md](FILE_LOGGING_RETENTION_ENABLED.md)
- [FILE_LOGGING_RETENTION_KEEP_RUNS.md](FILE_LOGGING_RETENTION_KEEP_RUNS.md)
- [FILE_LOGGING_RETENTION_KEEP_DAYS.md](FILE_LOGGING_RETENTION_KEEP_DAYS.md)
- [FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS.md](FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS.md)

**Last verified:** 2.1.0-SNAPSHOT — 2026-12-30
