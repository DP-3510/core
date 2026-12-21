# STATUS — performance-tracker

- initiative: `performance-tracker`
- STATUS: COMPLETED
- current stage: PUBLISHED
- last-updated: 2026-12-13
- work type: `dev`
- purpose branch: `dev`

## Current stage summary

Intake complete. User-confirmed decisions (2026-12-13): the tool is a
btop-style live JVM metrics monitor — heap, non-heap, GC, threads, uptime,
system load — read on demand, no persistence, no history; a timed-operation
tracker was explicitly declined. Placement: `tools/` in core. Terminal
command: `$ perf-stats`. The display must integrate with the terminal
footer composition — logs above it, it above the progress bar and the
editable input row — so it never breaks output. Core version unchanged.
Work type `dev`, purpose branch `dev` (changed from `impr` by user).
Research is complete (`research/core-performance-tracker.md`). Planning
assembled by the orchestrator (PLAN.md IN_REVIEW, `sections/design.md`),
6 steps decomposed. Critic round 1 verdict: CHANGES
(`reviews/critic-footer-composition.md`) — all findings addressed:
TerminalInputStream touch points and erase-row formula specified,
`$ all-stats` one-shot entry point defined, HelpCommand added,
streams-installed guard for the monitor, `LxPerformanceMonitorInt`
interface pinned, `ConsoleFooterCompositionTest` named as test home.
Critic round 2 verdict: APPROVE
(`reviews/critic-round2-footer-composition.md`); cosmetic residuals folded
in. The plan is now at the user approval gate — implementation must not
start before explicit approval.

## Step table

| id | stage | state | assigned agent | review state | notes |
| --- | --- | --- | --- | --- | --- |
| perf-01 | implementation | IMPLEMENTED | perf-01 implementer | APPROVED | PerformanceMetrics snapshot; review `reviews/review-perf-01.md` |
| perf-02 | implementation | IMPLEMENTED | perf-02 implementer | APPROVED | Two-row footer composition; review `reviews/review-perf-02.md` |
| perf-03 | implementation | IMPLEMENTED | perf-03 implementer | APPROVED | Line builder + monitor + typed module; review `reviews/review-perf-03.md` |
| perf-04 | implementation | IMPLEMENTED | perf-04 implementer | APPROVED | `$ perf-stats` command + wiring; review `reviews/review-perf-04.md` |
| perf-05 | tests | IMPLEMENTED | perf-05 implementer | APPROVED | Unit and regression tests; review `reviews/review-perf-05.md` |
| perf-06 | docs | IMPLEMENTED | perf-06 implementer | APPROVED | Interactive check + changelog; review `reviews/review-perf-06.md` |

## Research log

- 2026-12-13 — Research subagent session was lost before producing output;
  the mandate was executed inline by the orchestrator and persisted as
  `research/core-performance-tracker.md`. Deviation recorded below.
- 2026-12-13 — Key finding: `ConsoleController` holds exactly ONE live
  footer line today; a btop-style row above the progress bar requires
  generalizing the footer into a two-layer composition (metrics row +
  progress row + prompt). Erase/redraw math in `TerminalInputStream` is the
  regression-sensitive area.

## Execution log

- 2026-12-13 — perf-01 IMPLEMENTED by implementer subagent: created
  `core/src/main/java/io/github/dp3510/core/tools/performance/PerformanceMetrics.java`
  (immutable MXBean snapshot mirroring `main/CoreRuntimeStatus.java` —
  public final UPPER_SNAKE fields, private constructor, static `capture()`).
  Verification: `mvn -B -ntp -f core/pom.xml -q -DskipTests compile`
  succeeded (exit code 0). Ready for independent review.
