# Lx modules and shared module registration

In the DP-3510 architecture, a **module** is any object that one layer builds and another layer or
application component needs to reuse. A module is not limited to interfaces. It can be any class
type:

- configuration objects, for example `InfrastructureConfigurations`;
- adapters, for example `InfraPlaneAdapter`;
- parsers and response handlers;
- data handlers and processing helpers;
- services and controllers;
- application-specific objects;
- implementations registered under an interface type.

Terminal commands are usually registered in `Terminal`, while reusable layer objects are registered
in `ModuleManager`.

## Layer naming convention

Upper layers prefix their builders and starters with their layer number:

```text
L1ModuleBuilderController
L1AppStarter
L2CommandSetter
L2AppStarter
```

`market-data-collector` is an L2 application over the L1 `infra-plane-integration-sdk` and L0 core.

## String-keyed modules

The established integration style uses kebab-case keys. In the L1 SDK style, a module builder can
register configuration and tooling objects:

```java
ModuleManager.addAdditionalModules("infrastructure-configurations", configurations);
ModuleManager.addAdditionalModules("infra-plane-response-parser", new ResponseHandler());
```

The L1 application starter can then register an adapter:

```java
ModuleManager.addAdditionalModules("infra-plane-adapter", new InfraPlaneAdapter());
```

`market-data-collector` consumes that adapter in its processing classes:

```java
this.adapter = (InfraPlaneAdapter) ModuleManager.getAdditionalModules("infra-plane-adapter");
```

This model allows any object type, but the caller must know the key and perform the cast.

## Type-safe modules

`ModuleManager` also supports type-keyed registration. The type can be a concrete class or an
interface. No interface is required.

Concrete class example:

```java
InfraPlaneAdapter adapter = new InfraPlaneAdapter();
ModuleManager.addModule(InfraPlaneAdapter.class, adapter);

InfraPlaneAdapter resolved = ModuleManager.getModule(InfraPlaneAdapter.class);
```

Interface-keyed implementation example:

```java
ModuleManager.addModule(MarketDataClient.class, new BinanceMarketDataClient());
MarketDataClient client = ModuleManager.getModule(MarketDataClient.class);
```

Configuration example:

```java
ModuleManager.addModule(InfrastructureConfigurations.class, configurations);
InfrastructureConfigurations configurations =
    ModuleManager.getModule(InfrastructureConfigurations.class);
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

The `market-data-collector` pattern is:

1. L1 builds shared configurations and infrastructure tools.
2. L1 registers an `InfraPlaneAdapter` module.
3. L2 starts after L1.
4. L2 setters and processing classes retrieve the adapter module.
5. L2 registers its own terminal commands in `Terminal`.

Simplified example:

```java
public class L2AppStarter implements LxAppStarterInt {

    public void processing() {
        new L1AppStarter().processing();

        InfraPlaneAdapter adapter = ModuleManager.getModule(InfraPlaneAdapter.class);
        if (adapter == null) {
            ProcessingResult.error(LogStatus.ERROR, "InfraPlaneAdapter module is null.");
            return;
        }

        ModuleManager.addModule(MarketDataProcessing.class, new MarketDataProcessing(adapter));
        new L2CommandSetter().processing();
    }
}
```

## Choosing string keys or type keys

Use type keys when the object has one clear type and consumers compile against that type. It avoids
cast mistakes and accidental key differences.

Use string keys when:

- multiple objects of the same class must coexist;
- the key is part of a cross-repository contract;
- consumers intentionally depend on a dynamic module name;
- migrating existing layer code such as `infra-plane-adapter` or `infrastructure-configurations`.

Both registration models can be used together during migration.

## Operational rules

- Register modules only after their dependencies are built.
- Check the registration result or validate that the module exists before continuing startup.
- Do not silently overwrite shared modules; use explicit replacement.
- Prefer immutable configuration objects.
- Do not print module objects that contain secret material.
- Keep keys kebab-case when using the string-keyed API.
