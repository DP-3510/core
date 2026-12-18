# TERMINAL_PROGRESS_MAX_VISIBLE_ROWS

## Name

`TERMINAL_PROGRESS_MAX_VISIBLE_ROWS`

## Type

**Integer** — `>= 1`.

## Category

Progress configuration (terminal rendering)

## Required when

Optional in Phase 1.

## Default

`8`

## Purpose

Maximum number of rows the composite terminal-progress footer block may
occupy when nested progress sessions are active.
`TerminalProgressDisplayControllerModule.resolveMaxVisibleRows()` reads the
latched `ProgressModule` lazily at every display update; an absent module or
a non-positive resolved value reproduces the built-in `8` fail-safe. Sessions
beyond the cap are hidden or summarized by the display controller.

An invalid non-empty value (`< 1`) fails the progress module build, which
fails the Phase-1 bootstrap.

## Example

```bash
export TERMINAL_PROGRESS_MAX_VISIBLE_ROWS=12
```

## Used by

| Class | Method |
|-------|--------|
| `ProgressModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseInt()` |
| `ProgressModule` | `TERMINAL_PROGRESS_MAX_VISIBLE_ROWS` field |
| `TerminalProgressDisplayControllerModule` | `resolveMaxVisibleRows()` — lazy resolution; footer-block row cap |

## Stored in

`ProgressModule.TERMINAL_PROGRESS_MAX_VISIBLE_ROWS` (module key
`progress-module`); readable via `ModuleManager.getModule(ProgressModule.class)`.

## Related variables

- [TERMINAL_PROGRESS_BLINK_PERIOD_MS.md](TERMINAL_PROGRESS_BLINK_PERIOD_MS.md) — frontier-cell blink period
- [TERMINAL_PROGRESS_MIN_LINE_WIDTH.md](TERMINAL_PROGRESS_MIN_LINE_WIDTH.md) — smallest rendered progress line

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
