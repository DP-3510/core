# Environment Variables Index

Every configuration value in the core library comes from an **environment variable**. Each variable is documented in its own file below.

All variables are **required** and must be **non-empty** unless noted otherwise. Missing or empty values cause the corresponding builder to fail.

---

## Main configuration

Controls application identity and whether the full bootstrap runs.

| Variable | File |
|----------|------|
| `CORE_AUTO_START` | [CORE_AUTO_START.md](main/CORE_AUTO_START.md) |
| `IS_APP_ACTIVE` | [IS_APP_ACTIVE.md](main/IS_APP_ACTIVE.md) |
| `APP_NAME` | [APP_NAME.md](main/APP_NAME.md) |
| `APP_VERSION` | [APP_VERSION.md](main/APP_VERSION.md) |

**Loaded in:** Phase 1 (always)

---

## Debugging configuration

Controls log output from `ProcessingResult` messages.

| Variable | File |
|----------|------|
| `TOGGLE_TIME_HOURS` | [TOGGLE_TIME_HOURS.md](debugging/TOGGLE_TIME_HOURS.md) |
| `INFO_OUT_PUT` | [INFO_OUT_PUT.md](debugging/INFO_OUT_PUT.md) |
| `WARNING_OUT_PUT` | [WARNING_OUT_PUT.md](debugging/WARNING_OUT_PUT.md) |
| `ERROR_OUT_PUT` | [ERROR_OUT_PUT.md](debugging/ERROR_OUT_PUT.md) |
| `EXCEPTION_OUT_PUT` | [EXCEPTION_OUT_PUT.md](debugging/EXCEPTION_OUT_PUT.md) |

**Loaded in:** Phase 1 (always)

---

## Network configuration

Controls server port, SSL/TLS, and keystore/truststore paths.

| Variable | File |
|----------|------|
| `APP_PORT` | [APP_PORT.md](network/APP_PORT.md) |
| `SSL_ENABLED` | [SSL_ENABLED.md](network/SSL_ENABLED.md) |
| `SSL_CONTEXT_NAME` | [SSL_CONTEXT_NAME.md](network/SSL_CONTEXT_NAME.md) |
| `TLS_VERSION` | [TLS_VERSION.md](network/TLS_VERSION.md) |
| `mTLS_ENABLED` | [mTLS_ENABLED.md](network/mTLS_ENABLED.md) |
| `KEY_STORE_PATH` | [KEY_STORE_PATH.md](network/KEY_STORE_PATH.md) |
| `KEY_STORE_TYPE` | [KEY_STORE_TYPE.md](network/KEY_STORE_TYPE.md) |
| `KEY_STORE_ALIAS` | [KEY_STORE_ALIAS.md](network/KEY_STORE_ALIAS.md) |
| `TRUST_STORE_PATH` | [TRUST_STORE_PATH.md](network/TRUST_STORE_PATH.md) |
| `TRUST_STORE_TYPE` | [TRUST_STORE_TYPE.md](network/TRUST_STORE_TYPE.md) |

**Loaded in:** Phase 2 (when `CORE_AUTO_START=true`)

---

## Vault configuration

Controls connection to HashiCorp Vault for secret retrieval.

| Variable | File |
|----------|------|
| `VAULT_USE` | [VAULT_USE.md](vault/VAULT_USE.md) |
| `VAULT_PROTOCOL` | [VAULT_PROTOCOL.md](vault/VAULT_PROTOCOL.md) |
| `VAULT_HOST` | [VAULT_HOST.md](vault/VAULT_HOST.md) |
| `VAULT_PORT` | [VAULT_PORT.md](vault/VAULT_PORT.md) |

**Loaded in:** Phase 2 (when `CORE_AUTO_START=true`)

---

## HTTP clients configuration

Controls which HTTP clients are built and their timeout/TLS settings.

| Variable | File |
|----------|------|
| `BUILD_CUSTOM_HTTP_CLIENT` | [BUILD_CUSTOM_HTTP_CLIENT.md](clients/BUILD_CUSTOM_HTTP_CLIENT.md) |
| `CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS` | [CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md](clients/CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md) |
| `CUSTOM_HTTP_CLIENT_TLS_VERSION` | [CUSTOM_HTTP_CLIENT_TLS_VERSION.md](clients/CUSTOM_HTTP_CLIENT_TLS_VERSION.md) |
| `BUILD_DEFAULT_HTTP_CLIENT` | [BUILD_DEFAULT_HTTP_CLIENT.md](clients/BUILD_DEFAULT_HTTP_CLIENT.md) |
| `DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS` | [DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md](clients/DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md) |
| `DEFAULT_HTTP_CLIENT_TLS_VERSION` | [DEFAULT_HTTP_CLIENT_TLS_VERSION.md](clients/DEFAULT_HTTP_CLIENT_TLS_VERSION.md) |
| `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT` | [BUILD_TRUST_EVERY_ONE_HTTP_CLIENT.md](clients/BUILD_TRUST_EVERY_ONE_HTTP_CLIENT.md) |
| `TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS` | [TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md](clients/TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md) |
| `TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION` | [TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION.md](clients/TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION.md) |

**Loaded in:** Phase 2 (when `CORE_AUTO_START=true`)

---

## Secrets

Passwords and Vault credentials. These are stored in `SecretManager` as `char[]` for security.

| Variable | File |
|----------|------|
| `KEY_STORE_PWD` | [KEY_STORE_PWD.md](secrets/KEY_STORE_PWD.md) |
| `TRUST_STORE_PWD` | [TRUST_STORE_PWD.md](secrets/TRUST_STORE_PWD.md) |
| `NTW_VAULT_SECRET_PATH` | [NTW_VAULT_SECRET_PATH.md](secrets/NTW_VAULT_SECRET_PATH.md) |
| `NTW_VAULT_SECRET_TOKEN` | [NTW_VAULT_SECRET_TOKEN.md](secrets/NTW_VAULT_SECRET_TOKEN.md) |

**Loaded in:** Phase 2 secret loading (when `CORE_AUTO_START=true` and SSL is enabled)

---

## Variable file format

Each argument file follows the same structure:

1. **Name** — the exact environment variable name
2. **Type** — expected data type and validation rules
3. **Category** — which configuration group it belongs to
4. **Required when** — at what bootstrap phase it is needed
5. **Purpose** — what it controls
6. **Example** — a sample value
7. **Used by** — which classes read this variable
8. **Related variables** — other variables that interact with this one
