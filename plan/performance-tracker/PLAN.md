# performance-tracker

- created: 2026-12-13
- last-updated: 2026-12-13
- STATUS: IN_REVIEW

## 1. Goal and one-sentence outcome

Add a core-owned live application performance monitor — btop-style for the
JVM process — that exposes heap, non-heap, GC, thread, uptime, and system
load metrics through a `$ perf-stats` terminal command.

## 2. Confirmed scope and explicit non-goals

Confirmed scope (user decisions, 2026-12-13):

1. Live application metrics of the running JVM: heap used/committed/max,
   non-heap, GC collection counts and time, thread counts, uptime, system
   load — read on demand from `java.lang.management` MXBeans.
2. Placement: `tools/` in core (flat tools namespace; exact package TBD by
   planning, e.g. `tools/performance/` or flat).
3. Terminal command `$ perf-stats` toggles the live metrics display.
4. The metrics display lives in the terminal footer area: stream logs stay
   above it, and it is rendered above the progress bar and the editable
   input row — integrated with the existing footer composition machinery
   (`TerminalFooterLine`, `ConsoleController`, progress renderers) so it
   never breaks the log stream or the input line. It refreshes live
   (btop-style), not a one-shot print.
5. Core version stays unchanged (`1.5.1-beta-01-SNAPSHOT`) — no version bump.
6. Changes land on the `dev` purpose branch, not `impr`.

Explicit non-goals:

1. No timed-operation tracker (no start/stop/measure API, no caller-side
   instrumentation).
2. No persistence of metrics to disk, no history buffers.
3. No scroll-region/ncurses-style fixed rows beyond what the existing footer
   machinery already supports; no redesign of terminal resize or footer
   architecture.
4. No commit, push, pull request, merge, or publication without explicit user
   request.

## 3. Current-state constraints with evidence references

Evidence: `research/core-performance-tracker.md` and
`sections/design.md`. Key constraints:

1. `ConsoleController` today holds exactly ONE live footer line
   (`footerLineColoredText`/`footerLineActive`) under a process-wide
   single-owner lease (`FOOTER_LEASE_LOCK`/`ACTIVE_FOOTER_OWNER`) —
   `terminal/tools/ConsoleController.java`.
2. `TerminalInputStream.redrawFooterUnsafe()` draws at most one footer row
   above the prompt; `eraseFooterUnsafe()` hardcodes `+1` row when that row
   is drawn — `terminal/tools/TerminalInputStream.java`. The exact touch
   points (four functions plus the corrected erase-row formula for the
   no-input-line case) are enumerated in `sections/design.md` §5; this is
   the regression-sensitive area.
3. All app output is funneled through `ConsoleOutputStream.writeChunk`,
   which erases and redraws the footer around every write —
   `ConsoleController.java`. The metrics row must live inside the same
   footer block so logs stay above it.
4. `restoreConsole()` clears footer state; the metrics slot must be
   cleared there too, and the monitor must self-stop when
   `fetchConsoleStreamsInstalled()` becomes false.
5. Command/output conventions: `LxNonInteractiveCommandInt`, registration
   in `CommandSetter.setStatusCommands` with `x-stats` name + hidden alias,
   one-shot sections via `Output.printSection`, snapshots via a
   `X.capture()` immutable class (`CoreRuntimeStatus` pattern).
6. `ManagementFactory`/`nanoTime` are not used anywhere in production yet;
   no existing timing infra.
7. Version stays `1.5.1-beta-01-SNAPSHOT`; no POM/version changes.

## 4. Conventions that implementation must follow

Core conventions: `ProcessingResult<T>` return style, `LogStatus`, terminal
command classes implementing `LxNonInteractiveCommandInt`, `ModuleManager`
typed modules with `initX()` double-checked init, DP-3510 Java style (no
lambdas/streams/var/Optional/enhanced-for), 4-space indent, import header
comment sections `// java` `// mvn` `// core` `// sdk` `// own`, UPPER CASE
section comments, validators directly after getters/setters, anonymous
classes for callbacks, English log sentences ending with a period with
values in square brackets.

## 5. Proposed structure

Full design in `sections/design.md`. Files:

New (production):

- `core/src/main/java/io/github/dp3510/core/interfaces/LxPerformanceMonitorInt.java`
  — monitor contract mirroring `LxTerminalProgressControllerInt`.
- `core/src/main/java/io/github/dp3510/core/tools/performance/PerformanceMetrics.java`
  — immutable MXBean snapshot with `capture()` (mirrors `CoreRuntimeStatus`).