- 2026-12-13 — perf-02 IMPLEMENTED by implementer subagent: modified
  `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java`
  (new `metricsLineColoredText`/`metricsLineActive` fields, independent
  `ACTIVE_METRICS_OWNER`/`UNSCOPED_METRICS_OWNER` under `FOOTER_LEASE_LOCK`,
  `fetchMetricsLine*` getters, `renderMetricsLine`/`commitMetricsLine`/
  `releaseMetricsLease` mirroring the footer API with the
  `consoleStreamsInstalled` WARNING guard, `resolveMetricsOwner`, metrics
  slot cleared in `restoreConsole()`) and
  `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStream.java`
  (`metricsLineDrawn` flag, `fetchFooterBlockDrawn()` covers all three rows,
  `eraseFooterUnsafe()` uses `drawnFooterRowCount` 0..2 with the
  `drawnFooterRowCount - 1` no-input-line formula, `redrawFooterUnsafe()`
  draws metrics above progress above prompt, `hasDrawnFooterRowUnsafe()`
  helper applied in `startLineSessionUnsafe`/`drawInputLine`).
  Verification: `mvn -B -ntp -f core/pom.xml clean verify` — BUILD
  SUCCESS, 293 tests, 0 failures (ConsoleFooterCompositionTest 15/15).
  Ready for independent review.
- 2026-12-13 — perf-02 REVIEWED (round 1): verdict APPROVED
  (`reviews/review-perf-02.md`). Reviewer independently re-ran
  `mvn -B -ntp -f core/pom.xml clean verify` — BUILD SUCCESS, 293 tests,
  0 failures. Two non-blocking observations recorded (transient
  sibling-row gap when input inactive, cosmetic `footerLine` parameter
  name reuse); no correction loop needed. Ready for perf-03.

- 2026-12-13 — User added requirement mid-execution: load-dependent colors
  on the metrics row (green near zero, yellow mid, red near limit).
  Recorded in `sections/design.md` §2 with thresholds <0.50/0.50-0.80/≥0.80
  and applied to perf-03 before its implementation started.
- 2026-12-13 — perf-03 implementation started by implementer subagent:
  `LxPerformanceMonitorInt` interface, `PerformanceLineBuilder` (width-aware
  `TerminalFooterLine` from `PerformanceMetrics` with load-dependent colors),
  `PerformanceMonitor` (1 s daemon refresh via `ConsoleController` metrics
  API), `ModuleManager` typed module. Pattern references:
  `TerminalProgressLineBuilder`, `TerminalProgressController`,
  `ModuleManager.java:404-435`.
- 2026-12-13 — perf-03 IMPLEMENTED by implementer subagent: created
  `core/src/main/java/io/github/dp3510/core/interfaces/LxPerformanceMonitorInt.java`
  (`processing()`, `stop()`, `isActive()` contract),
  `core/src/main/java/io/github/dp3510/core/tools/performance/PerformanceLineBuilder.java`
  (segment-based compact row `perf [cpu ..] [sys ..] [load ..] [heap ..]
  [nonheap ..] [gc ..] [thr ..] [up ..] [VM]`; load colors GREEN <0.50 /
  YELLOW <0.80 / RED >=0.80 on heap%, process CPU, system CPU and
  load-avg/processors; `n/a` uncolored on -1.0; width-aware truncation per
  visible-cell budget so colored text only carries complete color
  sequences; padded `TerminalFooterLine` mirroring
  `TerminalProgressLineBuilder`), and
  `core/src/main/java/io/github/dp3510/core/tools/performance/PerformanceMonitor.java`
  (implements `LxPerformanceMonitorInt`; own `METRICS_OWNER`; refuses
  double-start; WARNING when no installed interactive console; daemon
  single-thread `ScheduledExecutorService` named `perf-monitor-refresh`,
  `REFRESH_INTERVAL_MS = 1000`, anonymous `Runnable`/`ThreadFactory`;
  per-tick `fetchConsoleStreamsInstalled()` guard with self-stop;
  `stop()` releases the metrics lease and shuts the scheduler down).
  Modified `core/src/main/java/io/github/dp3510/core/main/ModuleManager.java`
  (typed `PERFORMANCE_MONITOR` module with `get/set/initPerformanceMonitor`
  mirroring `TERMINAL_PROGRESS_CONTROLLER`, placed directly after it).
  Verification: `mvn -B -ntp -f core/pom.xml -q -DskipTests compile`
  (exit 0) and `mvn -B -ntp -f core/pom.xml clean verify` — BUILD
  SUCCESS, 293 tests, 0 failures. Ready for independent review.
