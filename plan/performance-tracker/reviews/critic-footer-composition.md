# Critic verdict — performance-tracker

- lens: ecosystem correctness + verification realism + step sizing (target
  repository `/home/main/Projects/Repositories/own/sdks/core`, read-only).
- reviewed plan version: PLAN.md `IN_REVIEW`, dated 2026-12-13, with
  `sections/design.md` and `research/core-performance-tracker.md` of the
  same date.
- verdict: **CHANGES**

The plan's core claims check out against the real code — the
single-footer-slot architecture, the lease contract, the build/test
command, and the test layout are all accurately described. The architecture
(second footer slot + independent owner, `TerminalFooterLine` reuse, MXBean
snapshot, toggle command with simple-mode fallback) is the right fit for
this codebase. However, `sections/design.md` §5 under-specifies the
`TerminalInputStream` two-row change in ways that would produce real
rendering defects if implemented literally, the operational surface misses
`HelpCommand`, and two behavioral mechanisms are left unspecified. All
corrections are precise and bounded; no redesign is needed.

## Findings (ordered by severity)

### 1. BLOCKING — design.md §5 misses four `TerminalInputStream` touch points and states the erase row-count formula incompletely

Plan location: `sections/design.md` §5 ("TerminalInputStream two-row
footer") and PLAN.md §3.2.

Evidence from `terminal/tools/TerminalInputStream.java`:

- a) `fetchFooterBlockDrawn()` (lines 120-124) returns
  `inputLineDrawn || footerLineDrawn`. It must include
  `metricsLineDrawn`. Otherwise `renderFooterLine`
  (`ConsoleController.java:260`), `commitFooterLine`
  (`ConsoleController.java:326`), `clearConsole`
  (`ConsoleController.java:403`), and the proposed `renderMetricsLine`
  will take the "store, don't draw" path while a metrics row is on
  screen, so a metrics-only footer block is never refreshed/erased
  correctly.
- b) `eraseFooterUnsafe()` early return (line 519)
  `if (!this.inputLineDrawn && !this.footerLineDrawn) return;` must
  include `!this.metricsLineDrawn`, and the flag reset at lines 539-541
  must clear `metricsLineDrawn`. Implied by "metricsLineDrawn flag" but
  never stated.
- c) Wrong erase geometry for the no-input-line case. The design says
  `rowsAboveCursor` becomes `inputCursorRow + drawnFooterRowCount`, but
  `inputCursorRow` is only computed inside `if (this.inputLineDrawn)`
  (lines 523-530). Footer rows drawn without the input line is a
  reachable state — `redrawFooterUnsafe` draws footer rows regardless
  of `lineActive`, e.g. after `submitLine` (line 506) or when a render
  arrives while `lineActive == false`. In that state the cursor sits on
  the LAST footer row, so the correct value is
  `drawnFooterRowCount - 1`, not `drawnFooterRowCount`. Today this is
  invisible because only one footer row exists (`0` is correct).
  Implemented literally, the stated formula either does not apply or
  erases one row too few: the metrics row stays on screen permanently —
  exactly the corruption this initiative is meant to avoid.
- d) `redrawFooterUnsafe` prompt separator (line 552
  `if (this.footerLineDrawn)`) and `startLineSessionUnsafe` (lines
  237-242) both branch on `footerLineDrawn` alone. If only the metrics
  row is drawn and an input session starts, the else-if at line 239
  fires: it writes `"\n"` and then `redrawFooterUnsafe` re-draws the
  still-active metrics row → duplicated metrics row. Both conditions
  must test "any footer row drawn" (`footerLineDrawn ||
  metricsLineDrawn`). Same class of check exists in `drawInputLine`
  (line 510).

Required correction: expand design.md §5 to enumerate the complete
change set in `TerminalInputStream`: (1) new `metricsLineDrawn` flag;
(2) `redrawFooterUnsafe` draws metrics row then progress row with `\n`
separators and treats either as "block drawn" for the prompt separator;
(3) `eraseFooterUnsafe` early return and flag reset include
`metricsLineDrawn`, and row math is `inputCursorRow +
drawnFooterRowCount` when the input line is drawn versus
`drawnFooterRowCount - 1` when only footer rows are drawn; (4)
`fetchFooterBlockDrawn`, `startLineSessionUnsafe`, and `drawInputLine`
use the combined drawn predicate. Keep the step as one — the two files
are one concern — but the design must be this explicit because this is
the regression-sensitive area the plan itself flags.

### 2. MODERATE — `$ all-stats` integration mechanism is unspecified; wiring `PerfStatsCommand.processing()` directly would toggle the monitor

