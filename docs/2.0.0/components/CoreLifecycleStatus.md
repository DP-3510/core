# CoreLifecycleStatus

`io.github.dp3510.core.lifecycle.CoreLifecycleStatus` — immutable snapshot of core bootstrap state.

States are defined by `CoreLifecycleState`:

- `NOT_STARTED`
- `BASIC_STARTED`
- `STARTED`
- `FAILED`

Read the current status through:

```java
CoreLifecycleStatus status = ModuleManager.getCoreLifecycleStatus();
```

The status contains state, message, and creation time. `$ main-stats` includes the state and message.
