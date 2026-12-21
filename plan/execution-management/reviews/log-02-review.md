# LOG-02 review — Two-level log tree in FileLoggingController

- Step: LOG-02 (implementation, sections/10-log-session-restructure.md §3.1–§3.4)
- Review round: 1
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/tools/debugging/FileLoggingControllerModule.java` (full read, 476 lines)
- `core/src/main/java/io/github/dp3510/core/modules/FileLoggingModule.java` (full read)
- `core/src/main/java/io/github/dp3510/core/builders/env/modules/FileLoggingModuleBuilder.java` (full read)
- `core/src/main/java/io/github/dp3510/core/tools/debugging/LogSessionDirectoryNaming.java` (helpers consumed)
- `core/src/test/java/io/github/dp3510/core/tools/debugging/FileLoggingIntegrationTest.java` (full read, 796 lines)
- `core/src/test/java/io/github/dp3510/core/tools/debugging/FileLoggingRebuildIntegrationTest.java` (full read)
- Call-site audit: all 22 `new FileLoggingModule(` occurrences repo-wide (11 test files + builder + ModuleManagerModule default); full-ctor call sites verified to pass 14 args with `"tasks"/custom-name` then boolean in the correct last-two positions; `TerminalModuleTest`, `PerformanceMonitorModuleTest`, `TerminalSessionCapture*Test`, `FileLogSinkModuleTest`, `LogAuditTargetResolverModuleTest` all use `getRunDirectory()` for session-file lookups.
- `BuildModulesCommand.restartFileLoggingIfNeeded` (lines 46–79): confirmed `hasSameLifecycleSettings` gate drives in-place `updateModule` vs stop/restart — new fields correctly force a restart when changed.
- `git status`/`git log`: no commits by implementer; HEAD still `295d4cd`; working tree carries the whole initiative's uncommitted state (expected — publication is PUB-01's job).
- Reviewer-run builds:
  - `mvn -B -ntp -f core/pom.xml clean verify` → Tests run: 902, Failures: 1, Errors: 0 — sole failure `LifecycleControllerModuleTest.testConcurrentTransitionsHaveExactlyOneWinner` (the documented sibling EXE-09 known flake; passes standalone).
  - `mvn -B -ntp -f core/pom.xml test -Dtest='LifecycleControllerModuleTest'` → 8/8 green (flake confirmed non-LOG-02).
  - `mvn -B -ntp -f core/pom.xml test -Dtest='FileLoggingIntegrationTest,FileLoggingRebuildIntegrationTest,FileLogSinkModuleTest,LogSessionDirectoryNamingTest,LogAuditTargetResolverModuleTest,ModulesDefaultsTest,TerminalModuleTest,TerminalSessionCaptureControllerModuleTest,TerminalSessionCaptureDeadlockTest'` → 87/87 green.

## Acceptance criteria check

1. **Two-level tree** — `start()` (lines 102–122): base mkdir → `recoverInterruptedRuns` → app-session dir via `formatAppSessionDirectoryName(fetchAppName(), ZonedDateTime.now())` + `fetchUniquePath` (`-2` suffix) → level-2 `current-run[-N]` via `fetchUniquePath(appSessionDirectory, ACTIVE_RUN_FOLDER_NAME)` → `createTasksDirectory(runDirectory)`. `FileLogSinkModule`/`TerminalSessionCaptureControllerModule` still receive only the level-2 dir — APIs untouched per §3.5. ✓
2. **APP_NAME null-safe** — `fetchAppName()` (335–346) reads `ModuleManager.getMainModule().APP_NAME`, null/module-absent/exception → null → `sanitizeAppSessionSlug` → `"app"`; `"not-set"` → `"app"`. ✓
3. **Recovery two levels deep** — `recoverInterruptedRuns` (166–191) iterates base children, keeps `isDirectory` + `isAppSessionDirectoryName` (exclusion semantics), delegates to `recoverInterruptedRunsInAppSession` (193–217) which scans for `isActiveRunDirectoryName` children and `Files.move`s them to `fetchUniqueArchivedPath(appSessionDirectory, startDate, true)` → `!yyyy.MM.dd-NN` inside the SAME app-session. Flat `current-run`/`<run>`/`yyyy.MM.dd-NN` directly under base fail `isAppSessionDirectoryName` and are skipped — spec §3.2 explicitly sanctions this ("Old flat-layout runs are NOT recovered — backward compatibility is explicitly not required"). Empty app-session dirs left in place per spec. ✓
4. **Rename scoped per app-session** — `renameRunDirectoryForFinish` (425–442) unchanged; `runDirectory.getParent()` is now the app-session dir so `fetchUniqueArchivedPath`/`fetchNextRunIndex` scan only level-2 siblings → each app-session's date-session index restarts at `-01`. Spec-correct (§2: "NN computed by scanning date-session siblings INSIDE the run-app-session dir"); sequential runs producing distinct app-session dirs each with `-01` is the intended outcome, asserted by `testSequentialRunsProduceDistinctAppSessionDirectories`. ✓
5. **New config fields** — `FILE_LOGGING_TASKS_DIRECTORY_NAME` (default `"tasks"`) + `FILE_LOGGING_TASK_LOGS_ENABLED` (default `true`) appended as the LAST two params of the full ctor (lines 64–65), defaults in no-arg ctor (38–39), both included in `hasSameLifecycleSettings` (98–99) so a rebuild changing them forces a logging restart (they alter on-disk layout). `hasSameSettings` inherits via lifecycle. ✓
6. **Env parsing** — builder parses both vars via `environment.parseBoolean/parseString` with correct defaults (93–94), both results gated in the success chain (109–110), passed to ctor in matching order (139–140). `validateInputArgs` rejects null/empty/separator/`.`/`..` tasks dir names via `isValidFileName` (63–66). ✓
7. **tasks/ dir** — `createTasksDirectory` (352–370): eager inside level-2 run dir, skipped with INFO log when `FILE_LOGGING_TASK_LOGS_ENABLED=false`, null/empty name falls back to `"tasks"`, failure → WARNING and never fails file logging; moves with the rename (asserted by test). ✓
8. **Tests** — `FileLoggingIntegrationTest` rewritten: two-level structure + `app-<ts>` slug pattern, sanitized APP_NAME (`"My Cool App!"`→`my-cool-app-`), `-2` app-session collision (pre-creates candidate window), interrupted `current-run`/`current-run-2`/`<run>`/`<run>-3` recovery inside app-session dirs asserting `!date-NN` lands in the same dir, flat-layout explicitly asserted NOT recovered, per-app-session index sharing with `!`-runs, sequential-runs distinct app-session dirs, tasks dir created/moved/custom-name/disabled, 3 builder env tests (parse/defaults/invalid name). `ModulesDefaultsTest` asserts new defaults. `TerminalModuleTest` uses `getRunDirectory()`. Rebuild tests still green. ✓
9. **Style** — plain `new`, `ProcessingResult` returns, try/catch discipline, section comments, 4-space, no new idioms; `throws IOException` on private helpers is pre-existing file convention (verified vs HEAD `FileLoggingController.java`). `ProcessingResult.success(...)` constructed-and-unused for logging matches the documented idiom. ✓
10. **Build** — `clean verify` reproduced: 902 tests, sole failure = known sibling flake (passes standalone 8/8). All LOG-02-touching suites 87/87 green. ✓

## Findings

No blocking findings.

## Non-blocking observations

1. `FILE_LOGGING_TASKS_DIRECTORY_NAME` is not cross-validated against log file names — a value like `"core.log"` passes `isValidFileName` and would create a directory colliding with the all-in-one file. Spec §3.4 only requires dir-name validation; LOG-04 (task writers) may want to revisit. Not a LOG-02 acceptance violation.
2. `FILE_LOGGING_TASK_LOGS_ENABLED` currently gates only `tasks/` dir creation; per-task writer gating is LOG-05's scope per plan §11 — implementer's interpretation is consistent with the step decomposition.
3. Known flake: `LifecycleControllerModuleTest.testConcurrentTransitionsHaveExactlyOneWinner` failed once in the reviewer's `clean verify` (902 run) but passes standalone — the same sibling turbulence documented in PERF-04b/PERF-10/EXE reviews; unrelated to LOG-02.
4. Flat-layout pre-change runs are orphaned forever (never recovered, never cleaned). Explicitly spec-sanctioned (§3.2, STATUS item 24 no-BC); LOG-03 must document this in known-issues per its touches.
5. `expl/environment/file-logging.env.example` and docs do not yet mention the two new env vars — owned by LOG-03/DOC steps, not LOG-02.
6. Deviations accepted: (a) level-2 `current-run-N` collision fallback in `fetchUniquePath` is now externally unreachable (fresh app-session dir per run) — kept as defensive code with an explanatory test comment; acceptable. (b) Old flat `current-run-N` collision test removed — superseded by the app-session `-2` collision test; coverage of the `-N` mechanism preserved.

## Re-review required?

No — APPROVED as-is.