- 2026-12-13 — perf-03 REVIEWED (round 1): verdict APPROVED
  (`reviews/review-perf-03.md`). Reviewer independently re-ran
  `mvn -B -ntp -f core/pom.xml clean verify` — BUILD SUCCESS, 293 tests,
  0 failures. Full-file + diff audit: color thresholds verified at the
  0.50/0.80 boundaries, `n/a` uncolored path confirmed, segment-level
  truncation proven ANSI-safe, `TerminalFooterLine` validator contract
  satisfied, daemon scheduler + per-tick guard + stop-vs-tick locking
  traced, `ModuleManager` diff limited to the intended block. Four
  non-blocking observations recorded (transient same-instance restart
  lease window — same class as the perf-02 observation; unreachable NaN
  and scheduler-throw cosmetics; VM-name trailing-segment note). No
  correction loop needed. Ready for perf-04.
- 2026-12-13 — perf-04 implementation started by implementer subagent:
  `PerfStatsCommand` (toggle + one-shot section), `CommandSetter`
  registration, `AllStatusCommand` one-shot call, `HelpCommand` entry.
- 2026-12-13 — perf-04 IMPLEMENTED by implementer subagent: created
  `core/src/main/java/io/github/dp3510/core/terminal/available_commands/status/PerfStatsCommand.java`
  (implements `LxNonInteractiveCommandInt`; `processing()` resolves the
  console controller via `ModuleManager.fetchTerminal()` ->
  `fetchConsoleController()` -> `fetchConsoleStreamsInstalled()`; when an
  interactive console is installed it toggles the monitor —
  `ModuleManager.initPerformanceMonitor()` + `getPerformanceMonitor()`,
  `monitor.processing()` when inactive or `monitor.stop()` when active,
  with MESSAGE logs "Performance monitor was enabled." / "Performance
  monitor was disabled." and ERROR logs on failed results; otherwise
  falls back to the one-shot section. `printStatsSection()` is a separate
  public one-shot entry point that dumps `PerformanceMetrics.capture()`
  through `Output.printSection("Performance", rows)` grouped as
  Memory/Garbage collection/Threads/Runtime/System). Modified
  `core/src/main/java/io/github/dp3510/core/setters/CommandSetter.java`
  (`$ perf-stats` + hidden alias `$ prf-stats` under a `// performance`
  group at the end of `setStatusCommands`),
  `core/src/main/java/io/github/dp3510/core/terminal/available_commands/status/AllStatusCommand.java`
  (`new PerfStatsCommand().printStatsSection()` appended after
  `AdditionalModulesStatsCommand` — one-shot only, never `processing()`),
  and
  `core/src/main/java/io/github/dp3510/core/terminal/available_commands/main/HelpCommand.java`
  (`[$ perf-stats]` "toggles the live performance metrics row." added to
  the Status group). Verification:
  `mvn -B -ntp -f core/pom.xml -q -DskipTests compile` (exit 0) and
  `mvn -B -ntp -f core/pom.xml clean verify` — BUILD SUCCESS, 293 tests,
  0 failures. Ready for independent review.

- 2026-12-13 — perf-05 implementation started by implementer subagent:
  `PerformanceMetricsTest`, `PerformanceLineBuilderTest`,
  `PerformanceMonitorTest`, `ConsoleFooterCompositionTest` extension,
  `PerfStatsCommandTest`. Harness notes: `renderMetricsLine`/
  `commitMetricsLine` read the private `consoleStreamsInstalled` field
  directly, so tests mark controllers installed reflectively through new
  `TestSupport` helpers; `Terminal.consoleController` injection also uses
  reflection because the setter is package-private.
