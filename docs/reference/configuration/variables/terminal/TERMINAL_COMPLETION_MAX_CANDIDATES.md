# TERMINAL_COMPLETION_MAX_CANDIDATES

## Name

`TERMINAL_COMPLETION_MAX_CANDIDATES`

## Type

**Integer** — `>= 1`.

## Category

Terminal configuration (line editor)

## Required when

Optional in Phase 1.

## Default

`64`

## Purpose

Bounds the total number of completion candidates `TerminalCompletionProviderModule`
collects for one TAB press, across all candidate sources (command names, arg
names, arg values, meta-flag tokens). The bound is enforced provider-side so a
pathological registry or arg spec cannot make a single completion scan
unbounded; the rendered list is further capped by
`TERMINAL_COMPLETION_MAX_ROWS`.

`TerminalCompletionProviderModule.resolveMaxCandidates()` reads the latched
`TerminalConfigurationsModule` lazily per completion request; an absent module
or a non-positive resolved value reproduces the built-in default (`64`).

An invalid non-empty value (`< 1`) fails the terminal-configurations module
build, which fails the Phase-1 bootstrap.

## Example

```bash
export TERMINAL_COMPLETION_MAX_CANDIDATES=128
```

## Used by

| Class | Method |
|-------|--------|
| `TerminalConfigurationsModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseInt()` |
| `TerminalConfigurationsModule` | `TERMINAL_COMPLETION_MAX_CANDIDATES` field |
| `TerminalCompletionProviderModule` | `resolveMaxCandidates()` — lazy resolution; candidate collection bound |

## Stored in

`TerminalConfigurationsModule.TERMINAL_COMPLETION_MAX_CANDIDATES` (module key
`terminal-configurations-module`); readable via
`ModuleManager.getModule(TerminalConfigurationsModule.class)` and printed by
`$ term-stats`.

## Related variables

- [TERMINAL_COMPLETION_MAX_ROWS.md](TERMINAL_COMPLETION_MAX_ROWS.md) — rendered completion row cap
- [TERMINAL_MAX_SEGMENT_TOKENS.md](TERMINAL_MAX_SEGMENT_TOKENS.md) — parser token cap per segment

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
