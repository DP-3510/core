# CoreBootstrapModule

`io.github.dp3510.core.core.CoreBootstrapModule` — preferred upper-layer bootstrap facade.

```java
ProcessingResult<Boolean> result = CoreBootstrapModule.builder()
    .appVersion("1.0.0")
    .environment(EnvironmentModule.system())
    .startTerminal(false)
    .build()
    .start();
```

## Builder options

| Method | Purpose |
|--------|---------|
| `appVersion(String)` | Application version exposed through `ModuleManager` |
| `environment(LxEnvironmentInt)` | Immutable configuration source |
| `property(key, value)` | Overlay one immutable environment value |
| `startTerminal(boolean)` | Initialize and start the interactive terminal after successful core startup |
| `build()` | Create the bootstrap object |

`start()` returns `ProcessingResult<Boolean>`. A failure means the core bootstrap did not complete
successfully and the application should not continue as if core were healthy. The returned success
result is the core startup result, so the facade does not emit a duplicate
`Core bootstrap completed successfully.` message after `CoreStarterModule` has already reported it.

Bootstrap-failure failsafe: when `MAIN_MODULE_FAILSAFE_MODE=true`, any core
bootstrap failure (the `CoreStarterModule` error-result path or the
`CoreBootstrapModule` exception path) engages the shared
`TerminalKeepAliveModule.ensureNonDaemonTerminalAlive()` helper — the `TERMINAL`
module is initialized non-daemon, or an existing inactive terminal is upgraded to
non-daemon **in place** so its command registry survives — and started regardless
of `startTerminal`, logs a `WARNING`, and still returns the original failure
result unchanged — the operator keeps a workable terminal while the lifecycle
stays `FAILED`. The flag is read from the environment at failure time, so it
applies even when `MainModule` itself failed to build.

The same flag additionally suppresses `ShutdownControllerModule.shutdown(status)`
with `status != 0` while the bootstrap window is open (keep-alive engaged, or no
normal terminal session yet established — tracked by the `ModuleManager`
`KEEP_ALIVE_TERMINAL_ENGAGED` / `NORMAL_TERMINAL_SESSION_ESTABLISHED` sticky
markers), and `MAIN_MODULE_NEVER_TERMINATE_MODE=true` suppresses failure-status
shutdowns for the whole app lifetime; both return a `WARNING` result instead of
tearing down. Intentional termination is never suppressed:
`ShutdownControllerModule.terminate()` — the named bypass used by `$ terminate`
and `stop()` — and `shutdown(0)` both skip flag verification entirely.
`MAIN_MODULE_NEVER_TERMINATE_MODE` also engages, right after `BASIC_STARTED`,
the `JvmLivenessSentinelModule` non-daemon JVM pin **and** the non-daemon
terminal keep-alive, so the app stays alive and the operator terminal stays
workable after `main()`-return (a keep-alive failure logs `WARNING` and never
fails bootstrap; the sentinel still pins the JVM). Either survivable flag alone
engages the sentinel. Limitation: a consumer calling `System.exit()` directly on
the failure result still exits the process — suppression covers only shutdowns
routed through `ShutdownControllerModule`. See
[TerminalKeepAliveModule.md](TerminalKeepAliveModule.md).

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-19
