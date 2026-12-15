# Environment Variables Index (Boot Contracts)

Every configuration value in core can be supplied through an **environment variable**. Each variable
is documented in its own file below. These files are the boot contracts an application customizes.

Since `1.4.5`, variables are **optional by default**. Invalid non-empty values fail the affected
builder; missing values use documented defaults. Feature-specific variables are required only when
their feature is enabled. For example, keystore values are not required when `SSL_ENABLED=false`,
and Vault connection values are not required when `VAULT_USE=false`.

> There is **no `APP_VERSION` environment variable**. The application version is set in code:
> `new CoreStarter("x.y.z")` or `ModuleManager.setAppVersion("x.y.z")`. Core's own version is
> loaded from the Maven-filtered `core-version.properties` resource.

---

## Runtime environment editing

Since 1.5.0, core keeps a runtime `Environment` module in `ModuleManager`. It starts from the process
environment or from the immutable `Environment` injected into startup. The process environment itself
is immutable for a running JVM; terminal editing therefore updates core's runtime environment module,
not the operating-system environment of the process.

Read-only inspection commands:

```text
$ env
$ env-var
```

`$ env` lists every variable visible to core in a strict table; `$ env-var` prints the detailed
state of one named variable, including whether it was overridden at runtime.

Interactive edit command:

```text
$ env-edit
```

The command asks for an existing variable name, prints the current value, and
then asks for the new value. Secret-like names such as passwords, tokens, keys, and credentials are
redacted in the current-value output. Missing variables are not created by the command; it reports that
the variable does not exist.

Core configuration builders and secret loaders consume the runtime environment by default. Use
`$ rb-config` to rebuild L0 core configuration modules after an edit. Upper layers can consume the
same source through `ModuleManager.getEnvironment()` when they reload their own modules or secrets.

---

## Main configuration

Controls application identity and whether the full bootstrap runs.

| Variable | Default | File |
|----------|---------|------|
| `CORE_AUTO_START` | `false` | [main/CORE_AUTO_START.md](main/CORE_AUTO_START.md) |
| `IS_APP_ACTIVE` | `false` | [main/IS_APP_ACTIVE.md](main/IS_APP_ACTIVE.md) |
| `APP_NAME` | `not-set` | [main/APP_NAME.md](main/APP_NAME.md) |

**Loaded in:** Phase 1 (always)

---

## Debugging configuration

Controls which `ProcessingResult` log statuses are printed and the time toggle for log stamps.

| Variable | Default | File |
|----------|---------|------|
| `TOGGLE_TIME_HOURS` | `0` | [debugging/TOGGLE_TIME_HOURS.md](debugging/TOGGLE_TIME_HOURS.md) |
| `INFO_OUT_PUT` | `false` | [debugging/INFO_OUT_PUT.md](debugging/INFO_OUT_PUT.md) |
| `MESSAGE_OUT_PUT` | `true` | [debugging/MESSAGE_OUT_PUT.md](debugging/MESSAGE_OUT_PUT.md) |
| `SECURITY_OUT_PUT` | `true` | [debugging/SECURITY_OUT_PUT.md](debugging/SECURITY_OUT_PUT.md) |
| `WARNING_OUT_PUT` | `true` | [debugging/WARNING_OUT_PUT.md](debugging/WARNING_OUT_PUT.md) |
| `ERROR_OUT_PUT` | `true` | [debugging/ERROR_OUT_PUT.md](debugging/ERROR_OUT_PUT.md) |
| `EXCEPTION_OUT_PUT` | `true` | [debugging/EXCEPTION_OUT_PUT.md](debugging/EXCEPTION_OUT_PUT.md) |

**Loaded in:** Phase 1 (always)

---


## File-logging configuration

Controls optional persistent file logging. File logging is disabled by default. When enabled,
`FILE_LOGGING_BASE_DIRECTORY` is required; core intentionally does not choose an implicit path.

