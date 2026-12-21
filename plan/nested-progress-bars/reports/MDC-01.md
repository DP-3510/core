# MDC-01 — Fix advance-at-top day-bar semantics

Repo: `apps/market-data-collector` (`market-data-collector/` Maven module).
Depends on: NONE (uses existing `LxTerminalProgressInt.advanceSkippedSteps`,
available since core 1.5.1-beta-01-SNAPSHOT nested-session support).

## Files changed

- `market-data-collector/src/main/java/io/github/dp3510/market_data_collector/processing/Processing.java`
  - Removed `TerminalProgressSupport.advanceStep(collectionProgress)` at the
    top of the per-day loop (was ~line 169).
  - Added `TerminalProgressSupport.advanceSkippedStep(collectionProgress)`
    before both failure `continue`s (`dataHandler.processing` failure,
    `parseAllTimeStampsIntoMicroSecond` failure).
  - Added `TerminalProgressSupport.advanceStep(collectionProgress)` after
    successful day completion (`updateRemoteServiceReport`, end of iteration).
- `market-data-collector/src/main/java/io/github/dp3510/market_data_collector/processing/IntegrityProcessing.java`
  - Removed `TerminalProgressSupport.advanceStep(validationProgress)` at the
    top of the per-day loop (was ~line 267).
  - Added `TerminalProgressSupport.advanceSkippedStep(validationProgress)`
    before all 16 day-level `continue`s: 2 skipped-archive-gap WARNING exits,
    11 `DAY_OUTCOME_FAILED` exits at loop-body indent, 3 `DAY_OUTCOME_FAILED`
    exits inside `if (!dryRun)` nested blocks. Non-day-level `continue`s
    (bounds-mismatch for-loop, `collectMissingDocIds`) untouched.
  - Added `TerminalProgressSupport.advanceStep(validationProgress)` after
    successful day completion (after the optional
    `updateRemoteServiceRepairedReport`, end of iteration).
- `market-data-collector/src/main/java/io/github/dp3510/market_data_collector/tools/progress/TerminalProgressSupport.java`
  - New `advanceSkippedStep(LxTerminalProgressInt progress)` helper mirroring
    `advanceStep`, delegating to `progress.advanceSkippedSteps(1)`; same
    null-tolerant, non-fatal, try/catch `ProcessingResult` style.
- `market-data-collector/src/main/java/io/github/dp3510/market_data_collector/dev_tests/in_memory/RecordingProgressController.java`
  - Implemented new `LxTerminalProgressControllerInt` methods added by the
    core nested-session snapshot: `startProgress(name, description,
    parentProgress)`, `startStepProgress(name, totalSteps, description,
    parentProgress)` (both delegate to the existing non-parent overloads —
    the fake has no session stack), and `fetchActiveStates()` returning
    `List.of()`.
- `market-data-collector/src/main/java/io/github/dp3510/market_data_collector/dev_tests/in_memory/RecordingTerminalProgress.java`
  - Added `advanceSkippedStepsInvocationCount` counter + getter; incremented
    in `advanceSkippedSteps`.
- `market-data-collector/src/main/java/io/github/dp3510/market_data_collector/dev_tests/IntegrityProgressDevTest.java`
  - Updated assertions to the new semantics: clean run expects
    `advanceStep == 2` and `advanceSkippedSteps == 0`; failed-day run expects
    `advanceStep == 1` (only the completed day) and
    `advanceSkippedSteps == 1` (the failed day).
- `market-data-collector/src/test/java/io/github/dp3510/market_data_collector/processing/ProcessingTerminalProgressTest.java`
  - Same new interface methods on both inner controller fakes
    (`RecordingProgressController`, `FailingStartProgressController`),
    `java.util.List` import, `advanceSkippedStepsInvocationCount` counter on
    the inner `RecordingTerminalProgress`.
  - `processingAdvancesAndCompletesProgressForEachDay`: added
    `advanceSkippedSteps == 0` assertion.
  - `processingCompletesProgressAsFailedWhenADayFails`: now asserts
    `advanceStep == 1` and `advanceSkippedSteps == 1` (was `advanceStep == 2`
    under the old started-not-finished semantics).

## Semantics before / after

Before: `advanceStep` fired at the TOP of each day iteration, so the
`market-data-collection` / `integrity-validation` step bars counted days
STARTED; the bar reached 100% when the last day began, and failed days were
indistinguishable from completed ones.

After: `advanceStep` fires only after a day completes all its stages
(including the remote report write). Every day-level early exit — per-day
failure AND skipped-archive-gap WARNING skips — calls
`advanceSkippedSteps(1)`, which counts toward the percent
(`completedSteps + skippedSteps` in core `TerminalProgress.calculateStepPercent`)
while marking the step as skipped rather than completed. Every iteration
still accounts for exactly one step, so the bar still reaches 100% only when
the last day has actually finished, and skipped/failed days are now visibly
distinguished. All other behavior (return values, counters, logging,
`ProcessingResult` contract, `finishProgress` outcome logic) unchanged.

Note: `advanceSkippedSteps` on `LxTerminalProgressInt` existed already; no
core change was needed. The pre-existing compile break against the installed
core 1.5.1-beta-01-SNAPSHOT (`fetchActiveStates()` + parent-progress
overloads on `LxTerminalProgressControllerInt`) was fixed by updating the
three fake implementations listed above — required for `mvn verify` to pass.

## Verification

`cd /home/main/Projects/Repositories/own/apps/market-data-collector && mvn -B -ntp -f market-data-collector/pom.xml clean verify`
→ **BUILD SUCCESS** (5.2 s). Tests: 19 run, 0 failures — including
`ProcessingTerminalProgressTest` 3/3 with the updated advance/skipped
assertions. Dev-test mains (`TerminalProgressSupportDevTest`,
`IntegrityProgressDevTest`) compile; `IntegrityProgressDevTest` assertions
updated to match but were not executed by the build (they are `main()`-style
dev tests, consistent with repo convention).