- 2026-12-13 — perf-05 IMPLEMENTED by implementer subagent: created
  `core/src/test/java/io/github/dp3510/core/tools/performance/PerformanceMetricsTest.java`
  (2 tests: fully populated snapshot, fresh independent captures),
  `core/src/test/java/io/github/dp3510/core/tools/performance/PerformanceLineBuilderTest.java`
  (9 tests: all segments + width contract, ANSI-safe truncation including a
  truncated colored segment, GREEN/YELLOW/RED thresholds at the 0.50/0.80
  boundaries, uncolored `n/a` loads, cpu-segment coloring, input-arg
  rejection; snapshots are built via `capture()` plus reflective pinning of
  the load fields because the constructor is private),
  `core/src/test/java/io/github/dp3510/core/tools/performance/PerformanceMonitorTest.java`
  (5 tests: WARNING when no terminal / no installed streams, stop without
  active monitor, full start->render->stop lifecycle against a fake
  installed console including double-start rejection, self-stop when the
  console streams disappear), extended
  `core/src/test/java/io/github/dp3510/core/terminal/tools/ConsoleFooterCompositionTest.java`
  (+7 tests: metrics row above progress row, metrics-only footer with exact
  `\r\u001B[J` geometry, two footer rows without input erase `\u001B[1A`,
  metrics+progress+input erase `\u001B[2A`, independent metrics/progress
  leases, WARNING + zero output without installed streams,
  `restoreConsole()` clearing the metrics slot and owner), and created
  `core/src/test/java/io/github/dp3510/core/terminal/available_commands/status/PerfStatsCommandTest.java`
  (4 tests: one-shot section content, fallback without terminal and without
  installed streams, interactive toggle on->off through a reflectively
  installed console). `TestSupport` gained `markConsoleStreamsInstalled`
  and `installConsoleController` reflection helpers. Verification:
  `mvn -B -ntp -f core/pom.xml clean verify` — BUILD SUCCESS, 320 tests,
  0 failures (293 pre-existing + 27 new). Ready for independent review.
- 2026-12-13 — perf-06 IMPLEMENTED (docs part) by implementer subagent:
  appended one Keep-a-Changelog entry to `CHANGELOG.md` under
  `## [1.5.1] - Unreleased` -> `### Added` describing the live
  performance metrics feature (`tools/performance` package with
  `PerformanceMetrics`/`PerformanceLineBuilder`/`PerformanceMonitor`,
  `ConsoleController` metrics-line slot with its own owner lease,
  `LxPerformanceMonitorInt` + typed `ModuleManager` module
  `PERFORMANCE_MONITOR`, `$ perf-stats` toggle with hidden `$ prf-stats`
  alias, one-shot `Output.printSection` in non-interactive mode, and
  `$ all-stats`/`$ help` inclusion). Facts verified against
  `CommandSetter.java:65-66`, `AllStatusCommand.java:22`,
  `HelpCommand.java:35`, and `PerformanceMonitor.java`. The interactive
  PTY verification part was performed by the orchestrator and is recorded
  under "User approval". Documentation-only change; no build run needed.
  Ready for independent review.
- 2026-12-13 — post-publication docs alignment by implementer subagent:
  brought the `docs/1.5.0` tree in line with the merged live performance
  metrics feature. Edited `docs/1.5.0/components/CommandSetter.md`
  (`$ perf-stats` added to `setStatusCommands`),
  `docs/1.5.0/components/ConsoleController.md` (two-row footer +
  independent metrics owner lease), `docs/1.5.0/components/ModuleManager.md`
  (`LxPerformanceMonitorInt` core-module row), `docs/1.5.0/usage/terminal.md`
  (metrics row in the footer block, `$ perf-stats` toggle + one-shot
  fallback), `docs/1.5.0/components/TerminalProgress.md` (optional metrics
  row above the progress row), `docs/1.5.0/terminal/README.md` (Status table
  row + footer metrics row), `docs/1.5.0/components/README.md` (index row),
  and `docs/1.5.0/README.md` (1.5.1 feature list). Created
  `docs/1.5.0/components/PerformanceMonitor.md` (snapshot fields, line
  builder + color thresholds, monitor lifecycle, ModuleManager access,
  `$ perf-stats`, footer position, limitations). Docs only; no build run
  needed. Ready for independent review.
