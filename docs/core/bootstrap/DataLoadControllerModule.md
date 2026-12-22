# DataLoadControllerModule

`io.github.dp3510.core.loaders.DataLoadControllerModule` — orchestrates secret loading (Phase 2).
It implements `LxDataLoadControllerInt`; every method returns `ProcessingResult<Boolean>`.

| Method | Loaders run |
|--------|-------------|
| `loadEnvData()` | environment (non-secret) data loaders |
| `loadRemoteData()` | remote (non-secret) data loaders |
| `loadEnvSecrets()` | `NetworkSecretsEnvLoaderModule` — `NETWORK_MODULE_KEY_STORE_PWD` / `NETWORK_MODULE_TRUST_STORE_PWD` from the environment when SSL is enabled and Vault is disabled |
| `loadRemoteSecrets()` | `VaultSecretsEnvLoaderModule` (`VAULT_MODULE_SECRET_PATH` / `VAULT_MODULE_SECRET_TOKEN` when SSL and Vault are enabled) then `NetworkSecretsLoaderModule`, which fetches both passwords from Vault |

Disabled paths are successful no-ops; enabled but incomplete or failing paths return errors. Core
startup checks these results and stops on failure.

After a successful Vault load, the temporary `NTW_VAULT_SECRET_PATH` and `NTW_VAULT_SECRET_TOKEN`
entries are removed from `SecretManagerModule`.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
