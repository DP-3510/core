# TERMINAL_WIDTH_WATCH_ENABLED

## Name

`TERMINAL_WIDTH_WATCH_ENABLED`

## Type

**Boolean** — `true` or `false` (case-insensitive); as a
`TerminalConfigurationsModule` knob an invalid non-empty value fails the
module build (all-or-nothing parse).

## Category

Terminal width watch — opt-in built-in resize detection.

## Required when

Optional.

## Default

`false`

## Purpose

Enables the built-in terminal width watcher (`TerminalWidthWatcherModule`).
There is no SIGWINCH hook on the `stty size` probe path, so without this knob
a terminal resize is only picked up when a host calls
`ConsoleControllerModule.refreshTerminalWidth()` (also reachable as
`TerminalInputStreamModule.refreshTerminalWidth()`) itself. With the knob set,
`TerminalModule.start()` engages a bounded daemon thread that polls the width
probe every `TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS` and delegates to the same
`refreshTerminalWidth()` hook when the probed width differs from the latched
one — a changed width repaints a drawn footer under the console lock. The
watcher only engages when a real console controller exists (interactive mode);
simple/non-interactive sessions have no probed width to watch. A watcher
failure is logged and never fails the terminal start.

This is the **eleventh `TerminalConfigurationsModule` knob**:
`TerminalConfigurationsModuleBuilder` parses it once at module build and the
value latches on the module POJO like every sibling `TERMINAL_*` knob — an
`$ env-edit` reaches it through `$ rb-modules` and applies to the NEXT
`TerminalModule.start()` (a running watcher is not reconfigured live).

## Overflow policy

**Fail-fast on engagement.** `start()` is single-flight (a second call reports
`data=false`), the poll interval is floored at 100 ms, and `stop()` is
idempotent and non-blocking — the daemon exits its interruptible sleep and is
released by `TerminalModule.stop()` and the shutdown teardown walk.

## Example

```bash
export TERMINAL_WIDTH_WATCH_ENABLED=true
export TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS=2000
```

## Used by

| Class | Method |
|-------|--------|
| `TerminalConfigurationsModuleBuilder` | `build()` — parses through `LxEnvironmentInt.parseBoolean()`; rejects non-boolean values (fails the module build, all-or-nothing) |
| `TerminalModule` | `maybeStartTerminalWidthWatcher()` — resolves the latched module at `start()`; absent module reproduces the disabled default |
| `TerminalWidthWatcherModule` | `start()` / `stop()` — the daemon lifecycle |
| `TerminalStatsCommand` | `$ term-stats` prints the effective value in the "Terminal configuration" section |

## Stored in

`TerminalConfigurationsModule.TERMINAL_WIDTH_WATCH_ENABLED` (build-time
latch); consumed once per `TerminalModule.start()`.

**Last verified:** 2.0.0 — 2026-12-23
