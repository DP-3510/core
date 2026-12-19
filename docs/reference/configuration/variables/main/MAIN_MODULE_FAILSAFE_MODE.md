# MAIN_MODULE_FAILSAFE_MODE

## Name

`MAIN_MODULE_FAILSAFE_MODE`

## Type

**Boolean** — `true` or `false` (case-insensitive); missing or empty values fall back to the default.

## Category

Main configuration (`MainModuleBuilder`), consumed by `CoreStarterModule`,
`CoreBootstrapModule` and `ShutdownControllerModule`.

## Required when

Optional.

## Default

`false` — an absent or empty variable behaves exactly like `false`.

## Purpose

Controls the core bootstrap failsafe, the bootstrap-window shutdown
suppression, and (shared with `MAIN_MODULE_NEVER_TERMINATE_MODE`) the JVM
liveness sentinel. Three cooperating behaviors share the flag:

1. **Bootstrap-failure terminal keep-alive.** When `true` and the core bootstrap
   fails — any `CoreStarterModule` failure, on both the error-result and the
   exception paths of `CoreBootstrapModule.start()` — core engages the shared
   `TerminalKeepAliveModule.ensureNonDaemonTerminalAlive()` helper: the `TERMINAL`
   module is initialized **non-daemon** (or an existing inactive terminal is
   upgraded to non-daemon **in place**, preserving its command registry) and started
   regardless of the `startTerminal` builder flag, a `WARNING` is logged, and the
   original failure `ProcessingResult` is returned unchanged. The non-daemon input
   loop pins JVM exit exactly like an interactive session, so the operator keeps a
   fully workable terminal while the core lifecycle stays in `FAILED`. With `false`
   (the default) a bootstrap failure behaves exactly as before.

2. **Bootstrap-window shutdown suppression.** While the bootstrap window is still
   open — either the keep-alive already engaged a terminal
   (`ModuleManager.isKeepAliveTerminalEngaged()`) or no normal terminal session was
   ever established (`!ModuleManager.isNormalTerminalSessionEstablished()`) — a
   `ShutdownControllerModule.shutdown(status)` call with `status != 0` is
   **suppressed**: no latch claim, no lifecycle marks, no teardown steps, no
   `SHUTDOWN_HANDLER`, and a `WARNING` result naming the flag is returned instead.
   Every suppressed call re-invokes the keep-alive ensure and suppresses only on its
   success. `status == 0` (`$ terminate`, `stop()`, `GracefulStop`) always
   runs the full sequence — `$ terminate` and `stop()` route through the
   named `ShutdownControllerModule.terminate()` bypass and external
   callers keep `shutdown(0)`; both skip flag verification entirely.

3. **JVM liveness sentinel (bootstrap, shared with NEVER_TERMINATE).**
   Right after `BASIC_STARTED`, `CoreStarterModule` parses this flag and —
   when it is `true` (or `MAIN_MODULE_NEVER_TERMINATE_MODE` is `true`) —
   engages `JvmLivenessSentinelModule.ensureSentinelEngaged()`: a single
   **non-daemon** thread named `jvm-liveness-sentinel` that pins the JVM for
   the app lifetime so a `main()`-return cannot exit the process while a
   survivable mode demands it stays alive. The sentinel never initiates an
   exit and is invisible to shutdown — only `shutdown(0)`/`terminate()`/
   `System.exit`/`Runtime.halt` end it (with the JVM). Unlike
   NEVER_TERMINATE, FAILSAFE gets **no** proactive terminal keep-alive at
   bootstrap: its keep-alive stays failure-path only.

The suppression window closes permanently for the session once a **normal**
non-daemon `TerminalModule.start()` completes a real session while the
keep-alive is not engaged — `NORMAL_TERMINAL_SESSION_ESTABLISHED` latches
(one-way, cleared only by the test-scoped `ModuleManager.resetForTests()`)
and failsafe suppression becomes inert. A **daemon** terminal start does
**not** set the marker, so it cannot close the window early. Conversely,
once `KEEP_ALIVE_TERMINAL_ENGAGED` latches it never clears:
after a survived bootstrap failure, failsafe suppression persists for the
rest of the session — there is no bootstrap-retry path that would start a
normal session.

