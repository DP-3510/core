# Section 11 — Per-task log files and per-task performance-consumption files

Scope owner: planner for observability/logging sections (10–14). Builds on Section 10's tree
(`tasks/` inside the date-session dir) and consumes execution events emitted by the execution
engine (sections 04–06, another planner — concrete coupling: `depends_on: [EXE-11, EXE-12]`)
and perf data from the perf-module (sections 07–09, another planner — `depends_on: [PERF-10]`).

## 1. Requirements (confirmed)

- Per-task log files under `tasks/` inside the session dir.
- A per-task **performance-consumption** file (the task's own perf record).
- Per-task progress bars for every task (handled via the existing nested progress API —
  Section 11.5 specifies the contract; implementation lives in the execution engine).
- Applies to ALL sessions structurally, but task files only appear when the execution engine
  runs tasks — plain apps simply never create `tasks/` entries.

## 2. Current state (evidence)

- `LogOutput` has exactly TWO sink slots: `SINK` (console) and `FILE_SINK`
  (`tools/debugging/LogOutput.java:40-41`), both written under one static `OUTPUT_LOCK`
  (`:24`, `:173-187`). `setFileSink`/`clearFileSink` (`:60-71`). There is **no named-sink or
  composite-sink API** — a second file sink cannot be registered without replacing `FILE_SINK`.
- `FileLogSink` (`tools/debugging/FileLogSink.java`) is bound to ONE `runDirectory` +
  `FileLoggingConfigurations` and routes by `LogStatus`/mode. It cannot express per-task files.
- `ProcessingResult` construction is the ONLY way log lines reach sinks today; it is
  thread-agnostic/global — there is **no task/thread context**, so `ProcessingResult`s cannot be
  auto-routed to per-task files. Per-task records must use an explicit channel (see §3).
- Precedent for "extra records into the session transcript":
  `FileLoggingController.recordTerminalSessionEntry` (`FileLoggingController.java:62-77`) →
  `TerminalSessionCaptureController.recordSessionEntry` (`:365-403`) — best-effort, no-op when
  inactive, computes under `CAPTURE_LOCK` and constructs `ProcessingResult` AFTER release
  (T-0002 rule). `PerformanceMonitor.writeSessionFileEntry` (`tools/performance/
  PerformanceMonitor.java:211-227`) is the consumer.
- `FileLogSink` write discipline to mirror: ANSI strip (`ANSI_COLOR_PATTERN`, public,
  `FileLogSink.java:21`), per-file try/catch, flush every `FLUSH_EVERY_LINES = 10` lines,
  immediate flush for ERROR/EXCEPTION/SECURITY (`:22`, `:103-105`, `:126-138`), deferred failure
  reporting via `LogOutput.printStreamFailure` after releasing the monitor (`:218-247`).
- Progress API: `LxTerminalProgressControllerInt.startStepProgress(name, totalSteps, description,
  parentProgress)` + implicit nesting under innermost live session
  (`interfaces/LxTerminalProgressControllerInt.java`, `tools/progress/TerminalProgressController.java`);
  `fetchActiveStates()` for stack inspection. Per-task bars need NO new machinery — the engine
  passes the task's parent `LxTerminalProgressInt` handle explicitly (recommended over implicit
  start-order nesting).
- Quiet factories `ProcessingResult.successWithoutOutput`/`errorWithoutOutput` exist for
  high-frequency paths (bulk per-item results must not emit log records).

## 3. Design — `TaskLogSessionController` (new class)

New class `tools/debugging/TaskLogSessionController` (post-rename: module naming per OQ-10.4),
owned by `FileLoggingController` (constructed in `startWithResult` after `tasks/` dir creation,
stopped in `stopInternal` — see §4). It is a **separate writer registry**, NOT a `LogOutput.Sink`
— task records are produced by explicit API calls, never by the global `ProcessingResult`→sink
pipeline, so the single `FILE_SINK` slot is irrelevant. (A composite/named-sink extension of
`LogOutput` was considered and rejected: it would route GLOBAL log lines into task files, which
is wrong — task files must contain only task-scoped records.)

### 3.1 Files per task

Inside `<date-session>/tasks/`:

| File | Content | Format |
|---|---|---|
| `<task-slug>.log` | Task-scoped log records: lifecycle markers, stage/step markers, mirrored warnings/errors the engine chooses to attribute to the task | SAME line format as `ProcessingResult`: `[yyyy-MM-dd] [HH:mm:ss.SSS]\t[LEVEL]\t<message>` — keeps `LogLineParser`/`LogFileReader` audit compatibility (Section 12) |
| `<task-slug>.perf.log` | Task performance consumption: phase timings, item counts, throughput, memory/GC snapshots supplied by the perf-module | SAME header format (LEVEL=INFO normally; WARNING/ERROR for anomalies) so audit parses it uniformly |