- 2026-12-13 — post-publication README features scroll + docs sweep by
  implementer subagent: added a `## Features` section to `README.md`
  between "Feature highlights of the current development line" and
  "## Requirements" — a complete general scroll of all core capabilities
  grouped by concern (bootstrap, configuration, secrets, network/HTTP,
  terminal, progress output, live performance metrics, operational
  output, logging, shared state, lifecycle, ecosystem position), each
  claim verified against `core/src/main/java/io/github/dp3510/core/`.
  Docs sweep: added `$ perf-stats` to the status-command enumerations in
  `docs/1.5.0/getting-started.md` (§1 feature bullet + §10 command list)
  and `docs/1.5.0/integration/README.md`. Verified `$ perf-stats`
  already present in `docs/1.5.0/terminal/README.md` and
  `docs/1.5.0/components/CommandSetter.md`, footer metrics-row
  descriptions already consistent in `ConsoleController.md`,
  `TerminalProgress.md`, `terminal/README.md`, `usage/terminal.md`, and
  `PerformanceMonitor.md` already indexed in
  `docs/1.5.0/components/README.md`. `docs/1.5.0/architecture/README.md`
  and `docs/1.5.0/migration.md` contain no status-command tables (only
  contextual inline mentions), and `expl/README.md` contains no
  command/feature enumeration where a `$ perf-stats` mention would
  belong — both left unchanged per the no-forcing constraint. Docs only;
  no build run needed. Ready for independent review.

- 2026-12-13 — post-publication docs alignment wave + README `## Features`
  REVIEWED (round 1): verdict APPROVED
  (`reviews/review-docs-final.md`). Reviewer audited `git status`/`git diff`
  (12 Markdown files only, zero code touched), read the full README
  `## Features` diff and verified all 12 group bullets against
  `core/src/main` (command lists match `CommandSetter.java` exactly;
  module/monitor/builder/loader/logger claims all confirmed; no invented
  APIs), verified `PerformanceMonitor.md` field-by-field against
  `PerformanceMetrics`/`PerformanceMonitor`/`PerformanceLineBuilder`,
  audited every `runtime-stats` enumeration context and all footer-block
  descriptions for the metrics row, and ran a relative-link resolution
  check (zero broken links). Three non-blocking cosmetic observations;
  no correction loop needed.

## Deviation log

- 2026-12-13 — The research subagent session disappeared without producing
  its artifact. To avoid a silent stall, the orchestrator executed the
  research mandate inline and wrote
  `research/core-performance-tracker.md` directly. Approval gate below will
  confirm this deviation with the user.

## Verification evidence log

- 2026-12-13 — perf-01: `mvn -B -ntp -f core/pom.xml -q -DskipTests compile`
  run from `/home/main/Projects/Repositories/own/sdks/core` — BUILD SUCCESS
  (exit code 0), no compiler warnings/errors for the new file.
- 2026-12-13 — perf-01 review (round 1, verdict APPROVED,
  `reviews/review-perf-01.md`): reviewer re-ran
  `mvn -B -ntp -f core/pom.xml -q -DskipTests compile` — BUILD SUCCESS;
  `PerformanceMetrics.class` lands in
  `io/github/dp3510/core/tools/performance/`. Reviewer also ran a runtime
  harness against `core/target/classes`: `capture()` returned a fully
  populated snapshot (heap/non-heap/GC/threads/uptime/VM/system-load/CPU
  fields all sane live values).
- 2026-12-13 — perf-02: `mvn -B -ntp -f core/pom.xml clean verify` run from
  `/home/main/Projects/Repositories/own/sdks/core` — BUILD SUCCESS
  (exit code 0). Tests run: 293, Failures: 0, Errors: 0, Skipped: 0.
  `ConsoleFooterCompositionTest`: 15/15 pass, including
  `testEraseGeometryMovesOneRowUpWhenFooterAndInputAreDrawn` (`\u001B[1A`)
  — progress-row escape sequences are unchanged when no metrics line is
  active.
