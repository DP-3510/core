# TERMINAL_PROGRESS_DEFAULT_WIDTH

## Name

`TERMINAL_PROGRESS_DEFAULT_WIDTH`

## Type

**Integer** — `>= 1`.

## Category

Progress configuration (terminal rendering)

## Required when

Optional in Phase 1.

## Default

`240`

## Purpose

Fallback terminal width in columns used when no live terminal-width probe is
available. `TerminalProgressLineBuilderModule.resolveDefaultTerminalWidth()`
reads the latched `ProgressModule` lazily at every use, so consumers honor
the env value even when they were constructed before the module was built;
an absent module or a non-positive resolved value reproduces the public
`DEFAULT_TERMINAL_WIDTH` constant (`240`).

The width feeds `SimpleTerminalProgressRendererModule` construction,
`TerminalProgressModule` fallback/final line rendering, and
`TerminalProgressDisplayControllerModule` width allocation when the backend
renderer reports no usable width.

An invalid non-empty value (`< 1`) fails the progress module build, which
fails the Phase-1 bootstrap.

## Example

```bash
export TERMINAL_PROGRESS_DEFAULT_WIDTH=200
```

## Used by

| Class | Method |
|-------|--------|
| `ProgressModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseInt()` |
| `ProgressModule` | `TERMINAL_PROGRESS_DEFAULT_WIDTH` field |
| `TerminalProgressLineBuilderModule` | `resolveDefaultTerminalWidth()` — lazy resolution |
| `TerminalProgressModule` | renderer construction and fallback line rendering |
| `TerminalProgressDisplayControllerModule` | width allocation fallback |

## Stored in

`ProgressModule.TERMINAL_PROGRESS_DEFAULT_WIDTH` (module key
`progress-module`); readable via `ModuleManager.getModule(ProgressModule.class)`.

## Related variables

- [TERMINAL_PROGRESS_MIN_WIDTH.md](TERMINAL_PROGRESS_MIN_WIDTH.md) — minimum console width for the interactive renderer
- [TERMINAL_PROGRESS_MIN_LINE_WIDTH.md](TERMINAL_PROGRESS_MIN_LINE_WIDTH.md) / [TERMINAL_PROGRESS_MAX_LINE_WIDTH.md](TERMINAL_PROGRESS_MAX_LINE_WIDTH.md) — rendered progress-line width bounds

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
