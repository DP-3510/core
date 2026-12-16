# Example — file logging setup

Enabling `FILE_LOGGING_*` persists every enabled `ProcessingResult` entry into a
two-level session tree below `FILE_LOGGING_BASE_DIRECTORY`. This walkthrough
covers the minimal configuration, the three output modes, and what the produced
tree looks like. For the full contract see
[file-logging.md](../file-logging.md) and
[FileLogging.md](../FileLogging.md).

## Prerequisites

- File logging is **disabled by default** (`FILE_LOGGING_ENABLED=false`), and
  `FILE_LOGGING_BASE_DIRECTORY` defaults to `"not-set"` — the builder **rejects**
  an enabled module without an explicit base directory, so both variables must
  be set together.
- File names and directory names are validated: no `/` or `\`, no `.`/`..`,
  non-empty. `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` must differ from
  `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`.
- Per-status file toggles gate which `LogStatus` values reach the files:
  `FILE_LOGGING_INFO_OUT_PUT` defaults `false`; `FILE_LOGGING_CORE_OUT_PUT`
  and the other five (`MESSAGE`, `SECURITY`, `WARNING`, `ERROR`, `EXCEPTION`)
  default `true`. `CORE` marks rare core lifecycle milestones, so it stays
  visible by default — call-site discipline keeps it unspammed.

## Configuration

Minimal ALL_IN_ONE setup — one `core.log` per date-session:

```bash
export FILE_LOGGING_ENABLED=true
export FILE_LOGGING_BASE_DIRECTORY=./logs
export FILE_LOGGING_MODE=ALL_IN_ONE                 # default; ALL_IN_ONE|PER_TYPE|MIXED, case-insensitive
export FILE_LOGGING_ALL_IN_ONE_FILE_NAME=core.log   # default
```

Per-type variant — one file per enabled status instead of (or in addition to)
the all-in-one file:

```bash
export FILE_LOGGING_MODE=PER_TYPE    # or MIXED to write both per-type and core.log
```

`PER_TYPE` produces `core.log` (for `CORE`), `info.log`, `message.log`,
`security.log`, `warning.log`, `error.log`, `exception.log` inside the
date-session directory — the file name is
`logStatus.name().toLowerCase() + ".log"` (`FileLogSinkModule`).

Full surface with task logs and terminal capture tuned:

```bash
export FILE_LOGGING_ENABLED=true
export FILE_LOGGING_BASE_DIRECTORY=/var/log/my-app
export FILE_LOGGING_MODE=MIXED
export FILE_LOGGING_ALL_IN_ONE_FILE_NAME=app.log
export FILE_LOGGING_TERMINAL_CAPTURE=true                          # default: raw console transcript
export FILE_LOGGING_TERMINAL_SESSION_FILE_NAME=terminal-session.log # default; must differ from app.log
export FILE_LOGGING_TASK_LOGS_ENABLED=true                         # default; tasks/<slug>.log + .perf.log
export FILE_LOGGING_TASKS_DIRECTORY_NAME=tasks                     # default
export FILE_LOGGING_CORE_OUT_PUT=true
export FILE_LOGGING_INFO_OUT_PUT=true    # opt INFO into files (default false)
export FILE_LOGGING_MESSAGE_OUT_PUT=true
export FILE_LOGGING_SECURITY_OUT_PUT=true
export FILE_LOGGING_WARNING_OUT_PUT=true
export FILE_LOGGING_ERROR_OUT_PUT=true
export FILE_LOGGING_EXCEPTION_OUT_PUT=true
```

## Expected tree

```text
/var/log/my-app/
└── my-app-2026.12.16-091500/            # app-session directory (created once, never renamed)
    ├── current-run/                     # in-progress date-session
    │   ├── app.log                      # all-in-one file (ALL_IN_ONE / MIXED)
    │   ├── core.log … exception.log     # per-type files (PER_TYPE / MIXED; core.log = CORE)
    │   ├── terminal-session.log         # raw console transcript
    │   └── tasks/                       # per-task logs (execution engine only)
    │       ├── fetch-klines.log
    │       └── fetch-klines.perf.log
    └── 2026.12.15-01/                    # finalized date-session after graceful shutdown
        └── …same file set…
```

## Verification

- Invalid values fail the `FILE_LOGGING_MODULE` build (`ERROR`, "Failed to
  build the FILE_LOGGING_MODULE module.") — an unparsable boolean, a mode other
  than the three accepted values, an invalid file/directory name, or a missing
  base directory while enabled.
- `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` equal to the all-in-one file name is
  rejected explicitly.
- Changing a lifecycle variable through `$ rb-modules` stops and restarts file
  logging with a fresh app-session/date-session tree; output-toggle-only
  changes push into the live sink without a restart — see
  [FileLogging.md](../FileLogging.md#rebuild-behavior--rb-modules).
- Review what was produced with `$ log-sessions` / `$ log-audit` — see
  [log-sessions-audit.md](log-sessions-audit.md).

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
