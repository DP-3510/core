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
`CoreBootstrapModule` exception path) additionally initializes the `TERMINAL`
module non-daemon and starts it regardless of `startTerminal`, logs a
`WARNING`, and still returns the original failure result unchanged — the
operator keeps a workable terminal while the lifecycle stays `FAILED`. The
flag is read from the environment at failure time, so it applies even when
`MainModule` itself failed to build. Limitation: a consumer calling
`System.exit()` on the failure result still exits the process.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
