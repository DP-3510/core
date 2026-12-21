# Review verdict — perf-02 (two-row footer composition)

- step: perf-02, stage: implementation, review round: 1
- date: 2026-12-13
- repository: `/home/main/Projects/Repositories/own/sdks/core` (branch `dev`)
- verdict: **APPROVED**

## Evidence inspected

- `git diff` on
  `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java`
  and
  `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStream.java`
  — every hunk audited line-by-line against `PLAN.md` perf-02 acceptance
  (`PLAN.md:170-189`), `sections/design.md` §4-§5 (:62-109), and
  `reviews/critic-round2-footer-composition.md`.
- Full files re-read after the diff for lock-nesting and helper context:
  `ConsoleController.java` (:1-723), `TerminalInputStream.java` (:1-632).
- Verification produced by this reviewer (not reused): ran
  `mvn -B -ntp -f core/pom.xml clean verify` from the repo root —
  BUILD SUCCESS, `Tests run: 293, Failures: 0, Errors: 0, Skipped: 0`;
  `ConsoleFooterCompositionTest` 15/15 including the existing
  `\u001B[1A` escape-sequence assertions.

## Acceptance criteria — check-by-check

### 1. Lock discipline — PASS

- `renderMetricsLine` (:436-437), `commitMetricsLine` (:513-514),
  `releaseMetricsLease` (:574-575) use exactly
  `synchronized (this) { synchronized (FOOTER_LEASE_LOCK) { ... } }` —
  same nesting order as `renderFooterLine` (:266), `commitFooterLine`
  (:335), `releaseFooterLease` (:389), `restoreConsole` (:168/:186).
  All 7 `FOOTER_LEASE_LOCK` acquisitions sit inside `synchronized (this)`;
  no lock-order inversion. `TerminalInputStream` never touches the lease
  lock; its `synchronized (CONSOLE_CONTROLLER)` blocks are reentrant under
  the already-held monitor.
- `ACTIVE_METRICS_OWNER`/`UNSCOPED_METRICS_OWNER` (:25-28) are a second,
  independent slot under the same lock. Owner checks compare only within
  the metrics slot (:443, :520, :576); `releaseFooterLease` never touches
  metrics fields/owner and `releaseMetricsLease` never touches footer
  fields/owner — a progress lease and a metrics lease can be held
  simultaneously by different owners and neither release clears the other
  slot. A sibling row that is still active is re-drawn by
  `redrawFooterUnsafe` after any block erase.

### 2. Five TerminalInputStream touch points — PASS

- `metricsLineDrawn` flag: declared :34, initialized :59, cleared :555,
  set :562.
- `fetchFooterBlockDrawn()` :124 returns
  `inputLineDrawn || footerLineDrawn || metricsLineDrawn`.
- `eraseFooterUnsafe()` :524-557: early return
  `!inputLineDrawn && !hasDrawnFooterRowUnsafe()` (:525); clears all three
  flags (:553-555); input-drawn branch computes
  `rowsAboveCursor = inputCursorRow + drawnFooterRowCount` (:536-539);
  no-input branch computes `drawnFooterRowCount - 1` (:541-544). Both
  formulas implemented exactly as the BINDING spec requires.
- `redrawFooterUnsafe()` :559-581: metrics row first under the compound
  `fetchMetricsLineActive() && fetchMetricsLineColoredText() != null`
  check with `cursorAtLineStart = false` (:560-564); `\n` separator before
  the progress row only when `metricsLineDrawn` (:567-568); `\n` before
  prompt whenever `hasDrawnFooterRowUnsafe()` (:575-577) — covers the
  metrics-only-plus-input case. Ordering metrics → progress → prompt
  matches design.md:134-139.
- `startLineSessionUnsafe()` (:239-241) and `drawInputLine()` (:512) use
  `hasDrawnFooterRowUnsafe()` = `footerLineDrawn || metricsLineDrawn`
  (:520-522) — every former `footerLineDrawn` branch covered.
