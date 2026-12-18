# TERMINAL_PROGRESS_NAME_MAX_LENGTH

## Name

`TERMINAL_PROGRESS_NAME_MAX_LENGTH`

## Type

**Integer** — `>= 1`.

## Category

Progress configuration (terminal rendering)

## Required when

Optional in Phase 1.

## Default

`24`

## Purpose

Maximum width in characters of the progress-name column in a rendered
terminal-progress line. `TerminalProgressLineBuilderModule.resolveNameMaxLength()`
reads the latched `ProgressModule` lazily at every use; an absent module or a
non-positive resolved value reproduces the public `PROGRESS_NAME_MAX_LENGTH`
constant (`24`). Longer session names are truncated to fit the column.

An invalid non-empty value (`< 1`) fails the progress module build, which
fails the Phase-1 bootstrap.

## Example

```bash
export TERMINAL_PROGRESS_NAME_MAX_LENGTH=32
```

## Used by

| Class | Method |
|-------|--------|
| `ProgressModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseInt()` |
| `ProgressModule` | `TERMINAL_PROGRESS_NAME_MAX_LENGTH` field |
| `TerminalProgressLineBuilderModule` | `resolveNameMaxLength()` — lazy resolution; name-column width cap |

## Stored in

`ProgressModule.TERMINAL_PROGRESS_NAME_MAX_LENGTH` (module key
`progress-module`); readable via `ModuleManager.getModule(ProgressModule.class)`.

## Related variables

- [TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH.md](TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH.md) — description column cap
- [TERMINAL_PROGRESS_MIN_LINE_WIDTH.md](TERMINAL_PROGRESS_MIN_LINE_WIDTH.md) — smallest rendered progress line

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
