# Lifecycle contracts

**Source:** `io.github.dp3510.core.interfaces.lifecycle`
**Audience:** layer starters (L0–L2), module authors
**Built-in implementations:** `CoreBootstrapModule`, `CoreStarterModule`,
`ProcessingControllerModule`, `AppActivityControllerModule`, `ExecutionManagerModule`

These contracts define the boot/lifecycle roles used across the L0→L1→L2
layered startup and the app-activity signal. All methods that can fail return
`ProcessingResult<T>`; the `void processing()` contracts are fire-and-forget
entry points whose implementations log their own failures.

## `LxAppStarterInt`

```java
public interface LxAppStarterInt {
    public void processing();
}
```

Top-level entry point of an application layer. The convention (see
[guides/integration/interfaces.md](../../guides/integration/interfaces.md)) is
that a layer starter first starts the lower layer, then registers its own
modules/commands and logs its boundary marker.

**Usage** — the layered-starter shape used by upper layers:

```java
public class L2AppStarter implements LxAppStarterInt {

    @Override
    public void processing() {
        new L1AppStarter().processing();   // start the lower layer first

        new L2CommandSetterModule().processing();
        new RemoteModuleSetter().load();

        ProcessingResult.success(LogStatus.MESSAGE,
            "<=== L2 LAYER LOGS ENDS HERE ===>");
    }
}
```

## `LxProcessingInt` / `Processing`

```java
public interface LxProcessingInt {
    public void processing();
}

public interface Processing extends LxProcessingInt {
}
```

Minimal executable-unit contract. `Processing` is the named alias used for
processing steps; most core methods still return `ProcessingResult<T>` when
they can fail — the `void` contract is for orchestrated steps that log their
own outcome.

## `LxInitializableInt`

```java
public interface LxInitializableInt {
    public ProcessingResult<Boolean> initialize();
}
```

One-shot setup phase: construct/configure the module before `start()`. Returns
`success(true)` when initialized; `success(false)`/error results mean the
module is not usable.

## `LxStartableInt`

```java
public interface LxStartableInt {
    public ProcessingResult<Boolean> start();
}
```

Transitions the module from configured to running (spawns workers, opens
resources). Example: `LxPerfModuleInt extends LxStartableInt, LxStoppableInt`.

## `LxStoppableInt`

```java
public interface LxStoppableInt {
    public ProcessingResult<Boolean> stop();
}
```

Graceful stop counterpart of `start()`; the shutdown controller invokes it per
module during drain.

## `LxExecutableInt`

```java
public interface LxExecutableInt {
    public ProcessingResult<Boolean> execute();
}
```

One-shot work unit — loaders (`NetworkSecretsLoaderModule`), builders and
commands adapt to it. `LxCommandInt` extends it and provides default
`execute()`/`execute(invocation)` bridges that adapt
`processing(TerminalCommandInvocation)` (a `null` invocation degrades to
`TerminalCommandInvocation.EMPTY`).

## `LxAppActivityInt`

```java
public interface LxAppActivityInt {
    public boolean isAppActive();
    public ProcessingResult<String> subscribe(LxAppActivityListenerInt listener);   // returns subscription id
    public ProcessingResult<Boolean> unsubscribe(String subscriptionId);
    public ProcessingResult<Boolean> requestDeactivation(String reason);            // programmatic stop ($ stop path)
    public ProcessingResult<Boolean> requestActivation();
}
```

App-activity signal contract: the listener/notification layer over the
`IS_APP_ACTIVE` flag — the flag itself remains the single source of truth.
Obtain it via `ModuleManager.getAppActivity()` (auto-initializes
`AppActivityControllerModule` when absent).

**Usage** — the `$ stop` / `$ start` command path calls the programmatic
requests (`terminal/available_commands/main/StopCommand.java`):

```java
LxAppActivityInt appActivity = ModuleManager.getAppActivity();

ProcessingResult<Boolean> deactivationResult =
    appActivity.requestDeactivation("$ stop command");
```

The execution engine subscribes itself as a listener
(`ExecutionManagerModule` implements `LxAppActivityListenerInt`) so deactivation
cancels active runs.

## `LxAppActivityListenerInt`

```java
public interface LxAppActivityListenerInt {
    public void onAppActivityChanged(boolean active, String reason);
}
```

Callback contract kept minimal — **implementations must not block**; they set
flags or cancel tokens. `ExecutionManagerModule` is the built-in subscriber.

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
