# Logging and diagnostics usage

## ProcessingResult

Use `ProcessingResult<T>` for operational methods. Constructing a result emits a synchronized operational log when the corresponding console or file output toggle is enabled.

Which `LogStatus` a call site may use — and when progress must be a terminal progress bar instead of `MESSAGE` lines — is governed by [progress-and-messages.md](progress-and-messages.md).

```java
return ProcessingResult.success(LogStatus.MESSAGE, "Module was loaded.", true);
return ProcessingResult.error(LogStatus.ERROR, "Cannot load the module.");
return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading the module.", exception);
```

## Root-cause diagnostics

Exception results include compact built-in diagnostics:

- reported caller location;
- root-cause type, message, and location;
- bounded exception chain;
- root-cause marker;
- cyclic-cause detection;
- suppressed-exception count.

Callers do not need to manually walk `getCause()` chains for normal operational reporting.

## File logging

For the dedicated logging section — the two-level tree overview, configuration index, per-task
logs, and the audit command pair — see [core/logging/](../core/logging/). File logging is disabled by default. When enabled, `FILE_LOGGING_BASE_DIRECTORY` is mandatory. `ALL_IN_ONE` writes enabled statuses into one file; `PER_TYPE` writes one file per enabled status; `MIXED` writes each enabled status both to its per-type file and to the combined file. Console and file toggles are independent.

The tree is two levels deep: every run gets one app-session directory
`<app-slug>-<yyyy.MM.dd>-<runIndex>` below the base directory — the slug comes from `MAIN_MODULE_APP_NAME`
(fallback `app`) — and inside it the date-session folders below. When
`FILE_LOGGING_TASK_LOGS_ENABLED=true` (default) a `tasks/` directory (name from
`FILE_LOGGING_TASKS_DIRECTORY_NAME`) is created inside the date-session folder for per-task logs.

Run lifecycle inside the app-session directory:

```text
<base>/<app-session>/current-run (-2, -3, ... on collision)   active run
<base>/<app-session>/yyyy.MM.dd-NN                            graceful shutdown, archived under the run start date
<base>/<app-session>/!yyyy.MM.dd-NN                           recovered interrupted run (legacy <run> children are migrated too)
```

`current-run` is a plain directory name — no quoting needed (`cd current-run`). Normal and abnormal folders of one date share the `NN` sequence. Runs written by earlier builds in the flat
`<base>/current-run` layout are not recovered by this version; their folders are left in place.

### Automatic cleanup (opt-in)

