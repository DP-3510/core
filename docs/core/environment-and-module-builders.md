# Environment and module builders

**Source:** `io.github.dp3510.core.tools`, `io.github.dp3510.core.builders`, `io.github.dp3510.core.builders.env.modules`, `io.github.dp3510.core.modules`, `io.github.dp3510.core.interfaces.{environment,modules,configuration}` — `EnvironmentModule`, `Parse`, `*ModuleBuilder`, `*Module` config POJOs, `ModuleBuilderControllerModule`
**API surface:** `LxEnvironmentInt`, `LxConfigurableInt`, `LxBuildableInt`, `LxModuleBuilderControllerInt` (`io.github.dp3510.core.interfaces.*`)
**Audience:** consumers, contributors

## Purpose

Every configuration value core consumes arrives through one typed channel:
`LxEnvironmentInt`, an immutable key→value map seeded from `System.getenv()`.
Typed `parse*` methods delegate to `Parse.to*` and return
`ProcessingResult<T>` — never throw. Each `modules/*Module.java` POJO is a
plain `LxConfigurableInt` data holder; each `builders/env/modules/*Builder.java`
implements `LxBuildableInt<T>` and turns env vars into a configured instance.
`ModuleBuilderControllerModule` orchestrates registration and build order at
bootstrap. Per-var reference:
[reference/configuration/variables/README.md](../reference/configuration/variables/README.md) (196 per-var pages).

## `LxEnvironmentInt` / `EnvironmentModule`

`EnvironmentModule` (`tools/EnvironmentModule.java`) wraps an **unmodifiable
copy** of a `Map<String,String>`:

- `EnvironmentModule.system()` — snapshot of `System.getenv()` **minus the
  declared secret env keys** (`tools.SecretEnvKeys`, secret-zero s4): the
  four secret variables are filtered out during the copy so the snapshot
  never references their `String` values, and `get`/`isSet`/`asMap` treat
  them as absent. Secret consumers read them live through
  `readSecretCharArray` → `SecretEnvProbe` (`char[]`, wiped environ bytes);
  runtime `with`/`withAll` overrides of declared keys still land in the
  snapshot (`String`-typed — documented residual) and take precedence over
  the live probe. `EnvironmentModule.of(map)` — explicit map (tests,
  embedders) is trusted verbatim with no exclusions.
- `get(key)`, `isSet(key)` (non-null **and** non-empty), `asMap()`.
- `parseString`/`parseCharArray`/`parseInt`/`parsePort`/`parseLong`/`parseBytes`/`parseBoolean`
  — each with a no-default and a default-value overload, all returning
  `ProcessingResult<T>` via `Parse.to*` (`tools/Parse.java`). `parsePort`
  validates the port range; `parseCharArray` exists for secret material.
- `with(key, value)` / `withAll(map)` — return a **new** `EnvironmentModule`
  with the override applied (`null` value removes the key); overridden keys
  are tracked and queryable via `isOverridden`/`fetchOverriddenKeys`.
  `CoreBootstrapModule.Builder.property()` uses `with`.

`ModuleManager.setEnvironmentVariable(key, value)` performs the same
`with`-and-store update on the registered environment and returns the updated
`LxEnvironmentInt` in its result.

## The builder pattern

Every env builder follows the same shape (canonical example:
`builders/env/modules/VaultModuleBuilder.java`):

```java
public class VaultModuleBuilder implements LxBuildableInt<VaultModule> {

    private final LxEnvironmentInt environment;

    public VaultModuleBuilder() {
        this.environment = ModuleManager.getEnvironment();   // or injected
    }

    private VaultModule tryToBuild() {
        ProcessingResult<Boolean> vaultUseResult =
            environment.parseBoolean("VAULT_MODULE_USE", false);
        // ... one ProcessingResult<...> variable per env var ...

        if (!vaultUseResult.getSuccess() || ... )
            return null;                                     // any parse failure → null

        return new VaultModule(...);                         // full constructor, ARE_SET=true
    }

    @Override
    public ProcessingResult<VaultModule> build() {
        try {
            VaultModule module = tryToBuild();
            if (module == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build ...");
            return ProcessingResult.success(LogStatus.INFO, "... built successfully.", module);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building ...", e);
        }
    }
}
```

