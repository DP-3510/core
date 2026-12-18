# TERMINAL_PROGRESS_MIN_LINE_WIDTH

## Name

`TERMINAL_PROGRESS_MIN_LINE_WIDTH`

## Type

**Integer** — `>= 71` (the layout floor
`FIXED_COLUMNS_OVERHEAD` `53` + `MIN_BAR_WIDTH` `10` + `MIN_DESCRIPTION_WIDTH`
`8`; smaller values would degenerate the line layout into negative bar width).

## Category

Progress configuration (terminal rendering)

## Required when

Optional in Phase 1.

## Default

`71`

## Purpose

Smallest width in columns a rendered terminal-progress line may occupy.
`TerminalProgressLineBuilderModule.resolveMinLineWidth()` reads the latched
`ProgressModule` lazily at every use; an absent module or a non-positive
resolved value reproduces the public `MIN_LINE_WIDTH` constant (`71`).

The line builder clamps every computed line width into the
`[MIN_LINE_WIDTH, MAX_LINE_WIDTH]` window before laying out the fixed columns,
the bar, and the description cells.

An invalid non-empty value (`< 71`) fails the progress module build, which
fails the Phase-1 bootstrap.

## Example

```bash
export TERMINAL_PROGRESS_MIN_LINE_WIDTH=80
```

## Used by

| Class | Method |
|-------|--------|
| `ProgressModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseInt()`, validates against the layout floor |
| `ProgressModule` | `TERMINAL_PROGRESS_MIN_LINE_WIDTH` field |
| `TerminalProgressLineBuilderModule` | `resolveMinLineWidth()` — lazy resolution; lower bound of the line-width clamp |

## Stored in

`ProgressModule.TERMINAL_PROGRESS_MIN_LINE_WIDTH` (module key
`progress-module`); readable via `ModuleManager.getModule(ProgressModule.class)`.

## Related variables

- [TERMINAL_PROGRESS_MAX_LINE_WIDTH.md](TERMINAL_PROGRESS_MAX_LINE_WIDTH.md) — widest rendered progress line (must be `>=` this value)
- [TERMINAL_PROGRESS_DEFAULT_WIDTH.md](TERMINAL_PROGRESS_DEFAULT_WIDTH.md) — fallback terminal width

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
