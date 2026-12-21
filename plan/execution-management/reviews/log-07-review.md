# LOG-07 review — task-logging docs with examples

- Step: LOG-07 (docs) — task-logging docs with examples
- Stage: docs; review round 1; date 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

Artifacts (all read in full):

- `docs/2.0.0/components/TaskLogging.md` (NEW, 248 lines) — directory layout, gating, formats,
  slug/`#seq` rules, marker grammar table, engine emission behavior, lifecycle/durability,
  full controller API table, `TaskLogTaskContext` fields, audit interplay, annotated tree +
  sample `.log`/`.perf.log` lines including `#2` rerun and `abandoned`/`UNFINISHED` cases.
- `docs/2.0.0/components/FileLogging.md` — "Per-task logs directory" section (lines 183–196)
  rewritten to name `<slug>.log` + `<slug>.perf.log` and link TaskLogging.md; module-structure
  list gained `TaskLogSessionControllerModule` (lines 358–359); tree diagram line 81 shows
  `tasks/`; audit section (lines 198–221) untouched and consistent.
- `docs/2.0.0/usage/logging-and-diagnostics.md` — new "### Per-task logs" subsection
  (lines 47–56) under File logging.
- `docs/2.0.0/components/README.md` line 21 — TaskLogging index row added in correct table
  position/format.

Source cross-checks (all verified directly, not reused):

- `tools/debugging/TaskLogSessionControllerModule.java` (full 840-line read):
  - Marker grammar `buildTaskRunMarker` (lines 720–734) produces exactly
    `[task-run <taskId> #<seq> <event> <ISO-8601>[ status=<STATUS>]]` via
    `DateTimeFormatter.ISO_OFFSET_DATE_TIME`; `started` passes null suffix,
    `finished` passes `status=<STATUS.name()>`, `abandoned` passes `status=UNFINISHED` —
    all three written at `LogStatus.INFO`. Docs table matches literally.
  - Header `buildLogLine` (lines 739–754) is byte-identical in format to
    `ProcessingResult.logBuilder` (`ProcessingResult.java:232-238`):
    `[%s] [%s]\t%s\t%s`, same colored prefixes/padding (`[INFO]     ` etc.),
    `ZonedDateTime.now().minusHours(toggleHours)` honoring
    `DebuggingModule.TOGGLE_TIME_HOURS` (env `DEBUGGING_MODULE_TOGGLE_TIME_HOURS`,
    `DebuggingModuleBuilder.java:27`), ANSI stripped via `FileLogSinkModule.ANSI_COLOR_PATTERN`.
    Sample lines in the docs reproduce this format exactly.
  - Gating `isWritableLocked` (486–494): `active && tasksDirectory != null &&
    FILE_LOGGING_ENABLED && FILE_LOGGING_TASK_LOGS_ENABLED` — matches docs' three-part gate.
    Defaults verified: `FILE_LOGGING_TASK_LOGS_ENABLED=true`,
    `FILE_LOGGING_TASKS_DIRECTORY_NAME="tasks"` (`FileLoggingModule.java:38-39`,
    `FileLoggingModuleBuilder.java:93-94`).
  - `FLUSH_EVERY_LINES=10` global `unflushedWrites` counter across the registry (34, 547–549);
    immediate flush for ERROR/EXCEPTION/SECURITY (648–660); `taskFinished` flushes both file
    kinds and keeps writers (399–411, 586–592); `stop()` → `markUnfinishedRunsLocked` writes
    `abandoned`/`UNFINISHED` then closes all (183–212, 662–690); `taskClosed` writes abandoned
    marker + close + `writers.remove(slug)` while `runs` map keeps `seq` (432–482) — docs'
    "#seq counter survives" claim is accurate.
  - Writers `CREATE`+`APPEND` UTF-8, lazy per file kind (559–584); `MAX_OPEN_TASK_WRITERS=256`
    cap returns null → record not written (506–507); failures deferred via
    `reportFailure`/`emitDeferredFailure` → `LogOutputModule.printStreamFailure` →
    `System.err.println` on a dedicated daemon reporter thread (785–813,
    `LogOutputModule.java:88-157`) — "reported once on standard error after the lock is
    released" is accurate.
  - API signatures match the docs table exactly, including the `LogStatus` enum parameter
    (plan OQ-11.3 lean) and the `(taskSlug, message)` INFO-defaulting overloads (312–317,
    363–368). Slug resolution prefers `taskSlug`, falls back to `taskId`, then
    `LogSessionDirectoryNaming.sanitizeSlug(..., "task")` (693–704).
