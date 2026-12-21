# Review — perf-05 (Unit and regression tests)

- step id: perf-05
- stage: tests
- review round: 1
- date: 2026-12-13
- verdict: APPROVED

## Evidence inspected

Files read in full:

- `core/src/test/java/io/github/dp3510/core/tools/performance/PerformanceMetricsTest.java` (2 tests)
- `core/src/test/java/io/github/dp3510/core/tools/performance/PerformanceLineBuilderTest.java` (9 tests)
- `core/src/test/java/io/github/dp3510/core/tools/performance/PerformanceMonitorTest.java` (5 tests)
- `core/src/test/java/io/github/dp3510/core/terminal/available_commands/status/PerfStatsCommandTest.java` (4 tests)
- `core/src/test/java/io/github/dp3510/core/terminal/tools/ConsoleFooterCompositionTest.java` (22 tests, +7 new)
- `core/src/test/java/io/github/dp3510/core/TestSupport.java` (extended)
- Production code under test: `tools/performance/PerformanceMetrics.java`,
  `tools/performance/PerformanceLineBuilder.java`,
  `tools/performance/PerformanceMonitor.java`,
  `terminal/tools/ConsoleController.java`,
  `terminal/available_commands/status/PerfStatsCommand.java`,
  `terminal/Terminal.java`, `tools/Output.java`
- `git diff` of every modified file; `git status --porcelain` for untracked files.

Commands run (independent reviewer evidence, not reused):

- `mvn -B -ntp -f core/pom.xml clean verify` — BUILD SUCCESS.
  Tests run: 320, Failures: 0, Errors: 0, Skipped: 0.
  New test classes confirmed in surefire output: `PerformanceMetricsTest` 2/2,
  `PerformanceLineBuilderTest` 9/9, `PerformanceMonitorTest` 5/5,
  `PerfStatsCommandTest` 4/4, `ConsoleFooterCompositionTest` 22/22.
  293 pre-existing + 27 new = 320, matching the implementer report exactly.

## Coverage vs acceptance

- Metrics capture: `testCaptureReturnsFullyPopulatedSnapshot` asserts every
  snapshot field with sane ranges (heap/non-heap/GC/threads/uptime/VM/processors/
  CPU loads with the `-1.0` unavailable escape); `testCaptureReturnsIndependentFreshSnapshots`
  asserts `assertNotSame` plus monotonic uptime/`CAPTURED_AT`.
- Line building, width, colors: all nine segments asserted
  (`perf/cpu/sys/load/heap/nonheap/gc/thr/up/VM name`), width contract
  (`visibleWidth == plainText.length()`, `allocatedVisibleWidth == requested`),
  ANSI-safe truncation at width 12, truncated colored segment keeps a complete
  `COLOR + text + RESET` pair (exact `"perf [cpu 90.0%"` assertion at width 15),
  GREEN at ratio <0.50, YELLOW in [0.50,0.80), and the exact exclusive
  boundaries — `HEAP_USED_PERCENT 50.0` yields `YELLOW + " [heap 500M/1000M]"`,
  `80.0` yields `RED + " [heap 800M/1000M]"`. `n/a` asserted uncolored
  (colored text identical to plain, no ESC byte). Input-arg rejection
  (null metrics, width 0 and -5).
- Two-row footer math, both erase formulas: metrics-only footer erased with
  `\r\u001B[J` (no cursor-up, `drawnFooterRowCount - 1 == 0`); two footer rows
  without input erase `\r\u001B[1A` (`drawnFooterRowCount - 1 == 1`);
  metrics+progress+input erase `\r\u001B[2A`
  (`inputCursorRow + drawnFooterRowCount == 2`). Metrics-above-progress order
  asserted by exact `metricsLine + "\n" + footerLine` suffix.
- Independent lease owners: metrics lease renders while progress lease is held;
  foreign metrics owner rejected; metrics release leaves the progress row and
  lease untouched; `restoreConsole()` clears metrics slot and static owner.
- Command toggle/fallback: one-shot section content (`=== Performance`,
  `HEAP_USED_BYTES`, `GC_COLLECTION_COUNT`, `THREAD_COUNT`, `UPTIME_MS`,
  `AVAILABLE_PROCESSORS`), fallback with no terminal and with
  streams-not-installed, and the interactive on->off toggle asserting
  `isActive()` flips and `fetchMetricsLineActive()` clears.
- Monitor lifecycle + WARNING path: failure without terminal, failure without
  installed streams, `stop()` on inactive monitor, full start->render->stop
  lifecycle including double-start rejection and first-tick `"perf"` output,
  and self-stop when `consoleStreamsInstalled` flips false mid-run.

