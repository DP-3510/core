# Critic verdict — performance-tracker (round 2, targeted re-check)

- lens: ecosystem correctness + verification realism + step sizing (target
  repository `/home/main/Projects/Repositories/own/sdks/core`, read-only).
- reviewed plan version: PLAN.md `IN_REVIEW`, dated 2026-12-13, with revised
  `sections/design.md`; prior verdict
  `reviews/critic-footer-composition.md` (CHANGES).
- verdict: **APPROVE**

All four blocking/moderate corrections from round 1 are implemented and
verified against the real code. The `TerminalInputStream` change set is now
completely enumerated with correct row math, the metrics slot contract in
`ConsoleController` mirrors the footer contract faithfully (including the
deliberate, justified `fetchConsoleStreamsInstalled()` guard), the
`$ all-stats` toggle side-effect is eliminated via `printStatsSection()`,
`HelpCommand`/`LxPerformanceMonitorInt` are in the file lists and step
outputs, and the test home is named concretely. Remaining items are
non-blocking polish.

## Round-1 findings — resolution check

### Check 1 (round-1 finding 1, BLOCKING): `TerminalInputStream` touch points — RESOLVED

design.md §5 (lines 84-109) now enumerates the complete change set; verified
item-by-item against `terminal/tools/TerminalInputStream.java`:

1. `metricsLineDrawn` flag (design.md:89) — needed alongside
   `footerLineDrawn` (TerminalInputStream.java:33). Correct.
2. `fetchFooterBlockDrawn()` `:120-124` → `inputLineDrawn || footerLineDrawn
   || metricsLineDrawn` (design.md:90-91) — real code at :120-124 returns
   `inputLineDrawn || footerLineDrawn`. Citation accurate; change correct.
   Without it, `renderFooterLine`/`commitFooterLine`/`clearConsole`
   (ConsoleController.java:260, 326, 403) would take the "store, don't
   draw" path while a metrics row is on screen.
3. `eraseFooterUnsafe()` `:518-542` (design.md:92-100) — citation accurate.
   Early return `!inputLineDrawn && !footerLineDrawn` (:519) extended to
   include `!metricsLineDrawn`; flag reset (:539-541) clears it. Row formula
   verified against real geometry:
   - input drawn: `rowsAboveCursor = inputCursorRow + drawnFooterRowCount`
     (0..2) — correct generalization of :523-530 (`inputCursorRow` then
     `+1` for the single footer row).
   - no input: `rowsAboveCursor = drawnFooterRowCount - 1` — correct.
     `redrawFooterUnsafe` leaves the cursor at the end of the last drawn
     footer row (`cursorAtLineStart = false`, :548), so `\r` + up N-1 +
     `\u001B[J` erases the block. Reachable via `submitLine` (:501-506) and
     `redrawFooter()` when `lineActive == false`.
4. `redrawFooterUnsafe()` `:544-558` (design.md:101-104) — ordering
   metrics → progress → prompt is correct (matches the architecture
   diagram at design.md:134-139). The `\n`-between-rows rule correctly
   subsumes the current `if (this.footerLineDrawn) writeRawString("\n")`
   separator at :552-553, which must fire when either flag is set.
   (Cited range off by one: actual method is :544-557 — cosmetic.)
5. `startLineSessionUnsafe()` (`:235-248`, branches at :237-242) and
   `drawInputLine()` (`:509`, branch at :510) — "every `footerLineDrawn`
   branch becomes `footerLineDrawn || metricsLineDrawn`" (design.md:105-109)
   is correct and necessary: without it a metrics-only block would take the
   `!footerLineDrawn && !cursorAtLineStart` path, write `"\n"`, and the
   redraw would duplicate the metrics row.

Completeness scan: no missed touch point. Every other use of
`footerLineDrawn`/`inputLineDrawn` is either covered above or needs no
change — `submitLine` (:477-506) relies on `eraseFooterUnsafe` for flag
reset and `redrawFooterUnsafe` for re-drawing (both fixed); `insertChars`
(:380) and `positionCursor` are input-local; the public
erase/redraw wrappers delegate.

