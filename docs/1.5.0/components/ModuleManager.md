# ModuleManager

`io.github.dp3510.core.main.ModuleManager` — process-wide runtime registry for core and upper-layer
modules. Registry fields are `volatile`; string-keyed and type-keyed module storage use concurrent maps.

The registry is intentionally process-scoped: the supported model is one core runtime per JVM service.

## Core modules

| Module | Setter / Getter |
|--------|-----------------|
| `Environment` | `set/getEnvironment`, `setEnvironmentVariable`, `existEnvironmentVariable` — since 1.5.0 |
| `MainConfigurations`, `DebuggingConfigurations`, `FileLoggingConfigurations` | `set/getMainConfigurations`, `set/getDebuggingConfigurations`, `set/getFileLoggingConfigurations` |
| `NetworkConfigurations`, `VaultConfigurations`, `ClientsConfigurations` | `set/get*Configurations` |
| `FileLoggingController` | `set/getFileLoggingController` — active run-folder/file-sink lifecycle module |
| `ObjectMapper`, `Scanner` | `set/getObjectMapper`, `set/getScanner` |
| `HttpClient` custom / default / trust-everything | `set/getCustomHttpClient`, `set/getDefaultHttpClient`, `set/getTrustEveryOneHttpClient` |
| `Terminal` | `initTerminal()`, `initTerminal(boolean)`, `getTerminal()` — initialization is idempotent |
| `LxTerminalProgressControllerInt` | `initTerminalProgressController()`, `getTerminalProgressController()`, `setTerminalProgressController(...)` — idempotent process-wide progress controller (since 1.5.1-beta) |
| `LxPerformanceMonitorInt` | `initPerformanceMonitor()`, `getPerformanceMonitor()`, `setPerformanceMonitor(...)` — idempotent process-wide live metrics monitor (since 1.5.1-beta) |
| `SecretManager` | `getSecretManager()` |
| App version | `setAppVersion(String)`, `getAppVersion()` |
| Lifecycle | `getCoreLifecycleStatus()` |

Most accessors log at `INFO` level. This is silent with the default `INFO_OUT_PUT=false` but can be
noisy when info output is enabled.

## Runtime environment

Since 1.5.0 the registry owns the runtime `Environment` selected during bootstrap. It starts from the
process environment unless an isolated environment is injected. `setEnvironmentVariable(name, value)`
replaces the immutable environment with an overlaid copy, so readers always see a consistent snapshot.
`$ edit-env-var` uses this API. Core builders and secret loaders consume `getEnvironment()` by default;
upper layers should use the same source when they reload environment-driven modules.

## String-keyed additional modules

Cross-layer shared state can be addressed by kebab-case keys. Use the singular registration methods
when explicit boolean status is needed:

```java
boolean added = ModuleManager.addAdditionalModule("my-module", myObject);
boolean replaced = ModuleManager.replaceAdditionalModule("my-module", other);
Object module = ModuleManager.getAdditionalModules("my-module");
boolean exists = ModuleManager.existAdditionalModules("my-module");
boolean removed = ModuleManager.removeAdditionalModule("my-module");
Set<String> keys = ModuleManager.getAdditionalModulesKeySet();
```

The legacy plural methods `addAdditionalModules`, `replaceAdditionalModules`, and
`removeAdditionalModules` keep their original `void` signatures for `1.3.x` compatibility.

`add` does not overwrite an existing key. `replace` only works when the key already exists. Check the
boolean result during startup instead of assuming registration succeeded.

## Required typed access for string keys

A string-keyed module can be consumed with explicit type validation:

```java
ProcessingResult<MyAdapter> adapterResult =
    ModuleManager.requireAdditionalModule("my-adapter", MyAdapter.class);

if (!adapterResult.getSuccess())
    return;

MyAdapter adapter = adapterResult.getData();
```

The result fails when the key is missing, the expected type is null, or the registered object has a
different type. This avoids manual casts and null checks in upper layers.

## Type-safe modules

Use class-based registration for concrete upper-layer contracts. The key can be a concrete class or an
interface; implementations are not required to implement a core interface.

```java
boolean added = ModuleManager.addModule(MyAdapter.class, adapter);
boolean replaced = ModuleManager.replaceModule(MyAdapter.class, replacement);
MyAdapter adapter = ModuleManager.getModule(MyAdapter.class);
boolean exists = ModuleManager.existModule(MyAdapter.class);
boolean removed = ModuleManager.removeModule(MyAdapter.class);
Set<Class<?>> types = ModuleManager.getTypedModuleTypes();
```

Required access returns a `ProcessingResult`:

```java
ProcessingResult<MyAdapter> adapterResult = ModuleManager.requireModule(MyAdapter.class);
```

Type-keyed registration avoids cast errors and accidental key differences. String keys remain useful
when multiple objects of the same class must coexist or when the key is part of a cross-repository
contract.

## Runtime status

`CoreRuntimeStatus.capture()` reads the registry and runtime tools into an immutable operational
snapshot. `$ runtime-stats` prints the same information in the terminal. Secret keys may be shown, but
secret values are never included.

## App version

```java
ModuleManager.setAppVersion("2.5.0");   // also done by CoreBootstrap/CoreStarter
ModuleManager.getAppVersion();          // "not-set" until set
```

Displayed by `$ main-stats` and `$ runtime-stats`.