`task-slug`: supplied by the execution engine, sanitized to `[a-z0-9._-]` (same sanitizer as
app-session slugs, lowercase, collapse, trim, fallback `task`). Collisions (two different task
ids sanitizing to the same slug, or the same task id running twice in one session): writers are
keyed by slug and APPEND; every task execution brackets its records with marker lines
`[task-run <taskId> #<seq> started <ISO-8601>]` / `[task-run <taskId> #<seq> finished <ISO-8601> status=<COMPLETED|FAILED|CANCELLED|INTERRUPTED>]`
so repeated runs stay distinguishable without file proliferation. `#<seq>` = per-slug run
counter owned by the controller.

### 3.2 Public API (contract for the execution engine — EXE-* planners)

```java
// obtained via ModuleManager.getFileLoggingController().getTaskLogSessionController()
// (or a typed-module getter — final wiring decided with module-orientation planner)
ProcessingResult<Boolean> taskStarted(TaskLogTaskContext context);   // creates/opens writers, writes start marker
ProcessingResult<Boolean> recordTaskLog(String taskSlug, String level, String message);   // append one record
ProcessingResult<Boolean> recordTaskPerformance(String taskSlug, String message);          // append one perf record
ProcessingResult<Boolean> taskFinished(TaskLogTaskContext context, TaskLogFinishStatus status); // end marker, flush, keep writers open for reuse
ProcessingResult<Boolean> taskClosed(String taskSlug);                // flush+close writers (optional early close)
```

- All methods best-effort: when file logging is disabled / capture-style inactive / slug invalid
  → `ProcessingResult.success(INFO, "...not active...", false)`, never throw.
- `TaskLogTaskContext` (small value object): `taskId`, `taskSlug`, `workloadId`, `seq`,
  `startedAtNanos`, optional parent `LxTerminalProgressInt` handle — the engine fills it; the
  controller stores it for marker lines. Exact fields finalized with the EXE-01/EXE-11 contracts
  (open question OQ-11.2).
- Internal writer registry: `Map<String, TaskLogWriters>` where `TaskLogWriters` holds up to two
  `BufferedWriter`s (`.log`, `.perf.log`) created lazily on first write for that file kind.
  Writers are opened with `CREATE`+`APPEND`, UTF-8 — same as `FileLogSink.fetchWriter`.
- Write discipline mirrors `FileLogSink`: synchronized monitor per controller (single
  `TASK_LOG_LOCK`), strip ANSI via `FileLogSink.ANSI_COLOR_PATTERN`, per-file try/catch,
  `unflushedWrites` counter → flush every 10 lines, immediate flush when `level` ∈
  {ERROR, EXCEPTION, SECURITY} (perf records: caller passes effective level; default INFO).
- Failure reporting: deferred via `LogOutput.printStreamFailure` AFTER releasing the lock —
  NEVER construct `ProcessingResult` inside `TASK_LOG_LOCK` (T-0002 rule; the write path may be
  reached while callers hold `OUTPUT_LOCK`/`CAPTURE_LOCK`-adjacent locks).
- Timestamp/level header is formatted by the controller itself (same pattern
  `yyyy-MM-dd`/`HH:mm:ss.SSS` + `TOGGLE_TIME_HOURS` offset as `ProcessingResult.logBuilder`) —
  callers pass plain message text; the controller does NOT accept pre-formatted lines (keeps
  format consistent for audit).

### 3.3 Relation to `LogOutput` sinks — explicit decision

Per-task files are fed ONLY through `TaskLogSessionController`'s explicit API. Rationale:

1. `FILE_SINK` slot is singular; a composite sink would route ALL global lines into task files —
   wrong semantics (task files = task-scoped records only).
2. Global `ProcessingResult`s emitted by task code still land in the shared per-type/all-in-one
   files and `terminal-session.log` exactly as today — no duplication, no loss.
3. If the engine wants a task's `ProcessingResult` output mirrored into `<task>.log`, it calls
   `recordTaskLog` explicitly at the point it has the result — the engine owns attribution,
   which only it can know (a `ProcessingResult` carries no task context).

## 4. Lifecycle & shutdown ordering

- `FileLoggingController.startWithResult()`: after `files.createDirectories(runDirectory)`,
  create `tasks/` dir (name from `FILE_LOGGING_TASKS_DIRECTORY_NAME`; skip entirely when
  `FILE_LOGGING_TASK_LOGS_ENABLED=false` — record a one-line INFO) then construct +
  `taskLogSessionController.start(runDirectory, tasksDir)`.
