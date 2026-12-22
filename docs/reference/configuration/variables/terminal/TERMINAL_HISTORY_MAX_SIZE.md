# TERMINAL_HISTORY_MAX_SIZE

## Name

`TERMINAL_HISTORY_MAX_SIZE`

## Type

**Integer** — `>= 1`.

## Category

Terminal configuration (line editor)

## Required when

Optional in Phase 1.

## Default

`100`

## Purpose

Caps the interactive line-editor history: the number of submitted input lines
retained for Up/Down recall. Every dispatched line is stored once as its
logical text — `$` commands, chained lines, and `\`-continued lines — while
interactive command answers are suppressed from history through the
history-suppression seam, so recall never re-feeds a secret-bearing answer.
Approval-prompt answers are captured to the session file as `approval-answer`
and never enter the editor history either. Consecutive duplicates are
collapsed, so the cap bounds distinct recent lines rather than raw submits.

`TerminalInputStreamModule.resolveHistoryMaxSize()` reads the latched
`TerminalConfigurationsModule` lazily on every history write; an absent module
or a non-positive resolved value reproduces the built-in
`DEFAULT_HISTORY_MAX_SIZE` (`100`).

An invalid non-empty value (`< 1`) fails the terminal-configurations module
build, which fails the Phase-1 bootstrap.

## Example

```bash
export TERMINAL_HISTORY_MAX_SIZE=200
```

## Used by

| Class | Method |
|-------|--------|
| `TerminalConfigurationsModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseInt()` |
| `TerminalConfigurationsModule` | `TERMINAL_HISTORY_MAX_SIZE` field |
| `TerminalInputStreamModule` | `resolveHistoryMaxSize()` — lazy resolution; `HISTORY` trim on submit |

## Stored in

`TerminalConfigurationsModule.TERMINAL_HISTORY_MAX_SIZE` (module key
`terminal-configurations-module`); readable via
`ModuleManager.getModule(TerminalConfigurationsModule.class)` and printed by
`$ term-stats`.

## Related variables

- [TERMINAL_COMPLETION_MAX_ROWS.md](TERMINAL_COMPLETION_MAX_ROWS.md) — rendered TAB-completion row cap
- [TERMINAL_COMPLETION_MAX_CANDIDATES.md](TERMINAL_COMPLETION_MAX_CANDIDATES.md) — provider-side candidate bound

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
