# MAIN_MODULE_NEVER_TERMINATE_MODE

## Name

`MAIN_MODULE_NEVER_TERMINATE_MODE`

## Type

**Boolean** — `true` or `false` (case-insensitive); missing or empty values fall back to the default.

## Category

Main configuration, consumed by `ShutdownControllerModule` at shutdown time.

## Required when

Optional.

## Default

`false` — an absent or empty variable behaves exactly like `false`.

## Purpose

Suppresses every **failure-status** shutdown (`ShutdownControllerModule.shutdown(status)`
with `status != 0`) for the whole application lifetime, so the process stays alive for
operator access instead of tearing down and calling `System.exit(status)`. A suppressed
call returns a `WARNING` `ProcessingResult` naming the flag and the status; it never
claims the shutdown latch, never marks the lifecycle, never runs the teardown steps, and
never invokes the `SHUTDOWN_HANDLER` — `SHUTDOWN_RESULT` stays `null`, so a later
`shutdown(0)` (`$ terminate`, `stop()`, `GracefulStop`) still runs the full sequence
unchanged. Intentional termination (`status == 0`) is **never** suppressed.

How suppression works:

- The flag is read from the environment **at call time** through
  `ModuleManager.getEnvironment()` (null-guarded); an unset or unparsable value falls
  back to the default (off). There is no `MainModule` field for it.
- Every suppressed call re-invokes the shared terminal keep-alive
  (`TerminalKeepAliveModule.ensureNonDaemonTerminalAlive()`) and suppresses **only**
  when the keep-alive succeeds; a keep-alive failure falls through to the normal
  shutdown sequence.
- Suppression is evaluated **outside** the shutdown lock after the stored-result and
  in-progress checks; a caller arriving while another shutdown is in progress still
  receives the in-progress result — suppression never preempts a claimed shutdown.
- When both survivable flags are set, `MAIN_MODULE_NEVER_TERMINATE_MODE` is evaluated
  first and names itself in the suppression message — it subsumes
  `MAIN_MODULE_FAILSAFE_MODE` for `status != 0`.

Scope and limitations:

- It helps only callers that route failures through
  `ShutdownControllerModule.shutdown(status != 0)` — for example an application
  `Main` that calls `shutdown(1)` on a bootstrap failure. A caller that invokes
  `System.exit()` directly bypasses the suppression entirely.
- A suppressed shutdown leaves the core lifecycle in whatever state it was in —
  typically `FAILED` — and the non-daemon terminal keep-alive is what pins JVM exit.

## Example

```bash
export MAIN_MODULE_NEVER_TERMINATE_MODE=true
```

## Used by

| Class | Method |
|-------|--------|
| `ShutdownControllerModule` | `evaluateShutdownSuppression()` — reads the flag via `isShutdownModeFlagEnabled("MAIN_MODULE_NEVER_TERMINATE_MODE")` on every `status != 0` shutdown call |
| `TerminalKeepAliveModule` | `ensureNonDaemonTerminalAlive()` — re-invoked per suppressed call; suppression requires its success |

## Stored in

Not stored — read directly from the environment at shutdown-call time.

## Related variables

- [MAIN_MODULE_FAILSAFE_MODE.md](MAIN_MODULE_FAILSAFE_MODE.md) — bootstrap-window-scoped suppression of failure-status shutdowns
- [MAIN_MODULE_CORE_AUTO_START.md](MAIN_MODULE_CORE_AUTO_START.md) — full-bootstrap gate
- [MAIN_MODULE_IS_CUSTOM.md](MAIN_MODULE_IS_CUSTOM.md) — module-level switch
- [README.md](README.md) — main module variable index
- [../README.md](../README.md) — consolidated configuration reference

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-19
