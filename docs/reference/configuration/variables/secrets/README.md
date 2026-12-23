# Secret variables (store passwords + Vault coordinates)

Secret env vars are **never given defaults** — they are read as `char[]` via `LxEnvironmentInt.readSecretCharArray` by the env secret loaders (declared secret keys are excluded from the environment snapshot and probed live — secret-zero s4) during `DataLoadControllerModule` execution (bootstrap Phase 2) and stored in `LxSecretStoreInt`. Required only for the active secret-loading path.

The canonical index with types, defaults, and validation gates is the
[consolidated configuration reference](../../README.md); the
per-variable directory index is [../README.md](../README.md). Feature guide: [../../../../core/secrets-management.md](../../../../core/secrets-management.md).

Secrets are never given defaults. They are required only for the active secret-loading path.

| Variable | Required when | File |
|----------|---------------|------|
| `NETWORK_MODULE_KEY_STORE_PWD` | `NETWORK_MODULE_SSL_ENABLED=true` and `VAULT_MODULE_USE=false` | [NETWORK_MODULE_KEY_STORE_PWD.md](NETWORK_MODULE_KEY_STORE_PWD.md) |
| `NETWORK_MODULE_TRUST_STORE_PWD` | `NETWORK_MODULE_SSL_ENABLED=true` and `VAULT_MODULE_USE=false` | [NETWORK_MODULE_TRUST_STORE_PWD.md](NETWORK_MODULE_TRUST_STORE_PWD.md) |
| `VAULT_MODULE_SECRET_PATH` | `NETWORK_MODULE_SSL_ENABLED=true` and `VAULT_MODULE_USE=true` | [VAULT_MODULE_SECRET_PATH.md](VAULT_MODULE_SECRET_PATH.md) |
| `VAULT_MODULE_SECRET_TOKEN` | `NETWORK_MODULE_SSL_ENABLED=true` and `VAULT_MODULE_USE=true` | [VAULT_MODULE_SECRET_TOKEN.md](VAULT_MODULE_SECRET_TOKEN.md) |

**Loaded in:** Phase 2, by `DataLoadControllerModule`. Vault coordinate secrets are consumed by the
remote loader and removed from memory after successful loading.

---

**Last verified:** 2.0.0 — 2026-12-23
