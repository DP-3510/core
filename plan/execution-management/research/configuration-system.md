# Research — Core configuration system

Repo: `/home/main/Projects/Repositories/own/sdks/core` — single Maven module, sources under `core/src/main/java/io/github/dp3510/core`. No `plan/` or `orch/` directory exists in this repo; the "module registry" migration is already landed in code (see §6).

## 1. Config classes — exact pattern

All seven config classes live in `configs/` and are **plain POJOs with public `UPPER_SNAKE` fields — no getters/setters, no interface, no base class**. Uniform shape:

- `public final <type> FIELD_NAME;` per setting; a trailing `public final boolean ARE_SET;`
- **No-arg constructor**: fills every field with a default (`false`, `0`, `"not-set"`) and sets `ARE_SET = false`.
- **Full constructor**: one parameter per field (one per line, `) {` on its own line), assigns all, sets `ARE_SET = true`.

Evidence:

| Class | File | Notes |
|---|---|---|
| `MainConfigurations` | `configs/MainConfigurations.java:7-39` | Exception to immutability: `CORE_AUTO_START` and `IS_APP_ACTIVE` are `public volatile` non-final runtime-control flags (lines 11-12). `CORE_VERSION` initialized from `CoreVersion.get()` (line 9). |
| `DebuggingConfigurations` | `configs/DebuggingConfigurations.java:6-58` | 7 log-output toggles + `TOGGLE_TIME_HOURS`. |
| `FileLoggingConfigurations` | `configs/FileLoggingConfigurations.java:6-104` | Only config with extra methods: `public static final String` mode constants (lines 8-10) and `hasSameLifecycleSettings`/`hasSameSettings` comparators (lines 77-103) — precedent for config comparison. |
| `NetworkConfigurations` | `configs/NetworkConfigurations.java:6-78` | Derived-value example: none here, but see Vault. |
| `VaultConfigurations` | `configs/VaultConfigurations.java:6-51` | Derived field `VAULT_ADDR` computed in both constructors from protocol/host/port (lines 24-27, 44-47). |
| `ClientsConfigurations` | `configs/ClientsConfigurations.java:6-72` | Groups of `BUILD_X` flags + timeout/TLS per client. |
| `PerformanceConfigurations` | `configs/PerformanceConfigurations.java:6-29` | Minimal example (2 fields + `ARE_SET`). |

Key point for the new design: `ARE_SET` distinguishes "defaults placeholder" from "explicitly built" — consumers check null-ness via `ModuleManager.getXConfigurations() == null` in practice more than `ARE_SET` (e.g. `ModuleBuilderController.java:182`, `NetworkSecretsEnvLoader.java:31`).

## 2. Builders — exact contract

Location: `builders/env/configurations/*Builder.java`. Contract (verified in `MainConfigurationsBuilder` and `NetworkConfigurationsBuilder`):

- `private final Environment environment;` field.
- **Two constructors**: no-arg → `ModuleManager.getEnvironment()`; `Environment` arg → null-coalesces to `ModuleManager.getEnvironment()` (`MainConfigurationsBuilder.java:15-23`). This is the injection seam for alternate config sources.
- `private XConfigurations tryToBuild()`: calls `environment.parseBoolean/parseString/parsePort/parseLong("ENV_NAME"[, default])` → each returns `ProcessingResult<T>` → variables suffixed `Result` → single `if` checking all `getSuccess()` (either `a && b && c` positive form `MainConfigurationsBuilder.java:31-34`, or negated form `NetworkConfigurationsBuilder.java:70-76`) → `new XConfigurations(...result.getData()...)` or `return null`.
- Builders may do their own validation post-parse: `isSupportedTlsVersion` gate in `NetworkConfigurationsBuilder.java:78-81` (emits `ProcessingResult.error` then `return null`), and conditional sub-trees — SSL-disabled short-circuit `buildDisabledSslConfigurations` (lines 36-58, 83-90).
- `public ProcessingResult<XConfigurations> processing()` — whole body wrapped in try/catch; `tryToBuild() == null` → `ProcessingResult.error(LogStatus.ERROR, "Failed to build the X module.")`; success → `ProcessingResult.success(LogStatus.INFO, "The X module was built successfully.", cfg)`; catch → `error(LogStatus.EXCEPTION, ..., e)` (`MainConfigurationsBuilder.java:45-57`, `NetworkConfigurationsBuilder.java:128-140`).
- `DebuggingConfigurationsBuilder` adds static facades: `public static ProcessingResult<DebuggingConfigurations> processing()` / `processing(Environment)` delegating to instance `processingWithResult()` (`DebuggingConfigurationsBuilder.java:58-68`).

