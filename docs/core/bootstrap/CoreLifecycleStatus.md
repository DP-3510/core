# CoreLifecycleStatus

`io.github.dp3510.core.lifecycle.CoreLifecycleStatus` — immutable snapshot of core bootstrap state.

States are defined by `CoreLifecycleState`:

- `NOT_STARTED`
- `BASIC_STARTED`
- `STARTED`
- `FAILED`
- `SHUTTING_DOWN` — written when `ShutdownControllerModule.shutdown` begins its sequence
- `TERMINATED` — written when the shutdown sequence completes, regardless of step failures

`SHUTTING_DOWN`/`TERMINATED` are telemetry only — they gate nothing (registry mutations stay
legal in every state; see [operations/known-issues.md](../../operations/known-issues.md)).

Read the current status through:

```java
CoreLifecycleStatus status = ModuleManager.getCoreLifecycleStatus();
```

The status contains state, message, and creation time. `$ main-stats` includes the state and message.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
