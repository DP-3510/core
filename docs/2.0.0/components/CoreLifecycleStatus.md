# CoreLifecycleStatus

`io.github.dp3510.core.lifecycle.CoreLifecycleStatus` — immutable snapshot of core bootstrap state.

States are defined by `CoreLifecycleState`:

- `NOT_STARTED`
- `BASIC_STARTED`
- `STARTED`
- `FAILED`
- `SHUTTING_DOWN` — written when `ShutdownControllerModule.shutdown` begins its sequence
- `TERMINATED` — written when the shutdown sequence completes, regardless of step failures

`SHUTTING_DOWN`/`TERMINATED` are telemetry only — the status object itself gates nothing
(registry mutations stay legal during bootstrap but are denied during shutdown by the a-02
lifecycle gate and the `registry-freeze` teardown step; see
[known-issues.md](../known-issues.md)).

> **lifecycle-hardening note (Area 3 coordination):** `CoreLifecycleStatus`,
> `APP_VERSION`, `OUT_OF_MEMORY_DETECTED`, and the keep-alive latches deliberately
> **survive** shutdown teardown — the registry freeze denies mutations, it does not
> clear state, and these scalars are the post-shutdown truth an embedded host reads.
> See [ShutdownControllerModule.md](ShutdownControllerModule.md) for the
> teardown sequence.

Read the current status through:

```java
CoreLifecycleStatus status = ModuleManager.getCoreLifecycleStatus();
```

The status contains state, message, and creation time. `$ main-stats` includes the state and message.

**Last verified:** 2.0.0 — 2026-12-23