Old app-session directories can be pruned automatically — retention is **off by default** and
deletes nothing unless explicitly enabled. Set `FILE_LOGGING_RETENTION_ENABLED=true` plus
`FILE_LOGGING_RETENTION_KEEP_RUNS` (newest-N floor) and/or `FILE_LOGGING_RETENTION_KEEP_DAYS`
(max age in days); `FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS` and
`FILE_LOGGING_RETENTION_SCAN_LIMIT` bound each pass. A pass runs at file-logging start, again
when the knobs change through `$ rb-modules` (retention is lifecycle-neutral — no restart), and
on demand via `$ log-retention` (`$ log-retention dry-run` prints the would-delete plan without
deleting). Only positively matched app-session directories are candidates; sessions containing
an active run are always protected. See
[core/logging/FileLogging.md](../core/logging/FileLogging.md#log-retention) for the full
deletion contract.

### Per-task logs

When the execution engine runs workloads and `FILE_LOGGING_TASK_LOGS_ENABLED=true` (default), each
task gets a `<slug>.log` file — lifecycle markers (`[task-run <id> #<seq> started|finished|abandoned ...]`),
the terminal outcome record, and engine-attributed entries — plus a `<slug>.perf.log` file with
`key=value` performance records, all inside `tasks/` in the date-session folder. Files append across
repeated runs of the same task slug, bracketed by the `#seq` run counter. With task logging disabled
or no workloads run, `tasks/` stays empty. See
[core/logging/TaskLogging.md](../core/logging/TaskLogging.md) for the full format, marker grammar, and
controller API.

## Auditing log sessions

Audit is split into two terminal commands that match the two-level tree:

- `$ log-sessions` lists the auditable app-session directories below
  `FILE_LOGGING_BASE_DIRECTORY` — one row per level-1 session, newest first.
- `$ log-audit` interactively picks one app-session (and, when needed, one of its
  date-sessions) and audits its log files.

Both commands scan only canonical two-level session directories. Flat-layout folders
(`current-run`, `yyyy.MM.dd-NN`, `!yyyy.MM.dd-NN` placed directly below the base
directory by earlier builds) are neither listed nor audited — the same folders the
recovery scan leaves in place, as described under
[core/logging/FileLogging.md](../core/logging/FileLogging.md#session-directory-lifecycle).

### `$ log-sessions`

`$ log-sessions` is a read-only, non-interactive listing. The scan runs under a
`log-sessions-scan` progress session, then prints one strict table:

```text
=== Log sessions ===

NAME                                  STARTED            SESSIONS  ACTIVE  FILES  SIZE
market-data-collector-2026.12.15-0    2026.12.15-143052  2         yes     14     412.5 KB
app-2026.12.14-0                      2026.12.14-091530  1         no      8      96.2 KB
```

Column meanings:

- `NAME` — the app-session directory name (`<app-slug>-<yyyy.MM.dd>-<runIndex>`);
- `STARTED` — the session instant: parsed from legacy timestamp names,
  directory mtime for index-named sessions (`-` when neither applies);
- `SESSIONS` — the number of finalized (`yyyy.MM.dd-NN` / `!yyyy.MM.dd-NN`)
  date-session directories inside the app-session;
- `ACTIVE` — `yes` when an in-progress `current-run[-N]` date-session is present;
- `FILES` / `SIZE` — the recursive `*.log` file count and total size under the whole
  app-session (all date-sessions, `tasks/` included). The scan is bounded: it stops
  counting at 10 000 files and prints a warning note, so very large trees may show
  capped numbers.

When no auditable sessions exist the command prints a single info line instead of a
table. File logging must be enabled and `FILE_LOGGING_BASE_DIRECTORY` configured; with
no base directory configured the command aborts with an error.

### `$ log-audit`

`$ log-audit` is an interactive command — it reads selections through the terminal
prompt. The flow:

1. **Session selection.** The same app-session scan as `$ log-sessions` runs first.
   With no sessions the command prints an info line and stops. With exactly one
   session it is auto-selected (`Auditing session [<name>].`). With several
   sessions the numbered table above is printed with a leading `#` column and the
   command prompts:

   ```text
   Select log session [1-2] or 'cancel':
   ```

2. **Date-session resolution.** Inside the selected app-session the command prefers,
   in order: the live run directory of the running file-logging controller (only when
   it belongs to the selected app-session), then any in-progress
   `current-run[-N]` date-session, then archived date-sessions. A single archived
   date-session is auto-selected; when several archived date-sessions exist — the
   crash-recovery edge where one app-session accumulated multiple `yyyy.MM.dd-NN` /
   `!yyyy.MM.dd-NN` folders — a second numbered `Log date-sessions` table is printed
   and the command prompts `Select log date-session [1-N] or 'cancel':`.

   Both prompts accept `cancel` (or `quit`) to abort cleanly, and allow up to three
   invalid attempts before aborting.

3. **Audit.** The selected date-session directory is scanned file by file under a
   `log-audit` progress bar (`Auditing [<app-session>/<date-session>]`), one step
   per file. A header section names the audited target, then the existing five
   report sections print: `Files`, `Levels`, `Error intervals`, `Timeline`, and
   `Top messages`. The `Files` table `NAME` column shows each path **relative to
   the date-session directory** — for example `info.log`, `tasks/fetch-klines.log`,
   `tasks/fetch-klines.perf.log` — so per-task logs are distinguishable from the
   session-level files.

   `$ interrupt` works during the scan: the audit stops, prints an
   "Audit was interrupted after [N] of [M] file(s)." notice, and finishes with a
   warning result instead of the five report sections.

### What gets audited

For the resolved date-session directory:

- at the session root, the files follow `FILE_LOGGING_MODE`: `ALL_IN_ONE` and
  `MIXED` audit only the configured all-in-one file (per-type files would
  double-count the same entries); `PER_TYPE` audits every `*.log` at the root;
- **every subdirectory is scanned recursively** — `tasks/<slug>.log` and
  `tasks/<slug>.perf.log` per-task logs and performance files are always included
  regardless of mode, because they are never double-written to the session files;
- `terminal-session.log` (the configured `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME`)
  is excluded at any depth — it is a raw console transcript, not status entries;
- files are sorted by their relative path for deterministic output, and a per-file
  read or parse failure is reported once and skipped without aborting the audit.

Terminal progress live frames never reach file logging — they are transient console output only. The
single final progress `ProcessingResult` line is logged normally, and file sinks strip ANSI color
sequences, so file output always contains the plain-text bar.

## Output toggles

Console toggles use `DEBUGGING_MODULE_CORE_OUT_PUT`, `DEBUGGING_MODULE_CORE_EVENT_OUT_PUT`, `DEBUGGING_MODULE_INFO_OUT_PUT`, `DEBUGGING_MODULE_MESSAGE_OUT_PUT`, `DEBUGGING_MODULE_SECURITY_OUT_PUT`, `DEBUGGING_MODULE_WARNING_OUT_PUT`, `DEBUGGING_MODULE_ERROR_OUT_PUT`, and `DEBUGGING_MODULE_EXCEPTION_OUT_PUT`. File toggles use the same status names with the `FILE_LOGGING_` prefix, plus the dedicated core-events channel `FILE_LOGGING_CORE_EVENT_OUT_PUT`. A `LogEventCategory.CORE` console line requires BOTH `DEBUGGING_MODULE_CORE_EVENT_OUT_PUT` and the per-status `*_OUT_PUT` toggle for its `LogStatus`; on the file side CORE-category events are gated only by `FILE_LOGGING_CORE_EVENT_OUT_PUT`.
**Last verified:** 2.1.0-SNAPSHOT — 2026-12-30