- `core/src/main/java/io/github/dp3510/core/tools/performance/PerformanceLineBuilder.java`
  — builds a `TerminalFooterLine` from a snapshot, width-aware
  (mirrors `TerminalProgressLineBuilder`).
- `core/src/main/java/io/github/dp3510/core/tools/performance/PerformanceMonitor.java`
  — refresh controller with a daemon `ScheduledExecutorService`
  (default 1000 ms), renders via the new `ConsoleController` metrics API.
- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/status/PerfStatsCommand.java`
  — `$ perf-stats` toggle; one-shot `Output.printSection` fallback in
  simple mode.

Changed (production):

- `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java`
  — second footer slot (`metricsLineColoredText`/`metricsLineActive`),
  `ACTIVE_METRICS_OWNER`, `renderMetricsLine`/`commitMetricsLine`/
  `releaseMetricsLease`/`fetchMetricsLine*`, cleared in `restoreConsole()`.
- `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStream.java`
  — `metricsLineDrawn` flag; two-row composition in
  `redrawFooterUnsafe`/`eraseFooterUnsafe`.
- `core/src/main/java/io/github/dp3510/core/main/ModuleManager.java`
  — typed module `LxPerformanceMonitorInt PERFORMANCE_MONITOR` with
  `get/set/initPerformanceMonitor` mirroring `TERMINAL_PROGRESS_CONTROLLER`.
- `core/src/main/java/io/github/dp3510/core/setters/CommandSetter.java`
  — register `$ perf-stats` + hidden alias.
- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/status/AllStatusCommand.java`
  — call `new PerfStatsCommand().printStatsSection()` (one-shot entry
  point, NOT `processing()` — that method toggles the monitor).
- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/main/HelpCommand.java`
  — add `[$ perf-stats]` to the hardcoded Status commands list.

New (tests, mirroring `core/src/test/java/io/github/dp3510/core/`):

- `tools/performance/PerformanceMetricsTest.java`
- `tools/performance/PerformanceLineBuilderTest.java`
- `terminal/tools/ConsoleFooterCompositionTest.java` (extend the existing
  file — it already asserts exact escape sequences like `\u001B[1A`) —
  two-row erase/redraw math, independent lease owners.
- `terminal/available_commands/status/PerfStatsCommandTest.java`

## 6. Ecosystem integration plan

Core-internal tool; no cross-repository changes expected.

## 7. Data contracts, including remote-config and remote-report design

Live read-only metrics from `java.lang.management` MXBeans; no persistence,
no remote config or remote report.

## 8. Deployment plan

Not relevant — library code inside core, no deployable image.

## 9. Control and operational surface

Terminal command `$ perf-stats` (plus optional hidden alias following the
existing `x-stats`/short-alias convention) that toggles a live metrics line
in the terminal footer: logs above it, it above the progress bar and the
editable input row. Exact metric set and refresh interval TBD by planning.

## 10. Step decomposition

### Step perf-01 — PerformanceMetrics snapshot
- id: perf-01
- stage: implementation
- title: PerformanceMetrics immutable snapshot
- goal: `PerformanceMetrics.capture()` returns heap, non-heap, GC, thread,
  uptime, and system-load metrics via `java.lang.management`.
- depends_on: []
- touches: [`tools/performance/`]
- inputs: [sections/design.md, `main/CoreRuntimeStatus.java` pattern]
- outputs: [`tools/performance/PerformanceMetrics.java`]
- acceptance:
  - `capture()` returns a fully populated snapshot on a running JVM.
  - `mvn -B -ntp -f core/pom.xml -q -DskipTests compile` succeeds.
- size: one class

### Step perf-02 — Footer metrics layer
- id: perf-02
- stage: implementation
- title: Two-row footer composition
- goal: `ConsoleController` gains a metrics-line slot with an independent
  owner lease; `TerminalInputStream` draws/erases 0..2 footer rows in order
  metrics-above-progress-above-input.
- depends_on: [perf-01]
- touches: [`terminal/tools/ConsoleController.java`,
  `terminal/tools/TerminalInputStream.java`]
- inputs: [sections/design.md §4-§5 (exact touch points + erase-row
  formula), research/core-performance-tracker.md]
- outputs: [modified `ConsoleController.java`, `TerminalInputStream.java`]
- acceptance:
  - metrics and progress rows coexist; erase computes the correct row
    count for every drawn/not-drawn combination (including the
    no-input-line case: `drawnFooterRowCount - 1`).
  - `restoreConsole()` clears the metrics slot.
  - existing tests still pass: `mvn -B -ntp -f core/pom.xml clean verify`.
- size: one concern (footer row composition)

### Step perf-03 — Line builder and monitor
- id: perf-03
- stage: implementation
- title: PerformanceLineBuilder + PerformanceMonitor
- goal: width-aware footer-line builder and a refresh controller that
  periodically renders the metrics row and cleanly stops.
- depends_on: [perf-01, perf-02]
- touches: [`tools/performance/`, `interfaces/LxPerformanceMonitorInt.java`,
  `main/ModuleManager.java`]
- inputs: [sections/design.md, `tools/progress/TerminalProgressLineBuilder.java`]
- outputs: [`LxPerformanceMonitorInt.java`, `PerformanceLineBuilder.java`,
  `PerformanceMonitor.java`, `ModuleManager` typed module]
- acceptance:
  - starting the monitor renders a live row at the configured interval;
    stopping it releases the row and shuts down the scheduler.
  - `mvn -B -ntp -f core/pom.xml -q -DskipTests compile` succeeds.
- size: one module (builder + controller)

### Step perf-04 — Command wiring
- id: perf-04
- stage: implementation
- title: `$ perf-stats` command and registration
- goal: toggle command registered under status commands plus a one-shot
  section in `$ all-stats` for simple mode.
- depends_on: [perf-03]
- touches: [`terminal/available_commands/status/`,
  `terminal/available_commands/main/HelpCommand.java`,
  `setters/CommandSetter.java`]
- inputs: [sections/design.md, existing `status/*Command.java`]
- outputs: [`PerfStatsCommand.java`, modified `CommandSetter.java`,
  `AllStatusCommand.java`, `HelpCommand.java`]
- acceptance:
  - `$ perf-stats` toggles the live row in interactive mode and prints a
    one-shot section in simple mode; `$ all-stats` shows the one-shot
    section without toggling the monitor; `$ help` lists `[$ perf-stats]`.
  - `mvn -B -ntp -f core/pom.xml -q -DskipTests compile` succeeds.
- size: one command + registration

### Step perf-05 — Tests
- id: perf-05
- stage: tests
- title: Unit and regression tests
- goal: cover metrics capture, line building/width, two-row footer math,
  independent lease owners, and command toggle/fallback behavior.
- depends_on: [perf-04]
- touches: [`core/src/test/java/io/github/dp3510/core/`]
- inputs: [all prior steps]
- outputs: [new test classes listed in §5]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green, including all
    pre-existing tests.
- size: one test group

### Step perf-06 — Interactive verification & docs touch-up
- id: perf-06
- stage: docs
- title: Manual interactive check + CHANGELOG note
- goal: run the consumer example, confirm the metrics row sits above the
  progress row and input without breaking the stream, and record the
  feature in `CHANGELOG.md`.
- depends_on: [perf-05]
- touches: [`expl/`, `CHANGELOG.md`]
- inputs: [verified build]
- outputs: [verification evidence in STATUS.md, changelog entry]
- acceptance:
  - footer shows metrics row above progress row; `$ perf-stats` toggles it;
    no broken prompt/log redraws observed.
- size: one verification pass

## 11. Verification plan

Build/test command confirmed: `mvn -B -ntp -f core/pom.xml clean verify`
(README.md:99, CONTRIBUTING.md:20, STYLE_GUIDE.md:218). JUnit tests under
`core/src/test/java/io/github/dp3510/core/` mirroring source packages.
Interactive footer behavior additionally verified through the consumer
example under `expl/`.

## 12. Publication plan

Work type `dev`; purpose branch `dev` (user-confirmed 2026-12-13). Commit
split by concern after user approval; push only on explicit request.

## 13. Open questions

1. Exact package placement inside `tools/` (`tools/performance/` vs flat).
2. Exact metric set to display (heap/non-heap/GC/threads/uptime/system load
   confirmed; extras like memory-pool breakdown, class loading, process CPU %
   TBD).
3. Refresh interval and lifecycle (start/stop of the live sampler, cleanup on
   terminal shutdown and `$ interrupt`).
4. Whether the metrics row composes inside the existing footer block API as a
   `TerminalFooterLine`-style element or needs a new extension point.
5. Whether `$ perf-stats` output also prints a one-shot section when the
   interactive footer is unavailable (non-TTY/PreTerminal mode).
