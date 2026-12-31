# Logging

Core's persistent logging writes every enabled `ProcessingResult` entry — console- and file-side —
into a **two-level directory tree** below `FILE_LOGGING_BASE_DIRECTORY`, plus per-task files under
`tasks/` when the execution engine runs workloads. Since `2.0.0-beta` every emitted entry first
travels the log event pipeline inside `LogOutputModule` (interceptors → processor → router); see
[api/components/ProcessingResult.md](../../api/components/ProcessingResult.md#emission-pipeline-200-beta) and
[LogOutputModule.md](../LogOutputModule.md#event-pipeline-200-beta). This
section is the map; each page links to the canonical component and usage documentation instead of
duplicating it.

| Page | Covers |
|------|--------|
| [file-logging.md](file-logging.md) | The `FILE_LOGGING_*` configuration surface, output modes, and where each contract page lives |
| [per-task-logs.md](per-task-logs.md) | The `tasks/` directory contract: naming, gating, and lifecycle |
| [audit.md](audit.md) | The `$ log-sessions` / `$ log-audit` command pair for reviewing past sessions |
| [examples/](examples/) | Walkthroughs: [file logging setup](examples/file-logging-setup.md), [per-task logs + audit commands](examples/log-sessions-audit.md), [console vs file output](examples/console-vs-file-output.md) |

## The two-level tree

Every application run produces **one app-session directory** (level 1), which holds **one or more
date-session directories** (level 2). All log files live inside the active date-session — never
loose in the app-session directory:

```text
./logs/                                          # FILE_LOGGING_BASE_DIRECTORY
└── market-data-collector-2026.12.15-143052/     # level 1 — app-session, created once, never renamed
    ├── current-run/                             # level 2 — in-progress date-session (running now)
    │   ├── core.log                             # ALL_IN_ONE / MIXED all-in-one file; PER_TYPE CORE file
    │   ├── info.log                             # per-type files (PER_TYPE / MIXED)
    │   ├── message.log
    │   ├── security.log
    │   ├── warning.log
    │   ├── error.log
    │   ├── exception.log
    │   ├── terminal-session.log                 # raw console transcript (FILE_LOGGING_TERMINAL_CAPTURE)
    │   └── tasks/                               # FILE_LOGGING_TASKS_DIRECTORY_NAME (default "tasks")
    │       ├── fetch-klines.log                 # per-task lifecycle + outcome records
    │       └── fetch-klines.perf.log            # per-task key=value performance records
    ├── 2026.12.15-01/                            # level 2 — finalized date-session (graceful shutdown)
    │   └── …same file set…
    └── !2026.12.14-02/                           # level 2 — recovered interrupted run ("!" prefix)
        └── …same file set…
```

Name rules, collision suffixes (`-2`, `-3`, …), the graceful-shutdown rename to `yyyy.MM.dd-NN`,
and the `!`-prefixed recovery of interrupted `current-run` folders are specified in full in
[FileLogging.md](FileLogging.md#session-directory-lifecycle).

## Where the details live

- **Configuration and modes** — [file-logging.md](file-logging.md) is the index into
  `FILE_LOGGING_*`; the authoritative contract is
  [FileLogging.md](FileLogging.md) and one page per variable under
  [reference/configuration/variables/file-logging/](../../reference/configuration/variables/file-logging/).
- **Per-task files** — [per-task-logs.md](per-task-logs.md) summarizes the `tasks/` contract; the
  marker grammar, file formats, engine emission behavior, and controller API are in
  [TaskLogging.md](TaskLogging.md).
- **Day-to-day usage** — enabling file logging, output toggles, `$ rb-modules` rebuild behavior,
  and the full audit interaction flow are in
  [guides/logging-and-diagnostics.md](../../guides/logging-and-diagnostics.md).
- **Automatic cleanup** — opt-in pruning of old app-session directories via the
  `FILE_LOGGING_RETENTION_*` knobs and `$ log-retention [dry-run]`; covered in
  [FileLogging.md](FileLogging.md#log-retention) (default off — nothing is ever deleted
  unless retention is explicitly enabled).
- **Reviewing past sessions** — [audit.md](audit.md) walks through `$ log-sessions` and
  `$ log-audit`; the command tables are in
  [terminal/README.md](../terminal/README.md#built-in-commands).

**Last verified:** 2.1.0-SNAPSHOT — 2026-12-30
