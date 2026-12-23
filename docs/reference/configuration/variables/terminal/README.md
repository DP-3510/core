# Terminal variables (`TERMINAL_*`)

One file per environment variable consumed by `TerminalConfigurationsModuleBuilder`
— process-wide tuning for the interactive terminal line editor and the
command-line engine: history and completion bounds, escape-sequence grace,
chain/parser caps, approval attempts, per-segment timeout, and the bounded
command-tracker map — plus `TERMINAL_MAX_CONCURRENT_COMMANDS`, the tenth module
knob: the dispatch concurrency cap owned by `TerminalConcurrencyGateModule`,
which live-resolves the same env name per dispatch so an `$ env-edit` applies
without a rebuild — plus the known-issues ws-b width-watch pair
(`TERMINAL_WIDTH_WATCH_ENABLED` / `TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS`),
the eleventh and twelfth module knobs gating the opt-in
`TerminalWidthWatcherModule` resize daemon. All module variables are
optional; an absent
`TerminalConfigurationsModule` (bare/test bootstrap) reproduces the
hardcoded defaults exactly.

The canonical index with types, defaults, and validation gates is the
["Terminal configuration" section of ../README.md](../README.md); this page is
the directory-level map of the same files.

Controls only operator-facing knobs; the presentation knobs of the progress
footer stay in `ProgressModule` under the `TERMINAL_PROGRESS_*` prefix —
see [../progress/README.md](../progress/README.md). Every consumer resolves the
latched module lazily at use time via
`ModuleManager.getModule(TerminalConfigurationsModule.class)` with an
absent-module default, so consumers built before the module was installed
still honor the same fallback values.

| Variable | Default | File |
|----------|---------|------|
| `TERMINAL_HISTORY_MAX_SIZE` | `100` | [TERMINAL_HISTORY_MAX_SIZE.md](TERMINAL_HISTORY_MAX_SIZE.md) |
| `TERMINAL_COMPLETION_MAX_ROWS` | `8` | [TERMINAL_COMPLETION_MAX_ROWS.md](TERMINAL_COMPLETION_MAX_ROWS.md) |
| `TERMINAL_COMPLETION_MAX_CANDIDATES` | `64` | [TERMINAL_COMPLETION_MAX_CANDIDATES.md](TERMINAL_COMPLETION_MAX_CANDIDATES.md) |
| `TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS` | `100` | [TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS.md](TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS.md) |
| `TERMINAL_MAX_CHAIN_SEGMENTS` | `16` | [TERMINAL_MAX_CHAIN_SEGMENTS.md](TERMINAL_MAX_CHAIN_SEGMENTS.md) |
| `TERMINAL_MAX_SEGMENT_TOKENS` | `64` | [TERMINAL_MAX_SEGMENT_TOKENS.md](TERMINAL_MAX_SEGMENT_TOKENS.md) |
| `TERMINAL_APPROVAL_MAX_ATTEMPTS` | `3` | [TERMINAL_APPROVAL_MAX_ATTEMPTS.md](TERMINAL_APPROVAL_MAX_ATTEMPTS.md) |
| `TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS` | `300000` | [TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS.md](TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS.md) |
| `TERMINAL_COMMAND_TRACKER_MAX_ENTRIES` | `64` | [TERMINAL_COMMAND_TRACKER_MAX_ENTRIES.md](TERMINAL_COMMAND_TRACKER_MAX_ENTRIES.md) |
| `TERMINAL_MAX_CONCURRENT_COMMANDS` | `32` | [TERMINAL_MAX_CONCURRENT_COMMANDS.md](TERMINAL_MAX_CONCURRENT_COMMANDS.md) |
| `TERMINAL_WIDTH_WATCH_ENABLED` | `false` | [TERMINAL_WIDTH_WATCH_ENABLED.md](TERMINAL_WIDTH_WATCH_ENABLED.md) |
| `TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS` | `2000` | [TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS.md](TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS.md) |

Validation gates: the ten integer module variables must be `>= 1` and the
width-watch poll interval must be `>= 100` (every tick spawns an `stty size`
probe). The twelve
`TerminalConfigurationsModule` values — including
`TERMINAL_MAX_CONCURRENT_COMMANDS` — are parsed all-or-nothing: any invalid
non-empty value fails the terminal-configurations module build, which fails
the Phase-1 bootstrap. The concurrency cap has one extra consumer-side nuance:
`TerminalConcurrencyGateModule` re-reads the same env name live on every
dispatch acquire, so an `$ env-edit` reaches the gate immediately (without
`$ rb-modules`) and an invalid value degrades to the default `32` with a
`WARNING` on that path only — the module field itself still holds the
build-time value.

`$ term-stats` prints every effective `TERMINAL_*` value (the twelve module knobs,
the `TERMINAL_PROGRESS_*` set, and the live concurrency cap plus the in-flight
count); `$ rb-modules` rebuilds the module so module-knob edits take effect at
runtime — the width watcher reads its knobs once per `TerminalModule.start()`,
so watcher edits apply to the next terminal session.

**Loaded in:** Phase 1 (always) — built as the `terminal-configurations-module`
basic module.

**Last verified:** 2.0.0 — 2026-12-23
