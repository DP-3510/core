# DataLoadController

`io.github.dp3510.core.loaders.DataLoadController` — orchestrates secret loading (Phase 2).

| Method | Loaders run |
|--------|-------------|
| `loadEnvSecrets()` | legacy `void` compatibility method running `NetworkSecretsEnvLoader` |
| `loadEnvSecretsWithResult()` | result-returning environment-secret load |
| `loadRemoteSecrets()` | legacy `void` compatibility method running `VaultSecretsEnvLoader` and `NetworkSecretsLoader` |
| `loadRemoteSecretsWithResult()` | result-returning remote-secret load |

`NetworkSecretsEnvLoader` reads `KEY_STORE_PWD` / `TRUST_STORE_PWD` from the environment when SSL is
enabled and Vault is disabled. `VaultSecretsEnvLoader` reads `NTW_VAULT_SECRET_PATH` /
`NTW_VAULT_SECRET_TOKEN` when SSL and Vault are enabled; `NetworkSecretsLoader` then fetches both
passwords from Vault.

The result-returning methods return `ProcessingResult<Boolean>`. Disabled paths are successful no-ops;
enabled but incomplete or failing paths return errors. Core startup checks these results and stops on
failure. The legacy `void` methods execute the same implementation and rely on emitted logs.

After a successful Vault load, the temporary `NTW_VAULT_SECRET_PATH` and `NTW_VAULT_SECRET_TOKEN`
entries are removed from `SecretManager`.
