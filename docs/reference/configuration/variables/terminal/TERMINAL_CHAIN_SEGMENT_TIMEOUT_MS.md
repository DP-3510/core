# TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS

## Name

`TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS`

## Type

**Integer** — `>= 1` (milliseconds).

## Category

Terminal configuration (command-line engine)

## Required when

Optional in Phase 1.

## Default

`300000` (5 minutes)

## Purpose

Bounds how long the chain executor waits for one segment's command to complete
before treating the segment as timed out. Each `&&`/`&&*` chain segment runs
on its own dedicated thread; the executor awaits completion via
`LxCommandControllerInt.awaitCommandCompletion(invocation, timeoutMs)` with
this value. A timed-out segment reports failure, which gates a following `&&`
segment (skipped) while `&&*` still runs. The bound exists so a wedged
command cannot stall the chain — and the single interactive terminal slot —
forever.

`TerminalChainExecutorModule.resolveChainSegmentTimeoutMillis()` reads the
latched `TerminalConfigurationsModule` lazily per chain; an absent module or a
non-positive resolved value reproduces the built-in default (`300000`).

An invalid non-empty value (`< 1`) fails the terminal-configurations module
build, which fails the Phase-1 bootstrap.

## Example

```bash
export TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS=60000
```

## Used by

| Class | Method |
|-------|--------|
| `TerminalConfigurationsModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseInt()` |
| `TerminalConfigurationsModule` | `TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS` field |
| `TerminalChainExecutorModule` | `resolveChainSegmentTimeoutMillis()` — lazy resolution; per-segment `awaitCommandCompletion` timeout |

## Stored in

`TerminalConfigurationsModule.TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS` (module key
`terminal-configurations-module`); readable via
`ModuleManager.getModule(TerminalConfigurationsModule.class)` and printed by
`$ term-stats`.

## Related variables

- [TERMINAL_MAX_CHAIN_SEGMENTS.md](TERMINAL_MAX_CHAIN_SEGMENTS.md) — chain-length cap
- [TERMINAL_COMMAND_TRACKER_MAX_ENTRIES.md](TERMINAL_COMMAND_TRACKER_MAX_ENTRIES.md) — bounded invocationId dispatch map

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
