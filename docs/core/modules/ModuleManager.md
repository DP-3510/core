# ModuleManager

`io.github.dp3510.core.core.ModuleManager` — process-wide runtime registry for core and upper-layer
modules. Registry fields are `volatile`; string-keyed and type-keyed module storage use concurrent maps.

The registry is intentionally process-scoped: the supported model is one core runtime per JVM service.

## Core modules

| Module | Setter / Getter |
|--------|-----------------|
| `LxEnvironmentInt` (`EnvironmentModule`) | `set/getEnvironment`, `setEnvironmentVariable`, `existEnvironmentVariable` — since 1.5.0 |
| `MainModule`, `DebuggingModule`, `FileLoggingModule` | `set/getMainModule`, `set/getDebuggingModule`, `set/getFileLoggingModule` |
| `NetworkModule`, `VaultModule`, `ClientsModule` | `set/get*Module` |
| `PerformanceModule`, `PerformanceTuningModule`, `ExecutionModule` | `set/getPerformanceModule`, `set/getPerformanceTuningModule`, `set/getExecutionModule` |
| `FileLoggingControllerModule` | `set/getFileLoggingControllerModule` — active run-folder/file-sink lifecycle module |
| `ObjectMapper`, `Scanner` | `set/getObjectMapper`, `set/getScanner` |
| `HttpClient` custom / default / trust-everything | `set/getCustomHttpClient`, `set/getDefaultHttpClient`, `set/getTrustEveryOneHttpClient` |
| `LxNetworkClientInt` (`NetworkRequestSenderModule`) | `getNetworkClient()`, `setNetworkClient(...)`, `initNetworkClient()`, `getPreferredHttpClient()` — fixed root `network-request-sender` |
| `TerminalModule` | `initTerminal()`, `initTerminal(boolean)`, `getTerminal()` — initialization is idempotent |
| `LxProgressControllerInt` | `initTerminalProgressController()`, `getTerminalProgressController()`, `setTerminalProgressController(...)` — idempotent process-wide progress controller (since 1.5.1-beta) |
| `LxPerformanceMonitorInt` | `initPerformanceMonitor()`, `getPerformanceMonitor()`, `setPerformanceMonitor(...)` — idempotent process-wide live metrics monitor (since 1.5.1-beta) |
| `LxSecretStoreInt` (`SecretManagerModule`) | `getSecretManager()` |
| `LxPerfModuleInt`, `LxPerformanceConstraintsInt` | `getPerfModule()`, `getPerformanceConstraints()` — perf-module facade and live ceilings (since 2.0.0-beta-01) |
| `LxAppActivityInt` | `getAppActivity()`, `initAppActivity()` — `IS_APP_ACTIVE` signal layer (since 2.0.0-beta-01) |
| `LxExecutionManagerInt`, `LxExecutionMetricsInt`, `LxCancellationTokenInt` | `getExecutionManager()`, `getExecutionMetrics()`, `getExecutionCancellationToken()` plus `init*()` variants — execution engine fixed roots (since 2.0.0-beta-01) |
| `WorkerPoolInt`, `ExecutionSchedulerInt`, `CycleControllerInt`, `ConfigurationResolverInt` | `getModule(WorkerPoolInt.class)` (the removed `getExecutionWorkerPool()` dangerous-use accessor's replacement; consumers must go through `getExecutionManager()`/`LxExecutionManagerInt`), `getExecutionScheduler()`, `getExecutionCycleController()`, `getExecutionResolver()` plus `init*()` variants — execution engine SPI roots (since 2.0.0-beta-01) |
| `LxModuleRegistryInt`, `BuilderRegistry`, `ModuleFactoryRegistry` | `getModuleRegistry()`, `getBuilderRegistry()`, `getModuleFactoryRegistry()` — typed-module infrastructure (since 2.0.0-beta-01) |
| App version | `setAppVersion(String)`, `getAppVersion()` |
| Lifecycle | `getCoreLifecycleStatus()` |

Most accessors log at `INFO` level. This is silent with the default `DEBUGGING_MODULE_INFO_OUT_PUT=false` but can be
noisy when info output is enabled.

## Runtime environment

Since 1.5.0 the registry owns the runtime `LxEnvironmentInt` selected during bootstrap. It starts from the
process environment unless an isolated environment is injected. `setEnvironmentVariable(name, value)`
replaces the immutable environment with an overlaid copy, so readers always see a consistent snapshot.
`$ env-edit` uses this API. Core builders and secret loaders consume `getEnvironment()` by default;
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

The plural convenience methods `addAdditionalModules`, `replaceAdditionalModules`, and
`removeAdditionalModules` were removed in `2.0.0`; only the singular boolean-returning methods
exist (see [migration](../../guides/migration.md)).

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
different type. This avoids manual casts and null checks in upper layers — prefer it over a raw `getAdditionalModules(key)` cast when consuming keyed modules.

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

## Fixed-root registry guards

Four fixed-root keys and their typed entries are reserved for the composition root (see
[architecture/module-orientation.md](../../architecture/module-orientation.md#fixed-vs-replaceable-boundary)).
The guards are enforced, not just documented:

- `replaceModule`/`removeModule`/`addModule` and the keyed equivalents **reject** mutations of
  fixed-root types and keys with `LogStatus.WARNING` and no state change.
- `storeFixedRootModule(Class, String, T)` — the composition-root store — validates that both the
  type and the key belong to the fixed-root sets and **rejects a null module**: fixed roots can no
  longer be cleared through the registry. `LxProgressControllerInt` is itself a fixed-root type, so
  `setTerminalProgressController(...)`/`initTerminalProgressController()` write the typed and keyed
  `terminal-progress-controller` entries atomically through the 3-arg store.
- Because the concrete `ModuleManagerModule` is itself reachable via
  `getModule(ModuleManagerModule.class)`, these rejections apply to every caller — there is no
  unguarded bypass left.

## Runtime status

`CoreRuntimeStatus.capture()` reads the registry and runtime tools into an immutable operational
snapshot. `$ rtm-stats` prints the same information in the terminal. Secret keys may be shown, but
secret values are never included.

## App version

```java
ModuleManager.setAppVersion("2.5.0");   // also done by CoreBootstrapModule/CoreStarterModule
ModuleManager.getAppVersion();          // "not-set" until set
```

Displayed by `$ main-stats` and `$ rtm-stats`.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