- `FileLoggingController.stopInternal()` order (extends Section 10 §3.1):
  `capture.stop()` → **`taskLogSessionController.stop()`** (flush+close ALL open task writers,
  write session-end summary? — no, per-task `taskFinished` markers are the engine's job; stop()
  only closes writers for tasks never finished, marking them `[task-run ... abandoned
  status=UNFINISHED]` in each open `.log`) → `clearFileSink`/`fileLogSink.close()` →
  `renameRunDirectoryForFinish()`.
- `closePartiallyStartedResources()` mirrors the same order.
- Crash path: unclosed writers lose only unflushed tail lines (≤10-line flush discipline) —
  same durability contract as `FileLogSink`.
- `recordTaskLog`-family calls arriving AFTER stop → success/false no-op (same contract as
  `recordTerminalSessionEntry`).

## 5. Per-task progress bars (contract, engine-implemented)

The framework does NOT own progress bars; it specifies the wiring the execution engine
(EXE-11/EXE-12, sections 05–06) must implement:

1. When a workload/session starts, engine starts ONE parent progress via
   `startStepProgress(workloadName, totalTasks, description)` (or PERCENT for item-driven
   workloads) and keeps the `LxTerminalProgressInt` handle.
2. For EVERY task: `startStepProgress("task:" + taskSlug, taskTotalSteps, taskDescription,
   parentProgress)` — EXPLICIT parent (not implicit nesting) so bars render deterministically
   regardless of which thread starts them. Subtasks nest the same way under the task handle.
3. Task context stores the task's `LxTerminalProgressInt`; `complete()`/`completeFailed()`/
   `completeInterrupted()` exactly once on task end — mirrors `TerminalProgressRunner`
   semantics (`tools/progress/TerminalProgressRunner.java:129-156`).
4. Per-item/candle loops inside a task use `advanceStep()`/`advanceSkippedSteps()` or a nested
   child session — NEVER `LogStatus.MESSAGE` per item (Section 13 convention).
5. Task-log marker lines and progress completion are independent channels: a task can finish
   FAILED with its bar `completeFailed()` and its `.log` still finalized normally.

## 6. Steps

### Step LOG-04 — `TaskLogSessionController` writer registry and API
- id: LOG-04
- stage: implementation
- title: Per-task log + perf file writers under `tasks/`
- goal: New controller class providing `taskStarted`/`recordTaskLog`/`recordTaskPerformance`/`taskFinished`/`taskClosed`/`stop` with FileLogSink-style write discipline and T-0002 lock safety.
- depends_on: [LOG-02, REN-08, FND-06a, FND-02b]  (new classes land in the post-orientation `tools/debugging/` core tree via FND-06a — NOT the audit subpackage FND-06b; ModuleManager accessors post-FND-02b)
- touches: `tools/debugging/TaskLogSessionController.java` (new), `tools/debugging/TaskLogTaskContext.java` (new, or nested), `tools/debugging/TaskLogFinishStatus.java` (new enum), tests `tools/debugging/TaskLogSessionControllerTest.java` (new)
- inputs: Section 11 §3; LOG-02 `tasks/` dir + config fields
- outputs: controller + context + status enum + unit tests (slug sanitize, marker lines, flush rules, inactive no-ops, abandoned-task marking on stop)
- acceptance:
  - Unit tests cover: two tasks → two file pairs; same slug twice → appended with `#seq` markers; ERROR-level record flushes immediately; stop() marks unfinished tasks; disabled config → all calls return success/false without creating files
  - No `ProcessingResult` constructed while holding the task-log lock (code review + test with a sink that re-enters)
  - `mvn -B -ntp -f core/pom.xml test -Dtest=TaskLogSessionControllerTest` green
- size: one class group (controller + 2 small types)

### Step LOG-05 — `FileLoggingController` integration and lifecycle ordering
- id: LOG-05
- stage: implementation
- title: Wire task-log controller into file-logging start/stop/recovery
- goal: `tasks/` dir created at start (gated by `FILE_LOGGING_TASK_LOGS_ENABLED`), controller started/stopped in the correct order inside `stopInternal`/`closePartiallyStartedResources`, delegate accessors exposed.
- depends_on: [LOG-04]
- touches: `tools/debugging/FileLoggingController.java`, `configs/FileLoggingConfigurations.java` (only if LOG-02 left fields — otherwise none), `FileLoggingIntegrationTest`/`FileLoggingRebuildIntegrationTest` updates
- inputs: Section 11 §4; LOG-04 API
- outputs: integrated lifecycle; `getTaskLogSessionController()` accessor; integration tests asserting `tasks/` exists after start and writers closed before rename
- acceptance:
  - Integration test: start → record task → stop → `<date-session>/tasks/<slug>.log` + `.perf.log` exist with marker lines; dir renamed to `yyyy.MM.dd-NN` containing `tasks/`
  - `FILE_LOGGING_TASK_LOGS_ENABLED=false` → no `tasks/` dir, all record calls no-op success
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: one class boundary (controller wiring)

