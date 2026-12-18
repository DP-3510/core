# TERMINAL_PROGRESS_MIN_WIDTH

## Name

`TERMINAL_PROGRESS_MIN_WIDTH`

## Type

**Integer** — `>= 1`.

## Category

Progress configuration (terminal rendering)

## Required when

Optional in Phase 1.

## Default

`13`

## Purpose

Minimum console width in columns for the interactive terminal-progress
renderer. `TerminalProgressLineBuilderModule.resolveMinTerminalWidth()`
reads the latched `ProgressModule` lazily at every use; an absent module or
a non-positive resolved value reproduces the public `MIN_TERMINAL_WIDTH`
constant (`13`).

Below this width the interactive renderer falls back to the non-interactive
(simple) rendering path instead of drawing a degenerate progress UI.

An invalid non-empty value (`< 1`) fails the progress module build, which
fails the Phase-1 bootstrap.

## Example

```bash
export TERMINAL_PROGRESS_MIN_WIDTH=20
```

## Used by

| Class | Method |
|-------|--------|
| `ProgressModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseInt()` |
| `ProgressModule` | `TERMINAL_PROGRESS_MIN_WIDTH` field |
| `TerminalProgressLineBuilderModule` | `resolveMinTerminalWidth()` — lazy resolution |

## Stored in

`ProgressModule.TERMINAL_PROGRESS_MIN_WIDTH` (module key `progress-module`);
readable via `ModuleManager.getModule(ProgressModule.class)`.

## Related variables

- [TERMINAL_PROGRESS_DEFAULT_WIDTH.md](TERMINAL_PROGRESS_DEFAULT_WIDTH.md) — fallback terminal width when no probe is available
- [TERMINAL_PROGRESS_MIN_LINE_WIDTH.md](TERMINAL_PROGRESS_MIN_LINE_WIDTH.md) — smallest rendered progress line

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
