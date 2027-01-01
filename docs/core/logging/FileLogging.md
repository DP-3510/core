# File logging

Since 1.5.0, core can persist `ProcessingResult` output to run-specific log files. File logging is
disabled by default and requires an explicit base directory when enabled.

## Configuration

```bash
FILE_LOGGING_ENABLED=true
FILE_LOGGING_BASE_DIRECTORY=./logs
FILE_LOGGING_MODE=ALL_IN_ONE
FILE_LOGGING_ALL_IN_ONE_FILE_NAME=core.log
FILE_LOGGING_TERMINAL_CAPTURE=true
FILE_LOGGING_TERMINAL_SESSION_FILE_NAME=terminal-session.log
FILE_LOGGING_TASK_LOGS_ENABLED=true
FILE_LOGGING_TASKS_DIRECTORY_NAME=tasks

FILE_LOGGING_CORE_OUT_PUT=true
FILE_LOGGING_CORE_EVENT_OUT_PUT=true
FILE_LOGGING_CORE_EVENT_FILE_NAME=core-events.log
FILE_LOGGING_INFO_OUT_PUT=false
FILE_LOGGING_MESSAGE_OUT_PUT=true
FILE_LOGGING_SECURITY_OUT_PUT=true
FILE_LOGGING_WARNING_OUT_PUT=true
FILE_LOGGING_ERROR_OUT_PUT=true
FILE_LOGGING_EXCEPTION_OUT_PUT=true
```

The process user must be able to create and write below the configured base directory. `./logs` is a
neutral relative example; production installations normally choose an explicit application-writable
location.

Every variable has its own contract page in the file-logging section of the
[variables index](../../reference/configuration/variables/README.md). Missing or empty values fall back to the
documented defaults; an invalid non-empty value — an unparsable boolean, an unsupported mode, an
invalid file or directory name, or a missing base directory while file logging is enabled — fails the
file-logging configuration build instead of silently falling back.

## Output modes

`FILE_LOGGING_MODE` supports exactly three values. The value is uppercased before validation, so
mixed-case spellings such as `mixed` are accepted. The per-status output toggles apply in every
mode: an entry whose status is disabled is never written to any file.

- `ALL_IN_ONE` — entries with enabled statuses and entries without a status are written to
  `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`;
- `PER_TYPE` — entries with enabled statuses are written to separate lowercase files named after the
  status (`core.log` for `CORE`, `info.log`, `message.log`, `security.log`, `warning.log`, `error.log`, `exception.log`);
  entries without a status are written only to `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`;
- `MIXED` — entries with enabled statuses are written both to their per-type file and to
  `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`; entries without a status are written only to
  `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`. In `MIXED` mode an entry is written only once when its
  per-type file name happens to equal `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`.

Core owns the `.log` suffix for the three configured file names
(`FILE_LOGGING_ALL_IN_ONE_FILE_NAME`, `FILE_LOGGING_CORE_EVENT_FILE_NAME`,
`FILE_LOGGING_TERMINAL_SESSION_FILE_NAME`): a value without it — in any letter
case — is normalized by appending `.log` before the differ-checks and storage,
so `name` and `name.log` resolve to the same file. The audit and session
scanners only recognize `*.log` files, which is why the suffix is mandatory
in effect even though it is optional in configuration.

Independently of `FILE_LOGGING_MODE`, `LogEventCategory.CORE` events (core
infrastructure management/security audit events — registry operations,
protection-mode changes, token lifecycle, lifecycle and shutdown steps) are
written to the dedicated `FILE_LOGGING_CORE_EVENT_FILE_NAME` file
(`core-events.log` by default) in every mode, gated only by
`FILE_LOGGING_CORE_EVENT_OUT_PUT` with immediate flush — they are never mixed
into `core.log`, the per-status files, or `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`.
The routed line keeps its severity prefix; the category is structural, not
textual. `FILE_LOGGING_CORE_EVENT_FILE_NAME` must be a valid file name and
differ from `FILE_LOGGING_ALL_IN_ONE_FILE_NAME` and
`FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` — an invalid value fails the
file-logging configuration build.

