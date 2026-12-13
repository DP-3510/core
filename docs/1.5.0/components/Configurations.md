# Configurations

`io.github.dp3510.core.configs` — seven configuration objects. Most state is immutable after construction; the common
pattern is:

- `public final` fields, grouped in logical pairs;
- no-arg constructor with defaults (`false`, `0`, `"not-set"`, `ARE_SET = false`);
- full constructor with `ARE_SET = true`;
- mutable `volatile` fields only for the named runtime controls `MainConfigurations.CORE_AUTO_START`
  and `MainConfigurations.IS_APP_ACTIVE`.

| Class | Fields | Built by |
|-------|--------|----------|
| `MainConfigurations` | `CORE_VERSION` (loaded by `CoreVersion` from Maven-filtered build metadata), `CORE_AUTO_START`, `IS_APP_ACTIVE` (volatile), `APP_NAME` | `MainConfigurationsBuilder` |
| `DebuggingConfigurations` | `TOGGLE_TIME_HOURS`, one `*_OUT_PUT` per `LogStatus` | `DebuggingConfigurationsBuilder` |
| `FileLoggingConfigurations` | enable flag, explicit base directory, output mode, all-in-one file name, one file-output toggle per `LogStatus` | `FileLoggingConfigurationsBuilder` |
| `NetworkConfigurations` | `APP_PORT`, `SSL_ENABLED`, `SSL_CONTEXT_NAME`, `TLS_VERSION`, `mTLS_ENABLED`, keystore/truststore path+type, `KEY_STORE_ALIAS` | `NetworkConfigurationsBuilder` |
| `VaultConfigurations` | `VAULT_USE`, `VAULT_PROTOCOL`, `VAULT_HOST`, `VAULT_PORT`, computed `VAULT_ADDR` | `VaultConfigurationsBuilder` |
| `ClientsConfigurations` | build flag + connection timeout + TLS version per client, `HTTP_REQUESTS_TIME_OUT_MS` | `ClientsConfigurationsBuilder` |
| `PerformanceConfigurations` | `PERF_STATS_LOG_ENABLED`, `PERF_STATS_LOG_INTERVAL_MS` | `PerformanceConfigurationsBuilder` |

`MainConfigurations.APP_VERSION` is not a configuration field — the application version lives in
`ModuleManager.getAppVersion()`.
