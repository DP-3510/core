# TERMINAL_COMMAND_TRACKER_MAX_ENTRIES

## Name

`TERMINAL_COMMAND_TRACKER_MAX_ENTRIES`

## Type

**Integer** — `>= 1`.

## Category

Terminal configuration (command-line engine)

## Required when

Optional in Phase 1.

## Default

`64`

## Purpose

Bounds the `TerminalCommandControllerModule` invocationId→command-thread
tracking maps used to dispatch chain segments and await their completion
(`awaitCommandCompletion`). Entries are retained until the segment's
completion is consumed; the cap prevents unbounded growth when commands
complete without a consumer or a chain is abandoned mid-flight — eviction is
counted and logged rather than silent. Programmatic `invokeCommand` callers
that never await still leave bounded residue only.

`TerminalCommandControllerModule.resolveTrackerMaxEntries()` reads the latched
`TerminalConfigurationsModule` lazily on tracker writes; an absent module or a
non-positive resolved value reproduces the built-in default (`64`).

An invalid non-empty value (`< 1`) fails the terminal-configurations module
build, which fails the Phase-1 bootstrap.

## Example

```bash
export TERMINAL_COMMAND_TRACKER_MAX_ENTRIES=128
```

## Used by

| Class | Method |
|-------|--------|
| `TerminalConfigurationsModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseInt()` |
| `TerminalConfigurationsModule` | `TERMINAL_COMMAND_TRACKER_MAX_ENTRIES` field |
| `TerminalCommandControllerModule` | `resolveTrackerMaxEntries()` — lazy resolution; tracker-map bound |

## Stored in

`TerminalConfigurationsModule.TERMINAL_COMMAND_TRACKER_MAX_ENTRIES` (module key
`terminal-configurations-module`); readable via
`ModuleManager.getModule(TerminalConfigurationsModule.class)` and printed by
`$ term-stats`.

## Related variables

- [TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS.md](TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS.md) — per-segment completion timeout
- [TERMINAL_MAX_CHAIN_SEGMENTS.md](TERMINAL_MAX_CHAIN_SEGMENTS.md) — chain-length cap

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
