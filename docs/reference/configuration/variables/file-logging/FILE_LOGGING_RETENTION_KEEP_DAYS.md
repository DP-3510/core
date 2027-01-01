# FILE_LOGGING_RETENTION_KEEP_DAYS

## Name

`FILE_LOGGING_RETENTION_KEEP_DAYS`

## Type

**Long** — parsed via `LxVariablesInt.parseLong`; must be `>= 0`.

## Category

File-logging configuration — log retention

## Required when

Optional. Only meaningful when `FILE_LOGGING_RETENTION_ENABLED=true`.

## Default

`0` — the age bound is disabled (no session is spared or condemned by age).

## Purpose

Age bound for the retention pass: app-session directories whose session
instant is strictly older than `N` days before the pass clock are deletion
candidates. The session instant comes from the trailing `-yyyy.MM.dd-HHmmss`
name timestamp on legacy timestamp-named directories, interpreted in the JVM
default zone; index-named (`-<yyyy.MM.dd>-<runIndex>`) and otherwise
child-recognized directories fall back to last-modified time, and
a directory whose instant cannot be determined sorts newest (safest). The
bound combines with `FILE_LOGGING_RETENTION_KEEP_RUNS` by union — a session
survives when EITHER bound spares it — so `KEEP_DAYS` alone prunes purely by
age. `0` disables the age bound; with both bounds at `0` every session is
kept even when retention is enabled. See
[core/logging/FileLogging.md](../../../../core/logging/FileLogging.md#log-retention)
for the full deletion contract.

## Example

```bash
export FILE_LOGGING_RETENTION_ENABLED=true
export FILE_LOGGING_RETENTION_KEEP_DAYS=30
```

## Used by

| Class | Method |
|-------|--------|
| `FileLoggingModuleBuilder` | `build()` / `validateRetentionArgs()` — reads through `LxVariablesInt.parseLong()`, rejects negative values |
| `LogRetentionPolicy` | `fromModule()` — resolves the effective policy |
| `LogRetentionHousekeeper` | `apply()` — age-cutoff survivor selection |

## Stored in

`FileLoggingModule.FILE_LOGGING_RETENTION_KEEP_DAYS`

## Related variables

- [FILE_LOGGING_RETENTION_ENABLED.md](FILE_LOGGING_RETENTION_ENABLED.md)
- [FILE_LOGGING_RETENTION_KEEP_RUNS.md](FILE_LOGGING_RETENTION_KEEP_RUNS.md)
- [FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS.md](FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS.md)
- [FILE_LOGGING_RETENTION_SCAN_LIMIT.md](FILE_LOGGING_RETENTION_SCAN_LIMIT.md)

**Last verified:** 2.1.0-SNAPSHOT — 2026-12-30
