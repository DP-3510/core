# Environment Variables Index (Boot Contracts)

Every configuration value in core comes from an **environment variable**. Each variable is
documented in its own file below. These are the contracts an application customizes on boot.

All variables are **required** and must be **non-empty** unless noted otherwise. Missing or empty
values cause the corresponding builder to fail and the module keeps its defaults.

> Since `1.3.0` there is **no `APP_VERSION` environment variable**. The application version is
> set in code: `new CoreStarter("x.y.z")` or `ModuleManager.setAppVersion("x.y.z")`.

---

## Main configuration

Controls application identity and whether the full bootstrap runs.

| Variable | File |
|----------|------|
| `CORE_AUTO_START` | [main/CORE_AUTO_START.md](main/CORE_AUTO_START.md) |
| `IS_APP_ACTIVE` | [main/IS_APP_ACTIVE.md](main/IS_APP_ACTIVE.md) |
| `APP_NAME` | [main/APP_NAME.md](main/APP_NAME.md) |

**Loaded in:** Phase 1 (always)

---

## Debugging configuration

Controls which `ProcessingResult` log statuses are printed and the time toggle for log stamps.

| Variable | File |
|----------|------|
| `TOGGLE_TIME_HOURS` | [debugging/TOGGLE_TIME_HOURS.md](debugging/TOGGLE_TIME_HOURS.md) |
| `INFO_OUT_PUT` | [debugging/INFO_OUT_PUT.md](debugging/INFO_OUT_PUT.md) |
| `MESSAGE_OUT_PUT` | [debugging/MESSAGE_OUT_PUT.md](debugging/MESSAGE_OUT_PUT.md) |
| `SECURITY_OUT_PUT` | [debugging/SECURITY_OUT_PUT.md](debugging/SECURITY_OUT_PUT.md) |
| `WARNING_OUT_PUT` | [debugging/WARNING_OUT_PUT.md](debugging/WARNING_OUT_PUT.md) |
| `ERROR_OUT_PUT` | [debugging/ERROR_OUT_PUT.md](debugging/ERROR_OUT_PUT.md) |
| `EXCEPTION_OUT_PUT` | [debugging/EXCEPTION_OUT_PUT.md](debugging/EXCEPTION_OUT_PUT.md) |

**Loaded in:** Phase 1 (always)

---

## Network configuration

Controls server port, SSL/TLS, and keystore/truststore paths.

| Variable | File |
|----------|------|
| `APP_PORT` | [network/APP_PORT.md](network/APP_PORT.md) |
| `SSL_ENABLED` | [network/SSL_ENABLED.md](network/SSL_ENABLED.md) |
| `SSL_CONTEXT_NAME` | [network/SSL_CONTEXT_NAME.md](network/SSL_CONTEXT_NAME.md) |
| `TLS_VERSION` | [network/TLS_VERSION.md](network/TLS_VERSION.md) |
| `mTLS_ENABLED` | [network/mTLS_ENABLED.md](network/mTLS_ENABLED.md) |
| `KEY_STORE_PATH` | [network/KEY_STORE_PATH.md](network/KEY_STORE_PATH.md) |
| `KEY_STORE_TYPE` | [network/KEY_STORE_TYPE.md](network/KEY_STORE_TYPE.md) |
| `TRUST_STORE_PATH` | [network/TRUST_STORE_PATH.md](network/TRUST_STORE_PATH.md) |
| `TRUST_STORE_TYPE` | [network/TRUST_STORE_TYPE.md](network/TRUST_STORE_TYPE.md) |
| `KEY_STORE_ALIAS` | [network/KEY_STORE_ALIAS.md](network/KEY_STORE_ALIAS.md) |

**Loaded in:** Phase 2 (when `CORE_AUTO_START=true`)

---

## Vault configuration

Controls whether secrets are fetched from HashiCorp Vault and where it lives.

| Variable | File |
|----------|------|
| `VAULT_USE` | [vault/VAULT_USE.md](vault/VAULT_USE.md) |
| `VAULT_PROTOCOL` | [vault/VAULT_PROTOCOL.md](vault/VAULT_PROTOCOL.md) |
| `VAULT_HOST` | [vault/VAULT_HOST.md](vault/VAULT_HOST.md) |
| `VAULT_PORT` | [vault/VAULT_PORT.md](vault/VAULT_PORT.md) |

**Loaded in:** Phase 2 (when `CORE_AUTO_START=true`)

---

## Clients configuration

Controls the three built-in `HttpClient`s and default request timeouts.

| Variable | File |
|----------|------|
| `BUILD_CUSTOM_HTTP_CLIENT` | [clients/BUILD_CUSTOM_HTTP_CLIENT.md](clients/BUILD_CUSTOM_HTTP_CLIENT.md) |
| `CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS` | [clients/CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md](clients/CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md) |
| `CUSTOM_HTTP_CLIENT_TLS_VERSION` | [clients/CUSTOM_HTTP_CLIENT_TLS_VERSION.md](clients/CUSTOM_HTTP_CLIENT_TLS_VERSION.md) |
| `BUILD_DEFAULT_HTTP_CLIENT` | [clients/BUILD_DEFAULT_HTTP_CLIENT.md](clients/BUILD_DEFAULT_HTTP_CLIENT.md) |
| `DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS` | [clients/DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md](clients/DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md) |
| `DEFAULT_HTTP_CLIENT_TLS_VERSION` | [clients/DEFAULT_HTTP_CLIENT_TLS_VERSION.md](clients/DEFAULT_HTTP_CLIENT_TLS_VERSION.md) |
| `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT` | [clients/BUILD_TRUST_EVERY_ONE_HTTP_CLIENT.md](clients/BUILD_TRUST_EVERY_ONE_HTTP_CLIENT.md) |
| `TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS` | [clients/TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md](clients/TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md) |
| `TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION` | [clients/TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION.md](clients/TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION.md) |
| `HTTP_REQUESTS_TIME_OUT_MS` | [clients/HTTP_REQUESTS_TIME_OUT_MS.md](clients/HTTP_REQUESTS_TIME_OUT_MS.md) |

**Loaded in:** Phase 2 (when `CORE_AUTO_START=true`)

---

## Secrets

Read from the environment into `SecretManager` when Vault is not used.

| Variable | File |
|----------|------|
| `KEY_STORE_PWD` | [secrets/KEY_STORE_PWD.md](secrets/KEY_STORE_PWD.md) |
| `TRUST_STORE_PWD` | [secrets/TRUST_STORE_PWD.md](secrets/TRUST_STORE_PWD.md) |
| `NTW_VAULT_SECRET_PATH` | [secrets/NTW_VAULT_SECRET_PATH.md](secrets/NTW_VAULT_SECRET_PATH.md) |
| `NTW_VAULT_SECRET_TOKEN` | [secrets/NTW_VAULT_SECRET_TOKEN.md](secrets/NTW_VAULT_SECRET_TOKEN.md) |

**Loaded in:** Phase 2, by `DataLoadController` — `NTW_VAULT_SECRET_PATH` / `NTW_VAULT_SECRET_TOKEN`
are consumed by the remote (Vault) loader, `KEY_STORE_PWD` / `TRUST_STORE_PWD` by the env loader.