Rules the pattern encodes:

- Every builder first parses its `<PREFIX>_IS_CUSTOM` gate
  (`environment.parseBoolean("..._IS_CUSTOM", true)`). When it is `false`,
  the builder rebuilds against `EnvironmentModule.of(Map.of())` — an empty
  environment — so every custom variable is ignored and the module gets pure
  defaults. Absent or `true` preserves the normal path; an invalid value
  fails the build.
- All remaining parses happen first into `...Result` variables; **one** combined
  `getSuccess()` check decides — no partial builds.
- Conditional requirements (e.g. `VAULT_MODULE_HOST` only when `VAULT_MODULE_USE`) are
  validated after the combined check and return `null` on failure.
- `build()` is the only public entry; `tryToBuild()` is private and returns the
  POJO or `null` — `null` always maps to an `ERROR` result.
- `buildDefaultPreset()` (since 2.0.0-beta-01) is a `default` interface method
  returning an "unsupported" `ERROR` result; all twelve env builders override it
  with `new XBuilder(EnvironmentModule.of(Map.of())).build()` — an
  empty-environment rebuild equivalent to the `*_IS_CUSTOM=false` path
  (`ARE_SET=true` factory defaults). It exists for the
  `CORE_DEFAULT_PRESET_FALLBACK` opt-in (see
  [Build orchestration](#build-orchestration)); builders without a meaningful
  default — the HTTP client builders — keep the unsupported default.
- Builders read `ModuleManager.getEnvironment()` by default but accept an
  injected `LxEnvironmentInt` — that is how `CoreBootstrapModule.Builder.
  environment(...)`/`property(...)` reach the builders.

## Config POJOs (`LxConfigurableInt`)

`modules/*Module.java` classes are immutable data holders:

- `public final` fields grouped in logical pairs; no-arg constructor sets
  defaults (`false`, `0`, `"not-set"`, computed fields like `VAULT_ADDR`) and
  `ARE_SET = false`; the full constructor sets `ARE_SET = true`.
- Exception: `MainModule.CORE_AUTO_START` and `MainModule.IS_APP_ACTIVE` are
  `volatile` — they are **runtime controls**, not config (the app-activity
  watchdog flips `IS_APP_ACTIVE` during shutdown).
- `FileLoggingModule` adds `MODE_ALL_IN_ONE`/`MODE_PER_TYPE`/`MODE_MIXED`
  constants and value-equality helpers.
- Module inventory (12 POJOs) is tabled in
  [modules/Modules.md](modules/Modules.md).

## Build orchestration

`ModuleBuilderControllerModule` (`builders/`) drives two phases during
`CoreStarterModule.processing` (see [bootstrap-and-lifecycle.md](bootstrap-and-lifecycle.md)):

1. **Basic** — `debugging-module`, `file-logging-module`, `main-module`,
   `performance-module`, `performance-tuning-module`, `execution-module`,
   `root-protection-module`, `security-module`, `progress-module`.
2. **Additional** — gated on `MAIN_MODULE.CORE_AUTO_START`:
   `vault-module`, `network-module`, `clients-module`.

For each key it registers the env builder into `BuilderRegistry` and a
`DefaultModuleInstanceFactory` (no-arg reflection) into
`ModuleFactoryRegistry` — add-or-refresh: foreign builders/factories of a
different class are preserved. `buildRegisteredModules` then calls
`builder.build()` per key and `placeBuiltModule` stores the result under its
**concrete class** via `storeModule`, which is what
`ModuleManager.getMainModule()`/`getNetworkModule()`/… resolve.

**Default-preset fallback (since 2.0.0-beta-01):** `buildBasicModules` /
`buildAdditionalModules` parse `CORE_DEFAULT_PRESET_FALLBACK` once per group call
(`parseBoolean(..., false)`) and thread it into `buildRegisteredModules`. When
enabled, a failed `build()` triggers `tryPlaceDefaultPreset` →
`builder.buildDefaultPreset()`; on success the preset module is placed and a
`WARNING` (`"The module [key] failed to build; fell back to the default
preset."`) is logged while the original failure keeps its `ERROR` logs. A
missing/failed preset logs a `WARNING` and the group still reports the build
failure. **No module is excluded** — a `main-module` fallback produces
`CORE_AUTO_START=false` (explicit opt-out), so bootstrap succeeds with Phase 2 skipped (accepted
degraded mode; see
[../reference/configuration/variables/modules/CORE_DEFAULT_PRESET_FALLBACK.md](../reference/configuration/variables/modules/CORE_DEFAULT_PRESET_FALLBACK.md)
for the security-posture caveats). Scope: the L0 core groups only — upper-layer
module builds bypass this controller.

Upper layers rebuild modules the same way: `RebuildToolsCommand` (`$ rb-tools`)
and `BuildModulesCommand` (`$ rb-modules`) re-run the controller after env
edits (`$ env-edit`), and `LxModuleBuilderControllerInt` is the contract
implementations code against.

## Usage

Read configuration through the registered environment and build a module with
its env builder:

```java
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

LxEnvironmentInt env = ModuleManager.getEnvironment();
ProcessingResult<Boolean> autoStart = env.parseBoolean("MAIN_MODULE_CORE_AUTO_START", true);

// or override one key immutably, then parse from the derived environment
LxEnvironmentInt overridden = env.with("VAULT_MODULE_USE", "true");
```

For a full module build, go through `ModuleBuilderControllerModule` (see
[Build orchestration](#build-orchestration)) or instantiate the concrete
`builders/env/modules/*Builder` and call `build()` — never `tryToBuild()`,
which is private.

## Configuration

Representative knobs per module — full per-var pages under
[reference/configuration/variables/](../reference/configuration/variables/):

| Module | Key env vars (default) |
|--------|------------------------|
| `MainModule` | `MAIN_MODULE_CORE_AUTO_START` (`true`), `MAIN_MODULE_APP_NAME` (`"not-set"`), `MAIN_MODULE_IS_APP_ACTIVE` (`false`) |
| `DebuggingModule` | `DEBUGGING_MODULE_TOGGLE_TIME_HOURS` (`0`), `*_OUT_PUT` per `LogStatus` (INFO `false`, rest `true`) |
| `FileLoggingModule` | `FILE_LOGGING_ENABLED` (`false`), `FILE_LOGGING_BASE_DIRECTORY` (`"not-set"`), `FILE_LOGGING_MODE` (`ALL_IN_ONE`), `FILE_LOGGING_ALL_IN_ONE_FILE_NAME` (`core.log`), `FILE_LOGGING_TERMINAL_CAPTURE` (`true`), `FILE_LOGGING_TASK_LOGS_ENABLED` (`true`), per-status `FILE_LOGGING_*_OUT_PUT` |
| `NetworkModule` | `MAIN_MODULE_APP_PORT` (`8080`), `NETWORK_MODULE_SSL_ENABLED` (`false`), `NETWORK_MODULE_SSL_CONTEXT_NAME` (`TLS`), `NETWORK_MODULE_TLS_VERSION` (`TLSv1.3`), `NETWORK_MODULE_MTLS_ENABLED` (`false`), `NETWORK_MODULE_KEY_STORE_TYPE`/`NETWORK_MODULE_TRUST_STORE_TYPE` (`PKCS12`), paths/alias required when SSL on |
| `VaultModule` | `VAULT_MODULE_USE` (`false`), `VAULT_MODULE_PROTOCOL` (`https`), `VAULT_MODULE_PORT` (`8200`), `VAULT_MODULE_HOST` (required when use) |
| `ClientsModule` | see [http-clients.md](http-clients.md) |
| `PerformanceModule` | `PERFORMANCE_MODULE_STATS_LOG_ENABLED` (`true`), `PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS` (`60000`) |
| `PerformanceTuningModule` | 35 `PERF_*` vars — e.g. `PERF_HEAP_WARNING_PERCENT` (`75`), `PERF_HEAP_CRITICAL_PERCENT` (`90`), `PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS` (`5000`), `PERF_GC_MONITOR_ENABLED` (`true`), `PERF_ADAPTIVE_ENABLED` (`false`) |
| `ExecutionModule` | 18 `EXECUTION_MODULE_*` vars — e.g. `EXECUTION_MODULE_ENABLED` (`true`), `EXECUTION_MODULE_MAX_CONCURRENCY` (`availableProcessors`), `EXECUTION_MODULE_MAX_WORKLOADS` (`8`), `EXECUTION_MODULE_QUEUE_CAPACITY` (`1024`), `EXECUTION_MODULE_SHUTDOWN_DRAIN_MS` (`5000`), `EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS` (`0`), `EXECUTION_MODULE_FAILURE_POLICY` (`FAIL_FAST`) |
| `SecurityModule` | `SECURITY_TOKEN_SECRET_LENGTH_CHARS` (`32`, `>= 16`), `SECURITY_TOKEN_ID_GENERATION_ATTEMPTS` (`16`, `>= 1`) |
| `ProgressModule` | 8 `TERMINAL_PROGRESS_*` vars — e.g. `TERMINAL_PROGRESS_DEFAULT_WIDTH` (`240`), `TERMINAL_PROGRESS_MIN_LINE_WIDTH` (`71`), `TERMINAL_PROGRESS_MAX_LINE_WIDTH` (`360`), `TERMINAL_PROGRESS_BLINK_PERIOD_MS` (`500`), `TERMINAL_PROGRESS_MAX_VISIBLE_ROWS` (`8`) |
| `TerminalConfigurationsModule` | 10 `TERMINAL_*` vars (since `2.0.0-beta-01`) — `TERMINAL_HISTORY_MAX_SIZE` (`100`), `TERMINAL_COMPLETION_MAX_ROWS` (`8`), `TERMINAL_COMPLETION_MAX_CANDIDATES` (`64`), `TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS` (`100`), `TERMINAL_MAX_CHAIN_SEGMENTS` (`16`), `TERMINAL_MAX_SEGMENT_TOKENS` (`64`), `TERMINAL_APPROVAL_MAX_ATTEMPTS` (`3`), `TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS` (`300000`), `TERMINAL_COMMAND_TRACKER_MAX_ENTRIES` (`64`), `TERMINAL_MAX_CONCURRENT_COMMANDS` (`32`) — all-or-nothing env parse, `>= 1` validation; the concurrency cap's live consumer (`TerminalConcurrencyGateModule`) re-resolves the same env name per dispatch |

## Behavior notes

- Every builder returns `ProcessingResult`; `null` POJO → `ERROR`, exception →
  `EXCEPTION` with stack trace. A single bad var fails the whole module build,
  which fails the bootstrap phase that requested it — unless
  `CORE_DEFAULT_PRESET_FALLBACK=true` recovers the module with its
  factory-default preset via `LxBuildableInt.buildDefaultPreset()` (the original
  `ERROR` is preserved and a `WARNING` is logged).
- `Parse.to*` results distinguish "unset" (default applies) from "set but
  unparseable" (`ERROR` result) — env typos surface at bootstrap, not at first
  use.
- `EnvironmentModule` is immutable: `with`/`withAll` never mutate in place, so
  a builder holding an old reference keeps its snapshot — this is why
  `setEnvironmentVariable` re-stores the module and why builders must be
  re-registered (`$ rb-modules`) to pick up edits.
- Secret env vars are read via `readSecretCharArray` into `char[]` before
  entering the secret store — see [secrets-management.md](secrets-management.md)
  and [secret-lifecycle.md](secret-lifecycle.md).

## Related

- [bootstrap/EnvironmentModule.md](bootstrap/EnvironmentModule.md),
  [modules/ModuleBuilderControllerModule.md](modules/ModuleBuilderControllerModule.md),
  [modules/Modules.md](modules/Modules.md),
  [api/components/Parse.md](../api/components/Parse.md)
- [reference/configuration/variables/README.md](../reference/configuration/variables/README.md) — master env-var index
- [module-registry.md](module-registry.md), [bootstrap-and-lifecycle.md](bootstrap-and-lifecycle.md)
- [guides/configuration.md](../guides/configuration.md),
  [guides/output-and-modules.md](../guides/output-and-modules.md)

---

**Last verified:** 2.0.0 — 2026-12-23
