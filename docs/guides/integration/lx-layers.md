# Lx layers

`Lx` means a numbered application/framework layer. It is a layer naming convention, not a module
type restriction. Layers can contain interfaces, classes, modules, clients, adapters,
builders, loaders, setters, commands, handlers, services, models, and processing objects.

## Layer model

```text
L0  core
    └── infrastructure-first operational runtime: configuration, secrets, HTTP clients,
        terminal, output, lifecycle, runtime status, shared registry

L1  SDK layer
    └── any SDK built on core: SDK-specific modules, clients, parsers,
        models, utilities, or integration modules

L2  user application layer
    └── application business processing, application commands, and application modules
```

`L1` is a role, not one specific repository. Any SDK built on core can be an L1 SDK. Examples can
include infrastructure SDKs, market-data SDKs, parser SDKs, or custom integration SDKs. An
application can use one or more SDK layers depending on its architecture.

`L2` is the user application layer. It uses the SDKs it needs and adds application-specific logic.

Core is not a web framework or Spring Boot replacement. It prepares the operational foundation below
either a Spring service or a plain long-running Java process. SDKs and applications then implement
infrastructure capabilities and domain logic on top of that foundation.

No object type is mandatory in L1. One SDK may expose adapters and remote clients, another may
expose only parsers, models, or calculation utilities. Adapters are optional integration objects,
not a required part of the L1 definition.

## Startup convention

A higher layer starts the lower layer or layers it depends on first, then builds and registers its
own modules.

Example based on the shape used by `market-data-collector`:

```java
public class L2AppStarter implements LxAppStarterInt {

    public void processing() {
        new L1AppStarter().processing();

        new L2CommandSetterModule().processing();
        new RemoteModuleSetter().load();
        new RemoteReportSetter().load();

        ProcessingResult.success(LogStatus.MESSAGE, "<=== L2 APPLICATION LAYER LOGS ENDS HERE ===>");
    }
}
```

The exact L1 starter depends on which SDK the application uses. Core does not require a specific
SDK, adapter, or remote infrastructure integration.

## Common Lx class types

`Lx` classes are not only interfaces. Common types include:

| Type | Examples | Purpose |
|------|----------|---------|
| Starter | `L1AppStarter`, `L2AppStarter` | Starts lower dependencies and initializes the current layer |
| Module builder | `L1ModuleBuilderControllerModule` | Builds SDK modules, clients, parsers, and tools |
| Command setter | `L2CommandSetterModule` | Registers or replaces terminal commands |
| Loader | `L1DataLoadControllerModule` | Loads environment or remote data/secrets when the SDK needs them |
| Modules | `MarketDataModule` | SDK or application configuration state |
| Client/adapter | `MarketDataClient`, `ExampleSdkAdapter` | Optional external system integration |
| Parser/handler | `ResponseHandler`, `DataHandler` | Data transformation and processing support |
| Command | `L2HelpCommand` | Interactive terminal operation |

## L0 startup

An application can start core before its own `L1`/`L2` starters:

```java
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
```

## Generic module flow

1. Core starts as L0.
2. Each required L1 SDK starts and registers only the modules that SDK owns.
3. The L2 user application starts after its required SDK layers.
4. L2 retrieves the SDK modules it depends on through `ModuleManager`.
5. L2 registers application modules and terminal commands.

Detailed object-type examples are documented in
[Lx modules and shared module registration](modules.md).

## Interface role

Interfaces such as `LxAppStarterInt` and `LxCommandInt` define small reusable contracts, but they
are only one part of the layer model. Most Lx modules are ordinary concrete classes. See
[Core interfaces and upper-layer examples](interfaces.md).
**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
