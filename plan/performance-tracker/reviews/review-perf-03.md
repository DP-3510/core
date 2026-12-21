# Review verdict — perf-03 (line builder + monitor + typed module)

- step: perf-03, stage: implementation, review round: 1
- date: 2026-12-13
- repository: `/home/main/Projects/Repositories/own/sdks/core` (branch `dev`)
- verdict: **APPROVED**

## Evidence inspected

- Full files read line-by-line:
  `core/src/main/java/io/github/dp3510/core/interfaces/LxPerformanceMonitorInt.java` (:1-14),
  `core/src/main/java/io/github/dp3510/core/tools/performance/PerformanceLineBuilder.java` (:1-276),
  `core/src/main/java/io/github/dp3510/core/tools/performance/PerformanceMonitor.java` (:1-215),
  `core/src/main/java/io/github/dp3510/core/main/ModuleManager.java` (:1-509).
- `git diff` on `ModuleManager.java` audited hunk-by-hunk — exactly two
  `// own` imports (`interfaces.LxPerformanceMonitorInt`,
  `tools.performance.PerformanceMonitor`, both alphabetically placed) plus
  one `// Performance monitor` block inserted directly after the
  `TERMINAL_PROGRESS_CONTROLLER` block (:439-470). Nothing else touched.
- `git status` confirms the only other modified files are the perf-02
  artifacts (`ConsoleController.java`, `TerminalInputStream.java`,
  already APPROVED) — no scope creep into perf-04 touch domains
  (`CommandSetter`, commands, `HelpCommand`, `AllStatusCommand` are
  untouched).
- Pattern references re-read for conformance:
  `tools/progress/TerminalProgressLineBuilder.java` (:1-308),
  `tools/progress/TerminalProgressRendererResolver.java` (:1-62),
  `terminal/tools/TerminalFooterLine.java`,
  `terminal/tools/TerminalFooterLineValidator.java` (:1-162),
  `terminal/tools/ConsoleController.java` metrics API (:416-599) and
  `processing()`/`restoreConsole()` (:126-194),
  `interfaces/LxTerminalProgressControllerInt.java`,
  `tools/performance/PerformanceMetrics.java` (perf-01 artifact).
- Plan inputs checked against `PLAN.md` perf-03 acceptance (:191-207),
  `sections/design.md` §2 (:25-49, load-color spec), §3 (:51-75, monitor
  contract), and `reviews/review-perf-01.md`/`review-perf-02.md`.
- Verification produced by this reviewer (not reused): ran
  `mvn -B -ntp -f core/pom.xml clean verify` from the repo root —
  BUILD SUCCESS, `Tests run: 293, Failures: 0, Errors: 0, Skipped: 0`.
- Static banned-construct scan on all three new files: no `->`, no `::`,
  no `var`, no `Optional`, no streams, no enhanced-for, no Javadoc, no
  `throws` — confirmed by grep plus full read.

## Acceptance criteria — check-by-check

### 1. `PerformanceLineBuilder` — load-color spec — PASS

- `resolveLoadColor` (:115-128): `<0.0` → `null` (uncolored);
  `< 0.50` → `GREEN`; `< 0.80` → `YELLOW`; else `RED`. Boundary values
  0.50 → YELLOW and 0.80 → RED match the spec exactly
  (GREEN <0.50, YELLOW <0.80, RED >=0.80), constants at :14-15.
- Colored metrics per spec: process CPU (:90), system CPU (:93),
  load average / processors (`SYSTEM_LOAD_AVERAGE / AVAILABLE_PROCESSORS`,
  :95-97, guarded `>= 0.0 && > 0` else `UNAVAILABLE_LOAD`), heap used/max
  (`HEAP_USED_PERCENT / 100.0`, :99-102, `HEAP_MAX_BYTES > 0` guard).
- Non-ratio segments — `perf`, `nonheap`, `gc`, `thr`, `up`, VM name —
  all `COLOR = null` (:87, :104-107, :109-110). Uncolored per spec.
