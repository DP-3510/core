# Lx layers

`Lx` means a numbered application/framework layer. It is a layer naming convention, not a module
type restriction. `L0`, `L1`, and `L2` layers can contain interfaces, classes, configurations,
adapters, builders, loaders, setters, commands, handlers, services, and processing objects.

## Layer model

```text
L0  core
    └── configuration, secrets, HTTP clients, terminal, output, shared registry

L1  integration SDK
    └── infrastructure adapters, remote configuration/report access, shared SDK modules

L2  application/service
    └── business processing, application commands, application modules
```

A higher layer starts the lower layer first, then builds and registers its own modules.

Example based on `market-data-collector`:

```java
public class L2AppStarter implements LxAppStarterInt {

    public void processing() {
        new L1AppStarter().processing();

        new L2CommandSetter().processing();
        new RemoteConfigurationsSetter().load();
        new RemoteReportSetter().load();

        ProcessingResult.success(LogStatus.MESSAGE, "<=== L2 MARKET DATA COLLECTOR LAYER LOGS ENDS HERE ===>");
    }
}
```

## Common Lx class types

`Lx` classes are not only interfaces. Common types include:

| Type | Examples | Purpose |
|------|----------|---------|
| Starter | `L1AppStarter`, `L2AppStarter` | Starts the lower layer and initializes the current layer |
| Module builder | `L1ModuleBuilderController` | Builds configurations, adapters, parsers, and tools |
| Command setter | `L2CommandSetter` | Registers or replaces terminal commands |
| Loader | `L1DataLoadController` | Loads environment or remote data/secrets |
| Configurations | `InfrastructureConfigurations` | Immutable or layer-specific configuration state |
| Adapter | `InfraPlaneAdapter` | External system integration |
| Parser/handler | `ResponseHandler`, `DataHandler` | Data transformation and processing support |
| Command | `L2HelpCommand` | Interactive terminal operation |

## L0 startup in 1.5.0

An application can start core before its own `L1`/`L2` starters:

```java
ProcessingResult<Boolean> coreResult = CoreBootstrap.builder()
    .appVersion("1.0.0")
    .startTerminal(false)
    .build()
    .start();

if (!coreResult.getSuccess())
    return;

ModuleManager.initTerminal();
new L2AppStarter().processing();
ModuleManager.getTerminal().start();
```

## Module flow example

1. `L1ModuleBuilderController` builds `InfrastructureConfigurations` and registers it.
2. `L1AppStarter` registers `InfraPlaneAdapter`.
3. `L2AppStarter` starts after L1.
4. `market-data-collector` processing classes retrieve `InfraPlaneAdapter`.
5. L2 registers its own commands and processing modules.

Detailed object-type examples are documented in
[Lx modules and shared module registration](modules.md).

## Interface role

Interfaces such as `LxAppStarterInt` and `LxCommandInt` define small reusable contracts, but they
are only one part of the layer model. Most Lx modules are ordinary concrete classes. See
[Core interfaces and upper-layer examples](interfaces.md).