### Check 2 (round-1 findings 4+6): `ConsoleController` metrics slot — RESOLVED

design.md §4 (lines 62-82) is consistent with the existing contract:

- `metricsLineColoredText`/`metricsLineActive` mirror
  `footerLineColoredText`/`footerLineActive` (:39-40); `ACTIVE_METRICS_OWNER`
  mirrors `ACTIVE_FOOTER_OWNER` (:23) under the same `FOOTER_LEASE_LOCK`
  (:21) — correct, the console is process-wide so one lock must cover both
  slots.
- `UNSCOPED_METRICS_OWNER` fallback mirrors `resolveFooterOwner` returning
  `UNSCOPED_FOOTER_OWNER` on null (:432-439, :22). The round-1 "say which"
  question is answered.
- API list `renderMetricsLine`/`commitMetricsLine`/`releaseMetricsLease`/
  `fetchMetricsLine*` mirrors `renderFooterLine`/`commitFooterLine`/
  `releaseFooterLease`/`fetchFooterLine*` (:229-396).
- The `fetchConsoleStreamsInstalled()` WARNING guard (design.md:76-80) is an
  intentional addition the footer API lacks — justified: the footer API is
  only invoked through `TerminalProgressRendererResolver` which already
  guards (:30, verified), while the metrics monitor ticks asynchronously
  and can race `restoreConsole()`. The WARNING status matches existing
  WARNING uses (:281, :355). Consistent, not a deviation defect.
- `restoreConsole()` clearing of metrics slot + owner (design.md:81-82)
  mirrors :166-171. Consistent.

### Check 3 (round-1 findings 2, 5, 6): §3/§6 wiring — RESOLVED

- `interfaces/LxPerformanceMonitorInt` added — PLAN.md §5:90, perf-03
  touches:198/outputs:201, design.md:40. `interfaces/` contains the
  `Lx*Int` family (`LxTerminalProgressControllerInt.java` etc.); naming
  convention confirmed.
- `ModuleManager` field typed `LxPerformanceMonitorInt` with
  `get/set/initPerformanceMonitor` (design.md:56-60, PLAN.md:113-115) —
  verified mirror of `TERMINAL_PROGRESS_CONTROLLER` at
  `main/ModuleManager.java:404-435` (volatile static field, double-checked
  `initX()`, logging getters/setters). Citation accurate.
- `AllStatusCommand` calls `new PerfStatsCommand().printStatsSection()`,
  never `processing()` (design.md:122-125, PLAN.md:118-120) — eliminates
  the toggle side-effect on `$ all-stats`
  (`AllStatusCommand.java:12-21` invokes `processing()` per command).
  Mechanism fully specified.
- `HelpCommand` entry — design.md:128-130 cites `HelpCommand.java:18-49`
  (hardcoded list verified: status group :26-34); PLAN.md:121-122 and
  perf-04 include the file.
- Scheduler: design.md:44-46 pins anonymous `Runnable`/`ThreadFactory`
  (no lambdas) — matches the shutdown-hook precedent
  (ConsoleController.java:132-137) and DP-3510 style.
- Self-stop: design.md:50-52 — each tick guards on
  `fetchConsoleStreamsInstalled()` (:88, verified) and the monitor stops
  itself on false. Resolves the console-restore half of round-1 finding 4.

### Check 4 (round-1 findings 3+6): PLAN.md file lists/steps — RESOLVED

- §5 changed files include `HelpCommand.java` (:121-122) and new files
  include `LxPerformanceMonitorInt.java` (:90-91).
- perf-04 `touches` includes `terminal/available_commands/main/
  HelpCommand.java` (:217); `outputs` include `HelpCommand.java` and
  `AllStatusCommand.java` (:220-221); perf-04 acceptance (:223-225) covers
  toggle, `$ all-stats` no-toggle, and `$ help` listing.
- Stale line citations removed from PLAN.md §3 (file-path-only references,
  :48-68). `ConsoleFooterCompositionTest` named as the test home
  (:128-130) — file exists at
  `core/src/test/java/io/github/dp3510/core/terminal/tools/ConsoleFooterCompositionTest.java`
  with `testEraseGeometryMovesOneRowUpWhenFooterAndInputAreDrawn` (:347)
  asserting `\u001B[1A`; the two-row extension will assert `\u001B[2A`.
