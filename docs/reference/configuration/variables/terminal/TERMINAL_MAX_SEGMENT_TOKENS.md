# TERMINAL_MAX_SEGMENT_TOKENS

## Name

`TERMINAL_MAX_SEGMENT_TOKENS`

## Type

**Integer** — `>= 1`.

## Category

Terminal configuration (command-line engine)

## Required when

Optional in Phase 1.

## Default

`64`

## Purpose

Caps the number of raw tokens a single chain segment may contain after `\`
line-continuation joining and whitespace tokenization (no quoting). Tokens
include the command name, declared/undeclared arguments, and meta-flag tokens;
meta flags are stripped before argument binding but still count toward the
raw-token cap enforced during tokenization.

`TerminalCommandLineParserModule.resolveMaxSegmentTokens()` reads the latched
`TerminalConfigurationsModule` lazily per parse; an absent module or a
non-positive resolved value reproduces the built-in default (`64`). A segment
exceeding the cap is rejected at parse time with an `invalid` session-input
capture.

An invalid non-empty value (`< 1`) fails the terminal-configurations module
build, which fails the Phase-1 bootstrap.

## Example

```bash
export TERMINAL_MAX_SEGMENT_TOKENS=128
```

## Used by

| Class | Method |
|-------|--------|
| `TerminalConfigurationsModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseInt()` |
| `TerminalConfigurationsModule` | `TERMINAL_MAX_SEGMENT_TOKENS` field |
| `TerminalCommandLineParserModule` | `resolveMaxSegmentTokens()` — lazy resolution; per-segment token cap |

## Stored in

`TerminalConfigurationsModule.TERMINAL_MAX_SEGMENT_TOKENS` (module key
`terminal-configurations-module`); readable via
`ModuleManager.getModule(TerminalConfigurationsModule.class)` and printed by
`$ term-stats`.

## Related variables

- [TERMINAL_MAX_CHAIN_SEGMENTS.md](TERMINAL_MAX_CHAIN_SEGMENTS.md) — chain-length cap
- [TERMINAL_COMPLETION_MAX_CANDIDATES.md](TERMINAL_COMPLETION_MAX_CANDIDATES.md) — completion candidate bound

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
