# MAIN_MODULE_NEVER_TERMINATE_MODE

## Name

`MAIN_MODULE_NEVER_TERMINATE_MODE`

## Type

**Boolean** — `true` or `false` (case-insensitive); missing or empty values fall back to the default.

## Category

Main configuration, consumed by `CoreStarterModule` at bootstrap and by
`ShutdownControllerModule` at shutdown time.

## Required when

Optional.

## Default

`false` — an absent or empty variable behaves exactly like `false`.

## Purpose

`MAIN_MODULE_NEVER_TERMINATE_MODE=true` makes the application **really**
never-terminate: the process stays alive for the operator **and** the terminal
stays workable after `main()` returns. Three cooperating mechanisms share the flag:

1. **JVM liveness sentinel (bootstrap).** Right after `BASIC_STARTED`,
   `CoreStarterModule` parses the flag and — when it is `true` — engages
   `JvmLivenessSentinelModule.ensureSentinelEngaged()`: a single **non-daemon**
   thread named `jvm-liveness-sentinel` that parks the JVM for the app lifetime.
   Core creates no other non-daemon threads of its own, so without the sentinel a
   `main()`-return on an all-daemon thread set would exit the process even though
   the flag demands it stays alive. The sentinel never initiates an exit — it is
   invisible to shutdown (`shutdown(0)`, `$ terminate`, `$ g-stop`,
   `Runtime.halt` are unaffected; every real exit kills the thread together with
   the JVM) and its loop exits on `SHUTTING_DOWN`/`TERMINATED` or interrupt.
   The same sentinel also engages when only `MAIN_MODULE_FAILSAFE_MODE` is set.

2. **Bootstrap terminal keep-alive (workability).** Staying alive is only half
   the contract — `CoreStarterModule` additionally engages the shared
   `TerminalKeepAliveModule.ensureNonDaemonTerminalAlive()` helper **only** when
   `MAIN_MODULE_NEVER_TERMINATE_MODE` is set, so a **non-daemon** `TERMINAL`
   session exists for the app lifetime and the operator terminal actually works
   after `main()`-return. A keep-alive failure logs a `WARNING` but never fails
   bootstrap — the sentinel pin still holds the JVM. `MAIN_MODULE_FAILSAFE_MODE`
   deliberately gets **no** proactive engagement; its keep-alive stays
   failure-path only.

3. **Failure-status shutdown suppression (app lifetime).**
   `ShutdownControllerModule.shutdown(status)` with `status != 0` is suppressed
   for the whole application lifetime, so the process stays alive for operator
   access instead of tearing down and calling `System.exit(status)`. A suppressed
   call returns a `WARNING` `ProcessingResult` naming the flag and the status; it
   never claims the shutdown latch, never marks the lifecycle, never runs the
   teardown steps, and never invokes the `SHUTDOWN_HANDLER` — `SHUTDOWN_RESULT`
   stays `null`, so a later intentional terminate still runs the full sequence
   unchanged.

How suppression works:

- The flag is read from the environment **at call time** through
  `ModuleManager.getEnvironment()` (null-guarded); an unset or unparsable value
  falls back to the default (off). There is no `MainModule` field for it.
- Every suppressed call re-invokes the shared terminal keep-alive
  (`TerminalKeepAliveModule.ensureNonDaemonTerminalAlive()`) as belt-and-braces —
  it re-arms the session if it died. The `KEEP_ALIVE_TERMINAL_ENGAGED` marker is
  snapshotted **before** that re-invoke: it is a one-way **engagement latch**,
  not a liveness check, so an already-engaged keep-alive keeps suppressing even
  when a fresh ensure attempt fails (a permanently unstartable terminal still
  yields a live-but-possibly-not-workable app — inherent to this mode). A
  keep-alive failure vetoes suppression **only** when no keep-alive was already
  engaged.
- Suppression is evaluated **outside** the shutdown lock after the stored-result
  and in-progress checks; a caller arriving while another shutdown is in progress
  still receives the in-progress result — suppression never preempts a claimed
  shutdown.
- When both survivable flags are set, `MAIN_MODULE_NEVER_TERMINATE_MODE` is
  evaluated first and names itself in the suppression message — it subsumes
  `MAIN_MODULE_FAILSAFE_MODE` for `status != 0`.

Intentional termination is **never** suppressed. `ShutdownControllerModule`
exposes the named bypass `terminate()`: `$ terminate` (`TerminateCommand`) and
`stop()` (`LxStoppableInt`) route through it, and `shutdown(0)` keeps its
pre-existing immediate-claim behavior — both skip flag verification entirely,
so no flag check can block them.

Scope and limitations:

- It helps only callers that route failures through
  `ShutdownControllerModule.shutdown(status != 0)` — for example an application
  `Main` that calls `shutdown(1)` on a bootstrap failure. A caller that invokes
  `System.exit()` directly bypasses the suppression entirely (and kills the
  sentinel thread with the JVM).
- A suppressed shutdown leaves the core lifecycle in whatever state it was in —
  typically `FAILED` — and the non-daemon terminal keep-alive plus the sentinel
  are what pin JVM exit.
- An unparsable value falls back to `false` here: unlike
  `MAIN_MODULE_FAILSAFE_MODE` (which `MainModuleBuilder` parses strictly during
  basic-module build and fails bootstrap on a bad value), this flag has no
  earlier strict parser, so a typo silently disables the mode.

## Example

```bash
export MAIN_MODULE_NEVER_TERMINATE_MODE=true
```

## Used by

| Class | Method |
|-------|--------|
| `CoreStarterModule` | `processing()` — parses the flag after `BASIC_STARTED`; engages `JvmLivenessSentinelModule` (either survivable flag) and `TerminalKeepAliveModule.ensureNonDaemonTerminalAlive()` (this flag only) |
| `JvmLivenessSentinelModule` | `ensureSentinelEngaged()` — single-flight non-daemon park thread pinning the JVM for the app lifetime |
| `ShutdownControllerModule` | `evaluateShutdownSuppression()` — reads the flag via `isShutdownModeFlagEnabled("MAIN_MODULE_NEVER_TERMINATE_MODE")` on every `status != 0` shutdown call |
| `ShutdownControllerModule` | `terminate()` — named intentional-terminate bypass used by `$ terminate` and `stop()`; `shutdown(0)` claims immediately as before |
| `TerminalKeepAliveModule` | `ensureNonDaemonTerminalAlive()` — engaged at bootstrap and re-invoked per suppressed call |

## Stored in

Not stored — read directly from the environment at bootstrap and shutdown-call
time.

## Related variables

- [MAIN_MODULE_FAILSAFE_MODE.md](MAIN_MODULE_FAILSAFE_MODE.md) — bootstrap-window-scoped suppression of failure-status shutdowns (subsumed by this flag for `status != 0`)
- [MAIN_MODULE_CORE_AUTO_START.md](MAIN_MODULE_CORE_AUTO_START.md) — full-bootstrap gate
- [MAIN_MODULE_IS_CUSTOM.md](MAIN_MODULE_IS_CUSTOM.md) — module-level switch
- [README.md](README.md) — main module variable index
- [../README.md](../README.md) — consolidated configuration reference

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-19
