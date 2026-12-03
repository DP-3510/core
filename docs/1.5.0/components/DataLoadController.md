# DataLoadController

`io.github.dp3510.core.loaders.DataLoadController` — orchestrates secret loading (Phase 2).

| Method | Loaders run |
|--------|-------------|
| `loadEnvSecrets()` | `NetworkSecretsEnvLoader` — reads `KEY_STORE_PWD` / `TRUST_STORE_PWD` from the environment when SSL is enabled and Vault is disabled |
| `loadRemoteSecrets()` | `VaultSecretsEnvLoader` — reads `NTW_VAULT_SECRET_PATH` / `NTW_VAULT_SECRET_TOKEN` when SSL and Vault are enabled; then `NetworkSecretsLoader` — fetches both passwords from Vault |

Both methods return `ProcessingResult<Boolean>`. Disabled paths are successful no-ops; enabled but
incomplete or failing paths return errors. Core startup checks these results and stops on failure.

After a successful Vault load, the temporary `NTW_VAULT_SECRET_PATH` and `NTW_VAULT_SECRET_TOKEN`
entries are removed from `SecretManager`.