Assertions are meaningful: exact escape sequences, exact colored-segment
strings, exact truncated text, boundary values at 0.50/0.80 — not smoke-only.

## Reported deviations verified

1. `HEAP_USED_PERCENT` asserted in [0,100] — confirmed correct against
   production: `PerformanceMetrics.java:55-56` computes
   `HEAP_USED_BYTES * 100.0 / HEAP_MAX_BYTES` (a real percent), and
   `PerformanceLineBuilder.java:99` divides by `100.0` to derive the
   0.50/0.80 color ratio. The test's range matches the production contract.
2. Reflection in three places — all necessary and safe:
   - `setMetricField` pinning `public final` instance fields of
     `PerformanceMetrics` (`PerformanceLineBuilderTest.java:47-55`): the
     constructor is private and `capture()`-only, so deterministic threshold
     coverage is impossible otherwise; each call captures a fresh snapshot,
     so no shared state is mutated.
   - `consoleStreamsInstalled` flip (`TestSupport.markConsoleStreamsInstalled`,
     `PerformanceMonitorTest.java:201-203`): the private volatile field is
     read directly inside `renderMetricsLine`/`commitMetricsLine`
     (`ConsoleController.java:440,517`) with no public setter; the real
     install path `processing()` requires `System.console()` and `stty`,
     unavailable in tests. Instance field on a fresh per-test controller —
     no static corruption.
   - `installConsoleController` (`TestSupport.java:111-123`):
     `Terminal.setConsoleController` is package-private
     (`Terminal.java:69-73`) and the tests live outside
     `io.github.dp3510.core.terminal`. Necessary; applied to fresh
     `new Terminal(true)` instances.
   Cleanup confirmed: `PerformanceMonitorTest` and `PerfStatsCommandTest`
   `@AfterEach` stop any live monitor (scheduler shutdown) and release the
   static metrics lease — the owner token is the monitor itself
   (`PerformanceMonitor.java:39`, `METRICS_OWNER = this`), so
   `releaseMetricsLease(monitor)` is correct. `ModuleManager` statics
   (`TERMINAL`, `PERFORMANCE_MONITOR`) restored to pre-test values.
   `ConsoleFooterCompositionTest` `@AfterEach` releases unscoped and scoped
   footer and metrics leases. `System.out`/`System.err` restored in
   `finally`. No `perf-monitor-refresh` thread can survive: all started
   monitors are stopped in-test or in `@AfterEach` (the thread is a daemon
   regardless).

## No production code modified by perf-05

`git diff` audited for all six modified production files; every hunk matches
the already-approved perf-02/perf-03/perf-04 changes (ConsoleController
metrics slot +212, TerminalInputStream two-row math, ModuleManager
`PERFORMANCE_MONITOR` block, CommandSetter `$ perf-stats`/`$ prf-stats`,
HelpCommand entry, AllStatusCommand one-shot call). Untracked production
files are the perf-03/perf-04 outputs. perf-05's own diff touches only test
code: `TestSupport` +35 (two reflection helpers) and the test files above.

## Conventions

- JUnit Jupiter idioms throughout (`@Test`, `@AfterEach`, static assertion
  imports, `throws Exception` on tests, anonymous `Runnable` classes —
  matching the no-lambda rule even in tests).
- New test files keep all five import-header sections
  (`// java` `// mvn` `// core` `// sdk` `// own`). The extended
  `ConsoleFooterCompositionTest` preserved its established three-section
  header (`// java` `// mvn` `// own`) and filed new imports under the
  correct sections — consistent with this repository's existing convention
  (several older test files carry no section headers at all).

## Findings

No blocking findings.

## Non-blocking observations

1. The WARNING/`LogStatus` of rejected results is asserted only via
   `getSuccess() == false`; `ProcessingResult` status is not directly
   asserted. Cosmetic — the WARNING contract is exercised but not
   explicitly tagged.
2. `PerformanceMonitor.stop()` calls `scheduler.shutdown()` (non-blocking);
   a `perf-monitor-refresh` daemon thread could in principle linger
   milliseconds after `stop()` returns. Harmless (daemon, lease already
   released under the lock).
3. `PerformanceMonitorTest.@AfterEach` calls `releaseMetricsLease` on a
   fresh cleanup controller, which runs `eraseFooterUnderLock` on a
   controller with nothing drawn — a harmless no-op belt-and-suspenders
   release of the static lease.
4. `ConsoleFooterCompositionTest` retains its original three-section
   import header rather than gaining empty `// core`/`// sdk` markers;
   consistent with the file and repository's established style.

## Next review pass

Not required — no correction loop needed. perf-05 is ready for perf-06
(interactive verification + changelog).
