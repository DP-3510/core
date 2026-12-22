# Network variables (`NETWORK_MODULE_*`)

One file per environment variable consumed by `NetworkModuleBuilder` — server port, SSL/TLS, and keystore/truststore paths. Store paths and `NETWORK_MODULE_KEY_STORE_ALIAS` are required only when `NETWORK_MODULE_SSL_ENABLED=true`.

The canonical index with types, defaults, and validation gates is the
[consolidated configuration reference](../../README.md); the
per-variable directory index is [../README.md](../README.md). Feature guide: [../../../core/network/](../../../../core/network/README.md); the SSL setter applied to embedded Tomcat is [../../../core/network/SslSetterModule.md](../../../../core/network/SslSetterModule.md). Store passwords are secrets — see [../secrets/README.md](../secrets/README.md).

Controls server port, SSL/TLS, and keystore/truststore paths.

| Variable | Default | Details |
|----------|---------|---------|
| `NETWORK_MODULE_IS_CUSTOM` | `true` | [NETWORK_MODULE_IS_CUSTOM.md](NETWORK_MODULE_IS_CUSTOM.md) |
| `MAIN_MODULE_APP_PORT` | `8080` | [main/MAIN_MODULE_APP_PORT.md](../main/MAIN_MODULE_APP_PORT.md) |
| `NETWORK_MODULE_SSL_ENABLED` | `false` | [NETWORK_MODULE_SSL_ENABLED.md](NETWORK_MODULE_SSL_ENABLED.md) |
| `NETWORK_MODULE_SSL_CONTEXT_NAME` | `TLS` | [NETWORK_MODULE_SSL_CONTEXT_NAME.md](NETWORK_MODULE_SSL_CONTEXT_NAME.md) |
| `NETWORK_MODULE_TLS_VERSION` | `TLSv1.3` | [NETWORK_MODULE_TLS_VERSION.md](NETWORK_MODULE_TLS_VERSION.md) |
| `NETWORK_MODULE_MTLS_ENABLED` | `false` | [NETWORK_MODULE_MTLS_ENABLED.md](NETWORK_MODULE_MTLS_ENABLED.md) |
| `NETWORK_MODULE_KEY_STORE_PATH` | `not-set` | [NETWORK_MODULE_KEY_STORE_PATH.md](NETWORK_MODULE_KEY_STORE_PATH.md) |
| `NETWORK_MODULE_KEY_STORE_TYPE` | `PKCS12` when SSL is enabled | [NETWORK_MODULE_KEY_STORE_TYPE.md](NETWORK_MODULE_KEY_STORE_TYPE.md) |
| `NETWORK_MODULE_TRUST_STORE_PATH` | `not-set` | [NETWORK_MODULE_TRUST_STORE_PATH.md](NETWORK_MODULE_TRUST_STORE_PATH.md) |
| `NETWORK_MODULE_TRUST_STORE_TYPE` | `PKCS12` when SSL is enabled | [NETWORK_MODULE_TRUST_STORE_TYPE.md](NETWORK_MODULE_TRUST_STORE_TYPE.md) |
| `NETWORK_MODULE_KEY_STORE_ALIAS` | `not-set` | [NETWORK_MODULE_KEY_STORE_ALIAS.md](NETWORK_MODULE_KEY_STORE_ALIAS.md) |

The third column links to the detailed contract. Store paths and `NETWORK_MODULE_KEY_STORE_ALIAS` are required only
when `NETWORK_MODULE_SSL_ENABLED=true`; store types are optional then and default to `PKCS12`.

**Loaded in:** Phase 2 (when `MAIN_MODULE_CORE_AUTO_START=true`)

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