Env parsing layer: `Environment` (`tools/Environment.java`) is an **immutable overlay map** — `system()`, `of(Map)`, `with(k,v)`, `withAll(map)` produce copies (lines 38-167); `parseX` methods delegate to `Parse.toX` and return `ProcessingResult<T>` (lines 64-133); tracks `overriddenKeys` for `$ env-edit` auditability (lines 173-184). `Parse` (`tools/Parse.java`) provides `toString/toCharArray/toInt/toPort/toLong/toBoolean` each with a `defaultValue` overload that returns success-with-default when the var is unset (lines 151-184) — **this is the existing "defaults fallback" mechanism, but only single-level: env var → hardcoded default**.

Orchestration: `ModuleBuilderController` (`builders/ModuleBuilderController.java`) runs builders in fixed groups — `buildBasicConfigModules(Environment)` (debugging → file-logging → main → performance, lines 39-86) and `buildAdditionalConfigModules(Environment)` (vault → network → clients, lines 97-138); each result gates `ModuleManager.setXConfigurations(...)`; any failure flips `allModulesWereBuilt` and returns one error. **Builders never mutate ModuleManager themselves — the controller places the results.**

## 3. Loaders — env and remote

`loaders/env/secrets/*EnvLoader.java`, `loaders/remote/secrets/NetworkSecretsLoader.java`, orchestrated by `loaders/DataLoadController.java`.

- **Important correction to the style doc**: there is **no `public static` fields + `WERE_LOADED` flag pattern anywhere in this repo** (grep for `WERE_LOADED` = 0 hits). That pattern described remotely-loaded *configurations* in other services (e.g. infra-plane). In core, loaders only populate `SecretManager` (char[] secrets), never config objects.
- `NetworkSecretsEnvLoader` (loaders/env/secrets/NetworkSecretsEnvLoader.java:13-83): same dual-constructor `Environment` pattern; `tryToLoad()` guards on `ModuleManager.getNetworkConfigurations()`/`SSL_ENABLED`; loads `KEY_STORE_PWD`/`TRUST_STORE_PWD` via `environment.parseCharArray` into `SecretManager`; tracks partial-failure via `allSecretsWereLoaded` boolean; public entry `processingWithResult()` returns `ProcessingResult<Boolean>`; deprecated `void processing()` retained.
- `NetworkSecretsLoader` (remote, lines 15-148): pulls `NetworkConfigurations`/`VaultConfigurations` from ModuleManager, iterates up to 3 HttpClients in priority order custom → default → trust-every-one (lines 26-64, emits `SECURITY` log on trust-all fallback), parses Vault JSON, `putSecrets()` into SecretManager, then removes vault coordinates (lines 139-140).
- `DataLoadController` chains env then remote loaders, propagating `ProcessingResult` failures (lines 31-65).

## 4. `ProcessingResult<T>` API surface

`interfaces/Processing.java` is trivial — `void processing()` single method (lines 6-8). The real contract is `tools/debugging/ProcessingResult.java`:

- **Fields**: `success` (Boolean), `createdAt` (ZonedDateTime), `logStatus`, `message`, `log` (lazy), `stackTrace`, `data` (T), `dataOutput`, `outputSuppressed` (lines 35-43).
- **LogStatus enum**: `INFO, MESSAGE, SECURITY, WARNING, ERROR, EXCEPTION` (lines 26-33).
- **Logging on construction**: private constructor calls `tryOutPut()`/`tryOutPutWithStackTrace()` unless `outputSuppressed` (lines 84-88) → `isOutPutEnabled()` consults `ModuleManager.getDebuggingConfigurations()` per-status toggles (lines 240-259) and `isFileOutPutEnabled()` consults `FileLoggingConfigurations` (279-293) → `LogOutput.print(...)` routes ERROR/EXCEPTION/SECURITY to stderr (line 309). **Constructing a result IS the log call.**
- **Factories** (all static generic): `success(...)` ×5 (lines 106-124), `successWithDataOutput` ×2, `successWithoutOutput` ×1 (144-150); `error(...)` ×6 incl. `Throwable` variants that capture `ExceptionDiagnostics.build` stack traces (153-175), `errorWithDataOutput` ×3, `errorWithoutOutput` ×2 (177-214).
- **Getters**: `getSuccess/getLogStatus/getCreatedAt/getMessage/getLog/getStackTrace/getData` (91-103).
- Relevant for hierarchical config: `successWithoutOutput`/`errorWithoutOutput` exist precisely because per-item construction floods sinks — a per-task/per-candle resolution path should use the WithoutOutput variants.

## 5. Consumer-provided configuration — precedent

