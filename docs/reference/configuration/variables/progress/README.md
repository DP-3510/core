# Progress variables (`TERMINAL_PROGRESS_*`)

One file per environment variable consumed by `ProgressModuleBuilder` —
process-wide presentation tuning for the `tools/progress` engine: terminal
widths, column caps, blink period, and the visible-row cap. All variables are
optional; an absent `ProgressModule` (bare/test bootstrap) reproduces the
previous hardcoded defaults exactly.

The canonical index with types, defaults, and validation gates is the
[consolidated configuration reference](../../README.md); the
per-variable directory index is [../README.md](../README.md). Consumers:
`TerminalProgressLineBuilderModule` layout resolvers,
`TerminalProgressBlinkClockModule` blink-period resolution (shared process-wide clock), and
`TerminalProgressDisplayControllerModule` visible-row capping.

Controls only user-facing layout/rendering knobs; the derived layout
internals of `TerminalProgressLineBuilderModule` (`FIXED_COLUMNS_OVERHEAD`,
`WRAP_SAFETY_MARGIN`, `PROGRESS_PERCENT_WIDTH`, `PROGRESS_ETA_WIDTH`,
`MIN_BAR_WIDTH`, `MIN_DESCRIPTION_WIDTH`) stay compile-time constants
because they are layout math, not operator tuning.

| Variable | Default | File |
|----------|---------|------|
| `TERMINAL_PROGRESS_IS_CUSTOM` | `true` | [TERMINAL_PROGRESS_IS_CUSTOM.md](TERMINAL_PROGRESS_IS_CUSTOM.md) |
| `TERMINAL_PROGRESS_DEFAULT_WIDTH` | `240` | [TERMINAL_PROGRESS_DEFAULT_WIDTH.md](TERMINAL_PROGRESS_DEFAULT_WIDTH.md) |
| `TERMINAL_PROGRESS_MIN_WIDTH` | `13` | [TERMINAL_PROGRESS_MIN_WIDTH.md](TERMINAL_PROGRESS_MIN_WIDTH.md) |
| `TERMINAL_PROGRESS_MIN_LINE_WIDTH` | `71` | [TERMINAL_PROGRESS_MIN_LINE_WIDTH.md](TERMINAL_PROGRESS_MIN_LINE_WIDTH.md) |
| `TERMINAL_PROGRESS_MAX_LINE_WIDTH` | `360` | [TERMINAL_PROGRESS_MAX_LINE_WIDTH.md](TERMINAL_PROGRESS_MAX_LINE_WIDTH.md) |
| `TERMINAL_PROGRESS_NAME_MAX_LENGTH` | `24` | [TERMINAL_PROGRESS_NAME_MAX_LENGTH.md](TERMINAL_PROGRESS_NAME_MAX_LENGTH.md) |
| `TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH` | `48` | [TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH.md](TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH.md) |
| `TERMINAL_PROGRESS_BLINK_PERIOD_MS` | `500` | [TERMINAL_PROGRESS_BLINK_PERIOD_MS.md](TERMINAL_PROGRESS_BLINK_PERIOD_MS.md) |
| `TERMINAL_PROGRESS_MAX_VISIBLE_ROWS` | `8` | [TERMINAL_PROGRESS_MAX_VISIBLE_ROWS.md](TERMINAL_PROGRESS_MAX_VISIBLE_ROWS.md) |

Validation gates: every variable must be `>= 1`;
`TERMINAL_PROGRESS_MIN_LINE_WIDTH` must additionally be `>= 71` (the layout
floor `FIXED_COLUMNS_OVERHEAD + MIN_BAR_WIDTH + MIN_DESCRIPTION_WIDTH`);
`TERMINAL_PROGRESS_MAX_LINE_WIDTH` must be `>= TERMINAL_PROGRESS_MIN_LINE_WIDTH`.
Invalid non-empty values fail the progress module build, which fails the
Phase-1 bootstrap.

**Loaded in:** Phase 1 (always) — built as the `progress-module` basic module.

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
