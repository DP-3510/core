# Core interfaces and upper-layer examples

Core interfaces are small contracts used to keep application layers consistent. The examples below
follow the integration style used by `market-data-collector`.

## `LxAppStarterInt`

```java
public interface LxAppStarterInt {
    public void processing();
}
```

Used by upper-layer application starters. A layer starter first starts the lower layer, then adds
its own modules and commands.

```java
import io.github.dp3510.core.interfaces.lifecycle.LxAppStarterInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class L2AppStarter implements LxAppStarterInt {

    public void processing() {
        new L1AppStarter().processing();

        new L2CommandSetterModule().processing();
        new RemoteModuleSetter().load();
        new RemoteReportSetter().load();

        ProcessingResult.success(LogStatus.MESSAGE, "<=== L2 MARKET DATA COLLECTOR LAYER LOGS ENDS HERE ===>");
    }
}
```

In a `2.0.x` application, the lowest layer can be started through `CoreBootstrapModule` before custom
layer setup.

## `LxCommandInt`

```java
public interface LxCommandInt extends LxExecutableInt {

    public ProcessingResult<Boolean> processing(TerminalCommandInvocation invocation);

    public default TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.empty(getClass().getSimpleName());
    }
    public default boolean fetchInteractiveInput() { return false; } // default false since 2.0.0; interactive commands override to true
    // default: no-op success ProcessingResult<Boolean>
    public default ProcessingResult<Boolean> interrupt() { /* default success */ }

    // default execute()/execute(invocation) bridge the no-arg form
    // for non-terminal callers
}
```

Implemented once per terminal command. The terminal dispatch contract is
`processing(TerminalCommandInvocation) → ProcessingResult<Boolean>`; the boolean data is the
truthful success signal that gates `&&` chain successors, and the invocation carries the resolved
command name, bound arguments and the raw input line. `execute()` bridges the no-arg form for
non-terminal callers. `fetchInteractiveInput()==false` marks commands that never read stdin so
they stay available while an interactive command holds the single input slot (the former
`LxNonInteractiveCommandInt` marker). `interrupt()` is the cooperative-cancellation hook the
controller invokes on the ACTIVE command after thread interruption (the former
`LxInterruptibleCommandInt` marker) and returns a `ProcessingResult<Boolean>`; long-running
commands should also check `Thread.currentThread().isInterrupted()`. Command implementations should catch
exceptions and report failures through `ProcessingResult`.

```java
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class ValidateIntegrityCommand implements LxCommandInt {

    @Override
    public ProcessingResult<Boolean> processing(TerminalCommandInvocation invocation) {
        System.out.println("Input asset:");
        String asset = ModuleManager.getScanner().nextLine();

        // Continue interactive steps or abort when the user inputs [quit].
        return ProcessingResult.successWithoutOutput(LogStatus.INFO,
            "Integrity validated.", true);
    }

    @Override
    public boolean fetchInteractiveInput() {
        return true;   // reads stdin through the terminal input slot
    }
}
```

Registration usually happens in a layer command setter:

```java
TerminalModule terminal = ModuleManager.getTerminal();

if (terminal == null) {
    ProcessingResult.error(LogStatus.ERROR, "Terminal module is null.");
    return;
}

terminal.replaceCommand("$ help", new L2HelpCommand());
terminal.placeCommand("$ val-integrity", new ValidateIntegrityCommand());
terminal.placeCommand("$ ld-bn-spot", new LoadBinanceMarketDataCommand("spot"));
```

Command names are normalized to bare lowercase kebab keys `[a-z0-9][a-z0-9-]*`; a single leading
`$` is accepted as a cosmetic sigil and stripped.

## `LxDataLoadControllerInt`

```java
public interface LxDataLoadControllerInt {
    public ProcessingResult<Boolean> loadVarData();
    public ProcessingResult<Boolean> loadRemoteData();
    public ProcessingResult<Boolean> loadVarSecrets();
    public ProcessingResult<Boolean> loadRemoteSecrets();
}
```

This is a shape contract for upper-layer data-load controllers. Core's own `DataLoadControllerModule`
implements the same four operations with result-returning signatures, so this interface documents the
layer shape rather than acting as a universal implementation constraint.

Use it when an upper layer needs the same separation:

- variables data;
- remote data;
- variable secrets;
- remote secrets.

## `LxModuleBuilderControllerInt`

```java
public interface LxModuleBuilderControllerInt {
    public ProcessingResult<Boolean> buildLxModules();
    public ProcessingResult<Boolean> buildLxTools();
}
```

This is a shape contract for upper-layer builders. A layer implementation usually:

1. builds its configuration objects;
2. registers them in `ModuleManager` as typed or additional modules;
3. builds tools/adapters;
4. registers terminal commands.

Prefer typed modules:

```java
ModuleManager.addModule(MarketDataAdapter.class, adapter);
ProcessingResult<MarketDataAdapter> adapterResult =
    ModuleManager.requireModule(MarketDataAdapter.class);
```

Configuration builders in upper layers can use `LxVariablesInt` typed parsing (implemented by
`VariablesModule`; requires core `2.1.0`, published on Maven Central — on `2.0.x` the equivalent is
`LxEnvironmentInt` / `EnvironmentModule`) instead of repeating raw `System.getenv` calls:

```java
ProcessingResult<Boolean> enabledResult =
    variables.parseBoolean("MARKET_DATA_ENABLED", false);
```

## `Processing`

```java
public interface Processing extends LxProcessingInt {
}
```

A minimal contract for executable processing units; `LxProcessingInt` declares `void processing()`.
In practice, most core and upper-layer methods should still return `ProcessingResult<T>` when they
can fail, even if the interface method itself is `void`.

## Layering example

Based on the `market-data-collector` shape:

```java
public class Main {
    public static void main(String[] args) {
        ProcessingResult<Boolean> coreResult = CoreBootstrapModule.builder()
            .appVersion("1.0.0")
            .startTerminal(false)
            .build()
            .start();

        if (!coreResult.getSuccess())
            return;

        ModuleManager.initTerminal();
        new L2AppStarter().processing();
        ModuleManager.getTerminal().start();
    }
}
```

The exact startup order can differ by application, but lower layers must be initialized before
commands, adapters, and modules that depend on them.

See [Lx modules and shared module registration](modules.md) for examples showing that modules can be any class type, not only interfaces.
**Last verified:** 2.1.1-SNAPSHOT — 2027-01-02