- `-1.0` → `n/a` uncolored: `formatCpuLoadText` (:169-176),
  `formatLoadAverageText` (:178-185), heap text (:100-101) all render
  `n/a` while `resolveLoadColor(<0)` returns `null` — satisfies the
  perf-01 reviewer note carried into design.md:47-48.
- Plain variant: `assemblePlainText` (:130-138) concatenates only
  `LineSegment.TEXT` — no ANSI possible; passes the
  `containsAnsiEscape(plainText)` validator constraint.
- Mid-ANSI safety: `assembleColoredText` (:140-167) truncates only the
  segment's visible `TEXT` to `visibleWidthLeft` (:155-156) and then
  wraps it in `COLOR` + `RESET` (:161) — every emitted escape sequence is
  complete; truncation can never split `\u001B[3xm` or `\u001B[0m`. This
  is the "truncate with valid escape closure" variant permitted by the
  review mandate. Sequential per-segment budgeting produces byte-identical
  visible content to the plain truncation (:65-66).
- `TerminalFooterLine` contract (:74): `VISIBLE_WIDTH =
  plainText.length()` (post-pad, matches validator :50-53), padded to
  `lineWidth = max(plain.length, terminalWidth)` (:70-72) — since plain is
  pre-truncated to `terminalWidth`, `ALLOCATED_VISIBLE_WIDTH ==
  terminalWidth`, satisfying `allocated >= visible` and
  `validateWidth` (allocated `<= terminalWidth`). Mirrors
  `TerminalProgressLineBuilder.java:177-181` exactly.
- `padRight`/`fetchVisibleLength` (:219-259) copied from the progress
  builder — ANSI-aware visible-length counting for the colored padding.

### 2. `PerformanceMonitor` — monitor contract — PASS

- Implements `LxPerformanceMonitorInt` (:17); `REFRESH_INTERVAL_MS = 1000`
  (:20); daemon single-thread `ScheduledExecutorService` named
  `perf-monitor-refresh` via anonymous `ThreadFactory`/`Runnable`
  (:188-200, :91-96) — zero lambdas.
- Console resolution mirrors `TerminalProgressRendererResolver`:
  `ModuleManager.fetchTerminal()` → `terminal.fetchConsoleController()`
  (`resolveConsoleController` :202-214); null/absent or uninstalled
  console → `ProcessingResult.error(LogStatus.WARNING, ...)` (:80-81).
- Double-start refused: `if (this.active)` inside `MONITOR_LOCK` →
  WARNING (:84-85). Concurrent starts serialize on the lock; the loser
  sees `active=true`.
- Per-tick guard: `refreshTick` (:121-152) re-checks `active`, then
  `consoleController == null || !fetchConsoleStreamsInstalled()` →
  `stopMonitorSelf` self-stop (:127-130); render failure also self-stops
  (:144-146). Initial delay `0L` → first render immediate, then 1 s
  cadence (:96).
- Stop-vs-tick race: the render call sits inside
  `synchronized (MONITOR_LOCK)` with an `active` re-check (:140-147);
  `stopMonitorInternal` flips `active` under the same lock (:166-177), so
  no render can interleave between deactivation and lease release.
  `stopMonitorSelf` called from inside the lock relies on reentrancy —
  safe. Lock order `MONITOR_LOCK` → `console.this` → `FOOTER_LEASE_LOCK`
  is acyclic (nothing acquires `MONITOR_LOCK` while holding console
  locks).
- `stop()` (:106-118): `stopMonitorInternal` snapshots and nulls
  scheduler/controller under lock, then `scheduler.shutdown()` (:179-180)
  and `releaseMetricsLease(METRICS_OWNER)` (:182-183) — which erases the
  metrics row and clears the slot (`ConsoleController.java:574-587`).
  MESSAGE log on success (:113), WARNING when not active (:110-111).
  Inactive-stop WARNING is consistent with the codebase's contract style.
- `isActive()` volatile accessor (:28, :49); injectable
  `PerformanceLineBuilder` constructor (:35-45) with null fallback.

### 3. `LxPerformanceMonitorInt` — PASS