- `ModuleManager` config accessors: typed getters/setters per config class (ModuleManager.java:97-160). Setters are `synchronized`-free `storeModule` puts + an INFO `ProcessingResult` log; replace-by-set is the supported mutation model ("Configuration rebuilds replace configuration objects", docs README line 125).
- Consumer injection points that exist today:
  - `Environment` injection into `CoreStarter(appVersion, environment)` (CoreStarter.java:32-41) and `CoreBootstrap.Builder.environment()/property(k,v)` (CoreBootstrap.java:64-79) — the canonical "consumer supplies config values" path. `Environment.of(map)` is the documented isolated/test config source.
  - Direct `ModuleManager.setXConfigurations(new XConfigurations(...))` — consumers can bypass env builders entirely; nothing enforces `ARE_SET`.
  - `LxModuleBuilderControllerInt` (interfaces/LxModuleBuilderControllerInt.java): `buildLxConfigurationModules()` + `buildLxTools()` — the L1/L2 counterpart contract for upper layers building *their own* config modules; the core orchestrator does not invoke it polymorphically.
  - `LxDataLoadControllerInt` (loadEnvData/loadRemoteData/loadEnvSecrets/loadRemoteSecrets) — same for loaders.
- There is **no config interface/contract** — consumers can't supply "an implementation of WorkloadConfiguration"; they can only register arbitrary objects via `ModuleManager.addModule(Class<T>, T)` / `addAdditionalModule("key", obj)`.

## 6. Registry / module discovery

`ModuleManager` is already migrated to a typed registry (the module-registry initiative appears landed):

- `private static final ConcurrentHashMap<String, Object> ADDITIONAL_MODULES` (line 27) — legacy kebab-key registry.
- `private static final ConcurrentHashMap<Class<?>, Object> TYPED_MODULES` (line 28) — the new registry; static block seeds `Environment`, `Main/Debugging/FileLogging/PerformanceConfigurations`, `CoreLifecycleStatus`, `SecretManager`, `HttpClientModules` (lines 30-39).
- Generic typed API: `addModule/replaceModule/getModule/removeModule/existModule/getTypedModuleTypes/requireModule` (lines 190-239) — `requireModule`/`requireAdditionalModule` return `ProcessingResult<T>` with type-mismatch errors (lines 230-257).
- `docs/1.5.0/architecture/README.md:94-118` documents the model and explicitly states: *"The process-wide model means one core context per JVM. Instance-isolated multi-context bootstraps in one JVM remain out of scope."* — the central architectural constraint for per-workload config.
- No plugin/ServiceLoader discovery — registration is programmatic only.

## 7. Gaps vs hierarchical execution configuration

| Need | Status today |
|---|---|
| Interface-based config contracts (`WorkloadConfiguration`, `TaskConfiguration`…) | **None.** Configs are concrete POJOs; no `XConfigurationsInt` naming precedent, no common config interface. You'd need a new `configs/` contract layer (e.g. `LxConfigurationInt`) matching the `...Int` convention. |
| Per-instance resolution (task > workload > defaults > global) | **None.** `ModuleManager` is a single static process-wide map; docs explicitly scope out multi-context (`docs/1.5.0/architecture/README.md:117-118`). All lookups are `ModuleManager.getX()` statics — no instance-scoped resolution chain, no context object to carry a resolved config set. |
| Multi-level fallback | **One level only**: env var → builder's hardcoded default (`Parse.toX(varName, value, defaultValue)`). No chain-of-responsibility/parent-config resolution; nothing like `resolve(task, workload, core, global)`. |
| Composition/override of config objects | Only `Environment.with/withAll` (map overlay before building) and `FileLoggingConfigurations.hasSameSettings` (comparison, not merge). No config-to-config merge/copy-with-override. |
| Replaceable/extensible config modules | Partially: `ModuleManager.replaceModule(Class<T>, T)` (line 197) and the string-key registry allow swapping, but keyed by concrete type/string — consumers can't substitute a different implementation of a config *contract*. Builders are concrete classes; `ModuleBuilderController` hardcodes the builder list (no registry of builders, no ordering metadata). |
| Validation contract | Ad-hoc inside `tryToBuild()` (e.g. TLS version gate). No `ValidatorInt` precedent for configs; validators elsewhere are `private boolean` methods logging `ProcessingResult.error`. |
| Mutability model | Mostly immutable `final` fields — good fit for resolved effective configs. But `MainConfigurations` has mutable volatile flags, and ModuleManager setters allow unrestricted replacement. |
| Result/logging discipline | Fully reusable: `ProcessingResult<T>` factories, `LogStatus`, `...WithoutOutput` variants for high-frequency per-task resolution. `Environment.parse*`/`Parse.to*` reusable for leaf-level parsing. |
| Progress bars | `TerminalProgressController` + `CoreBootstrapProgressController` exist for bootstrap; a config-resolution pipeline that iterates workloads/tasks must wire its own sessions (per global progress-bar rule). |

**Recommended reuse path**: keep `XConfigurations` POJO shape + `ARE_SET`, keep `...Builder` + `tryToBuild` + `ProcessingResult` contract, but introduce (a) config interfaces, (b) a non-static resolver/context object (ModuleManager's statics can't serve per-task), (c) a merge/overlay step between levels analogous to `Environment.withAll`, and (d) `...WithoutOutput` results inside per-item resolution loops.

Nothing blocked the research; all files read successfully.