- `execution/ExecutionTaskLogSupport.java` (full 356-line read) +
  `execution/ExecutionManagerModule.java` call sites:
  - `emitTaskStarted` at build loop line 378 — same point the nested task progress session is
    created (taskProgress built lines ~355–364); writes `taskStarted` marker +
    `event=task-started` perf record together.
  - `emitTaskFinished` exactly-once via `taskRun.tryClaimObservabilityFinishedEmission()`
    (line 104, `TaskRun.java:91`); stragglers closed with `outcome=null` → INTERRUPTED at
    `ExecutionManagerModule.java:1332`; TERMINATED→INTERRUPTED default mapping (320–326).
  - Level mapping `toRecordLevel` (328–338): COMPLETED→INFO, FAILED→ERROR,
    CANCELLED/INTERRUPTED→WARNING — docs match.
  - `buildTaskFinishMessage` (340–355) produces literally
    `Task run [<id>] finished with outcome [<X>] after [<ms>] ms; items processed [<n>].`
    with optional `; error [<msg>]` — docs quote it verbatim.
  - Perf records `event=task-started`/`event=task-finished` with fields in order
    `taskRunId workloadRunId workloadId taskId` + `outcome durationNanos itemsProcessed` —
    docs' sample lines match field-for-field; `durationNanos=321000000` ↔ `after [321] ms`
    is internally consistent.
- `tools/debugging/FileLoggingControllerModule.java`: `createTasksDirectory` (368–390) eager +
  gated, best-effort; `startTaskLogSessionController` best-effort after sink setup (397–411);
  `stopInternal` order capture.stop → taskLogController.stop → clearFileSink/close →
  `renameRunDirectoryForFinish` (441–475) — docs' "closed before the date-session folder is
  renamed" is accurate.
- `tools/debugging/LogSessionDirectoryNaming.sanitizeSlug` (166–203): lowercase ASCII,
  non-`[a-z0-9._]` chars act as collapsing separators, edges trimmed, fallbacks `"not-set"`/
  empty → caller fallback `"task"`. Docs' `[a-z0-9._-]` output charset and `Fetch Klines!` →
  `fetch-klines` example verified.
- `TaskLogTaskContext` (44 lines): fields `taskId, taskSlug, workloadId, seq(int),
  startedAtNanos, progress(LxProgressSessionInt)` — docs list all six accurately.
- `TaskLogFinishStatus`: COMPLETED/FAILED/CANCELLED/INTERRUPTED; no UNFINISHED — docs correct.

Links/anchors verified to resolve: `FileLogging.md#per-task-logs-directory` (heading at
FileLogging.md:183), `../arguments/README.md`, `../arguments/file-logging/` (both env-var
pages exist), `../usage/logging-and-diagnostics.md`, `TerminalProgress.md` — all present.

Consistency with LOG-03/AUD-03: two-level tree, `current-run`→`yyyy.MM.dd-NN`/`!` lifecycle,
flat-layout non-recovery wording, and audit recursion claims (`tasks/` included, relative
paths, `terminal-session.log` excluded) are consistent across FileLogging.md,
logging-and-diagnostics.md, and TaskLogging.md.

Scope/git: HEAD `295d4cd`, no commits (pipeline-wide uncommitted tree). LOG-07 deliverables
are confined to `docs/2.0.0/**` + `STATUS.md`; all other dirty paths belong to earlier
approved steps. Placement deviation (`components/TaskLogging.md` instead of
`docs/2.0.0/execution/`) is acceptable — the plan's touches line explicitly allowed "or
execution-docs location per EXE planner", `docs/2.0.0/execution/` does not exist yet
(DOC-04/EXE-14 owns it), and components/ is where FileLogging.md/LogOutput.md live.

## Findings

Blocking: none.

Non-blocking observations:

1. `TaskLogSessionControllerModule.setModule(FileLoggingModule)` is a public method absent
   from the API table. It is a module-wiring setter (same pattern as other `*Module` classes)
   and arguably out of scope for a consumer-facing table — noted for completeness only.
2. The `#2` rerun sample reuses `taskRunId=wrun-7-task-0`; a genuine second run in the same
   session would carry a different run/task-run id. Harmless illustration — the `#seq`
   pairing is what the sample teaches.
3. Docs describe the slug input charset as `[a-z0-9._-]`; technically `-` is a separator
   (not a word char) in `isAppSessionSlugWordChar`, but separator collapsing makes the
   observable output charset identical — wording is accurate for readers.

## Verification commands run

Docs-only step — no build required (implementer ran none; acceptance is doc accuracy).
Reviewer evidence is source reads/greps listed above; no commands with side effects.

## Follow-up

No further review pass required. LOG-07 unblocks DOC-06 (logging/ tree + per-task logs +
audit pair cross-links).
