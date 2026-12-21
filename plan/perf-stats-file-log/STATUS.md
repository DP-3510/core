# STATUS — perf-stats-file-log

- initiative: `perf-stats-file-log`
- STATUS: DONE
- current stage: PUBLISHED
- last-updated: 2026-12-13 (pl-03 docs/env presets implemented)
- work type: `dev`
- purpose branch: `dev`

## Current stage summary

User authorized fully autonomous execution (away): implement on `dev`,
no version bump, split commits, push `dev`, merge+push `main`. Compact
S-tier pipeline: implementer + independent reviewer per step.

## Step table

| id | stage | state | assigned agent | review state | notes |
| --- | --- | --- | --- | --- | --- |
| pl-01 | implementation | IMPLEMENTED | pl-01 implementer | - | Config module + builder — done, tests green |
| pl-02 | implementation | IMPLEMENTED | pl-02 implementer | fix round applied, pending re-review | Monitor file-write interval + LogOutput file-sink throw guard — done, tests green |
| pl-03 | docs | IMPLEMENTED | pl-03 implementer | - | Changelog/docs/env presets — done, grep-verified |

## Execution log

- 2026-12-13 — pl-03 IMPLEMENTED. Core repo: `CHANGELOG.md` (new Added bullet
  under `[1.5.1] - Unreleased`), `docs/1.5.0/components/PerformanceMonitor.md`
  (new "Periodic file-log stats" section + corrected the "no persistence"
  limitation), `docs/1.5.0/arguments/README.md` (new "Performance
  configuration" index section, Phase 1), new
  `docs/1.5.0/arguments/performance/PERF_STATS_LOG_ENABLED.md` and
  `PERF_STATS_LOG_INTERVAL_MS.md` per-variable contracts,
  `docs/1.5.0/components/Configurations.md` + `components/README.md`
  (six -> seven configuration objects, new `PerformanceConfigurations` row),
  `docs/1.5.0/README.md` (boot-contracts row now lists file-logging and
  performance domains), `README.md` (live-performance-metrics bullet extended
  with periodic file-log persistence), and
  `docker/java-21/core-env/debugging.env.example` (new commented
  `PERF_STATS_LOG_ENABLED`/`PERF_STATS_LOG_INTERVAL_MS` block after the
  terminal-capture keys). Docker-images repo:
  `java-21/core-env/debugging.env` mirrored with the same block in the
  `true / false` choice style (`PERF_STATS_LOG_INTERVAL_MS=60000`); no
  `.example` variants exist there. Docs record that entries are file-sink
  only (no console output), first entry on activation then per-interval, and
  that as `LogStatus.INFO` file lines they also follow
  `FILE_LOGGING_INFO_OUT_PUT`.
- 2026-12-13 — pl-03 IMPLEMENTING started. Updating `CHANGELOG.md`,
  `docs/1.5.0/components/PerformanceMonitor.md` + `Configurations.md` +
  `components/README.md`, the `docs/1.5.0/arguments/` env index with new
  `performance/` per-variable docs, the root `README.md` feature bullet,
  `docker/java-21/core-env/debugging.env.example`, and the docker-images
  `java-21/core-env/debugging.env` preset.
- 2026-12-13 — pl-02 FIX ROUND (review: blocking major + 2 minors). Modified
  `core/src/main/java/io/github/dp3510/core/tools/debugging/LogOutput.java`:
  `print(...)` now wraps `fileSink.print(...)` in its own try/catch inside
  `OUTPUT_LOCK`. Catch body writes one plain line directly to `System.err`
  (`"File sink failed while writing the log line: <SimpleName>: <message>"`).
  Rationale for this choice: a file-sink exception must never propagate
  (previously it escaped `LogOutput.print`, re-threw through the chained
  `ProcessingResult.error` logging calls in `writeStatsFileEntry`/`refreshTick`,
  and silently cancelled the `scheduleAtFixedRate` scheduler while the monitor
  stayed `active`). `ProcessingResult.error` could not be used inside the catch
  because it routes through `LogOutput.print` → the same failing sink
  (recursion). Silent swallow was rejected — it hides real disk/writer
  failures. `System.err` matches the codebase precedent
  (`FileLogSink.reportFailure` reports sink write failures via
  `System.err.println`, one line, no `ProcessingResult`). Modified
  `core/src/main/java/io/github/dp3510/core/tools/performance/PerformanceMonitor.java`:
  `writeStatsFileEntry` re-checks `this.active` immediately before stamping
  `lastStatsFileWriteAtMs` and writing, so a tick in flight during `stop()`
  does not emit a post-stop stats line. Stamp-then-write ordering is kept
  intentionally: stamping before `LogOutput.print` consumes the interval even
  when the write fails, preventing retry-spam on every refresh tick.
  Extended `PerformanceMonitorTest` with `consoleOutputOccurrences` +
  `awaitOutputCount` helpers and `testMonitorKeepsTickingWhenFileSinkThrows`:
  installs a `LogOutput.Sink` file sink that throws `RuntimeException` on every
  call, activates the monitor, then asserts the footer keeps redrawing
  (`perf` occurrence count grows past the first tick) and `isActive()` stays
  true — proves the scheduler survives a permanently throwing sink.
- 2026-12-13 — pl-02 IMPLEMENTED. Modified
  `core/src/main/java/io/github/dp3510/core/tools/performance/PerformanceMonitor.java`:
  new `volatile long lastStatsFileWriteAtMs` field (init `0`, reset to `0` on
  every `processing()` activation so the first entry is written immediately);
  `refreshTick` calls `writeStatsFileEntry(metricsLineResult.getData().getPlainText())`
  after a successful line build, outside `MONITOR_LOCK`. The helper trims the
  padded footer text, reads `ModuleManager.getPerformanceConfigurations()`
  (null → `new PerformanceConfigurations()` defaults), skips when
  `PERF_STATS_LOG_ENABLED` is false or `now - last < PERF_STATS_LOG_INTERVAL_MS`,
  stamps `lastStatsFileWriteAtMs`, then emits via
  `LogOutput.print(line, false, LogStatus.INFO, false)` (file sink only).
  Wrapped in try/catch → `LogStatus.EXCEPTION`; existing self-stop/render
  semantics untouched. No `PerformanceLineBuilder` change needed —
  `TerminalFooterLine.getPlainText()` already exposes the uncolored text.
  Extended `PerformanceMonitorTest` with file-sink capture (`LogOutput.setFileSink`,
  cleared via `clearFileSink` in `@AfterEach`, perf config restored) and 3 tests:
  activation write when enabled, none when disabled, one write across multiple
  sub-interval ticks (token `perf [cpu`; bare `perf` would false-positive on
  "performance monitor" log lines).
- 2026-12-13 — pl-02 IMPLEMENTING started. Adding a volatile
  `lastStatsFileWriteAtMs` timestamp to `PerformanceMonitor`, a guarded
  `writeStatsFileEntry` helper called from `refreshTick` after a successful
  metrics line build, emitting the plain (uncolored) footer text via
  `LogOutput.print(text, false, LogStatus.INFO, false)` at the configured
  `PERF_STATS_LOG_INTERVAL_MS` cadence while `PERF_STATS_LOG_ENABLED`.
- 2026-12-13 — pl-01 IMPLEMENTED. Created
  `core/src/main/java/io/github/dp3510/core/configs/PerformanceConfigurations.java`,
  `core/src/main/java/io/github/dp3510/core/builders/env/configurations/PerformanceConfigurationsBuilder.java`,
  `core/src/test/java/io/github/dp3510/core/builders/env/configurations/PerformanceConfigurationsBuilderTest.java`;
  modified `core/src/main/java/io/github/dp3510/core/main/ModuleManager.java`
  (typed `PERFORMANCE_CONFIGURATIONS` module, logged getter/setter) and
  `core/src/main/java/io/github/dp3510/core/builders/ModuleBuilderController.java`
  (`// performance` block inside `buildBasicConfigModules`, after `main`).
  Builder semantics: `PERF_STATS_LOG_ENABLED` parses via `parseBoolean`
  (default `true`), `PERF_STATS_LOG_INTERVAL_MS` via `parseLong`
  (default `60000`); `validateInputArgs` requires interval > 0 only when
  logging is enabled (mirrors `FileLoggingConfigurationsBuilder` conditional
  validation) — `0`/negative interval fails the build when enabled, is
  accepted when `PERF_STATS_LOG_ENABLED=false`; unparsable values fail at
  parse time. `ModuleManager.PERFORMANCE_CONFIGURATIONS` is initialized to
  `new PerformanceConfigurations()` so absent config falls back to defaults.

## Verification evidence

- pl-03: `grep -rl "PERF_STATS_LOG" .` in the core repo lists `CHANGELOG.md`,
  `README.md`, `docker/java-21/core-env/debugging.env.example`,
  `docs/1.5.0/arguments/README.md`,
  `docs/1.5.0/arguments/performance/PERF_STATS_LOG_{ENABLED,INTERVAL_MS}.md`,
  `docs/1.5.0/components/{Configurations,PerformanceMonitor}.md`, and the
  pl-01/pl-02 source/test files (plus gitignored `core/target` build
  artifacts). In the docker-images repo the same grep lists exactly
  `java-21/core-env/debugging.env`. Docs-only step; no code changed and no
  build re-run needed.
- pl-02 fix round: `mvn -B -ntp -f core/pom.xml clean verify` → BUILD SUCCESS,
  `Tests run: 334, Failures: 0, Errors: 0, Skipped: 0` (333 prior + 1 new).
- pl-02 fix round: regression proof — with the `LogOutput` guard stashed,
  `testMonitorKeepsTickingWhenFileSinkThrows` errors with
  `RuntimeException: Simulated file sink failure.` escaping the monitor start
  path; with the fix restored, `PerformanceMonitorTest` is 9/9 green and the
  test observes continued footer redraws plus `isActive() == true`.
- pl-02: `mvn -B -ntp -f core/pom.xml clean verify` → BUILD SUCCESS,
  `Tests run: 333, Failures: 0, Errors: 0, Skipped: 0` (330 baseline + 3 new).
- pl-02: `mvn -B -ntp -f core/pom.xml test -Dtest=PerformanceMonitorTest` →
  `Tests run: 8, Failures: 0` — `testMonitorWritesStatsFileEntryOnActivationWhenEnabled`,
  `testMonitorSkipsStatsFileEntryWhenDisabled`,
  `testMonitorWritesStatsFileEntryOnlyOncePerInterval` pass.
- `mvn -B -ntp -f core/pom.xml clean verify` → BUILD SUCCESS,
  `Tests run: 330, Failures: 0, Errors: 0, Skipped: 0` (baseline 323 + 7 new).
- `PerformanceConfigurationsBuilderTest` — 7/7 passed:
  defaults when unset; explicit values; `0` interval → failure when enabled;
  negative interval → failure when enabled; `0` interval accepted when
  disabled; unparsable interval → failure; no-arg ctor safe defaults
  (`ARE_SET=false`).

## Deviation log

- None.

## Publication record

- DONE: 5 split commits on dev (6b444c1..7777fcd), pushed; main fast-forwarded and pushed. docker-images: 1 commit (6d5e81f), dev+main pushed.