- Completeness scan: all remaining `footerLineDrawn`/`inputLineDrawn`
  uses are either covered or correctly input-local (`submitLine` relies
  on erase/redraw; `insertChars`, `positionCursor` unchanged).

### 3. Cursor correctness — traced, PASS

- metrics+progress+input: `drawnFooterRowCount=2` → up
  `inputCursorRow+2` rows from the input cursor → `\r` + up + `\u001B[J`
  erases all three rows. Correct.
- metrics+input only: `inputCursorRow+1`. Correct.
- metrics only, no input: `drawnFooterRowCount-1 = 0` → `\r` + `\u001B[J`
  erases the row the cursor rests on. Correct (cursor rests at end of the
  last drawn footer row because `cursorAtLineStart=false` and no `\n` is
  emitted after it).
- progress-only (pre-existing behavior): count=1 yields byte-identical
  formulas to the old code — `\u001B[1A` when input drawn, bare
  `\r\u001B[J` when not. Regression-free.

### 4. Stream-installed guard — PASS

`renderMetricsLine` (:440) and `commitMetricsLine` (:517) check
`!this.consoleStreamsInstalled` *inside* `synchronized(this)` +
`FOOTER_LEASE_LOCK`, so the check is atomic against `restoreConsole()`
(which flips the flag under `synchronized(this)` :168-191). Both return
`ProcessingResult.error(LogStatus.WARNING, "...")` as spec'd
(design.md:76-80); the lease is not claimed on this path, so a monitor
retry after reinstall works.

### 5. `restoreConsole()` clearing — PASS

`metricsLineColoredText = null`, `metricsLineActive = false` (:183-184)
alongside the footer fields; `ACTIVE_METRICS_OWNER = null` (:188) inside
`FOOTER_LEASE_LOCK` alongside `ACTIVE_FOOTER_OWNER`.

### 6. No behavior change when metrics inactive — PASS

With `metricsLineActive=false`: metrics block skipped, `metricsLineDrawn`
stays false, `hasDrawnFooterRowUnsafe()` reduces to `footerLineDrawn`,
`drawnFooterRowCount` reduces to the old `+1` term — escape output is
byte-identical. `ConsoleFooterCompositionTest` 15/15 pass unchanged.

### 7. DP-3510 style — PASS

`ProcessingResult<T>` returns throughout; WARNING used for the guard and
owner conflicts matching existing WARNING precedents; lower-case step
comments; `) {` on its own line; `catch`/`else` on new lines; one-liner
synchronized getters mirroring `fetchFooterLine*`; `resolveMetricsOwner`
placed beside `resolveFooterOwner` under `// TOOLS`. No Javadoc, Lombok,
records, `var`, streams, lambdas, `Optional`, enhanced-for, or checked
`throws`.

### 8. Build — PASS

`mvn -B -ntp -f core/pom.xml clean verify`: BUILD SUCCESS, 293 tests,
0 failures/errors/skips. `ConsoleFooterCompositionTest`: 15/15.

## Findings

### Blocking

None.

### Non-blocking observations

1. MINOR (transient, self-healing) — sibling-row gap when the input line
   is inactive: `commitMetricsLine`/`releaseMetricsLease` (and the
   mirrored `commitFooterLine`/`releaseFooterLease`) erase the whole
   footer block but redraw only when `isInputLineActive()` is true
   (ConsoleController.java:541, :585, :359, :400). If the sibling row is
   still active while `lineActive` is false (the narrow window between
   `submitLine` and the next `startLineSessionUnsafe`), the sibling row
   stays erased until the next render tick (1 s) or next
   newline-terminated `writeChunk`. The flags stay consistent — nothing
   wedges — and this is the faithful "same contract shape" the binding
   spec demanded, so it is not a defect of this step. Worth a glance
   during the perf-06 interactive check.
2. COSMETIC — `validateInputArgs` parameter is still named `footerLine`
   while now also validating metrics lines (:108-124, :427, :501). Same
   `TerminalFooterLine` contract, so reuse is correct; renaming is
   optional polish.

## Re-review required

No. Approval stands on independently produced evidence; the two
observations are non-blocking and need no correction loop.