`processing()` → `ProcessingResult<LxPerformanceMonitorInt>` (returns
`this` typed as the contract, mirroring `startProgress` returning
`LxTerminalProgressInt`), `stop()` → `ProcessingResult<Boolean>`,
`isActive()` → `boolean`. Minimal, `Int` suffix, `// java` `// mvn`
`// own` headers identical to `LxTerminalProgressControllerInt`.

### 4. `ModuleManager` — PASS

`PERFORMANCE_MONITOR` typed `LxPerformanceMonitorInt` (:440),
`getPerformanceMonitor`/`setPerformanceMonitor`/`initPerformanceMonitor`
(:442-470) are line-for-line mirrors of the
`TERMINAL_PROGRESS_CONTROLLER` block (:407-437) including the
double-checked `synchronized (ModuleManager.class)` init and the
`wasInitialized` logging pattern. Diff contains only the two `// own`
imports and this block — verified.

### 5. DP-3510 style — PASS

Import headers `// java` `// mvn` `// own` (core's own-source convention,
matching `TerminalProgressRendererResolver`). Section order
`VARIABLES` → `CONSTRUCTORS` → `GETTERS & SETTERS` → `VALIDATORS` →
`IMPL` → `TOOLS` in the monitor; builder omits getters like its
reference. Validators log concrete failures via `ProcessingResult.error`
and return `false`; callers return `"Wrong input args."`. Parameters
one-per-line with `) {` on its own line; `catch`/`else` on new lines;
indexed `for` loops; `ProcessingResult<T>` returns throughout; log
sentences end with periods, values in `[brackets]`; UPPER_SNAKE finals;
private `static final class LineSegment` with its own
`VARIABLES`/`CONSTRUCTORS` sections.

### 6. Build — PASS

`mvn -B -ntp -f core/pom.xml clean verify`: BUILD SUCCESS, 293 tests,
0 failures/errors/skips (reviewer-produced, not reused). Exceeds the
step's `-DskipTests compile` acceptance.

### 7. ModuleManager diff audit — PASS

Only intended imports + module block (see Evidence).

## Findings

### Blocking

None.

### Non-blocking observations

1. MINOR (transient, self-healing) — same-instance restart window:
   `stopMonitorInternal` releases the metrics lease *outside*
   `MONITOR_LOCK` (`PerformanceMonitor.java:179-184`). If `processing()`
   is called again in the microseconds between the lock release and
   `releaseMetricsLease`, the new session's tick can claim the lease
   under the same `METRICS_OWNER` (= `this`) just before the stale
   release clears it. The row then disappears for at most one tick —
   the next `refreshTick` re-acquires and re-renders (`renderMetricsLine`
   claims `ACTIVE_METRICS_OWNER` when free or already owned by this
   owner). Structurally the same transient-gap class already accepted as
   a non-blocking observation in `reviews/review-perf-02.md` finding 1.
   Worth a glance during the perf-06 interactive check.
2. COSMETIC — a `NaN` load ratio would fall through to `RED` in
   `resolveLoadColor` (NaN fails all `<` tests) instead of `n/a`.
   Unreachable with the current `PerformanceMetrics`: CPU loads are
   NaN-sanitized to `-1.0` (:114-121), `SYSTEM_LOAD_AVERAGE` is never
   NaN on the JDK MXBean, and the heap ratio is guarded by
   `HEAP_MAX_BYTES > 0`. No change needed unless a future metrics source
   can yield NaN.
3. COSMETIC — if `scheduleAtFixedRate` threw inside the lock
   (`PerformanceMonitor.java:91-96`), `active`/`refreshScheduler` would
   remain half-set; unreachable for a freshly created, never-shutdown
   scheduler. Mentioned for completeness only.
4. NOTE — `VM_NAME` is appended as the trailing segment
   (`PerformanceLineBuilder.java:109-110`), so it is the first content
   sacrificed to width truncation — a sensible ordering choice consistent
   with the compact row shape in design.md §2.

## Re-review required

No. Approval stands on independently produced evidence; the observations
are non-blocking and need no correction loop. Recommended next action:
orchestrator may proceed to perf-04 (`$ perf-stats` command wiring).
