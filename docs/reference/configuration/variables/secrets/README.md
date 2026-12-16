# Secret variables (store passwords + Vault coordinates)

Secret env vars are **never given defaults** — they are read as `char[]` by the env secret loaders during `DataLoadControllerModule` execution (bootstrap Phase 2) and stored in `LxSecretStoreInt`. Required only for the active secret-loading path.

The canonical index with types, defaults, and validation gates is the
[consolidated configuration reference](../../README.md); the
per-variable directory index is [../README.md](../README.md). Feature guide: [../../../../core/secrets-management.md](../../../../core/secrets-management.md).

Secrets are never given defaults. They are required only for the active secret-loading path.

| Variable | Required when | File |
|----------|---------------|------|
| `KEY_STORE_PWD` | `SSL_ENABLED=true` and `VAULT_USE=false` | [KEY_STORE_PWD.md](KEY_STORE_PWD.md) |
| `TRUST_STORE_PWD` | `SSL_ENABLED=true` and `VAULT_USE=false` | [TRUST_STORE_PWD.md](TRUST_STORE_PWD.md) |
| `NTW_VAULT_SECRET_PATH` | `SSL_ENABLED=true` and `VAULT_USE=true` | [NTW_VAULT_SECRET_PATH.md](NTW_VAULT_SECRET_PATH.md) |
| `NTW_VAULT_SECRET_TOKEN` | `SSL_ENABLED=true` and `VAULT_USE=true` | [NTW_VAULT_SECRET_TOKEN.md](NTW_VAULT_SECRET_TOKEN.md) |

**Loaded in:** Phase 2, by `DataLoadControllerModule`. Vault coordinate secrets are consumed by the
remote loader and removed from memory after successful loading.

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
