# AppActivityControllerModule

`io.github.dp3510.core.execution.AppActivityControllerModule` — the `IS_APP_ACTIVE` signal layer of
the execution engine. Implements `LxAppActivityInt`, `LxStartableInt`, `LxStoppableInt`; exposed as
`ModuleManager.getAppActivity()` / `initAppActivity()`.

## Contract highlights

- `isAppActive()` — current flag state.
- `requestActivation()` / `requestDeactivation()` — prompt flag writes (`$ start` / `$ stop`).
- `subscribe(...)` / `unsubscribe(...)` — `LxAppActivityListenerInt` fan-out; the execution
  manager subscribes internally and turns deactivation into a global drain.
- `start()` / `stop()` — starts the watchdog thread polling `MainModule.IS_APP_ACTIVE` every
  `EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS` (default 250 ms, minimum 50) to catch direct flag
  writes that bypass the prompt path.

Propagation semantics (global shutdown vs local cancellation) are documented in
[multi-task-and-cancellation.md](multi-task-and-cancellation.md).

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
