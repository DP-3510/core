# TERMINAL_APPROVAL_MAX_ATTEMPTS

## Name

`TERMINAL_APPROVAL_MAX_ATTEMPTS`

## Type

**Integer** — `>= 1`.

## Category

Terminal configuration (command-line engine)

## Required when

Optional in Phase 1.

## Default

`3`

## Purpose

Caps how many malformed or unrecognized answers the command-approval prompt
accepts before the pending invocation is treated as declined. The approval
flow triggers when a dispatched command carries supplied (non-meta)
arguments and was not already approved (for example via the `-y` meta flag);
the operator answers `y`/`yes` to approve, `n`/`no`/`q` or an empty line to
decline, or `--change-args <pairs>` to patch arguments and re-prompt.
Malformed edits and unrecognized answers count toward this cap; successful
`--change-args` edits do not consume attempts.

`TerminalApprovalControllerModule.resolveMaxApprovalAttempts()` reads the
latched `TerminalConfigurationsModule` lazily per approval prompt; an absent
module or a non-positive resolved value reproduces the built-in default (`3`).

An invalid non-empty value (`< 1`) fails the terminal-configurations module
build, which fails the Phase-1 bootstrap.

## Example

```bash
export TERMINAL_APPROVAL_MAX_ATTEMPTS=5
```

## Used by

| Class | Method |
|-------|--------|
| `TerminalConfigurationsModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseInt()` |
| `TerminalConfigurationsModule` | `TERMINAL_APPROVAL_MAX_ATTEMPTS` field |
| `TerminalApprovalControllerModule` | `resolveMaxApprovalAttempts()` — lazy resolution; invalid-answer cap |

## Stored in

`TerminalConfigurationsModule.TERMINAL_APPROVAL_MAX_ATTEMPTS` (module key
`terminal-configurations-module`); readable via
`ModuleManager.getModule(TerminalConfigurationsModule.class)` and printed by
`$ term-stats`.

## Related variables

- [TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS.md](TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS.md) — per-segment completion timeout
- [TERMINAL_MAX_SEGMENT_TOKENS.md](TERMINAL_MAX_SEGMENT_TOKENS.md) — per-segment token cap

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
