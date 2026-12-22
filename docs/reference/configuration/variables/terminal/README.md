# Terminal variables (`TERMINAL_*`)

One file per environment variable consumed by `TerminalConfigurationsModuleBuilder`
— process-wide tuning for the interactive terminal line editor and the
command-line engine: history and completion bounds, escape-sequence grace,
chain/parser caps, approval attempts, per-segment timeout, and the bounded
command-tracker map. All variables are optional; an absent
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

Validation gates: every variable must be `>= 1`. The nine values are parsed
all-or-nothing — any invalid non-empty value fails the terminal-configurations
module build, which fails the Phase-1 bootstrap.

`$ term-stats` prints every effective `TERMINAL_*` value (these nine plus the
`TERMINAL_PROGRESS_*` set); `$ rb-modules` rebuilds the module so edits take
effect at runtime.

**Loaded in:** Phase 1 (always) — built as the `terminal-configurations-module`
basic module.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
