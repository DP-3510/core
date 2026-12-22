# TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS

## Name

`TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS`

## Type

**Integer** — `>= 1` (milliseconds).

## Category

Terminal configuration (line editor)

## Required when

Optional in Phase 1.

## Default

`100`

## Purpose

Bounds how long the line editor waits for the remainder of a split escape
sequence (arrow keys, Delete, function keys) after reading its leading byte.
Escape sequences frequently arrive split across reads; the editor holds the
partial sequence for at most this grace period — implemented as a bounded poll
inside the input monitor, never a blocking read — before treating the leading
byte as a lone `ESC` (a documented no-op) and pushing any non-matching
follow-up bytes back into the stream. The bound also caps how long a pasted
or stuck partial sequence can stall input processing.

`TerminalInputStreamModule.resolveEscapeSequenceTimeoutMs()` reads the latched
`TerminalConfigurationsModule` lazily per escape read; an absent module or a
non-positive resolved value reproduces the built-in default (`100`).

An invalid non-empty value (`< 1`) fails the terminal-configurations module
build, which fails the Phase-1 bootstrap.

## Example

```bash
export TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS=250
```

## Used by

| Class | Method |
|-------|--------|
| `TerminalConfigurationsModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseInt()` |
| `TerminalConfigurationsModule` | `TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS` field |
| `TerminalInputStreamModule` | `resolveEscapeSequenceTimeoutMs()` — lazy resolution; split-escape grace bound |

## Stored in

`TerminalConfigurationsModule.TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS` (module key
`terminal-configurations-module`); readable via
`ModuleManager.getModule(TerminalConfigurationsModule.class)` and printed by
`$ term-stats`.

## Related variables

- [TERMINAL_HISTORY_MAX_SIZE.md](TERMINAL_HISTORY_MAX_SIZE.md) — line-editor history cap
- [TERMINAL_COMPLETION_MAX_ROWS.md](TERMINAL_COMPLETION_MAX_ROWS.md) — rendered completion row cap

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
