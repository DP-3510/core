# Review — psf-01/psf-02 (implementation + tests)

- initiative: perf-stats-session-file
- steps: psf-01 (implementation), psf-02 (tests)
- stage: EXECUTION / REVIEW
- review round: 1
- date: 2026-12-14
- verdict: **APPROVED**

## Evidence inspected

- `git status` / `git diff` in `/home/main/Projects/Repositories/own/sdks/core`; reviewed only the perf-stats-session-file files:
  - `core/src/main/java/io/github/dp3510/core/tools/debugging/TerminalSessionCaptureController.java`
  - `core/src/main/java/io/github/dp3510/core/tools/debugging/FileLoggingController.java`
  - `core/src/main/java/io/github/dp3510/core/tools/performance/PerformanceMonitor.java`
  - `core/src/test/java/.../TerminalSessionCaptureControllerTest.java`, `FileLoggingIntegrationTest.java`, `PerformanceMonitorTest.java`
  - Unrelated `tools/progress/` changes (progress-frontier-blink) were excluded per assignment.
- Read surrounding code: `recordUserInput`/`appendSessionEntry`/`sanitizeCapturedText`/`CAPTURE_LOCK` usage (TerminalSessionCaptureController lines 277–384), `recordTerminalSessionInput` (FileLoggingController lines 46–59), `ProcessingResult.logBuilder` timestamp prefix (`ProcessingResult.java` lines 23–24, 189–195), `DebuggingConfigurations.TOGGLE_TIME_HOURS`.
- Verification re-run by reviewer: `mvn -B -ntp -f core/pom.xml -q test -Dtest='TerminalSessionCaptureControllerTest,FileLoggingIntegrationTest,PerformanceMonitorTest'` → exit 0. Surefire: TerminalSessionCaptureControllerTest 8/8, FileLoggingIntegrationTest 16/16, PerformanceMonitorTest 11/11, 0 failures/errors.

## Findings

### Blocking

None.

### Acceptance-criteria check

1. `TerminalSessionCaptureController.recordSessionEntry` (lines 298–316): validates via `validateSessionEntryArgs` (null/empty → concrete error log + false), acquires `CAPTURE_LOCK`, inactive/`writerFailed`/null writer → `success/false` identical to `recordUserInput` (lines 285–291), sanitizes via `sanitizeCapturedText`, appends `entry + "\n"` through `appendSessionEntry`. Consistent.
2. `FileLoggingController.recordTerminalSessionEntry` (lines 61–76): mirrors `recordTerminalSessionInput`; null/empty → error, not-running/no-capture-controller → success/false, delegates to `recordSessionEntry`.
3. `PerformanceMonitor.writeStatsFileEntry` (lines 173–206): session write `writeSessionFileEntry(statsFileLine)` at line 201 occurs only after all throttle checks pass (`PERF_STATS_LOG_ENABLED`, `PERF_STATS_LOG_INTERVAL_MS`, `active`) and after the `ProcessingResult.success` INFO emit — same cadence as the file-log entry. `writeSessionFileEntry` (lines 211–227) skips silently on null `ModuleManager.getFileLoggingController()`; builds `"[perf-stats] " + timestamp + " " + statsFileLine`. Timestamp `fetchSessionEntryTimestamp` (lines 231–237) uses `yyyy-MM-dd HH:mm:ss.SSS` on `ZonedDateTime.now().minusHours(TOGGLE_TIME_HOURS)`, matching the `ProcessingResult.logBuilder` `[date] [time]` prefix. Session-write failure is caught inside `writeSessionFileEntry`, logged, never thrown; the file-sink write already happened and is unaffected.
4. Thread-safety: `refreshTick` calls `writeStatsFileEntry` before acquiring `MONITOR_LOCK`; `CAPTURE_LOCK` is only ever held around `sessionWriter` I/O — no code path under `CAPTURE_LOCK` acquires `MONITOR_LOCK` or `LIFECYCLE_LOCK`. Other acquirers of `CAPTURE_LOCK` (capture start/stop, `captureDirectWrite`) also never acquire `MONITOR_LOCK`/`LIFECYCLE_LOCK` inside. Lock ordering is consistent (LIFECYCLE_LOCK → CAPTURE_LOCK in `stopWithResult`; MONITOR_LOCK → CAPTURE_LOCK via render path); no deadlock cycle found.
5. DP-3510 style: `ProcessingResult<T>` returns, try/catch everywhere, one-param-per-line signatures, section comments, no lambdas/streams/`var`. Minor deviation noted below.
6. Tests: no fixed sleeps — `awaitFileContent` polls the session file every 10 ms up to 3 s (same pattern family as existing `awaitInactive`); monitor test uses a real `FileLoggingController` with `@TempDir` capture and restores `ModuleManager` state in `@AfterEach`. Capture-controller test asserts ANSI/C0 sanitization (`\u001B` absent). Coverage matches psf-02 scope.

### Non-blocking observations

- `FileLoggingController.recordTerminalSessionEntry` validates null/empty inline and returns `ProcessingResult.error(..., "Wrong input args.")` without first emitting a concrete per-argument failure log; DP-3510 convention prefers the validator pattern (as in `validateSessionEntryArgs`). Harmless duplication since `recordSessionEntry` re-validates. Not required for approval.
- `FileLoggingController.running` is a plain (non-volatile) boolean; the new method reads it the same way `recordTerminalSessionInput` does — pre-existing pattern, not introduced by this change.
- `fetchSessionEntryTimestamp` has no try/catch; it is a small helper that cannot realistically fail (`ZonedDateTime.now()` + formatter), within the narrow exception rule.

## Verdict rationale

All psf-01/psf-02 acceptance criteria are satisfied, the implementation matches the approved plan exactly (entry format `[perf-stats] <timestamp> <statsFileLine>`, throttled cadence, silent skip when capture inactive, failure isolation), thread-safety is sound, style conforms, and the reviewer independently re-ran the targeted test suite green (35 tests, 0 failures). psf-03 (`mvn clean verify`) remains pending as a separate step.

## Next review pass

Not required for psf-01/psf-02. psf-03 verification should be confirmed by the orchestrator's own evidence before initiative close.
