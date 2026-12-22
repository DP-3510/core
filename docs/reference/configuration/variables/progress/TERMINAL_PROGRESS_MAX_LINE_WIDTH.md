# TERMINAL_PROGRESS_MAX_LINE_WIDTH

## Name

`TERMINAL_PROGRESS_MAX_LINE_WIDTH`

## Type

**Integer** — `>= TERMINAL_PROGRESS_MIN_LINE_WIDTH`.

## Category

Progress configuration (terminal rendering)

## Required when

Optional in Phase 1.

## Default

`360`

## Purpose

Widest width in columns a rendered terminal-progress line may occupy.
`TerminalProgressLineBuilderModule.resolveMaxLineWidth()` reads the latched
`ProgressModule` lazily at every use; an absent module or a non-positive
resolved value reproduces the public `MAX_LINE_WIDTH` constant (`360`).

The line builder clamps every computed line width into the
`[MIN_LINE_WIDTH, MAX_LINE_WIDTH]` window before laying out the fixed columns,
the bar, and the description cells, so on very wide terminals the progress
line stops growing past this cap.

An invalid non-empty value (`< TERMINAL_PROGRESS_MIN_LINE_WIDTH`) fails the
progress module build, which fails the Phase-1 bootstrap.

## Example

```bash
export TERMINAL_PROGRESS_MAX_LINE_WIDTH=400
```

## Used by

| Class | Method |
|-------|--------|
| `ProgressModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseInt()`, validates `>= MIN_LINE_WIDTH` |
| `ProgressModule` | `TERMINAL_PROGRESS_MAX_LINE_WIDTH` field |
| `TerminalProgressLineBuilderModule` | `resolveMaxLineWidth()` — lazy resolution; upper bound of the line-width clamp |

## Stored in

`ProgressModule.TERMINAL_PROGRESS_MAX_LINE_WIDTH` (module key
`progress-module`); readable via `ModuleManager.getModule(ProgressModule.class)`.

## Related variables

- [TERMINAL_PROGRESS_MIN_LINE_WIDTH.md](TERMINAL_PROGRESS_MIN_LINE_WIDTH.md) — smallest rendered progress line (lower bound)
- [TERMINAL_PROGRESS_DEFAULT_WIDTH.md](TERMINAL_PROGRESS_DEFAULT_WIDTH.md) — fallback terminal width

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
