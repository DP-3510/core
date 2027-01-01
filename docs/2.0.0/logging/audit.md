# Auditing log sessions

The audit surface is a **two-command pair** that mirrors the two-level log tree: first list the
auditable app-session directories, then pick one and audit its files. Both commands are terminal
commands — run them inside the interactive `$` prompt.

## The workflow

```text
$ log-sessions        # 1. list auditable app-session directories (read-only)
$ log-audit           # 2. interactively pick a session, then audit its log files
```

### `$ log-sessions` — list sessions

A non-interactive, read-only scan of `FILE_LOGGING_BASE_DIRECTORY` that prints one strict table,
newest first:

```text
=== Log sessions ===

NAME                                  STARTED            SESSIONS  ACTIVE  FILES  SIZE
market-data-collector-2026.12.15-0    2026.12.15-143052  2         yes     14     412.5 KB
app-2026.12.14-0                      2026.12.14-091530  1         no      8      96.2 KB
```

Columns: `NAME` (app-session directory), `STARTED` (session instant — parsed from legacy timestamp names, directory mtime for index-named sessions), `SESSIONS`
(finalized `yyyy.MM.dd-NN` / `!yyyy.MM.dd-NN` date-sessions inside), `ACTIVE` (`yes` when a
`current-run[-N]` is present), `FILES`/`SIZE` (recursive `*.log` count and total size, capped at
10 000 files with a warning). Only directories matching the app-session naming rules are
candidates — flat-layout folders from pre-2.0.0 builds are never listed. File logging must be
enabled with a configured base directory, or the command aborts with an error.

### `$ log-audit` — pick and audit

An interactive command (`LxCommandInt`) that:

1. runs the same app-session scan — auto-selects a single session, otherwise prints the numbered
   table and prompts `Select log session [1-N] or 'cancel':`;
2. resolves the date-session inside it — live controller run directory wins, then in-progress
   `current-run[-N]`, then archived date-sessions (several archived sessions, the crash-recovery
   edge, get a second `Select log date-session` picker); both prompts accept `cancel`/`quit` and
   allow three invalid attempts;
3. audits the selected date-session under a per-file `log-audit` progress bar and prints the five
   report sections (`Files`, `Levels`, `Error intervals`, `Timeline`, `Top messages`). `$ interrupt`
   stops the scan and finishes with a partial-results warning.

## What gets audited

For the resolved date-session directory:

- session-root files follow `FILE_LOGGING_MODE` — `ALL_IN_ONE`/`MIXED` audit only the all-in-one
  file, `PER_TYPE` audits every root `*.log` (per-type files would double-count in the combined
  modes);
- **every subdirectory is scanned recursively** — `tasks/<slug>.log` and `tasks/<slug>.perf.log`
  are always included regardless of mode;
- `terminal-session.log` is excluded at any depth (raw console transcript, not status entries);
- `Files` `NAME` paths are relative to the date-session directory, e.g. `info.log`,
  `tasks/fetch-klines.log`.

## Related

- [usage/logging-and-diagnostics.md](../usage/logging-and-diagnostics.md#auditing-log-sessions) —
  full interaction flow, sample transcripts, and edge cases (the canonical page)
- [components/FileLogging.md](../components/FileLogging.md#auditing-log-sessions) — resolver and
  `selectLogFiles` contract
- [components/TaskLogging.md](../components/TaskLogging.md#audit-interplay) — how `tasks/` files
  feed the audit report
- [terminal/README.md](../terminal/README.md#built-in-commands) — command reference rows for both
  commands