| Variable | Default | File |
|----------|---------|------|
| `FILE_LOGGING_ENABLED` | `false` | [file-logging/FILE_LOGGING_ENABLED.md](file-logging/FILE_LOGGING_ENABLED.md) |
| `FILE_LOGGING_BASE_DIRECTORY` | `not-set` | [file-logging/FILE_LOGGING_BASE_DIRECTORY.md](file-logging/FILE_LOGGING_BASE_DIRECTORY.md) |
| `FILE_LOGGING_MODE` | `ALL_IN_ONE` | [file-logging/FILE_LOGGING_MODE.md](file-logging/FILE_LOGGING_MODE.md) |
| `FILE_LOGGING_ALL_IN_ONE_FILE_NAME` | `core.log` | [file-logging/FILE_LOGGING_ALL_IN_ONE_FILE_NAME.md](file-logging/FILE_LOGGING_ALL_IN_ONE_FILE_NAME.md) |
| `FILE_LOGGING_INFO_OUT_PUT` | `false` | [file-logging/FILE_LOGGING_INFO_OUT_PUT.md](file-logging/FILE_LOGGING_INFO_OUT_PUT.md) |
| `FILE_LOGGING_MESSAGE_OUT_PUT` | `true` | [file-logging/FILE_LOGGING_MESSAGE_OUT_PUT.md](file-logging/FILE_LOGGING_MESSAGE_OUT_PUT.md) |
| `FILE_LOGGING_SECURITY_OUT_PUT` | `true` | [file-logging/FILE_LOGGING_SECURITY_OUT_PUT.md](file-logging/FILE_LOGGING_SECURITY_OUT_PUT.md) |
| `FILE_LOGGING_WARNING_OUT_PUT` | `true` | [file-logging/FILE_LOGGING_WARNING_OUT_PUT.md](file-logging/FILE_LOGGING_WARNING_OUT_PUT.md) |
| `FILE_LOGGING_ERROR_OUT_PUT` | `true` | [file-logging/FILE_LOGGING_ERROR_OUT_PUT.md](file-logging/FILE_LOGGING_ERROR_OUT_PUT.md) |
| `FILE_LOGGING_EXCEPTION_OUT_PUT` | `true` | [file-logging/FILE_LOGGING_EXCEPTION_OUT_PUT.md](file-logging/FILE_LOGGING_EXCEPTION_OUT_PUT.md) |
| `FILE_LOGGING_TERMINAL_CAPTURE` | `true` | [file-logging/FILE_LOGGING_TERMINAL_CAPTURE.md](file-logging/FILE_LOGGING_TERMINAL_CAPTURE.md) |
| `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` | `terminal-session.log` | [file-logging/FILE_LOGGING_TERMINAL_SESSION_FILE_NAME.md](file-logging/FILE_LOGGING_TERMINAL_SESSION_FILE_NAME.md) |

See [../components/FileLogging.md](../components/FileLogging.md) for the run-folder lifecycle,
crash-recovery format, and exact `$ rb-config` restart behavior.

**Loaded in:** Phase 1 (always)

---

## Performance configuration

Controls periodic file-log persistence of the live performance stats line. Entries are
written only while the performance monitor is active and file logging is enabled; as
`LogStatus.INFO` file entries they also follow the `FILE_LOGGING_INFO_OUT_PUT` toggle.

| Variable | Default | File |
|----------|---------|------|
| `PERF_STATS_LOG_ENABLED` | `true` | [performance/PERF_STATS_LOG_ENABLED.md](performance/PERF_STATS_LOG_ENABLED.md) |
| `PERF_STATS_LOG_INTERVAL_MS` | `60000` | [performance/PERF_STATS_LOG_INTERVAL_MS.md](performance/PERF_STATS_LOG_INTERVAL_MS.md) |

`PERF_STATS_LOG_INTERVAL_MS` must be greater than `0` when `PERF_STATS_LOG_ENABLED=true`;
a `0` or negative interval fails the configuration build only while logging is enabled.

See [../components/PerformanceMonitor.md](../components/PerformanceMonitor.md) for the
monitor lifecycle and the emitted stats-line format.

**Loaded in:** Phase 1 (always)

---

## Network configuration

Controls server port, SSL/TLS, and keystore/truststore paths.

| Variable | Default | Details |
|----------|---------|---------|
| `APP_PORT` | `8080` | [network/APP_PORT.md](network/APP_PORT.md) |
| `SSL_ENABLED` | `false` | [network/SSL_ENABLED.md](network/SSL_ENABLED.md) |
| `SSL_CONTEXT_NAME` | `TLS` | [network/SSL_CONTEXT_NAME.md](network/SSL_CONTEXT_NAME.md) |
| `TLS_VERSION` | `TLSv1.3` | [network/TLS_VERSION.md](network/TLS_VERSION.md) |
| `mTLS_ENABLED` | `false` | [network/mTLS_ENABLED.md](network/mTLS_ENABLED.md) |
| `KEY_STORE_PATH` | `not-set` | [network/KEY_STORE_PATH.md](network/KEY_STORE_PATH.md) |
| `KEY_STORE_TYPE` | `PKCS12` when SSL is enabled | [network/KEY_STORE_TYPE.md](network/KEY_STORE_TYPE.md) |
| `TRUST_STORE_PATH` | `not-set` | [network/TRUST_STORE_PATH.md](network/TRUST_STORE_PATH.md) |
| `TRUST_STORE_TYPE` | `PKCS12` when SSL is enabled | [network/TRUST_STORE_TYPE.md](network/TRUST_STORE_TYPE.md) |
| `KEY_STORE_ALIAS` | `not-set` | [network/KEY_STORE_ALIAS.md](network/KEY_STORE_ALIAS.md) |

