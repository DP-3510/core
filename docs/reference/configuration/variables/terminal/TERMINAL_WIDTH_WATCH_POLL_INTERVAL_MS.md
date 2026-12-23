# TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS

## Name

`TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS`

## Type

**Integer** — must be `>= 100`; as a `TerminalConfigurationsModule` knob an
invalid or smaller non-empty value fails the module build (all-or-nothing
parse).

## Category

Terminal width watch — probe cadence of the opt-in resize watcher.

## Required when

Optional; only consumed when `TERMINAL_WIDTH_WATCH_ENABLED=true`.

## Default

`2000`

## Purpose

Poll cadence (milliseconds) of `TerminalWidthWatcherModule`: each tick runs
one `stty size` probe through `TerminalWidthProbeModule` and, when the probed
width differs from the width latched on the `ConsoleControllerModule`, calls
`refreshTerminalWidth()` — the same hook host-driven callers use. The floor
is deliberately stricter than the `>= 1` sibling knobs: every tick spawns a
subprocess, so a sub-100 ms cadence would be a busy probe loop. Failed probes
keep the last known width, are reported once per failure streak, and are
retried on the next tick — a transient `stty` failure never disables the
watcher and never fails anything.

This is the **twelfth `TerminalConfigurationsModule` knob**:
`TerminalConfigurationsModuleBuilder` parses it once at module build and the
value latches on the module POJO — an `$ env-edit` reaches it through
`$ rb-modules` and applies to the NEXT `TerminalModule.start()`.

## Overflow policy

**Fail-fast on build, bounded at runtime.** Values `< 100` (including `0` and
negatives) fail the all-or-nothing module build. At runtime the watcher is a
single daemon thread sleeping the interval between probes — interrupt-driven,
no busy-spin — and `stop()` never blocks.

## Example

```bash
export TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS=1000
```

## Used by

| Class | Method |
|-------|--------|
| `TerminalConfigurationsModuleBuilder` | `build()` — parses through `LxEnvironmentInt.parseInt()`; rejects values `< 100` (fails the module build, all-or-nothing) |
| `TerminalModule` | `maybeStartTerminalWidthWatcher()` — passes the latched value to `TerminalWidthWatcherModule` |
| `TerminalWidthWatcherModule` | `start()` — rejects intervals below the 100 ms floor; the loop sleeps this interval between probes |
| `TerminalStatsCommand` | `$ term-stats` prints the effective value in the "Terminal configuration" section |

## Stored in

`TerminalConfigurationsModule.TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS`
(build-time latch); consumed once per `TerminalModule.start()`.

**Last verified:** 2.0.0 — 2026-12-23
