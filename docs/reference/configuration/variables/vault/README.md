# Vault variables (`VAULT_MODULE_*`)

One file per environment variable consumed by `VaultModuleBuilder` — whether secrets are fetched from HashiCorp Vault KV v2 and where it lives. `VAULT_MODULE_HOST` is required only when `VAULT_MODULE_USE=true`.

The canonical index with types, defaults, and validation gates is the
[consolidated configuration reference](../../README.md); the
per-variable directory index is [../README.md](../README.md). Feature guide: [../../../../core/secrets-management.md](../../../../core/secrets-management.md) and the adapter page [../../../../core/VaultServerAdapterModule.md](../../../../core/VaultServerAdapterModule.md).

Controls whether secrets are fetched from HashiCorp Vault and where it lives.

| Variable | Default | File |
|----------|---------|------|
| `VAULT_MODULE_IS_CUSTOM` | `true` | [VAULT_MODULE_IS_CUSTOM.md](VAULT_MODULE_IS_CUSTOM.md) |
| `VAULT_MODULE_USE` | `false` | [VAULT_MODULE_USE.md](VAULT_MODULE_USE.md) |
| `VAULT_MODULE_PROTOCOL` | `https` | [VAULT_MODULE_PROTOCOL.md](VAULT_MODULE_PROTOCOL.md) |
| `VAULT_MODULE_HOST` | no independent default; required when `VAULT_MODULE_USE=true` | [VAULT_MODULE_HOST.md](VAULT_MODULE_HOST.md) |
| `VAULT_MODULE_PORT` | `8200` | [VAULT_MODULE_PORT.md](VAULT_MODULE_PORT.md) |

`VAULT_MODULE_HOST` is required only when `VAULT_MODULE_USE=true`; protocol and port have independent defaults.

**Loaded in:** Phase 2 (when `MAIN_MODULE_CORE_AUTO_START=true`)

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