Scope and limitations:

- Suppression applies only to `status != 0` shutdowns routed through
  `ShutdownControllerModule`; a consumer that calls `System.exit()` directly on the
  failure result still kills the process.
- The flag is read from the environment **at failure time** by
  `CoreBootstrapModule` and **at shutdown-call time** by
  `ShutdownControllerModule` (null-guarded `ModuleManager.getEnvironment()`), so it
  still applies when `MainModule` itself failed to build.
- **Parse asymmetry vs NEVER_TERMINATE:** `MainModuleBuilder.tryToBuild()`
  parses `MAIN_MODULE_FAILSAFE_MODE` **strictly** while building the basic
  modules — an unparsable value fails the whole bootstrap early (before
  `BASIC_STARTED`, so the sentinel gate never sees it). By contrast,
  `MAIN_MODULE_NEVER_TERMINATE_MODE` has no earlier strict parser, so an
  unparsable value there silently falls back to off at both the sentinel
  gate and the shutdown-time check.
- A terminal failure during keep-alive activation is logged and swallowed — it
  never masks the original bootstrap failure; for suppression it simply means the
  shutdown proceeds normally.
- The keep-alive upgrade flips `TerminalModule`'s daemon flag in place; per-command
  worker threads spawned by `TerminalCommandControllerModule` keep their
  construction-time daemon setting and are not upgraded.
- `MAIN_MODULE_NEVER_TERMINATE_MODE=true` subsumes this flag for `status != 0`
  shutdowns — it is evaluated first and suppresses for the whole app lifetime.

## Example

```bash
export MAIN_MODULE_FAILSAFE_MODE=true
```

## Used by

| Class | Method |
|-------|--------|
| `MainModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseBoolean()`; stored on the built `MainModule` |
| `CoreBootstrapModule` | `tryFailsafeTerminalKeepAlive()` — re-reads the flag from the environment on every bootstrap failure (both the result-failure and exception paths) and delegates the keep-alive to `TerminalKeepAliveModule.ensureNonDaemonTerminalAlive()` |
| `CoreStarterModule` | `processing()` — parses the flag after `BASIC_STARTED` (`isJvmLivenessFlagEnabled`) and engages `JvmLivenessSentinelModule` when either survivable flag is set |
| `JvmLivenessSentinelModule` | `ensureSentinelEngaged()` — single-flight non-daemon park thread pinning the JVM for the app lifetime |
| `ShutdownControllerModule` | `evaluateShutdownSuppression()` — re-reads the flag at shutdown-call time and suppresses `status != 0` shutdowns while the bootstrap window is open |
| `TerminalKeepAliveModule` | `ensureNonDaemonTerminalAlive()` — shared single-flight keep-alive used by both paths |
| `TerminalModule` | `start()` — latches `NORMAL_TERMINAL_SESSION_ESTABLISHED` only on a **non-daemon** real start while the keep-alive is not engaged |

## Stored in

`MainModule.FAILSAFE_MODE` — and re-read directly from the environment by
`CoreStarterModule` (sentinel gate), `CoreBootstrapModule` (bootstrap-failure
keep-alive) and `ShutdownControllerModule` (suppression gate) at their
respective call times.

## Related variables

- [MAIN_MODULE_NEVER_TERMINATE_MODE.md](MAIN_MODULE_NEVER_TERMINATE_MODE.md) — app-lifetime suppression of failure-status shutdowns (subsumes failsafe for `status != 0`)
- [MAIN_MODULE_IS_CUSTOM.md](MAIN_MODULE_IS_CUSTOM.md) — module-level switch; `false` builds `MainModule` with pure defaults (failsafe field `false`), though the call-time re-reads still honor a set `MAIN_MODULE_FAILSAFE_MODE`
- [MAIN_MODULE_CORE_AUTO_START.md](MAIN_MODULE_CORE_AUTO_START.md) — full-bootstrap gate
- [../modules/CORE_DEFAULT_PRESET_FALLBACK.md](../modules/CORE_DEFAULT_PRESET_FALLBACK.md) — default-preset fallback for failed module builds
- [README.md](README.md) — main module variable index
- [../README.md](../README.md) — consolidated configuration reference

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-19
