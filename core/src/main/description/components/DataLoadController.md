# DataLoadController

`core.loaders.DataLoadController` — orchestrates secret loading (Phase 2).

| Method | Loaders run |
|--------|-------------|
| `loadEnvSecrets()` | `NetworkSecretsEnvLoader` — reads `KEY_STORE_PWD` / `TRUST_STORE_PWD` from env (skips itself when `VAULT_USE=true`) |
| `loadRemoteSecrets()` | `VaultSecretsEnvLoader` — reads `NTW_VAULT_SECRET_PATH` / `NTW_VAULT_SECRET_TOKEN` from env; then `NetworkSecretsLoader` — fetches both passwords from Vault (skips itself when `VAULT_USE=false`) |

Loaders are individually safe to call at any time — each checks the configurations it needs and
returns with a warning when they are missing.