### Step LOG-06 — Execution-engine emission contract and engine glue
- id: LOG-06
- stage: implementation
- title: Task lifecycle record emission + per-task progress wiring spec implemented in engine
- goal: Execution engine calls the LOG-04 API on task start/finish/failure/cancel, mirrors chosen per-step records, and creates per-task nested progress bars per §5.
- depends_on: [LOG-05, EXE-11, EXE-12, PERF-10]  (EXE-11 = ExecutionManagerModule run orchestration; EXE-12 = ExecutionMetricsRegistryModule; PERF-10 = engine-facing metrics facade — exact coupling finalized with those planners)
- touches: `tools/execution/**` or `modules/execution/**` (engine-owned; exact files per EXE plan), possibly `interfaces/` task-context contract
- inputs: Section 11 §3.2, §5; EXE-11/EXE-12 task lifecycle + metrics contracts; PERF-10 engine-facing metrics facade API
- outputs: engine emits `taskStarted`/`taskFinished`(COMPLETED|FAILED|CANCELLED|INTERRUPTED); per-step `recordTaskLog` where the engine deems attribution useful; `recordTaskPerformance` fed by perf-module snapshots; per-task `startStepProgress` bars under workload parent
- acceptance:
  - Running a workload with N tasks yields N `<slug>.log` + N `<slug>.perf.log` under `tasks/` with correct start/finish markers and statuses
  - `fetchActiveStates()` during a run shows workload → task nesting; every task bar finalizes exactly once
  - Cancel/failure paths still finalize task files and bars (no leaked writers/bars)
- size: one concern (engine↔logging contract implementation); SPLIT with EXE planner if engine surface is large — this step covers ONLY the logging/progress emission calls, not engine internals

### Step LOG-07 — Task-logging docs and examples
- id: LOG-07
- stage: docs
- title: Document per-task files, formats, marker grammar, engine contract, and progress-bar wiring
- goal: Detailed docs with literal examples (file tree, sample `.log`/`.perf.log` contents, marker grammar, how to read `#seq`, audit interplay).
- depends_on: [LOG-05, LOG-06]
- touches: `docs/<version>/components/FileLogging.md` (tasks section), new `docs/<version>/components/TaskLogging.md` (or execution-docs location per EXE planner), `docs/<version>/usage/logging-and-diagnostics.md`
- inputs: Sections 10–11 final behavior
- outputs: docs pages with examples
- acceptance: docs show a real `tasks/` tree and annotated sample lines; every public API method documented; reviewer confirms examples match actual output format
- size: one docs concern

## 7. Open questions

- OQ-11.1 — File naming: `<slug>.log` + `<slug>.perf.log` (chosen: both end `.log` → recursive audit glob `**/*.log` picks them up uniformly, minus the terminal-session exclusion). Alternative `<slug>.performance.log` — equivalent; `.perf.log` is shorter. Confirm.
- OQ-11.2 — `TaskLogTaskContext` exact fields and who constructs it (engine vs controller factory). Deferred to EXE contract; controller API accepts it as a value object.
- OQ-11.3 — Should `recordTaskLog` support a `LogStatus`-typed level param (chosen: `String level` validated against `LogStatus` names → parse failure = WARNING + write as INFO) or the enum directly? Enum is type-safer; String keeps the controller decoupled from `ProcessingResult`. Lean: `LogStatus` enum param.
- OQ-11.4 — Perf-file record schema (`phase=<name> durationMs=<n> items=<n> …` key=value proposal) must be agreed with PERF-* planner; controller treats perf messages as opaque text — schema is engine/perf-owned.
- OQ-11.5 — Should task `.log` files ALSO receive a mirrored copy of global `ProcessingResult` lines emitted while the task is active (thread-local task context)? Rejected for v1 (no thread-context infrastructure exists; explicit channel only). Revisit if users need it.
- OQ-11.6 — `tasks/` dir creation: eager at session start (chosen, cheap, one mkdir) vs lazy on first task. Eager chosen so `FILE_LOGGING_TASK_LOGS_ENABLED` semantics are observable immediately.
