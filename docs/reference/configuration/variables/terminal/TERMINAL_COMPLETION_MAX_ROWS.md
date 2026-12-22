# TERMINAL_COMPLETION_MAX_ROWS

## Name

`TERMINAL_COMPLETION_MAX_ROWS`

## Type

**Integer** — `>= 1`.

## Category

Terminal configuration (line editor)

## Required when

Optional in Phase 1.

## Default

`8`

## Purpose

Caps how many candidate rows the TAB-completion list renders under the prompt.
When more candidates match the current token, the list is truncated to this
many rows and a trailing overflow marker (`… +N more`) reports the remainder;
the cap exists so completion output can never flood the terminal or collide
with the live progress footer block.

`TerminalInputStreamModule.resolveCompletionMaxRows()` reads the latched
`TerminalConfigurationsModule` lazily each time a completion list is built; an
absent module or a non-positive resolved value reproduces the built-in default
(`8`). The provider-side candidate bound is the separate
`TERMINAL_COMPLETION_MAX_CANDIDATES` knob.

An invalid non-empty value (`< 1`) fails the terminal-configurations module
build, which fails the Phase-1 bootstrap.

## Example

```bash
export TERMINAL_COMPLETION_MAX_ROWS=12
```

## Used by

| Class | Method |
|-------|--------|
| `TerminalConfigurationsModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseInt()` |
| `TerminalConfigurationsModule` | `TERMINAL_COMPLETION_MAX_ROWS` field |
| `TerminalInputStreamModule` | `resolveCompletionMaxRows()` — lazy resolution; completion-list row cap |

## Stored in

`TerminalConfigurationsModule.TERMINAL_COMPLETION_MAX_ROWS` (module key
`terminal-configurations-module`); readable via
`ModuleManager.getModule(TerminalConfigurationsModule.class)` and printed by
`$ term-stats`.

## Related variables

- [TERMINAL_COMPLETION_MAX_CANDIDATES.md](TERMINAL_COMPLETION_MAX_CANDIDATES.md) — provider-side candidate bound
- [TERMINAL_HISTORY_MAX_SIZE.md](TERMINAL_HISTORY_MAX_SIZE.md) — line-editor history cap

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