- 2026-12-13 — perf-02 review (round 1, verdict APPROVED,
  `reviews/review-perf-02.md`): reviewer re-ran
  `mvn -B -ntp -f core/pom.xml clean verify` — BUILD SUCCESS, Tests run:
  293, Failures: 0, Errors: 0, Skipped: 0; `ConsoleFooterCompositionTest`
  15/15. Full diff audit: lock nesting `synchronized(this)` ->
  `FOOTER_LEASE_LOCK` verified in all three new metrics methods and
  `restoreConsole`; independent `ACTIVE_METRICS_OWNER` slot verified;
  both erase formulas (`inputCursorRow + drawnFooterRowCount`,
  `drawnFooterRowCount - 1`) traced; stream-installed WARNING guard
  confirmed inside the locks; `restoreConsole` clears the metrics slot
  and owner.
- 2026-12-13 — perf-03: `mvn -B -ntp -f core/pom.xml -q -DskipTests compile`
  run from `/home/main/Projects/Repositories/own/sdks/core` — BUILD SUCCESS
  (exit code 0). `mvn -B -ntp -f core/pom.xml clean verify` — BUILD
  SUCCESS (exit code 0). Tests run: 293, Failures: 0, Errors: 0,
  Skipped: 0. New classes compiled into
  `io/github/dp3510/core/tools/performance/` and
  `io/github/dp3510/core/interfaces/`.
- 2026-12-13 — perf-03 review (round 1, verdict APPROVED,
  `reviews/review-perf-03.md`): reviewer re-ran
  `mvn -B -ntp -f core/pom.xml clean verify` — BUILD SUCCESS, Tests run:
  293, Failures: 0, Errors: 0, Skipped: 0. Line-by-line audit of the
  three new files plus a full `git diff` audit of `ModuleManager.java`
  (only the two `// own` imports and the `PERFORMANCE_MONITOR` block
  after `TERMINAL_PROGRESS_CONTROLLER`).
- 2026-12-13 — perf-04: `mvn -B -ntp -f core/pom.xml -q -DskipTests compile`
  run from `/home/main/Projects/Repositories/own/sdks/core` — BUILD SUCCESS
  (exit code 0). `mvn -B -ntp -f core/pom.xml clean verify` — BUILD
  SUCCESS (exit code 0). Tests run: 293, Failures: 0, Errors: 0,
  Skipped: 0. `PerfStatsCommand.class` lands in
  `io/github/dp3510/core/terminal/available_commands/status/`.
- 2026-12-13 — perf-04 REVIEWED (round 1): verdict APPROVED
  (`reviews/review-perf-04.md`). Reviewer independently re-ran
  `mvn -B -ntp -f core/pom.xml clean verify` — BUILD SUCCESS, Tests run:
  293, Failures: 0, Errors: 0, Skipped: 0. Full-file read of
  `PerfStatsCommand` plus diff audit of `CommandSetter`,
  `AllStatusCommand`, `HelpCommand` (only the intended lines). Toggle
  path verified hop-by-hop (`fetchTerminal` / `fetchConsoleController` /
  `fetchConsoleStreamsInstalled` each null-guarded), `printStatsSection`
  confirmed as the one-shot entry used by `$ all-stats`. Two
  non-blocking observations (`CAPTURED_AT` not rendered; silent
  mode-check `false`). No correction loop needed. Ready for perf-05.
- 2026-12-13 — perf-05: `mvn -B -ntp -f core/pom.xml clean verify` run from
  `/home/main/Projects/Repositories/own/sdks/core` — BUILD SUCCESS
  (exit code 0). Tests run: 320, Failures: 0, Errors: 0, Skipped: 0
  (293 pre-existing + 27 new: `PerformanceMetricsTest` 2,
  `PerformanceLineBuilderTest` 9, `PerformanceMonitorTest` 5,
  `PerfStatsCommandTest` 4, `ConsoleFooterCompositionTest` 22 total
  including 7 new metrics tests).