- perf-02 acceptance now names the no-input-line case
  `drawnFooterRowCount - 1` (:186) and `restoreConsole()` clearing (:187).

## Remaining findings (non-blocking, optional polish)

### 1. MINOR — stale line citations persist in design.md (PLAN.md was cleaned, design.md was not)

Plan location: `sections/design.md:75, 82, 101, 105, 149`.

Evidence (real line numbers):
- design.md:82 cites `ConsoleController.java:144-152` and design.md:149
  cites `:151-152` for the `restoreConsole()` clearing — actual clearing is
  `footerLineColoredText = null; footerLineActive = false` at :166-167 and
  `ACTIVE_FOOTER_OWNER = null` at :169-171 (method :150-186).
- design.md:75 cites the footer API contract at `ConsoleController.java:227-392`
  — actual `renderFooterLine`…`releaseFooterLease` span :229-396.
- design.md:101 cites `redrawFooterUnsafe` `:544-558` — actual :544-557.
- design.md:105 cites `startLineSessionUnsafe` `:235-248` — method is
  :231-249 (branches :237-242).

Impact: every reference also names the method, so no implementer can be
misled; this is the residual half of round-1 finding 6 (PLAN.md §3 cites
were removed; design.md cites were left stale).

Correction (optional, no re-review needed): update the four cites to
`:166-171`, `:229-396`, `:544-557`, `:231-249`.

### 2. COSMETIC — "Four precise touch points" vs. five enumerated items

Plan location: `sections/design.md:86` says "Four precise touch points" but
items 1-5 follow (flag + four functions). Either say "Five" or fold item 1
into the intro. Cosmetic only.

### 3. MINOR — two implicit mirror details worth one clause each (optional)

- `redrawFooterUnsafe` item (design.md:101-104): drawing the metrics row
  should mirror :545's compound check
  `fetchMetricsLineActive() && fetchMetricsLineColoredText() != null`, and
  set `cursorAtLineStart = false` like :548. Both are implied by
  "same contract shape" and are no-ops under the mirrored invariant
  (active ⇒ text set), so this is polish, not a defect.
- `drawnFooterRowCount` (design.md:97) is defined as "0..2, metrics +
  progress" but not explicitly as
  `(metricsLineDrawn ? 1 : 0) + (footerLineDrawn ? 1 : 0)`. The only
  sensible reading is flag-derived; one parenthetical would remove all
  doubt.

## Justification for APPROVE

- The round-1 BLOCKING item is fully resolved: the five-point enumeration
  covers every `footerLineDrawn`-sensitive branch in the real file; both
  erase formulas were independently re-derived and are correct; the
  redraw ordering and `\n` placement match the existing
  footer→`"\n"`→prompt write sequence (:545-556).
- All moderate items (AllStatusCommand mechanism, HelpCommand,
  restoreConsole/installed-stream guard, module field type, anonymous
  scheduler) are resolved with mechanisms that match verified precedents
  (`ModuleManager.java:404-435`, `TerminalProgressRendererResolver.java:30`,
  `ClearCommand.java:16-24`, `HelpCommand.java:26-34`,
  `CommandSetter.java:32-63`).
- Step decomposition, verification commands (`mvn -B -ntp -f core/pom.xml
  clean verify`), and the named test file remain sound — re-confirmed
  unchanged from round 1.
- The only residuals are stale line numbers and cosmetic wording that
  cannot misdirect an implementer; folding them in requires no re-review.

## Open questions / unverified assumptions

- None new. PLAN.md §13 open questions 1-5 remain legitimately user-facing
  or TBD-at-review; open question 3's console-restore half is now decidable
  from design.md:50-52 and `restoreConsole()` (:150-186) — the orchestrator
  may narrow it to `$ stop`/`$ interrupt` semantics only.
- Build not executed (read-only lens); command correctness rests on the
  three agreeing doc references (README.md:99, CONTRIBUTING.md:20,
  STYLE_GUIDE.md:218).