The file-output toggles are independent from the console `DEBUGGING_MODULE_INFO_OUT_PUT`-style toggles. For example,
`INFO` can be written to a file even when it is muted in the console, and enabling a console toggle
alone never activates file output. Entries printed without a status — direct
`LogOutputModule.print(output, errorStream)` calls — bypass the per-status toggles and follow the mode
routing described above. Terminal command output produced through `Output` sections or `$`-command
text (`printCommandOutput`) never reaches the `FileLogSinkModule` status files; when terminal session
capture is active its console bytes are still mirrored into `terminal-session.log` (see
[Terminal session capture](#terminal-session-capture)).

## Session directory lifecycle

Since `2.0.0-beta-01` file logging uses a two-level directory tree below the configured base
directory — one app-session directory per application run, each containing one or more
date-session directories:

```text
<FILE_LOGGING_BASE_DIRECTORY>/
    market-data-collector-2026.12.15-0/       # level 1 — app-session, created once, never renamed
        current-run/                            # level 2 — in-progress date-session
        2026.12.15-01/                           # level 2 — finalized date-session(s)
        !2026.12.15-01/                          # level 2 — interrupted/recovered date-session
            info.log                             # per-type files (PER_TYPE / MIXED modes)
            message.log
            security.log
            warning.log
            error.log
            exception.log
            core.log                             # PER_TYPE CORE file; ALL_IN_ONE file (ALL_IN_ONE / MIXED modes)
            core-events.log                      # CORE-category audit events, every mode (FILE_LOGGING_CORE_EVENT_FILE_NAME)
            terminal-session.log                 # full terminal transcript (capture)
            tasks/                               # per-task logs (FILE_LOGGING_TASK_LOGS_ENABLED)
```

All log files — the mode files, `terminal-session.log`, and `tasks/` — live inside the active
date-session directory (`current-run` while running), never directly in the app-session directory.

### Level 1 — the app-session directory

At startup core creates exactly one app-session directory named
`<app-slug>-<yyyy.MM.dd>-<runIndex>`:

- `app-slug` is derived from `MAIN_MODULE_APP_NAME`: lowercased to `[a-z0-9._-]`, every other
  character becomes `-`, separator runs collapse into one `-`, and edge separators are trimmed.
  A missing, empty, `not-set`, or fully-invalid name falls back to the slug `app`. Set
  `MAIN_MODULE_APP_NAME` so the directory is self-describing.
- `runIndex` is a per-date run counter starting at `0`: core scans the base directory for
  existing `<app-slug>-<yyyy.MM.dd>-<index>` names and takes the next free index, so runs on
  the same date number `0`, `1`, `2`, … Legacy `<app-slug>-<yyyy.MM.dd-HHmmss>` timestamp
  names from earlier builds stay recognizable but are never produced anymore and do not
  consume index values.
- If the complete candidate name already exists (a same-instant race), core appends `-2`,
  `-3`, and so on until the path is free — the same collision rule as the level-2 names.
- The app-session directory is created once and is **never renamed**; all level-2 lifecycle
  happens inside it.

### Level 2 — the date-session lifecycle

Inside the app-session directory, the active date-session keeps the familiar `current-run` name:

```text
current-run
```

If that name already exists — as a directory or even as a regular file — core appends `-2`, `-3`,
and so on to the complete candidate directory name until no such path exists, producing active
folders such as `current-run-2` or `current-run-3`.

During graceful shutdown the folder is renamed to the run start date plus a sequence index:

```text
2026.12.08-01
```

The date format is `yyyy.MM.dd`; hours, minutes, seconds, and the shutdown end time are intentionally
not embedded in folder names. The sequence index has at least two digits: indexes below 10 are
zero-padded (`01`, `02`, ..., `09`), indexes from 10 upward use plain decimal (`10`, ..., `99`,
then `100`). The index is allocated per date as one plus the highest index already present for that
date, scanning the date-session siblings inside the same app-session directory — normal and
abnormal archive names alike — and any still-colliding candidate is skipped
by incrementing until the complete name does not exist. Normal and abnormal runs of the same date
therefore share one sequence, so core never allocates `2026.12.08-01` when `!2026.12.08-01` already
exists, or vice versa. Only canonically formatted archive names participate in this allocation;
unrelated or non-canonical names in the app-session directory are never renamed or removed. A run that
crosses midnight is archived under its start date.

If the process crashes or is killed before the rename, a `current-run` folder or one of its numbered
collision variants remains inside its app-session directory. On the next startup, before creating the
new app-session and run folders, core scans every app-session directory below the base directory and
renames every interrupted date-session folder it finds to the same date/index format with a leading
`!` applied to the whole
name:

```text
!2026.12.08-02
```

The leading `!` marks the run as abnormal. Its date is derived from the folder creation time. If the
creation time is unavailable, core falls back to the folder's last-modified time and then to the
current date. Core does not parse file content for this date, and folder names no longer contain an
end time.

Recovery recognizes exactly the names `current-run` and `current-run-N` where `N` is a digits-only integer of
value `2` or greater written without leading zeros and parseable as a Java signed `int`; digit
strings exceeding `2147483647` overflow the integer parse and are not recognized. For compatibility
with runs started before the rename, the legacy literal names `<run>` and `<run>-N` under the same
rules are recognized as interrupted runs as well and migrated to the `!yyyy.MM.dd-NN` archive
format on the next startup. Names outside
this canonical form — for example `current-run-1`, `current-run-02`, or the obsolete historical
`running-<date>-<time>` folder format — are not treated as interrupted runs: they are neither
renamed nor removed, and `current-run-1`/`current-run-02` are also never produced by the collision logic.
Only directories are recovered; regular files are ignored by recovery and left in place. A regular
file influences allocation only when its exact path is the candidate currently being probed:
allocation probes the complete candidates in order — `current-run` first, then `current-run-2`, `current-run-3`,
and so on — regardless of whether the occupying paths are files or directories, and the first
free candidate becomes the active folder. A regular file named `current-run` therefore causes probing
to continue at `current-run-2`, which becomes the active folder only when that exact candidate is free;
when both `current-run` and `current-run-2` exist, the result is `current-run-3`, and so on, while a regular file
named `current-run-2` matters only when `current-run` itself is also occupied.

**Pre-change flat layout is quarantined, not recovered into the live tree.** Runs created before
the two-level tree used the flat layout — `current-run` and `yyyy.MM.dd-NN` folders directly below
the base directory. The interrupted-run scan still looks only inside level-1 app-session
directories, but `FileLoggingControllerModule.start()` additionally runs a one-shot quarantine
pass: every level-1 **directory** whose name has date-session shape (active `current-run[-N]`,
legacy `<run>[-N]`, or archived `[!]yyyy.MM.dd-NN`) is moved into
`<base>/orphaned-flat-layout/` — created lazily only when orphans exist, with `fetchUniquePath`
collision suffixes — and never deleted. Regular files are ignored, and the pass is strictly
best-effort: listing or move failures are logged and never fail file-logging start. Because the
quarantine directory is itself a valid app-session name, the regular interrupted-run scan treats
it as an app session on later starts — a still-active `current-run` inside it is archived with
the usual `!yyyy.MM.dd-NN` rename — and `$ log-sessions`/`$ log-audit` list it like any other
app-session, so quarantined logs stay reachable. New sessions never write into the flat names.

A base directory must belong to one application instance; otherwise one instance can interpret
another instance's active `current-run` folder as an interrupted run.

The rename on graceful shutdown happens only when the active folder still exists and still carries
its recognized active name; if the folder was moved or renamed externally, shutdown leaves it as it
is. A JVM shutdown hook finishes the active controller when the process exits without an explicit
stop, so a normal process exit still produces the date-index archive name.

The `current-run` name uses only portable characters, so the run-folder naming itself carries no
platform-specific filename restrictions. Filesystem permissions and overall platform support are
covered in [platform support](../../operations/platform-support.md).

### Per-task logs directory

When `FILE_LOGGING_TASK_LOGS_ENABLED=true` (the default), core eagerly creates a tasks directory
inside the active date-session directory, named by `FILE_LOGGING_TASKS_DIRECTORY_NAME` (default
`tasks`). Per-task log files — one `<slug>.log` per executed task plus one `<slug>.perf.log`
performance-consumption file — are written below it by `TaskLogSessionControllerModule` when the
execution engine runs workloads; the full file formats, marker grammar, engine emission contract,
and controller API are documented in [Task logging](TaskLogging.md). Plain applications that never
run tasks leave the directory empty.

Directory creation is best-effort: a failure logs a warning and task logging degrades gracefully
without affecting the session log files. Both variables are lifecycle settings: changing either
through `$ rb-modules` stops and restarts file logging with a fresh app-session and date-session
tree, exactly like the other lifecycle fields described below.

## Log retention

Since `2.1.0` core can prune old app-session directories automatically. Retention is
**disabled by default** — with `FILE_LOGGING_RETENTION_ENABLED=false` (the default) no
directory is ever deleted, and even when enabled both bounds at `0` keep everything.

The five `FILE_LOGGING_RETENTION_*` knobs — contract pages under
[reference/configuration/variables/file-logging/](../../reference/configuration/variables/file-logging/):

- `FILE_LOGGING_RETENTION_ENABLED` — master switch;
- `FILE_LOGGING_RETENTION_KEEP_RUNS` — count floor: the newest N app-session directories
  always survive (`0` = no count bound);
- `FILE_LOGGING_RETENTION_KEEP_DAYS` — age bound in days: sessions strictly older than N
  days become candidates (`0` = no age bound);
- `FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS` — hard cap on deletions per pass
  (`>= 1`, default `1000`); overflow is reported as deferred and picked up by the next
  pass;
- `FILE_LOGGING_RETENTION_SCAN_LIMIT` — hard cap on level-1 entries scanned per pass
  (`>= 1`, default `10000`); a truncated scan is reported and can only under-delete.

A session survives when EITHER bound spares it (union semantics): the newest `KEEP_RUNS`
sessions and sessions younger than `KEEP_DAYS` days are kept; every other recognized
session is deleted oldest-first. Both bounds at `0` is an explicit keep-everything no-op.

Deletion candidates are POSITIVELY matched only: a level-1 directory must end in a
parseable `-yyyy.MM.dd-HHmmss` timestamp (legacy names), carry a
`-<yyyy.MM.dd>-<runIndex>` index-name suffix, or contain at least one
date-session child.
Foreign directories, regular files, symlinks, and the `orphaned-flat-layout` quarantine
are never candidates. A session containing an active run (`current-run*` or a legacy run
name) is protected — reported `skippedActive` — and still consumes a keepRuns slot.
Deletion is recursive; per-item failures degrade to warnings and the pass never fails
file-logging start or a module update.

The pass runs automatically at file-logging `start()` (inside the lifecycle lock, bounded
by `MAX_DELETE_PER_PASS`) and on demand via `$ log-retention` — `$ log-retention dry-run`
prints the identical would-delete plan with zero deletes. Retention knobs are
lifecycle-neutral: a `$ rb-modules` rebuild that changes only `FILE_LOGGING_RETENTION_*`
values takes the in-place update path — same controller, same run folder — and re-applies
the pass immediately when the effective policy changed (an unchanged policy does not
re-run). Every effective value is printed by `$ filelog-stats`.

## Auditing log sessions

The audit surface matches the two-level tree and is split into two terminal commands:

- `$ log-sessions` (`LogSessionsCommand`) lists the auditable level-1 app-session directories
  below the base directory as one strict table — `NAME`, `STARTED`, `SESSIONS`, `ACTIVE`,
  `FILES`, `SIZE` — newest first. The scan is shared with `$ log-audit` through
  `LogAuditTargetResolverModule.listAuditableSessions`; only directories whose names satisfy
  the app-session naming rules are candidates; flat-layout folders from earlier builds are
  quarantined into `orphaned-flat-layout/` at start and listed there like any app-session.
- `$ log-audit` (`LogsAuditCommand`) is interactive: it prompts for an app-session when more
  than one exists, resolves the date-session to audit (live controller run directory wins,
  then an in-progress `current-run[-N]`, then archived date-sessions — multiple archived
  sessions get a second numbered picker), and runs the audit pipeline over the selected
  date-session directory with a per-file `log-audit` progress bar.

The audited file set is resolved by `LogAuditTargetResolverModule.selectLogFiles`: the
session-root files follow `FILE_LOGGING_MODE` (`ALL_IN_ONE`/`MIXED` audit only the all-in-one
file, `PER_TYPE` audits every root `*.log`), then **all subdirectories are walked
recursively** — `tasks/<slug>.log` and `tasks/<slug>.perf.log` are always included because
they are never double-written to the session files. `terminal-session.log` is excluded at any
depth. The `Files` report shows each path relative to the date-session directory. See
[guides/logging-and-diagnostics.md](../../guides/logging-and-diagnostics.md#auditing-log-sessions)
for the full interaction flow and sample output.

## Output behavior

- Files are created lazily when the first enabled entry of the corresponding type is written, and
  entries are appended in UTF-8.
- Writers flush after every 10 written entries instead of after every entry; `ERROR`, `EXCEPTION`,
  and `SECURITY` entries always flush immediately so crash investigation keeps the important
  evidence.
- In `MIXED` mode each target file is written independently, so a write failure in one file does
  not lose the entry in the remaining files.
- Console color control sequences are removed from file entries.
- File output uses the same synchronized `LogOutputModule` boundary as console output, so entries are not
  interleaved inside one write operation.
- `FileLogSinkModule` never reports its own write failures through `ProcessingResult`; that would recurse
  back into logging. It reports the first failure directly to standard error instead.
- File entries are written asynchronously: `FileLoggingControllerModule` installs
  `AsyncFileLogSinkModule`, which enqueues each entry onto a bounded ordered queue (capacity
  `RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY`, default 8192) drained by a dedicated daemon writer
  thread, so disk latency no longer blocks the shared output lock. File line order is identical
  to the enqueue order. No enqueue under `OUTPUT_LOCK` blocks forever (lifecycle-hardening
  c-04): overflow is resolved per category through the `LxLogOverflowPolicyInt` contract — CORE
  audit entries take a bounded `RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS` wait then a counted
  drop; routine entries evict the oldest non-CORE entry then take a bounded offer. Every drop
  increments the `LxLogSaturationMetricsInt` counters (visible via `CoreRuntimeStatus` and
  `$ res-stats`) and is throttled-reported through the stream-failure channel. An entry that
  loses the race with `close()` is either still written during the drain or reported through
  the stream-failure channel — never dropped silently. Orderly shutdown drains the queue
  before the run directory is renamed; a hard JVM kill can lose the queued-but-unwritten tail
  (bounded by the queue depth).

File logging starts after its configuration has been built. A small number of very early bootstrap
messages required to discover that configuration can therefore appear only in the console. When
file logging is enabled and its startup fails — for example because the base directory cannot be
created — core bootstrap stops with a failure instead of continuing without persistent logging.

## Terminal session capture

When file logging is enabled and `FILE_LOGGING_TERMINAL_CAPTURE=true` (the default), core installs
capture wrappers on `System.out` and `System.err` for the lifetime of the run folder and mirrors
the console session into `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` (default
`terminal-session.log`) inside the date-session directory (`current-run`). The session file is written independently of
the mode files and is closed before the date-session folder is renamed on shutdown or restart.

Everything printed to standard output or standard error — `ProcessingResult` console output,
application and command output such as `printCommandOutput`, interactive prompts, live progress
frames, and the final progress bar — is appended to the session file after ANSI escape sequences
and control characters are stripped. Carriage-return progress frames become their own lines, so
transient frames appear as readable strict `NAME [###...] PCT% ETA DESC` lines.

Every user-submitted input line is recorded once as `[user-input:<kind>] <line>`, where `<kind>` is
`command` for a submitted command line (the masked logical line — `&&`/`&&*` chains included, with
values bound to `sensitive=true` arg specs rendered as `***`), `command-answer` for an interactive
command answer, `invalid` for input that matched no command, or `approval-answer` for a
command-approval prompt answer (masked the same way). Per-keystroke editing is not mirrored; the
submitted line is the recorded unit.

**Security note:** submitted input is captured verbatim, including secrets typed into interactive
commands such as secret loaders and variables-variable editors. The session file lives in the
same date-session directory and trust domain as the other log files, but operators who must not persist
terminal input should set `FILE_LOGGING_TERMINAL_CAPTURE=false`.

`FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` follows the same file-name rules as
`FILE_LOGGING_ALL_IN_ONE_FILE_NAME` (non-empty, no path separators, not `.` or `..`) and must
differ from it, because the session writer and the mode-file writer are independent append streams.

Capture is best-effort: a write failure is reported once on standard error and capture stops, but
console output and file logging proper are unaffected. Both capture variables are lifecycle
settings: changing either through `$ rb-modules` stops and restarts file logging with a fresh run
folder, exactly like the other lifecycle fields described below.

## Rebuild behavior (`$ rb-modules`)

The `$ rb-modules` terminal command (`BuildModulesCommand`) rebuilds all
modules from the runtime variables. The exact ordering is:

1. The command snapshots the previous file-logging configuration module.
2. It invokes both the basic configuration builder (debugging, file-logging, main) and the
   additional configuration builder (Vault, network, clients). Both builders always run; neither is
   skipped when the other one fails. Inside each builder, every successfully built module is
   installed into `ModuleManager` immediately, even when a sibling module fails.
3. Only then — before the aggregate success or failure is reported — the command invokes its
   `restartFileLoggingIfNeeded` logic, applying the file-logging restart decision described below.
4. Finally the rebuild is reported as loaded or failed. The report is failed when any module failed,
   even if the file-logging update itself was already applied.

Because the restart decision runs before the aggregate report and successful modules are installed
immediately, a successfully rebuilt file-logging configuration is applied even when another module
fails the same rebuild. This keeps the emission gate — which reads the `ModuleManager`
configuration module — and the sink gate — which reads the active sink's own configuration copy —
consistent, while the rebuild itself is still truthfully reported as failed. Conversely, when the
file-logging module itself fails to build (for example an invalid `FILE_LOGGING_MODE`), the
previous module stays installed, the running file logging continues unchanged, and the rebuild is
reported as failed.

The restart decision first compares the rebuilt configuration with the previously installed one:
the identical-settings guard runs before every controller-state or lifecycle branch. Only when the
settings differ — or the defensive previous-module guard described below prevents comparison —
does the command choose among the remaining branches:

- **Unchanged settings** — when the rebuilt configuration is identical in every lifecycle and output
  field, nothing happens, regardless of controller state: a missing or stopped controller is never
  restarted by an unchanged rebuild, and an active run folder is kept. Rebuilds that only touch
  unrelated variables behave the same way, so file output continues uninterrupted.
- **In-place update** — when file logging is active, lifecycle settings (`FILE_LOGGING_ENABLED`,
  `FILE_LOGGING_BASE_DIRECTORY`, `FILE_LOGGING_MODE`, `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`,
  `FILE_LOGGING_TERMINAL_CAPTURE`, `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME`,
  `FILE_LOGGING_TASK_LOGS_ENABLED`, `FILE_LOGGING_TASKS_DIRECTORY_NAME`) are
  unchanged, and file logging remains enabled, the new configuration is pushed into the live sink
  and the same run folder keeps serving output. Output-toggle-only changes therefore take effect
  immediately without a restart. A `FILE_LOGGING_RETENTION_*` delta also satisfies this branch —
  retention knobs are lifecycle-neutral — and additionally re-runs the log-retention pass
  immediately when the effective policy changed (see [Log retention](#log-retention)); an
  unchanged policy does not re-run it.
- **Lifecycle restart** — every remaining changed-settings case: any lifecycle change, first-time
  enablement, or a changed-settings rebuild whose in-place conditions are not met, including a
  missing or non-running controller. The command stops the active controller first, gracefully
  renaming its date-session folder to the date-index archive name when one is active. A replacement
  controller is then started with the new settings, creating a fresh app-session directory and
  `current-run` date-session folder (including interrupted-run recovery) in the configured base
  directory.
- **Disabling** — switching `FILE_LOGGING_ENABLED` to `false` follows the lifecycle restart path:
  the active run folder is gracefully archived when one exists, and because a disabled
  configuration starts as a successful no-op, the non-running replacement controller is installed
  and file logging stays off until a later rebuild enables it again.
- **Failed replacement** — if the replacement controller fails to start (for example because the new
  base directory is not writable), the command logs `Cannot restart file logging after configuration
  rebuild.` and does not install the replacement. `ModuleManager` keeps its previous reference —
  the stopped controller when one was active, or no controller at all — so file logging remains
  inactive. Because identical settings are always a no-op, re-running `$ rb-modules` with
  unchanged variables does not retry the start; reactivation requires a settings change or an
  application restart. The restart failure is reported through that error log entry only: the
  aggregate rebuild report is governed exclusively by the two configuration builders, so a failed
  restart with otherwise successfully built modules still leaves the rebuild report itself
  unaffected.

Two defensive guards complete the exact decision logic: a missing rebuilt file-logging
configuration module leaves file logging completely untouched, and the in-place update branch
additionally requires a previously installed configuration module. The module is always present in
practice because `ModuleManager` initializes it with safe defaults.

These behaviors are covered by the integration tests `FileLoggingIntegrationTest` and
`FileLoggingRebuildIntegrationTest`, including the in-place update, the partial-rebuild application
when another module fails, the uninterrupted rebuild, and the lifecycle restart cases.

## Module structure

- `FileLoggingModule` — immutable configuration state and safe defaults;
- `FileLoggingModuleBuilder` — variables parsing and validation;
- `FileLoggingControllerModule` — app-session/date-session creation, recovery, shutdown rename,
  and lifecycle;
- `LogSessionDirectoryNaming` — shared naming rules for the app-session and date-session directory
  names, used by the controller and by the log-audit target resolver;
- `LogRetentionPolicy` / `LogRetentionReport` / `LogRetentionHousekeeper` — the immutable
  retention policy, its honest pass report, and the stateless-per-call pruning engine over
  level-1 app-session directories (see [Log retention](#log-retention));
- `LogRetentionCommand` — the `$ log-retention [dry-run]` terminal command;
- `FileLogSinkModule` — status filtering, lazy writers, all-in-one/per-type/mixed file selection;
- `AsyncFileLogSinkModule` — ordered bounded-queue async wrapper installed by the controller so
  file I/O stays off the `OUTPUT_LOCK` producers;
- `TerminalSessionCaptureControllerModule` — optional session mirror of console output and submitted
  input into `terminal-session.log` (see [Terminal session capture](#terminal-session-capture));
- `TaskLogSessionControllerModule` — per-task `<slug>.log` / `<slug>.perf.log` writers under
  `tasks/` (see [Task logging](TaskLogging.md));
- `ConsoleLogSinkModule` — existing console output as an explicit sink module;
- `LogOutputModule` — synchronized fan-out boundary.

**Last verified:** 2.1.0-SNAPSHOT — 2027-01-01