- 2026-12-13 — perf-05 REVIEWED (round 1): verdict APPROVED
  (`reviews/review-perf-05.md`). Reviewer independently re-ran
  `mvn -B -ntp -f core/pom.xml clean verify` — BUILD SUCCESS, Tests run:
  320, Failures: 0, Errors: 0, Skipped: 0; all five test classes confirmed
  in surefire output. Both reported deviations verified against production
  code (`HEAP_USED_PERCENT` is a real 0-100 percent consumed as `/100.0`
  by the builder; all three reflection sites are necessary — private
  capture-only constructor, private `consoleStreamsInstalled` read
  directly by render paths, package-private `Terminal.setConsoleController`
  — and safe, with `@AfterEach` stopping monitors and releasing the static
  metrics/footer leases). Production `git diff` audited: perf-05 touched
  only test files. Four non-blocking observations recorded. No correction
  loop needed. Ready for perf-06.
- 2026-12-13 — perf-06 REVIEWED (round 1): verdict APPROVED
  (`reviews/review-perf-06.md`). Reviewer audited `git diff CHANGELOG.md`
  (single added bullet, 13 lines, under `### Added` of `1.5.1 -
  Unreleased`) and the full `git status`/`git diff --stat` working tree —
  every changed file is attributable to approved steps perf-01..perf-05,
  perf-06 adds only the changelog delta. All fourteen factual claims in
  the bullet verified against source (`tools/performance/*`,
  `LxPerformanceMonitorInt`, `ConsoleController` metrics API,
  `TerminalInputStream` redraw order, `ModuleManager` `PERFORMANCE_MONITOR`,
  `CommandSetter`/`AllStatusCommand`/`HelpCommand`,
  `PerfStatsCommand.printStatsSection`). Two non-blocking observations;
  no correction loop needed.

## Final verification

- 2026-12-13 — Initiative consistent end-to-end: all six steps
  (perf-01..perf-06) implemented and APPROVED on round 1; latest full
  build `mvn -B -ntp -f core/pom.xml clean verify` — BUILD SUCCESS, 320
  tests, 0 failures; interactive PTY verification recorded above;
  changelog records the feature. Working tree contains exactly the
  union of the step-declared file changes on branch `dev`; nothing is
  committed or published. Ready for the pipeline's publication decision.

## User approval

- 2026-12-13 — User approved implementation. Refresh interval: 1 second.
  Work type `dev`, purpose branch `dev`.

- 2026-12-13 — Interactive PTY verification (orchestrator): ran a PTY
  harness under `script -qec` (stty 24x80) driving real terminal input.
  `$ perf-stats` → "The performance monitor was started; refresh interval
  [1000] ms." + "Performance monitor was enabled."; the metrics row
  rendered live every second ABOVE the `> ` input row (erase geometry
  `\r\u001B[1A\u001B[J`), values updated between ticks
  (heap 21M→3M after a GC, sys load 19.9%→24.4%→17.0%), GREEN ANSI
  segments present; second `$ perf-stats` → "The performance monitor was
  stopped." + "Performance monitor was disabled." and the row vanished;
  `$ terminate` exited cleanly. Transcript: /tmp/perf-stdout3.txt
  (ephemeral). No broken prompt or log corruption observed.

## Publication record

- 2026-12-13 — Docs wave published on explicit user request: `3c40507`
  (docs/1.5.0 component docs + new `PerformanceMonitor.md`) and `99c9fce`
  (README `## Features` overview). Pushed `origin/dev`; `main`
  fast-forwarded `5e58525..99c9fce` and pushed to `origin/main`.
- 2026-12-13 — User explicitly requested commit+push+merge-to-main. Five
  split commits on `dev` (`8415ae0` footer layer, `675b3a4` monitor,
  `71a94c9` command wiring, `e15054d` tests, `5e58525` changelog),
  pushed to `origin/dev`; `main` fast-forwarded `15d98b3..5e58525` and
  pushed to `origin/main`. Working tree clean on `dev`.
