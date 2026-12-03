# Lx modules and shared module registration

In the DP-3510 architecture, a **module** is any object that one layer builds and another layer or
application component needs to reuse. A module is not limited to interfaces. It can be any class
type:

- configuration objects, for example `MarketDataConfigurations`;
- clients or adapters, when an SDK or application needs external integration;
- parsers and response handlers;
- data handlers and processing helpers;
- services and controllers;
- models and application-specific objects;
- implementations registered under an interface type.

Terminal commands are usually registered in `Terminal`, while reusable layer objects are registered
in `ModuleManager`.

## Layer naming convention

Layers prefix their builders and starters with their layer number:

```text
L1ModuleBuilderController
L1AppStarter
L2CommandSetter
L2AppStarter
```

`L1` means any SDK layer built on core, not one specific SDK. `L2` is the user application layer.
`market-data-collector` is an example of an L2 user application, but its concrete SDK dependencies
are implementation details rather than core architecture requirements.

## String-keyed modules

The established integration style uses kebab-case keys. An SDK module builder can register any
configuration or tooling object it owns:

```java
ModuleManager.addAdditionalModules("market-data-configurations", configurations);
ModuleManager.addAdditionalModules("market-data-response-parser", new ResponseHandler());
ModuleManager.addAdditionalModules("market-data-client", marketDataClient);
```

A user application can consume a registered module by key:

```java
this.marketDataClient = (MarketDataClient) ModuleManager.getAdditionalModules("market-data-client");
```

This model allows any object type, but the caller must know the key and perform the cast.

## Type-safe modules

`ModuleManager` also supports type-keyed registration. The type can be a concrete class or an
interface. No interface is required.

Concrete class example:

```java
MarketDataClient client = new MarketDataClient();
ModuleManager.addModule(MarketDataClient.class, client);

MarketDataClient resolved = ModuleManager.getModule(MarketDataClient.class);
```

Interface-keyed implementation example:

```java
ModuleManager.addModule(MarketDataClient.class, new BinanceMarketDataClient());
MarketDataClient client = ModuleManager.getModule(MarketDataClient.class);
```

Configuration example:

```java
ModuleManager.addModule(MarketDataConfigurations.class, configurations);
MarketDataConfigurations configurations =
    ModuleManager.getModule(MarketDataConfigurations.class);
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
ModuleManager.addAdditionalModules("module-key", module);
ModuleManager.replaceAdditionalModules("module-key", replacement);
ModuleManager.getAdditionalModules("module-key");
ModuleManager.existAdditionalModules("module-key");
ModuleManager.removeAdditionalModules("module-key");
ModuleManager.getAdditionalModulesKeySet();
```

Type-keyed API:

```java
ModuleManager.addModule(Type.class, module);
ModuleManager.replaceModule(Type.class, replacement);
ModuleManager.getModule(Type.class);
ModuleManager.existModule(Type.class);
ModuleManager.removeModule(Type.class);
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

        MarketDataClient client = ModuleManager.getModule(MarketDataClient.class);
        if (client == null) {
            ProcessingResult.error(LogStatus.ERROR, "MarketDataClient module is null.");
            return;
        }

        ModuleManager.addModule(MarketDataProcessing.class, new MarketDataProcessing(client));
        new L2CommandSetter().processing();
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