Plan location: `sections/design.md` §6 ("added to `AllStatusCommand` as
a one-shot section (non-interactive part)") and PLAN.md §5 changed
files.

Evidence: `AllStatusCommand.processing()` invokes
`new X().processing()` on each status command
(`terminal/available_commands/status/AllStatusCommand.java:12-21`).
`PerfStatsCommand.processing()` is specified as a TOGGLE in interactive
mode. If `AllStatusCommand` delegates to it, every `$ all-stats` run
flips the live monitor on/off — surprising side effect.

Required correction: design.md must state the mechanism — e.g.
`PerfStatsCommand` exposes a separate one-shot method
(`printOneShotSection()` / a static section builder over
`PerformanceMetrics.capture()`) that `AllStatusCommand` calls, or
`AllStatusCommand` builds the section itself. Update perf-04 outputs
accordingly.

### 3. MODERATE — `HelpCommand` missing from the changed-files list

Plan location: PLAN.md §5 "Changed (production)" and §10 perf-04
`touches`.

Evidence: `HelpCommand` builds a hardcoded command list in its
constructor (`terminal/available_commands/main/HelpCommand.java:18-49`)
— status group at lines 26-34. `$ perf-stats` will not appear in
`$ help` output unless this file is updated. Every existing status
command is listed there, so omitting it breaks the established surface
convention.

Required correction: add
`core/src/main/java/io/github/dp3510/core/terminal/available_commands/main/HelpCommand.java`
to §5 changed files and to perf-04 `touches`/`outputs`, with a
`statusCommands.put("[$ perf-stats]", "toggles the live performance monitor row.")`-style entry.

### 4. MINOR-MODERATE — monitor render lifecycle vs. console restore is unguarded

Plan location: `sections/design.md` §3 and Lifecycle section; PLAN.md
open question 3.

Evidence: `restoreConsole()` (ConsoleController.java:150-186) runs only
from the JVM shutdown hook (lines 132-139) or explicit calls. The
design clears the metrics slot there (correct), but the
`PerformanceMonitor` scheduler keeps ticking after restore and each
tick would re-render ANSI sequences through a restored (cooked)
console. `fetchConsoleStreamsInstalled()` already exists
(ConsoleController.java:88) precisely for this guard —
`TerminalProgressRendererResolver.java:30` uses
`consoleController != null &&
consoleController.fetchConsoleStreamsInstalled()` as the interactive
precedent.

Required correction: state in design.md that `renderMetricsLine` (or
the monitor tick) no-ops/logs-and-stops when
`fetchConsoleStreamsInstalled()` is false, and note that
`PerfStatsCommand` detects interactive mode the same way (Terminal →
`fetchConsoleController()` → `fetchConsoleStreamsInstalled()`;
ClearCommand.java:16-24 precedent). This also half-resolves open
question 3 — keep the question about `$ stop` semantics if still open,
but the console-restore guard is decidable now from existing code.

### 5. MINOR — `ModuleManager` mirror: module field type not pinned

Plan location: `sections/design.md` §3, PLAN.md §5 changed files.

Evidence: `TERMINAL_PROGRESS_CONTROLLER` is typed
`LxTerminalProgressControllerInt` and instantiated as
`TerminalProgressController` in `initTerminalProgressController()`
(`main/ModuleManager.java:404-435`; init called from
`CoreStarter.java:62`, `ModuleBuilderController.java:144`,
`CoreBootstrapProgressController.java:72`). Faithful mirroring implies
a new `interfaces/LxPerformanceMonitorInt` — not in the plan's file
list — unless the deliberate choice is a concrete-typed field.

Required correction: pick one and say so. If the interface route is
chosen, add `core/src/main/java/io/github/dp3510/core/interfaces/LxPerformanceMonitorInt.java`
to §5 new files and perf-03 outputs.

### 6. MINOR — precision and style notes for the implementer

- Line citations are slightly off: the footer line state is at
  `ConsoleController.java:39-40` (plan says 32-33), the lease fields at
  `:21-23` (plan says 19-21), `restoreConsole` clearing at `:166-171`
  (plan says 144-152). The `TerminalInputStream` cites (518-570) are
  accurate. Fix the three citations in PLAN.md §3.
- `renderMetricsLine(null-owner)` resolution needs an unscoped metrics
  owner: reuse `UNSCOPED_FOOTER_OWNER` or add
  `UNSCOPED_METRICS_OWNER` — say which (either is correct since
  ownership is compared only within each slot's namespace;
  `resolveFooterOwner` at ConsoleController.java:432-439 is the
  precedent).
- DP-3510 style: the scheduler task and thread factory must be
  anonymous classes (`new Runnable() { ... }` / `new ThreadFactory()
  { ... }`), not lambdas — worth one line in design.md §3 since
  `ScheduledExecutorService` code is where implementers most often slip
  in lambdas.
- `com.sun.management.OperatingSystemMXBean` instanceof guard with
  `-1.0` fallback is correct and needs no pom change (JDK 21 ships
  `jdk.management`); fine as designed, no action beyond keeping the
  guard.
- perf-02 acceptance "metrics and progress rows coexist; erase computes
  the correct row count for every drawn/not-drawn combination" is only
  machine-verifiable by tests that arrive in perf-05. Either move the
  two-row geometry tests into perf-02's outputs or mark that criterion
  as verified in perf-05 via `ConsoleFooterCompositionTest` extensions.
- The existing test harness `core/src/test/java/io/github/dp3510/core/terminal/tools/ConsoleFooterCompositionTest.java`
  already asserts exact escape sequences (e.g.
  `testEraseGeometryMovesOneRowUpWhenFooterAndInputAreDrawn` expects
  `\r\u001B[1A\u001B[J`); it is the natural home for the two-row cases
  (which will assert `\u001B[2A`). Name it in perf-05 instead of the
  vaguer "ConsoleControllerMetricsTest (or extend existing console
  tests)".
