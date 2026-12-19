# Module-system contracts

**Source:** `io.github.dp3510.core.interfaces.modules`
**Audience:** module authors, framework integrators
**Built-in implementations:** `ModuleManagerModule` (registry),
`ModuleBuilderControllerModule` (builder controller)

These contracts define the typed/keyed module registry and the builder roles
used during boot. The registry surface mirrors the static `ModuleManager`
accessors — `ModuleManager.getModuleRegistry()` returns the same
`LxModuleRegistryInt` that backs `ModuleManager.addModule/getModule/...`.

## `LxModuleRegistryInt`

```java
public interface LxModuleRegistryInt {
    // TYPED REGISTRY
    public <T> boolean addModule(Class<T> type, T module);
    public <T> boolean replaceModule(Class<T> type, T module);
    public <T> T getModule(Class<T> type);
    public boolean removeModule(Class<?> type);
    public boolean existModule(Class<?> type);
    public Set<Class<?>> getTypedModuleTypes();
    public <T> ProcessingResult<T> requireModule(Class<T> type);

    // KEYED REGISTRY
    public boolean addModule(String key, Object module);
    public boolean replaceModule(String key, Object module);
    public Object getModule(String key);
    public boolean removeModule(String key);
    public boolean existModule(String key);
    public Set<String> getModuleKeys();
    public ProcessingResult<Object> requireModule(String key);

    // BUILDER & FACTORY REGISTRIES
    public BuilderRegistry getBuilderRegistry();
    public ModuleFactoryRegistry getModuleFactoryRegistry();

    // ADDITIONAL REGISTRY API
    public <T> void storeModule(Class<T> type, T module);
    public <T> ProcessingResult<T> requireModule(String key, Class<T> type);
}
```

Dual registry: **typed** entries keyed by `Class`, **keyed** entries keyed by
string (kebab-case module keys). `requireModule` variants return a
`ProcessingResult` error when absent — prefer them at call sites that must not
proceed silently. `storeModule` is the internal store path used by
`ModuleManager` fixed-root writes; it bypasses the boolean add/replace result.

Fixed-root types (e.g. `LxProgressControllerInt`, `TerminalModule`) are
protected: `ModuleManager`'s fixed-root writes go through the registry
implementation's `storeFixedRootModule` path, which validates the type/key
pair and rejects null clears (fix-11 / D7).

**Usage** — the typed get/require pattern used across `src/main`:

```java
LxPerformanceConstraintsInt constraints =
    ModuleManager.getModule(LxPerformanceConstraintsInt.class);   // nullable

// or the fail-loud variant:
ProcessingResult<LxProgressControllerInt> controllerResult =
    ModuleManager.requireModule(LxProgressControllerInt.class);
if (!controllerResult.getSuccess())
    return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, progress controller is absent.");
```

## `LxModuleBuilderControllerInt`

```java
public interface LxModuleBuilderControllerInt {
    public ProcessingResult<Boolean> buildLxModules();
    public ProcessingResult<Boolean> buildLxTools();
}
```

Shape contract for the boot-time builder: `buildLxModules()` builds and
registers core modules, `buildLxTools()` builds tools/adapters. Implemented by
`ModuleBuilderControllerModule`; upper layers mirror the same two-phase shape.

## `LxBuildableInt<T>`

```java
public interface LxBuildableInt<T> {
    public ProcessingResult<T> build();

    default ProcessingResult<T> buildDefaultPreset();
}
```

Role for config/module builders — the env builders under
`builders/env/**` implement it; `ModuleBuilderControllerModule` iterates
registered builders and collects their `ProcessingResult`s.

`buildDefaultPreset()` (added in 2.0.0-beta-01) is a `default` method returning an
"unsupported" `ERROR` result; the twelve env builders override it with an
empty-environment rebuild (`new XBuilder(EnvironmentModule.of(Map.of())).build()`)
so `CORE_DEFAULT_PRESET_FALLBACK` can substitute factory defaults for a failed
`build()`. Builders without a meaningful default inherit the unsupported result.

## `LxModuleFactoryInt<T>`

```java
public interface LxModuleFactoryInt<T> {
    public ProcessingResult<T> create();
}
```

Role for module factories registered in the `ModuleFactoryRegistry` — creates
module instances on demand (used by the lazy `ModuleManager.init*` paths such
as `initExecutionManager`).

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-19
