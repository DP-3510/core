# Task logging

`io.github.dp3510.core.tools.debugging` — per-task log and performance-consumption files written
inside the run's `tasks/` directory (since `2.0.0-beta-01-SNAPSHOT`). When the execution engine runs
a workload, every executed task gets a dedicated `<slug>.log` file plus a `<slug>.perf.log`
performance record — one file pair per distinct task slug, appended across repeated runs of the same
task inside one session.

Task files only appear when the execution engine emits task lifecycle records. Plain applications
that never run workloads simply never create `tasks/` entries; the directory itself is created
eagerly at file-logging start (see [File logging](FileLogging.md#per-task-logs-directory)) but stays
empty.

## Directory layout

```text
<FILE_LOGGING_BASE_DIRECTORY>/
    market-data-collector-2026.12.15-143052/    # level 1 — app-session
        current-run/                            # level 2 — active date-session
            core.log                            # session files (unchanged)
            terminal-session.log
            tasks/                              # FILE_LOGGING_TASKS_DIRECTORY_NAME (default "tasks")
                fetch-klines.log                 # one log file per task slug
                fetch-klines.perf.log            # one performance file per task slug
                normalize-data.log
                normalize-data.perf.log
        2026.12.15-01/                           # archived date-session — same tasks/ inside
```

- `tasks/` lives **inside the active date-session directory** (`current-run` while running), so it
  is renamed and recovered together with the session files — an interrupted run keeps its `tasks/`
  folder under `!yyyy.MM.dd-NN` like everything else.
- The directory name comes from `FILE_LOGGING_TASKS_DIRECTORY_NAME` (default `tasks`, single
  directory name, no path separators).
- Both files are created lazily on the first record for that file kind and opened
  `CREATE`+`APPEND` in UTF-8, so repeated runs of the same task slug inside one session append to
  the same pair instead of proliferating files.

### Gating

Per-task files require all of the following:

1. `FILE_LOGGING_ENABLED=true`;
2. `FILE_LOGGING_TASK_LOGS_ENABLED=true` (default `true` — the master switch for this feature);
3. a running file-logging controller with an active `tasks/` directory.

When the gate is off, every task-log API call is a quiet no-op returning
`ProcessingResult.success(..., false)` — no files are created and the engine's emission path is
unaffected. Both variables are lifecycle settings: changing either through `$ rb-modules` restarts
file logging with a fresh app-session and date-session tree.

## File formats

Both file kinds share the same line header as the session log files, so `LogLineParserModule`,
`LogFileReaderModule`, and the `$ log-audit` pipeline parse them uniformly:

```text
[yyyy-MM-dd] [HH:mm:ss.SSS]\t[LEVEL]<pad>\t<message>
```

The timestamp honors `DEBUGGING_MODULE_TOGGLE_TIME_HOURS` exactly like `ProcessingResult` output,
and ANSI color sequences are stripped before writing.

### `<slug>.log` — task-scoped records

Lifecycle markers, engine-attributed step records, and terminal outcome records:

```text
[2026-12-15] [14:30:52.120]\t[INFO]     \t[task-run fetch-klines #1 started 2026-12-15T14:30:52.118+02:00]
[2026-12-15] [14:30:52.441]\t[INFO]     \tTask run [wrun-7-task-0] finished with outcome [COMPLETED] after [321] ms; items processed [500].
```

### `<slug>.perf.log` — performance consumption

Engine-owned `key=value` records under the same header (normally `INFO`; `WARNING`/`ERROR` for
anomalies so audit flags them):

```text
[2026-12-15] [14:30:52.120]\t[INFO]     \tevent=task-started taskRunId=wrun-7-task-0 workloadRunId=wrun-7 workloadId=market-data-collector taskId=fetch-klines
[2026-12-15] [14:30:52.441]\t[INFO]     \tevent=task-finished outcome=COMPLETED durationNanos=321000000 itemsProcessed=500 taskRunId=wrun-7-task-0 workloadRunId=wrun-7 workloadId=market-data-collector taskId=fetch-klines
```

The `key=value` schema is engine/perf-module owned — the controller treats the message as opaque
text. Current engine records use `event=task-started` and `event=task-finished` with the fields
shown above.

## Slug naming and the `#seq` counter

The file slug is sanitized with the same rules as the app-session slug: lowercased to
`[a-z0-9._-]`, every other character becomes `-`, separator runs collapse into one `-`, and edge
separators are trimmed. A missing, empty, `not-set`, or fully-invalid name falls back to `task`.
For example `Fetch Klines!` becomes `fetch-klines`.

Two different task ids can sanitize to the same slug, and the same task id can run several times
inside one session. Writers are keyed by slug and **append**, so the controller brackets every task
execution with marker lines carrying a per-slug run counter `#<seq>` (owned by the controller, starts
at `1`, increments per `taskStarted` on that slug). Read `#seq` to pair a `started` marker with its
`finished`/`abandoned` marker when several runs share one file.

## Marker grammar

Markers are written as the message part of a standard log line, always at `INFO` level:

```text
[task-run <taskId> #<seq> <event> <ISO-8601>[ status=<STATUS>]]
```

| Event | Line shape | Meaning |
|-------|-----------|---------|
| `started` | `[task-run <taskId> #<seq> started <ISO-8601>]` | a task run opened its writers and began |
| `finished` | `[task-run <taskId> #<seq> finished <ISO-8601> status=<STATUS>]` | the task reached a terminal outcome; `<STATUS>` is one of `COMPLETED`, `FAILED`, `CANCELLED`, `INTERRUPTED` |
| `abandoned` | `[task-run <taskId> #<seq> abandoned <ISO-8601> status=UNFINISHED]` | the run was still open when the controller stopped (shutdown without a terminal notification) or when `taskClosed` was called mid-run |

`<ISO-8601>` is an offset date-time such as `2026-12-15T14:30:52.118+02:00`. The finish-status
enum is `TaskLogFinishStatus` (`COMPLETED`, `FAILED`, `CANCELLED`, `INTERRUPTED`); `UNFINISHED` is
reserved for the controller's own abandoned marker and is never caller-supplied.

## Engine emission behavior

The execution engine (`ExecutionManagerModule` via `ExecutionTaskLogSupport`) owns all emission —
consumers never call the task-log API for engine runs:

- `taskStarted` fires once per built `TaskRun`, at the same point its nested progress bar is
  created — the start marker and the `event=task-started` perf record land together.
- `taskFinished` fires exactly once per task on the single terminal-notification funnel, covering
  normal completion, pre-dispatch failures, and cancelled slots alike. Shutdown stragglers that
  never reach a listener event are closed as `INTERRUPTED` by the engine's force-finalize path, so
  no task file or perf scope is left open. An exactly-once guard on `TaskRun` prevents
  double-emission when a daemon thread drains after force-finalize.
- On finish the engine also writes one attribution record to `<slug>.log` —
  `Task run [<taskRunId>] finished with outcome [<OUTCOME>] after [<ms>] ms; items processed
  [<n>][; error [<message>]].` — at level `INFO` for `COMPLETED`, `ERROR` for `FAILED`, and
  `WARNING` for `CANCELLED`/`INTERRUPTED`, plus the `event=task-finished` perf record.
- Per-item or per-candle progress stays on the nested progress bars
  (`LxProgressSessionInt.advanceStep()`); the engine never emits per-item task-log records.
- Global `ProcessingResult` lines emitted by task code still land only in the shared session files
  and `terminal-session.log` — task files contain task-scoped records only. If a layer wants a
  specific result mirrored into `<slug>.log`, it calls `recordTaskLog` explicitly; a
  `ProcessingResult` carries no task context, so attribution is always an explicit decision.

### Lifecycle and durability

- Writers flush every 10 written lines across the registry, and `ERROR`, `EXCEPTION`, and
  `SECURITY` records flush immediately — the same discipline as `FileLogSinkModule`.
- `taskFinished` flushes both file kinds for that slug and keeps the writers open for reuse;
  `taskClosed` optionally closes them early (writing an `abandoned`/`UNFINISHED` marker first if a
  run is still open).
- On file-logging stop the controller writes `abandoned`/`UNFINISHED` markers into every still-open
  `.log`, flushes, and closes all writers **before** the date-session folder is renamed — task files
  are complete inside the archived `yyyy.MM.dd-NN` / `!yyyy.MM.dd-NN` folder.
- The open-writer registry is capped at 256 task slugs; beyond that, further tasks degrade to the
  shared session files only.
- Task-log write failures never throw and never fail file logging: the first failure is reported
  once on standard error through `LogOutputModule`'s deferred reporter, after the internal lock is
  released.
- Records arriving after stop are quiet no-ops.

## Controller API

`TaskLogSessionControllerModule` is reached through the file-logging controller:

```java
TaskLogSessionControllerModule taskLogs =
    ModuleManager.getFileLoggingControllerModule().getTaskLogSessionController();
```

| Method | Purpose |
|--------|---------|
| `start(Path tasksDirectory)` | opens the writer registry against the run's `tasks/` directory; called by `FileLoggingControllerModule` at file-logging start. Writers stay lazy — nothing touches disk until the first record |
| `stop()` | flushes and closes every open writer; still-open runs get an `abandoned`/`UNFINISHED` marker first |
| `isActive()` / `getTasksDirectory()` | state accessors — whether the registry is open and which directory it writes to |
| `taskStarted(TaskLogTaskContext context)` | creates/reuses the per-slug writers and writes the `started` marker; the `#seq` counter is owned here |
| `recordTaskLog(String taskSlug, LogStatus level, String message)` | appends one task-scoped record to `<slug>.log` with the standard header; `recordTaskLog(taskSlug, message)` defaults to `INFO` |
| `recordTaskPerformance(String taskSlug, LogStatus level, String message)` | appends one record to `<slug>.perf.log`; same header, message treated as opaque text. `recordTaskPerformance(taskSlug, message)` defaults to `INFO` |
| `taskFinished(TaskLogTaskContext context, TaskLogFinishStatus status)` | writes the `finished` marker with the caller status, flushes both file kinds, keeps writers open for reuse |
| `taskClosed(String taskSlug)` | optional early close: open run gets an `abandoned` marker, writers flush+close, the `#seq` counter survives for later reuse |

`TaskLogTaskContext` is the value object the engine fills: `taskId`, `taskSlug`, `workloadId`,
`seq`, `startedAtNanos`, and an optional `LxProgressSessionInt` progress handle (carried opaquely —
the controller never touches it). Slug resolution prefers `taskSlug` and falls back to `taskId`,
then sanitizes.

All API methods are best-effort and return `ProcessingResult<Boolean>`: `false` data means the
record was not written (inactive, disabled, invalid slug, or the writer cap was reached) — never an
exception.

## Audit interplay

`$ log-audit` scans every subdirectory of the resolved date-session **recursively**, so
`tasks/<slug>.log` and `tasks/<slug>.perf.log` are always included regardless of
`FILE_LOGGING_MODE` — they are never double-written to the session files. The `Files` report shows
each path relative to the date-session directory (for example `tasks/fetch-klines.perf.log`), and
marker/`key=value` lines feed the `Levels`, `Error intervals`, `Timeline`, and `Top messages`
sections like any other log line. `terminal-session.log` remains the only excluded file.

## Annotated example

A workload `market-data-collector` with two tasks produces:

```text
./logs/market-data-collector-2026.12.15-143052/current-run/
├── core.log
├── terminal-session.log
└── tasks/
    ├── fetch-klines.log
    ├── fetch-klines.perf.log
    ├── normalize-data.log
    └── normalize-data.perf.log
```

`tasks/fetch-klines.log`:

```text
[2026-12-15] [14:30:52.120]\t[INFO]     \t[task-run fetch-klines #1 started 2026-12-15T14:30:52.118+02:00]
[2026-12-15] [14:30:52.441]\t[INFO]     \tTask run [wrun-7-task-0] finished with outcome [COMPLETED] after [321] ms; items processed [500].
```

`tasks/fetch-klines.perf.log`:

```text
[2026-12-15] [14:30:52.120]\t[INFO]     \tevent=task-started taskRunId=wrun-7-task-0 workloadRunId=wrun-7 workloadId=market-data-collector taskId=fetch-klines
[2026-12-15] [14:30:52.441]\t[INFO]     \tevent=task-finished outcome=COMPLETED durationNanos=321000000 itemsProcessed=500 taskRunId=wrun-7-task-0 workloadRunId=wrun-7 workloadId=market-data-collector taskId=fetch-klines
```

If `fetch-klines` ran twice in the same session, the second run appends under `#2`:

```text
[2026-12-15] [14:31:10.005]\t[INFO]     \t[task-run fetch-klines #2 started 2026-12-15T14:31:10.003+02:00]
[2026-12-15] [14:31:10.402]\t[INFO]     \tTask run [wrun-7-task-0] finished with outcome [COMPLETED] after [397] ms; items processed [500].
```

A task killed mid-run by shutdown shows the abandoned marker instead of a finish:

```text
[2026-12-15] [14:32:01.900]\t[INFO]     \t[task-run fetch-klines #3 abandoned 2026-12-15T14:32:01.899+02:00 status=UNFINISHED]
```

## Related

- [File logging](FileLogging.md) — session tree, gating variables, `$ rb-modules` lifecycle;
  [per-task logs directory](FileLogging.md#per-task-logs-directory) subsection
- [Environment variables index](../../reference/configuration/variables/README.md) — `FILE_LOGGING_TASK_LOGS_ENABLED` and
  `FILE_LOGGING_TASKS_DIRECTORY_NAME` contract pages under
  [reference/configuration/variables/file-logging/](../../reference/configuration/variables/file-logging/)
- [Logging and diagnostics usage](../../guides/logging-and-diagnostics.md) — `$ log-sessions` /
  `$ log-audit` workflow that includes `tasks/` files
- [Terminal progress](../terminal/TerminalProgress.md) — the nested progress bars each task run renders under
  its workload parent

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
