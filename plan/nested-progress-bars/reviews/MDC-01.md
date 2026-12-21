# Review — MDC-01 (Fix advance-at-top day-bar semantics)

**Verdict: APPROVED**

Reviewer: independent subagent. Read-only inspection + `mvn clean verify` re-run.
Date: 2026-12-14.

## Scope separation

`git status`/`git diff` in `apps/market-data-collector` shows a large uncommitted
working tree mixing MDC-01 with the pre-existing `archive-integrity-repair`
initiative (dry-run, content compare, `AggTradeBoundsDeriver`, `DocMismatch`,
`ArchiveContentValidator`, day-outcome counters, etc.). Per instructions those
archive-repair changes are NOT part of MDC-01 and were not flagged; MDC-01 did
not break them (build green, repair paths' `continue`s carry the skipped
advance correctly).

MDC-01-attributable changes verified:

- `processing/Processing.java` — `advanceStep` removed from top of day loop
  (was :169), re-added after `updateRemoteServiceReport` at :206; two failure
  `continue`s (:184, :194) call `advanceSkippedStep` first.
- `processing/IntegrityProcessing.java` — same move; `advanceStep` at :703
  after optional `updateRemoteServiceRepairedReport`; 16 day-level
  `continue`s each preceded by `advanceSkippedStep` (:290, :298, :310, :328,
  :347, :361, :369, :511, :521, :538, :558, :575, :596, :612, :624, :663).
- `tools/progress/TerminalProgressSupport.java:82-96` — new
  `advanceSkippedStep` helper.
- `dev_tests/in_memory/RecordingProgressController.java` — new interface
  overloads + `fetchActiveStates()`.
- `dev_tests/in_memory/RecordingTerminalProgress.java` —
  `advanceSkippedStepsInvocationCount` counter.
- `dev_tests/IntegrityProgressDevTest.java` — assertions updated to new
  semantics (clean: advance=2/skipped=0; failed day: advance=1/skipped=1).
- `src/test/.../ProcessingTerminalProgressTest.java` — same interface-method
  additions on both inner fakes; assertions updated
  (`advanceStep==1`, `advanceSkippedSteps==1` on failed-day run;
  `advanceSkippedSteps==0` on clean run).

## Checklist results

1. **Diff inspection** — done; MDC-01 vs archive-repair changes separated as
   above. No unrelated edits attributable to MDC-01.
2. **Semantics / exit coverage** — verified by reading the full day loops:
   - `Processing.java:168-207`: every iteration ends in exactly one of
     `advanceSkippedStep`+`continue` (2 paths) or `advanceStep` (success).
     No missed exits, no `return`/`break` inside the loop.
   - `IntegrityProcessing.java:266-704`: all 16 day-level early exits call
     `advanceSkippedStep` immediately before `continue` — 2 WARNING
     archive-gap skips (:290, :361), 11 loop-body-indent FAILED exits, 3
     FAILED exits inside `if (!dryRun)` blocks (:558, :596, :663) where
     `continue` still targets the day loop (no enclosing inner loop at those
     points — confirmed by reading :545-669). The only other `continue`s in
     the file are non-day-level: the bounds-mismatch dedup for-loop (:642)
     and `collectMissingDocIds` helpers (:740, :744) — correctly untouched.
     Inner cluster `while` loop uses `break`→`clusterFailed`→day-level exit
     at :507-513, which is covered.
   - Exceptions inside a day propagate to the outer `catch` →
     `finishProgress(OUTCOME_FAILED)`; loop aborts, same as before — no
     double/missing advance possible.
3. **`advanceSkippedStep` implementation** (`TerminalProgressSupport.java:82-96`)
   — mirrors `advanceStep` exactly: null-tolerant early return, delegates to
   `progress.advanceSkippedSteps(1)` (exists on `LxTerminalProgressInt`,
   core interface :77), null/error-tolerant `ProcessingResult` logging,
   try/catch `EXCEPTION`. Correct.
   Core semantics confirmed: `TerminalProgress` counts
   `completedSteps + skippedSteps` toward percent
   (`core/.../TerminalProgress.java:1096`), so skipped days still advance the
   bar to 100% while being marked skipped — matches the report's claim.
4. **Fake controller impls** — all three implement every method of
   `LxTerminalProgressControllerInt` (8 methods: 3 `startProgress` overloads,
   3 `startStepProgress` overloads, `hasActiveProgress`, `fetchActiveState`,
   `fetchActiveStates`). Parent overloads delegate to non-parent versions
   (reasonable for session-less fakes); `fetchActiveStates()` returns
   `List.of()`. Inner `RecordingTerminalProgress` fakes implement all
   `LxTerminalProgressInt` methods including `advanceSkippedSteps`.
5. **DP-3510 style** — `ProcessingResult`/`LogStatus` usage, `// java`/`// mvn`/
   `// core`/`// own` import sections, one-param-per-line signatures, 4-space
   indent, no streams/lambdas/`var`/enhanced-for/`Optional` introduced.
   `List.of()` is a plain factory call, not a banned idiom.
6. **Build re-run** — `mvn -B -ntp -f market-data-collector/pom.xml clean
   verify` → **BUILD SUCCESS**, Tests run: 19, Failures: 0, Errors: 0
   (incl. `ProcessingTerminalProgressTest` 3/3).
7. **Regression check** — no path advances twice (each exit is either
   skipped+continue XOR advanceStep at loop end) and none never advances
   (every iteration reaches exactly one accounting call, or aborts the whole
   loop via exception → failed completion). `allDaysProcessed` /
   `allDaysValidated` outcome mapping unchanged; `finishProgress` logic
   untouched.

## Findings

None. No numbered findings — implementation is correct and complete.

## Notes for parent agent

- `IntegrityProgressDevTest` assertion updates were compile-verified but the
  dev-test `main()` is not executed by `mvn verify` (repo convention); the
  equivalent coverage runs via `ProcessingTerminalProgressTest`.
- The working tree still contains the separate uncommitted
  `archive-integrity-repair` changes; MDC-01 must not sweep them into its
  commit when publication is requested.
