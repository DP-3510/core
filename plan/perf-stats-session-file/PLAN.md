# perf-stats-session-file

- created: 2026-12-14
- last-updated: 2026-12-14
- STATUS: APPROVED (small S-tier change; user request is precise)

## 1. Goal

When perf stats file logging is enabled, each throttled perf-stats
entry must also be appended to the terminal session file
(`terminal-session.log` inside the file-logging run directory), so the
session transcript shows the performance picture interleaved with the
actual terminal output and logs.

## 2. Scope / non-goals

- Only the periodic stats entry path
  (`PerformanceMonitor.writeStatsFileEntry`) gains a second sink: the
  terminal session capture file.
- No new env variables, no config changes, no API breaks.
- The entry is written only when terminal session capture is active
  (`FILE_LOGGING_TERMINAL_CAPTURE` on and capture started); otherwise
  the write is skipped silently — same best-effort semantics as the
  rest of session capture.
- No perf-stats entry on monitor stop beyond what already exists.

## 3. Constraints / current state

- `PerformanceMonitor.writeStatsFileEntry`
  (`core/src/main/java/io/github/dp3510/core/tools/performance/PerformanceMonitor.java`)
  throttles by `PERF_STATS_LOG_INTERVAL_MS`, then emits
  `ProcessingResult.success(LogStatus.INFO, statsFileLine, true)`.
  Because `INFO_OUT_PUT` defaults to false, that line reaches only the
  `FileLogSink` (`core.log`), never `System.out` — so the session
  capture stream never sees it today.
- `TerminalSessionCaptureController` already appends arbitrary entries
  under `CAPTURE_LOCK` via `appendSessionEntry` (used by
  `recordUserInput`, which prefixes `[user-input:<kind>]`). Entries are
  ANSI/C0-sanitized by `sanitizeCapturedText`.
- `FileLoggingController` owns `terminalSessionCaptureController` and
  is reachable via `ModuleManager.getFileLoggingController()`.
- DP-3510 style: `ProcessingResult<T>` returns, try/catch everywhere,
  validators return boolean, parameters one per line, no lambdas/streams.

## 4. Steps

- psf-01 (implementation):
  - `TerminalSessionCaptureController`: add a public
    `recordSessionEntry(String entry)` (name may follow existing
    conventions) that validates non-null/non-empty, sanitizes, and
    appends the entry + newline through `appendSessionEntry`, returning
    `ProcessingResult<Boolean>`; inactive capture → success/false like
    `recordUserInput`.
  - `FileLoggingController`: add `recordTerminalSessionEntry(String
    entry)` delegating to `terminalSessionCaptureController` when
    running, mirroring `recordTerminalSessionInput`.
  - `PerformanceMonitor.writeStatsFileEntry`: after the throttled
    `ProcessingResult.success` emit, build the session entry
    `[perf-stats] <timestamp> <statsFileLine>` (timestamp formatted like
    the log prefix, e.g. `yyyy-MM-dd HH:mm:ss.SSS`) and call
    `ModuleManager.getFileLoggingController().recordTerminalSessionEntry(...)`;
    null controller / inactive capture → skip quietly. All inside the
    existing try/catch.
- psf-02 (tests): unit coverage — capture controller entry append,
  FileLoggingController delegation when inactive, and monitor path if
  feasible without real-time sleeps (follow existing test patterns in
  `core/src/test/java/io/github/dp3510/core/tools/performance/` and
  `tools/debugging/`).
- psf-03 (verify): `mvn -B -ntp -f core/pom.xml clean verify` green.

## 5. Verification

`mvn -B -ntp -f core/pom.xml clean verify` (same command used by
terminal-polish / perf-stats-file-log initiatives).

## 6. Publication

Work type `dev`; purpose branch `dev` (current branch). Publication
only on explicit user request.
