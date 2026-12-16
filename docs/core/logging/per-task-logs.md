# Per-task logs

When the execution engine runs workloads, every executed task gets a dedicated pair of files inside
the active date-session directory — one `<slug>.log` with lifecycle markers and outcome records, and
one `<slug>.perf.log` with `key=value` performance records. This page is the contract summary; the
full specification lives in [TaskLogging.md](TaskLogging.md).

## Layout and naming

```text
<FILE_LOGGING_BASE_DIRECTORY>/
└── <app-session>/
    └── current-run/                    # active date-session — tasks/ moves with it
        └── tasks/                      # FILE_LOGGING_TASKS_DIRECTORY_NAME (default "tasks")
            ├── fetch-klines.log
            └── fetch-klines.perf.log
```

- `tasks/` is created eagerly at file-logging start (best-effort — a failure logs a warning and
  degrades gracefully) and sits **inside the date-session directory**, so it is archived and
  recovered together with the session files.
- The slug is sanitized like the app-session slug — lowercased `[a-z0-9._-]`, other characters
  become `-`, runs collapse, edges trim, fully-invalid names fall back to `task`
  (`Fetch Klines!` → `fetch-klines`).
- Files are created lazily on first record, opened `CREATE`+`APPEND` in UTF-8, and **append
  across repeated runs** of the same slug inside one session; the controller's `#<seq>` marker
  counter pairs each `started` marker with its `finished`/`abandoned` marker.

## Gating

Per-task files require all of: `FILE_LOGGING_ENABLED=true`,
`FILE_LOGGING_TASK_LOGS_ENABLED=true` (default), and a running file-logging controller with an
active `tasks/` directory. When the gate is off every task-log API call is a quiet no-op. Both
variables are lifecycle settings — changing either through `$ rb-modules` restarts file logging.
Plain applications that never run workloads leave `tasks/` empty.

## What lands in the files

- `<slug>.log` — `[task-run <id> #<seq> started|finished|abandoned …]` markers (the `finished`
  marker carries `status=` one of `COMPLETED`/`FAILED`/`CANCELLED`/`INTERRUPTED`; `abandoned`
  carries `status=UNFINISHED` for shutdown-stranded runs), the terminal outcome record
  (`Task run […] finished with outcome […] …`), and any explicit `recordTaskLog` records.
- `<slug>.perf.log` — engine-owned `key=value` records such as `event=task-started` /
  `event=task-finished` with `taskRunId`, `workloadRunId`, `workloadId`, `taskId`, `outcome`,
  `durationNanos`, `itemsProcessed`.

Both share the session files' `[date] [time]\t[LEVEL]\t<message>` header, so `$ log-audit` parses
them uniformly. See [TaskLogging.md](TaskLogging.md) for the marker
grammar table, emission guarantees (exactly-once finish, `INTERRUPTED` stragglers), durability
rules (10-line flush, immediate `ERROR`/`EXCEPTION`/`SECURITY` flush, abandoned markers on stop),
and the `TaskLogSessionControllerModule` API.

## Audit interplay

`$ log-audit` scans every subdirectory of the resolved date-session recursively, so
`tasks/<slug>.log` and `tasks/<slug>.perf.log` are always included regardless of
`FILE_LOGGING_MODE` — they are never double-written to the session files. The `Files` report shows
paths relative to the date-session directory (e.g. `tasks/fetch-klines.perf.log`), and
`terminal-session.log` remains the only excluded file. See [audit.md](audit.md).

## Related

- [TaskLogging.md](TaskLogging.md) — authoritative format, grammar, and
  controller API
- [FileLogging.md](FileLogging.md#per-task-logs-directory) — eager
  `tasks/` directory creation and gating variables
- [guides/logging-and-diagnostics.md](../../guides/logging-and-diagnostics.md#per-task-logs) — usage
  walkthrough
- [reference/configuration/variables/file-logging/](../../reference/configuration/variables/file-logging/) —
  `FILE_LOGGING_TASK_LOGS_ENABLED.md` and `FILE_LOGGING_TASKS_DIRECTORY_NAME.md` contract pages

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
