# LOG-05 review — FileLoggingController lifecycle wiring for task logging

- Step: LOG-05 (implementation)
- Review round: 1
- Date: 2026-12-15
- Reviewer evidence: own inspection + own `mvn -B -ntp -f core/pom.xml clean verify` run

## Verdict: APPROVED

## Evidence inspected

- `plan/execution-management/sections/11-task-logging.md` §3–§4 and the LOG-05 step block (acceptance criteria).
- `plan/execution-management/STATUS.md` LOG-05 row + implementer notes (line ~354) and LOG-04 review verdict for the consumed API.
- `core/src/main/java/io/github/dp3510/core/tools/debugging/FileLoggingControllerModule.java` (full file, 536 lines).
- `core/src/main/java/io/github/dp3510/core/tools/debugging/TaskLogSessionControllerModule.java` (full file, 840 lines — consumed API surface: `start(Path)`, `stop()`, `isActive()`, `setModule`, gating).
- `core/src/main/java/io/github/dp3510/core/modules/FileLoggingModule.java` (ctor param order verified against new test call sites).
- `core/src/test/java/io/github/dp3510/core/tools/debugging/FileLoggingIntegrationTest.java` (890 lines, 28 `@Test` methods; new tests at lines 488–580).
- `git status`/`git log`: HEAD `295d4cd`, no commits; working tree carries the whole initiative's uncommitted wave (siblings FND/AUD/EXE/PERF in flight) — LOG-05-attributable files match the claimed scope.

## Verification against the assignment

1. **Scope / no commits** — HEAD unchanged (`295d4cd`). LOG-05 delta lives in `FileLoggingControllerModule.java` + `FileLoggingIntegrationTest.java` (+2 tests → 28 total) + STATUS.md, exactly as claimed. Other dirty files belong to sibling steps (AUD-02 etc.).
2. **Start ordering** — `createTasksDirectory(runDirectory)` runs at line 132 (after `runDirectory` creation at 130, before `fileLogSink`/`running=true` at 134–137); `startTaskLogSessionController(tasksDirectory)` at line 144 sits after `running=true`/`ACTIVE_CONTROLLER`/`ensureShutdownHook` and before the terminal-capture block (148–154). Tasks dir therefore exists before `taskLogSessionController.start()`. Placement after `running=true` is justified: the task controller's write gating (`isWritableLocked`) also requires the file-logging session to be conceptually live, and the wrapper is fully exception-isolated — `!success` → ERROR "file logging continues without task logs", thrown exception → WARNING, null path/controller → silent. Task-logging failure can never fail `start()`.
3. **Stop ordering (§4 exact)** — `stopInternal()` (441–475): `terminalSessionCaptureController.stop()` (449–455, nulled) → `taskLogSessionController.stop()` (462–466) → `clearFileSink`/`fileLogSink.close()`/`fileLogSink=null` (468–472) → `renameRunDirectoryForFinish()` (474). Task writers are flushed+closed while `current-run` still exists — matches §4 verbatim. `!success` → ERROR + continue.
4. **Instance not nulled** — `taskLogSessionController` is never assigned `null` in `stopInternal`/`closePartiallyStartedResources`; `getTaskLogSessionController()` (line 52) stays stable. Restart reuse is safe: `TaskLogSessionControllerModule.stop()` resets `active`/`tasksDirectory`/`writers`/`runs`, so a second `start()` re-activates cleanly (verified by reading `start()` lines 136–178).
5. **Disabled path** — `FILE_LOGGING_TASK_LOGS_ENABLED=false` → `createTasksDirectory` logs the spec'd one-line INFO and returns null → `startTaskLogSessionController` returns silently (no second log). Controller self-gates too (`start()` lines 143–146, `isWritableLocked` lines 486–494). No `tasks/` writes when disabled — writers are lazy and `active` stays false.
6. **closePartiallyStartedResources parity** — lines 496–530: capture stop → task-controller stop → sink clear/close, each in its own try/catch-ignored block, before `ACTIVE_CONTROLLER=null`/`running=false`. Same relative order as `stopInternal` (no rename on the failure path — correct, recovery owns that).
7. **Tests real** — `testTaskLogSessionControllerWritesTaskFilesThroughLifecycle` (489–536): start → `isActive()` true → `taskStarted`/`recordTaskLog`/`recordTaskPerformance`/`taskFinished(COMPLETED)` → `stop()` → asserts renamed `yyyy.MM.dd-01` dir contains `tasks/task-alpha.log` with `[task-run task-alpha #1 started`/`finished` markers, `status=COMPLETED`, record text, ANSI-stripped (`\u001B[` absent), plus `task-alpha.perf.log` content; post-stop `isActive()` false and `recordTaskLog` → `getData()` false. `testDisabledTaskLogsLeaveTaskControllerInactiveAndCallsNoOp` (539–580): disabled module → controller running, task controller inactive, all five task API calls → false, no `tasks/` or stray files after stop. Both are genuine lifecycle assertions, not mocks.
8. **Style + build** — code follows DP-3510 conventions (`ProcessingResult` returns, try/catch, comment sections, message strings with values in brackets, English sentences ending with periods). Reviewer ran `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS, Tests run: 922, Failures: 0, Errors: 0, Skipped: 0** (~36 s) — claim reproduced exactly, no flake this run.

## Findings

### Blocking

None.

### Non-blocking observations

1. `startTaskLogSessionController` returns `void` rather than `ProcessingResult<Boolean>` — acceptable for a fire-and-forget best-effort lifecycle hook called once from `start()`; it reports via `ProcessingResult` constructions per convention. Consistent with the existing `closePartiallyStartedResources` void precedent.
2. When `TaskLogSessionControllerModule.start()` returns `success(false)` after already logging its own WARNING ("Cannot prepare the task logs directory"), the wrapper adds a second ERROR line — cosmetic double-reporting only; both are accurate.
3. `taskLogSessionController` field is non-volatile like its siblings (`fileLogSink`, `terminalSessionCaptureController`); all lifecycle mutation happens under `LIFECYCLE_LOCK`, and the controller's own `active` flag is volatile. Same exposure posture as the approved LOG-04 surface — no new risk introduced by LOG-05.
4. Disabled-flag INFO is emitted by `createTasksDirectory` (LOG-02-owned), so the controller-level skip is intentionally silent — matches §4 "record a one-line INFO" exactly once.

## Re-review required?

No. Step is approved as implemented.
