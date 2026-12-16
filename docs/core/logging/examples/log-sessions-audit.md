# Example — per-task logs and the audit commands

Once file logging is enabled and the execution engine runs workloads, every
task run appends to `tasks/<slug>.log` and `tasks/<slug>.perf.log` inside the
active date-session directory. This page walks the operator workflow for
reviewing sessions after the fact: `$ log-sessions` to pick an app-session,
then `$ log-audit` to audit its files. Contracts:
[per-task-logs.md](../per-task-logs.md), [audit.md](../audit.md),
[TaskLogging.md](../TaskLogging.md).

## Prerequisites

- `FILE_LOGGING_ENABLED=true` with a valid `FILE_LOGGING_BASE_DIRECTORY`
  (see [file-logging-setup.md](file-logging-setup.md)).
- `FILE_LOGGING_TASK_LOGS_ENABLED=true` (default) for the `tasks/` pair per
  task; both it and the directory name are lifecycle settings — change them via
  `$ rb-modules`, which restarts file logging.
- The commands live in the interactive `$` prompt (`CommandSetterModule`
  registers `$ log-sessions` → `LogSessionsCommand`, `$ log-audit` →
  `LogsAuditCommand`).

## What the files contain

Inside `current-run/tasks/` (the directory moves with the date-session on
archive/recovery):

```text
<base>/
└── <app>-<timestamp>/
    └── current-run/
        └── tasks/
            ├── fetch-klines.log        # [task-run <id> #<seq> started|finished|abandoned …]
            │                           #   markers + terminal outcome record + explicit records
            └── fetch-klines.perf.log   # key=value records: event=task-started/task-finished,
                                        #   taskRunId, workloadRunId, durationNanos, itemsProcessed
```

The slug is sanitized to lower-case `[a-z0-9._-]` (`Fetch Klines!` →
`fetch-klines`); files are created lazily, UTF-8 `CREATE`+`APPEND`, and append
across repeated runs of the same slug in one session. Both file kinds share the
`[date] [time]\t[LEVEL]\t<message>` header, so `$ log-audit` parses them
uniformly.

## Operator workflow

```text
$ log-sessions
=== Log sessions ===

NAME                                       STARTED            SESSIONS  ACTIVE  FILES  SIZE
market-data-collector-2026.12.15-143052    2026.12.15-143052  2         yes     14     412.5 KB
app-2026.12.14-091530                      2026.12.14-091530  1         no      8      96.2 KB
```

`$ log-sessions` is a non-interactive, read-only scan of
`FILE_LOGGING_BASE_DIRECTORY` — newest first, only directories matching the
app-session naming rules (flat-layout folders from pre-2.0.0 builds are never
listed). `ACTIVE=yes` means a `current-run[-N]` is present.

```text
$ log-audit
Select log session [1-2] or 'cancel': 1
```

`$ log-audit` auto-selects a single session; otherwise it prints the numbered
table and prompts. It then resolves the date-session (live controller run
directory → in-progress `current-run[-N]` → archived `yyyy.MM.dd-NN` /
`!yyyy.MM.dd-NN` sessions; multiple archived sessions get a second
`Select log date-session` picker). Both prompts accept `cancel`/`quit` and
allow three invalid attempts. The audit then runs under a per-file `log-audit`
progress bar and prints `Files`, `Levels`, `Error intervals`, `Timeline`,
`Top messages` — `tasks/<slug>.log` and `tasks/<slug>.perf.log` are always
included regardless of `FILE_LOGGING_MODE`, shown as paths relative to the
date-session (e.g. `tasks/fetch-klines.perf.log`); `terminal-session.log` is
the only excluded file. `$ interrupt` stops the scan and finishes with a
partial-results warning.

## Verification

- `FILE_LOGGING_TASK_LOGS_ENABLED=false` or file logging disabled → every
  task-log API call is a quiet no-op; `tasks/` stays empty for non-workload
  apps.
- A finished task emits exactly one `finished` marker carrying
  `status=COMPLETED|FAILED|CANCELLED|INTERRUPTED`; shutdown-stranded runs get an
  `abandoned` marker with `status=UNFINISHED`.
- Audit counts `ERROR`/`EXCEPTION`/`SECURITY` lines flush immediately; other
  lines flush every 10 lines — a crash can lose at most the unflushed tail.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
