# TERMINAL_MAX_CONCURRENT_COMMANDS

## Name

`TERMINAL_MAX_CONCURRENT_COMMANDS`

## Type

**Integer** — must be `>= 1`; as a `TerminalConfigurationsModule` knob an
invalid or smaller non-empty value fails the module build (all-or-nothing
parse). The dispatch gate's own live env read degrades an invalid value to
the default with a `WARNING` instead of failing anything.

## Category

Terminal command engine — process-wide dispatch concurrency cap.

## Required when

Optional.

## Default

`32`

## Purpose

Process-wide cap on simultaneously in-flight terminal command threads and
`&&`/`&&*` chain threads, enforced by the `AtomicInteger` permit counter in
`TerminalConcurrencyGateModule`. Command dispatches
(`TerminalCommandControllerModule.startCommand`) and chain executions
(`TerminalChainExecutorModule.execute`) share the one counter; a running
chain holds one permit for its lifetime plus one per running segment command,
so a saturated cap can transiently starve chain segments — they fail their
segment with an error, never hang.

This is the **tenth `TerminalConfigurationsModule` knob**:
`TerminalConfigurationsModuleBuilder` parses it once at module build and the
value latches on the module POJO like every sibling `TERMINAL_*` knob — an
`$ env-edit` reaches it only after `$ rb-modules`. The live consumer,
`TerminalConcurrencyGateModule.resolveMaxConcurrentCommands()`, additionally
reads the **same env name** directly on every dispatch acquire, so an
`$ env-edit` applies to the gate immediately without a rebuild; both paths
share the env name, the default (`32`), and the `>= 1` rule, so the effective
value is identical for any valid setting.

## Overflow policy

**Fail-fast.** An acquire past the cap returns `false` and the dispatch is
rejected with a clear error `ProcessingResult`; no thread is created without
a permit and work is never queued silently. Permits are released on every
path, including pre-start rollbacks.

## Example

```bash
export TERMINAL_MAX_CONCURRENT_COMMANDS=64
```

## Used by

| Class | Method |
|-------|--------|
| `TerminalConfigurationsModuleBuilder` | `build()` — parses through `LxEnvironmentInt.parseInt()`; rejects values `< 1` (fails the module build, all-or-nothing) |
| `TerminalConcurrencyGateModule` | `tryAcquireCommandPermit()` / `releaseCommandPermit()` / `resolveMaxConcurrentCommands()` — live env read of the same variable per dispatch acquire |
| `TerminalStatsCommand` | `$ term-stats` prints the effective cap and the live in-flight count (`TERMINAL_CONCURRENT_COMMANDS_IN_FLIGHT`) |

## Stored in

`TerminalConfigurationsModule.TERMINAL_MAX_CONCURRENT_COMMANDS` (build-time
latch); the gate re-reads the same env var live per dispatch.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
