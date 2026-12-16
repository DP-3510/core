# Lx modules and shared module registration

In the DP-3510 architecture, a **module** is any object that one layer builds and another layer or
application component needs to reuse. A module is not limited to interfaces. It can be any class
type:

- configuration objects, for example `MarketDataModule`;
- clients or adapters, when an SDK or application needs external integration;
- parsers and response handlers;
- data handlers and processing helpers;
- services and controllers;
- models and application-specific objects;
- implementations registered under an interface type.

Terminal commands are usually registered in `TerminalModule`, while reusable layer objects are registered
in `ModuleManager`.

## Layer naming convention

Layers prefix their builders and starters with their layer number:

```text
L1ModuleBuilderControllerModule
L1AppStarter
L2CommandSetterModule
L2AppStarter
```

`L1` means any SDK layer built on core, not one specific SDK. `L2` is the user application layer.
`market-data-collector` is an example of an L2 user application, but its concrete SDK dependencies
are implementation details rather than core architecture requirements.

## String-keyed modules

The established integration style uses kebab-case keys. An SDK module builder can register any
configuration or tooling object it owns:

```java
boolean modulesRegistered =
    ModuleManager.addAdditionalModule("market-data-module", module);
boolean parserRegistered =
    ModuleManager.addAdditionalModule("market-data-response-parser", new ResponseHandler());
boolean clientRegistered =
    ModuleManager.addAdditionalModule("market-data-client", marketDataClient);
```

A user application can consume a registered module by key with explicit type validation:

```java
ProcessingResult<MarketDataClient> clientResult =
    ModuleManager.requireAdditionalModule("market-data-client", MarketDataClient.class);

if (!clientResult.getSuccess())
    return;

this.marketDataClient = clientResult.getData();
```

This model allows any object type. `requireAdditionalModule` validates that the key exists and that the
object has the expected type, so callers do not need manual null checks and casts.

## Type-safe modules

`ModuleManager` also supports type-keyed registration. The type can be a concrete class or an
interface. No interface is required.

Concrete class example:

```java
MarketDataClient client = new MarketDataClient();
ModuleManager.addModule(MarketDataClient.class, client);

ProcessingResult<MarketDataClient> clientResult = ModuleManager.requireModule(MarketDataClient.class);
MarketDataClient resolved = clientResult.getData();
```

Interface-keyed implementation example:

```java
ModuleManager.addModule(MarketDataClient.class, new BinanceMarketDataClient());
MarketDataClient client = ModuleManager.getModule(MarketDataClient.class);
```

Configuration example:

```java
ModuleManager.addModule(MarketDataModule.class, module);
MarketDataModule module =
    ModuleManager.getModule(MarketDataModule.class);
```

Parser or handler example:

```java
ModuleManager.addModule(ResponseHandler.class, new ResponseHandler());
ResponseHandler responseHandler = ModuleManager.getModule(ResponseHandler.class);
```

The type itself is the key, so callers do not need string keys or casts.

## Registration operations

String-keyed API:

```java
boolean added = ModuleManager.addAdditionalModule("module-key", module);
boolean replaced = ModuleManager.replaceAdditionalModule("module-key", replacement);
Object module = ModuleManager.getAdditionalModules("module-key");
boolean exists = ModuleManager.existAdditionalModules("module-key");
boolean removed = ModuleManager.removeAdditionalModule("module-key");
Set<String> keys = ModuleManager.getAdditionalModulesKeySet();

ProcessingResult<Type> required =
    ModuleManager.requireAdditionalModule("module-key", Type.class);
```

The plural convenience methods `addAdditionalModules`, `replaceAdditionalModules`, and
`removeAdditionalModules` were removed in `2.0.0`; only the singular boolean-returning methods
exist (see [migration](../migration.md)).

Type-keyed API:

```java
boolean added = ModuleManager.addModule(Type.class, module);
boolean replaced = ModuleManager.replaceModule(Type.class, replacement);
Type module = ModuleManager.getModule(Type.class);
boolean exists = ModuleManager.existModule(Type.class);
boolean removed = ModuleManager.removeModule(Type.class);
Set<Class<?>> types = ModuleManager.getTypedModuleTypes();

ProcessingResult<Type> required = ModuleManager.requireModule(Type.class);
```

`add` operations do not replace an existing registration. Use `replace` intentionally when a module
must be rebuilt or refreshed.

## Typical L2 usage pattern

A generic user application pattern is:

1. Core starts as L0.
2. Each required L1 SDK builds and registers its own modules.
3. The L2 user application starts after those SDK layers.
4. L2 retrieves only the modules it depends on.
5. L2 registers its own application modules and terminal commands.

Simplified example:

```java
public class L2AppStarter implements LxAppStarterInt {

    public void processing() {
        new L1AppStarter().processing();

        ProcessingResult<MarketDataClient> clientResult = ModuleManager.requireModule(MarketDataClient.class);
        if (!clientResult.getSuccess())
            return;

        boolean registered = ModuleManager.addModule(
            MarketDataProcessing.class,
            new MarketDataProcessing(clientResult.getData())
        );
        if (!registered) {
            ProcessingResult.error(LogStatus.ERROR, "MarketDataProcessing module is already registered.");
            return;
        }
        new L2CommandSetterModule().processing();
    }
}
```

The concrete L1 starter and client type depend on the SDK selected by the user application. They are
examples, not fixed core requirements.

## Choosing string keys or type keys

Use type keys when the object has one clear type and consumers compile against that type. It avoids
cast mistakes and accidental key differences.

Use string keys when:

- multiple objects of the same class must coexist;
- the key is part of a cross-repository contract;
- consumers intentionally depend on a dynamic module name;
- existing layer code already uses a string-keyed module contract.

Both registration models can be used together during migration.

## Operational rules

- Register modules only after their dependencies are built.
- Check the registration result or validate that the module exists before continuing startup.
- Do not silently overwrite shared modules; use explicit replacement.
- Prefer immutable configuration objects.
- Do not print module objects that contain secret material.
- Keep keys kebab-case when using the string-keyed API.
**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
