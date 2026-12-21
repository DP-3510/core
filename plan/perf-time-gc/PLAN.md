# perf-time-gc

- created: 2026-12-13
- last-updated: 2026-12-13
- STATUS: APPROVED (user direction: timestamp the saved perf entry +
  core-level GC invoke command; run pipeline autonomously on dev)

## 1. Goal

1. Perf file entries carry the save timestamp — emit via
   `ProcessingResult.success(LogStatus.INFO, line, ...)` instead of raw
   `LogOutput.print`, so the file line gets the standard
   `[date] [time] [INFO]` prefix (respects TOGGLE_TIME_HOURS; console gated
   by INFO_OUT_PUT).
2. New core-level command `$ gc` (hidden alias `$ gc-collect`) invoking
   `System.gc()` and reporting heap before/after.

## 2. Steps

- pt-01: switch `writeStatsFileEntry` to ProcessingResult emission; update
  tests (assert timestamped line; no-ANSI assertion scoped post-strip).
- pt-02: new `GcCommand` in `terminal/available_commands/main/` +
  CommandSetter registration + HelpCommand listing + tests.

## 3. Publication

NOT authorized in this request — leave changes uncommitted on `dev`;
report ready for commit/push/merge when user returns.
