# TERMINAL_MAX_CHAIN_SEGMENTS

## Name

`TERMINAL_MAX_CHAIN_SEGMENTS`

## Type

**Integer** — `>= 1`.

## Category

Terminal configuration (command-line engine)

## Required when

Optional in Phase 1.

## Default

`16`

## Purpose

Caps the number of segments a single submitted line may chain into via the
`&&` (run next only on success) and `&&*` (always run next) operators.
`TerminalCommandLineParserModule.resolveMaxChainSegments()` reads the latched
`TerminalConfigurationsModule` lazily per parse; an absent module or a
non-positive resolved value reproduces the built-in default (`16`). A line
exceeding the cap is rejected at parse time with an `invalid` session-input
capture — the cap keeps chain execution bounded and prevents a pasted line
from queueing an unbounded number of command segments.

An invalid non-empty value (`< 1`) fails the terminal-configurations module
build, which fails the Phase-1 bootstrap.

## Example

```bash
export TERMINAL_MAX_CHAIN_SEGMENTS=8
```

## Used by

| Class | Method |
|-------|--------|
| `TerminalConfigurationsModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseInt()` |
| `TerminalConfigurationsModule` | `TERMINAL_MAX_CHAIN_SEGMENTS` field |
| `TerminalCommandLineParserModule` | `resolveMaxChainSegments()` — lazy resolution; chain-length cap |

## Stored in

`TerminalConfigurationsModule.TERMINAL_MAX_CHAIN_SEGMENTS` (module key
`terminal-configurations-module`); readable via
`ModuleManager.getModule(TerminalConfigurationsModule.class)` and printed by
`$ term-stats`.

## Related variables

- [TERMINAL_MAX_SEGMENT_TOKENS.md](TERMINAL_MAX_SEGMENT_TOKENS.md) — per-segment token cap
- [TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS.md](TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS.md) — per-segment completion timeout

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
