# Modules

`io.github.dp3510.core.modules` — the fourteen configuration objects. Most state is immutable after
construction; the common pattern is:

- `public final` fields, grouped in logical pairs;
- no-arg constructor with defaults (`false`, `0`, `"not-set"`, `ARE_SET = false`);
- full constructor with `ARE_SET = true`;
- mutable `volatile` fields only for the named runtime controls `MainModule.CORE_AUTO_START`
  and `MainModule.IS_APP_ACTIVE`.

| Class | Fields | Built by |
|-------|--------|----------|
| `MainModule` | `CORE_VERSION` (loaded by `CoreVersion` from Maven-filtered build metadata), `CORE_AUTO_START`, `IS_APP_ACTIVE` (volatile), `APP_NAME`, `FAILSAFE_MODE` | `MainModuleBuilder` |
| `DebuggingModule` | `TOGGLE_TIME_HOURS`, one `*_OUT_PUT` per `LogStatus` | `DebuggingModuleBuilder` |
| `FileLoggingModule` | enable flag, explicit base directory, output mode, all-in-one file name, terminal-capture settings, per-task log settings, one file-output toggle per `LogStatus` | `FileLoggingModuleBuilder` |
| `NetworkModule` | `APP_PORT`, `NETWORK_MODULE_SSL_ENABLED`, `NETWORK_MODULE_SSL_CONTEXT_NAME`, `NETWORK_MODULE_TLS_VERSION`, `NETWORK_MODULE_MTLS_ENABLED`, keystore/truststore path+type, `NETWORK_MODULE_KEY_STORE_ALIAS` | `NetworkModuleBuilder` |
| `VaultModule` | `VAULT_MODULE_USE`, `VAULT_MODULE_PROTOCOL`, `VAULT_MODULE_HOST`, `VAULT_MODULE_PORT`, computed `VAULT_ADDR` | `VaultModuleBuilder` |
| `ClientsModule` | per-client build flag + connection timeout + TLS version + fallback flag, `TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE`, `HTTP_REQUESTS_TIME_OUT_MS`, retry policy (`HTTP_REQUESTS_RETRY_*`, `HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES`, `HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS`), `HTTP_BODY_READER_*`, `HTTP_RESPONSE_MAX_BODY_BYTES`, `HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES` | `ClientsModuleBuilder` |
| `PerformanceModule` | `PERF_STATS_LOG_ENABLED`, `PERF_STATS_LOG_INTERVAL_MS` | `PerformanceModuleBuilder` |
| `PerformanceTuningModule` | the 35 `PERF_*` fields — CPU/worker ceilings, memory/GC thresholds, cleanup, adaptive policy, metrics persistence | `PerformanceTuningModuleBuilder` |
| `ExecutionModule` | the 17 `EXECUTION_MODULE_*` fields — engine switch, ceilings, queue bound, failure policy, drain, cancellation, activity watch, metrics, bounded permit wait | `ExecutionModuleBuilder` |
| `RootProtectionModule` | `ROOT_PROTECTION_MODE`, `ROOT_PROTECTION_MAX_ACTIVE_TOKENS` | `RootProtectionModuleBuilder` |
| `SecurityModule` | `SECURITY_TOKEN_SECRET_LENGTH_CHARS`, `SECURITY_TOKEN_ID_GENERATION_ATTEMPTS` | `SecurityModuleBuilder` |
| `ProgressModule` | the 8 `TERMINAL_PROGRESS_*` fields — terminal widths, name/description column caps, blink period, visible-row cap | `ProgressModuleBuilder` |
| `TerminalConfigurationsModule` | the 10 `TERMINAL_*` fields — history/completion bounds, escape timeout, chain/segment limits, approval attempts, segment timeout, tracker bound, concurrency cap | `TerminalConfigurationsModuleBuilder` |
| `ModuleBuildingModule` | `CORE_DEFAULT_PRESET_FALLBACK` (its `MODULE_BUILDING_IS_CUSTOM` flag is a builder gate, not a field) | `ModuleBuildingModuleBuilder` |

The thirteen `*_IS_CUSTOM` env flags are builder-level gates, not module fields: when `false`, the builder rebuilds against an empty environment and the module gets pure defaults.

`MainModule.APP_VERSION` is not a configuration field — the application version lives in
`ModuleManager.getAppVersion()`.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
