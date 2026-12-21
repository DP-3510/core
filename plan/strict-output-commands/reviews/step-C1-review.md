# Review — step C1 (`<run>`→`current-run` + legacy-dir recovery)

- Step: C1, stage impl, review round 1, date 2026-12-15
- Reviewer: independent subagent (did not write this code)
- Verdict: **APPROVED**

## Evidence inspected

- `git diff` of all five assigned files plus full read of
  `core/src/main/java/io/github/dp3510/core/tools/debugging/FileLoggingController.java`
  (466 lines) and `FileLoggingIntegrationTest.java`.
- Spec: `plan/strict-output-commands/sections/ecosystem-and-publication.md`
  "Core `<run>`→`current-run` extras" (lines ~168–176) and PLAN.md step table
  (C1 scope: rename + legacy migration + tests + expl/docker-env comments; C8
  owns docs/1.5.0, root README, CHANGELOG).
- Reviewer-run verification (own evidence, not reused):
  - `mvn -B -ntp -f core/pom.xml test -Dtest=FileLoggingIntegrationTest`
    → BUILD SUCCESS, Tests run: 18, Failures: 0, Errors: 0.
  - `mvn -B -ntp -f core/pom.xml test -Dtest=TerminalTest`
    → BUILD SUCCESS, Tests run: 12, Failures: 0, Errors: 0.
  - No surefire/NoClassDefFoundError flakes observed; no retry needed.

## Findings by review check

1. **`isRunDirectoryName` logic — correct.**
   `FileLoggingController.java:188-203` parameterizes the folder name;
   `isActiveRunDirectoryName` (`:179-186`) ORs `current-run` and legacy `<run>`.
   Exact match accepted for both; `-N` suffix requires all digits, rejects
   leading zeros when length > 1 (`isActiveRunCollisionIndex` `:205-219`),
   `Integer.parseInt >= 2`, `NumberFormatException` → false. Verified by trace:
   `current-run`, `current-run-2`, `<run>`, `<run>-3` → true;
   `current-run-1`, `current-run-01`, `current-run-`, `<run>-01`,
   `<run>-x`, archive names `yyyy.MM.dd-NN` / `!yyyy.MM.dd-NN` → false.
   No regex/parsing bug; overflow-safe via the try/catch.

2. **Legacy recovery path — works.** `startWithResult` (`:105`) calls
   `recoverInterruptedRuns` (`:153-177`) before `fetchUniquePath`, which
   iterates base-dir entries, gates on `Files.isDirectory` +
   `isActiveRunDirectoryName`, computes start date via
   `fetchInterruptedRunStartDate`, and `Files.move`s to
   `fetchUniqueArchivedPath(..., interrupted=true)` → `!yyyy.MM.dd-NN`.
   New tests `testLegacyRunFolderIsRecoveredAsInterrupted` (test file `:205`)
   and `testLegacyNumberedRunFolderIsRecoveredAsInterrupted` (`:235`) prove
   both `<run>` and `<run>-3` are moved to `!<date>-01` with contents
   preserved, and the new run dir is `current-run`.

3. **Finished-run renames unchanged.** `renameRunDirectoryForFinish`
   (`:415-432`) still gates on `isActiveRunDirectoryName` (now also true for
   legacy names — harmless, `runDirectory` is only ever created under
   `RUN_FOLDER_NAME`) and archives via `fetchUniqueArchivedPath(...,
   interrupted=false)` → `yyyy.MM.dd-NN` with `formatRunIndex` zero-padding
   (`:338-345`). Index space shared between normal and `!` archives —
   covered by `testArchivedRunIndexesAreSharedWithAbnormalRuns` (`:260`) and
   `testArchivedRunIndexesIncrementWithinOneDay` (`:281`). Collision probing
   `fetchUniquePath` (`:347-360`) yields `current-run-2`, `-3`, …; covered by
   `testActiveRunFolderCollisionUsesNumberedFallback` (`:309`).

4. **Style conformance.** Constants UPPER_SNAKE, params one-per-line with
   `) {` on its own line, `//` section comments, `ProcessingResult<T>`
   discipline untouched, English sentence comments with periods. The new
   explanatory comment at `:182-183` matches house style. Test file keeps the
   try/catch + `fail(e)` pattern.

5. **Tests/docs.** `FileLoggingIntegrationTest` 18/18 green incl. the two new
   legacy tests; `TerminalTest` updated at `:299` (`current-run`) and 12/12
   green. `expl/environment/file-logging.env.example` rewritten to
   `current-run`/`current-run-N`, Windows note dropped per spec, archive
   scheme documented. `expl/README.md:124` and
   `docker/java-21/core-env/debugging.env.example:26` updated.
   `PerformanceMonitorTest` confirmed to contain no literal `<run>` ref —
   no change needed (verified by grep). Remaining `<run>` mentions in root
   `README.md:77,134` and `CHANGELOG.md:164` are C8 docs scope per PLAN.md —
   not a C1 gap.

## Non-blocking observations

- `testLegacyNumberedRunFolderIsRecoveredAsInterrupted` (`:245`) discards the
  `startWithResult()` result without asserting success — mirrors the
  pre-existing `testInterruptedNumberedRunFolderIsRecovered` pattern; cosmetic.
- `isActiveRunDirectoryName` accepting legacy names in
  `renameRunDirectoryForFinish` is broader than strictly needed but cannot
  misfire (active dir is always `current-run*`).

## Follow-up

No further review pass required for C1. C8 must still cover root
`README.md`/`CHANGELOG.md` `<run>` mentions and all `docs/1.5.0/**` files.