The third column links to the detailed contract. Store paths and `KEY_STORE_ALIAS` are required only
when `SSL_ENABLED=true`; store types are optional then and default to `PKCS12`.

**Loaded in:** Phase 2 (when `CORE_AUTO_START=true`)

---

## Vault configuration

Controls whether secrets are fetched from HashiCorp Vault and where it lives.

| Variable | Default | File |
|----------|---------|------|
| `VAULT_USE` | `false` | [vault/VAULT_USE.md](vault/VAULT_USE.md) |
| `VAULT_PROTOCOL` | `https` | [vault/VAULT_PROTOCOL.md](vault/VAULT_PROTOCOL.md) |
| `VAULT_HOST` | no independent default; required when `VAULT_USE=true` | [vault/VAULT_HOST.md](vault/VAULT_HOST.md) |
| `VAULT_PORT` | `8200` | [vault/VAULT_PORT.md](vault/VAULT_PORT.md) |

`VAULT_HOST` is required only when `VAULT_USE=true`; protocol and port have independent defaults.

**Loaded in:** Phase 2 (when `CORE_AUTO_START=true`)

---

## Clients configuration

Controls the three built-in `HttpClient`s and default request timeouts.

| Variable | Default | File |
|----------|---------|------|
| `BUILD_CUSTOM_HTTP_CLIENT` | `false` | [clients/BUILD_CUSTOM_HTTP_CLIENT.md](clients/BUILD_CUSTOM_HTTP_CLIENT.md) |
| `CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS` | `5000` | [clients/CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md](clients/CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md) |
| `CUSTOM_HTTP_CLIENT_TLS_VERSION` | `TLSv1.3` | [clients/CUSTOM_HTTP_CLIENT_TLS_VERSION.md](clients/CUSTOM_HTTP_CLIENT_TLS_VERSION.md) |
| `BUILD_DEFAULT_HTTP_CLIENT` | `true` | [clients/BUILD_DEFAULT_HTTP_CLIENT.md](clients/BUILD_DEFAULT_HTTP_CLIENT.md) |
| `DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS` | `5000` | [clients/DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md](clients/DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md) |
| `DEFAULT_HTTP_CLIENT_TLS_VERSION` | `TLSv1.3` | [clients/DEFAULT_HTTP_CLIENT_TLS_VERSION.md](clients/DEFAULT_HTTP_CLIENT_TLS_VERSION.md) |
| `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT` | `false` | [clients/BUILD_TRUST_EVERY_ONE_HTTP_CLIENT.md](clients/BUILD_TRUST_EVERY_ONE_HTTP_CLIENT.md) |
| `TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS` | `5000` | [clients/TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md](clients/TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md) |
| `TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION` | `TLSv1.3` | [clients/TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION.md](clients/TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION.md) |
| `HTTP_REQUESTS_TIME_OUT_MS` | `30000` | [clients/HTTP_REQUESTS_TIME_OUT_MS.md](clients/HTTP_REQUESTS_TIME_OUT_MS.md) |

Per-client values are required only when that client is enabled.

**Loaded in:** Phase 2 (when `CORE_AUTO_START=true`)

---

## Secrets

Secrets are never given defaults. They are required only for the active secret-loading path.

| Variable | Required when | File |
|----------|---------------|------|
| `KEY_STORE_PWD` | `SSL_ENABLED=true` and `VAULT_USE=false` | [secrets/KEY_STORE_PWD.md](secrets/KEY_STORE_PWD.md) |
| `TRUST_STORE_PWD` | `SSL_ENABLED=true` and `VAULT_USE=false` | [secrets/TRUST_STORE_PWD.md](secrets/TRUST_STORE_PWD.md) |
| `NTW_VAULT_SECRET_PATH` | `SSL_ENABLED=true` and `VAULT_USE=true` | [secrets/NTW_VAULT_SECRET_PATH.md](secrets/NTW_VAULT_SECRET_PATH.md) |
| `NTW_VAULT_SECRET_TOKEN` | `SSL_ENABLED=true` and `VAULT_USE=true` | [secrets/NTW_VAULT_SECRET_TOKEN.md](secrets/NTW_VAULT_SECRET_TOKEN.md) |

**Loaded in:** Phase 2, by `DataLoadController`. Vault coordinate secrets are consumed by the
remote loader and removed from memory after successful loading.
