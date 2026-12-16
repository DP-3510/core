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

In a `2.0.0` application, the lowest layer can be started through `CoreBootstrapModule` before custom
layer setup.

## `LxCommandInt`

```java
public interface LxCommandInt extends LxExecutableInt {

    public void processing();

    // default ProcessingResult<Boolean> execute() adapts processing()
    // for non-terminal callers
}
```

Implemented once per terminal command. The terminal dispatch contract stays `void processing()`;
the inherited `execute()` bridges it to `ProcessingResult<Boolean>` for non-terminal callers.
Command implementations should catch exceptions and report failures through `ProcessingResult`.

```java
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import java.util.Scanner;

public class ValidateIntegrityCommand implements LxCommandInt {

    @Override
    public void processing() {
        Scanner scanner = ModuleManager.getScanner();
        System.out.println("Input asset:");
        String asset = scanner.nextLine();

        // Continue interactive steps or abort when the user inputs [quit].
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

Command names are normalized case-insensitively.

## `LxDataLoadControllerInt`

```java
public interface LxDataLoadControllerInt {
    public ProcessingResult<Boolean> loadEnvData();
    public ProcessingResult<Boolean> loadRemoteData();
    public ProcessingResult<Boolean> loadEnvSecrets();
    public ProcessingResult<Boolean> loadRemoteSecrets();
}
```

This is a shape contract for upper-layer data-load controllers. Core's own `DataLoadControllerModule`
implements the same four operations with result-returning signatures, so this interface documents the
layer shape rather than acting as a universal implementation constraint.

Use it when an upper layer needs the same separation:

- environment data;
- remote data;
- environment secrets;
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

Configuration builders in upper layers can use `LxEnvironmentInt` typed parsing (implemented by
`EnvironmentModule`) instead of repeating raw `System.getenv` calls:

```java
ProcessingResult<Boolean> enabledResult =
    environment.parseBoolean("MARKET_DATA_ENABLED", false);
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
**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
