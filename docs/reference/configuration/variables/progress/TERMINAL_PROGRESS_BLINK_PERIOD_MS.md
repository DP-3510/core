# TERMINAL_PROGRESS_BLINK_PERIOD_MS

## Name

`TERMINAL_PROGRESS_BLINK_PERIOD_MS`

## Type

**Integer** — `>= 1` (milliseconds).

## Category

Progress configuration (terminal rendering)

## Required when

Optional in Phase 1.

## Default

`500`

## Purpose

Blink period in milliseconds of the frontier cell in an interactive
terminal-progress line. All live progress sessions share ONE process-wide
blink clock (`TerminalProgressBlinkClockModule`): a single daemon ticker
resolves the latched `ProgressModule` lazily on every tick, and every
subscribed session flips its frontier cell in the same phase — there are no
per-session blink threads. An absent module or a non-positive resolved value
reproduces the built-in `500` ms fail-safe. Set it to `1` to effectively
disable the visible blink.

An invalid non-empty value (`< 1`) fails the progress module build, which
fails the Phase-1 bootstrap.

## Example

```bash
export TERMINAL_PROGRESS_BLINK_PERIOD_MS=250
```

## Used by

| Class | Method |
|-------|--------|
| `ProgressModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseInt()` |
| `ProgressModule` | `TERMINAL_PROGRESS_BLINK_PERIOD_MS` field |
| `TerminalProgressBlinkClockModule` | `resolveBlinkPeriodMillis()` — lazy resolution; shared frontier-cell blink cadence |

## Stored in

`ProgressModule.TERMINAL_PROGRESS_BLINK_PERIOD_MS` (module key
`progress-module`); readable via `ModuleManager.getModule(ProgressModule.class)`.

## Related variables

- [TERMINAL_PROGRESS_MAX_VISIBLE_ROWS.md](TERMINAL_PROGRESS_MAX_VISIBLE_ROWS.md) — composite footer block row cap

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