- STATUS.md still says `STATUS: INTAKE / current stage: RESEARCH` while
  PLAN.md is `IN_REVIEW`; orchestrator should reconcile on the next
  STATUS.md update (critic does not edit STATUS.md).

## Verified claims (no correction needed)

1. `ConsoleController` holds exactly one live footer line
   (`footerLineColoredText`/`footerLineActive`, ConsoleController.java:39-40)
   under a process-wide single-owner lease
   (`FOOTER_LEASE_LOCK`/`UNSCOPED_FOOTER_OWNER`/`ACTIVE_FOOTER_OWNER`,
   :21-23). The proposed `renderMetricsLine`/`commitMetricsLine`/
   `releaseMetricsLease`/`fetchMetricsLine*` API faithfully mirrors the
   existing `renderFooterLine`/`commitFooterLine`/`releaseFooterLease`
   contract (:229-396), including the owner-resolution,
   foreign-owner-warning, and commit-releases-lease semantics.
   Consistent.
2. `TerminalInputStream.redrawFooterUnsafe` (:544-557) and
   `eraseFooterUnsafe` (:518-542) handle at most one footer row today;
   the `+1` is hardcoded at :528-529. Claim confirmed — but see
   finding 1 for the missed touch points.
3. `writeChunk` (:195-227) erases/redraws the whole footer block around
   every newline-terminated write; the metrics row inside the same
   block composes correctly with the stream. `TerminalFooterLine`
   (colored/plain/visible/allocated, TerminalFooterLine.java:6-31) and
   `TerminalFooterLineValidator` reuse is sound.
4. Build/test command `mvn -B -ntp -f core/pom.xml clean verify`
   confirmed verbatim at README.md:99, CONTRIBUTING.md:20,
   STYLE_GUIDE.md:218; install variant at CONTRIBUTING.md:29. JUnit
   Jupiter via core/pom.xml:84-85, tests mirror production packages
   under `core/src/test/java/io/github/dp3510/core/` (43 files). Test
   locations/names in §5 are consistent, including the `<X>Test`
   convention.
5. Step sizing: perf-01, perf-03, perf-04, perf-05, perf-06 are each
   one module boundary / one concern, implementable by a fresh-context
   agent in one session. perf-02 touches two delicate files but they
   are inseparable (the new ConsoleController API is only observable
   through the two-row rendering) — acceptable size PROVIDED design.md
   §5 is expanded per finding 1; no split required.
6. `CoreRuntimeStatus.capture()` (main/CoreRuntimeStatus.java:44-80)
   and `TerminalProgressLineBuilder`
   (tools/progress/TerminalProgressLineBuilder.java) are accurate
   templates for `PerformanceMetrics` and `PerformanceLineBuilder`.
7. `CommandSetter.setStatusCommands` (setters/CommandSetter.java:32-63)
   confirms the `$ x-stats` + hidden-alias convention; `$ perf-stats` /
   `$ prf-stats` fits.
8. `expl/` consumer examples exist for the perf-06 interactive check;
   `CHANGELOG.md` exists at repo root.
9. `$ interrupt`/`$ stop` need no special metrics handling —
   `InterruptCommand`/`StopCommand` do not touch the console — and
   `Terminal.stop()` does not restore the console, so the design's
   "no special handling" claim holds.

## Open questions / unverified assumptions

- Whether the metrics row should also render while
  `waitingForCommand == false` (an interactive command is running and
  `lineActive` is true but the prompt is suppressed) — the current
  footer machinery handles this correctly already, but the plan does
  not discuss it. Low risk; implementer should keep parity with the
  progress row.
- Refresh-interval and metric-subset open questions (PLAN.md §13.2-3)
  are legitimately user-facing and correctly left open.
- I did not execute the build; command correctness rests on the
  documented commands above, which all three references agree on.
