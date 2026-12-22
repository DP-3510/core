# NETWORK_MODULE_SSL_ENABLED

## Name

`NETWORK_MODULE_SSL_ENABLED`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

Network configuration

## Required when

Optional in Phase 2. When `false`, keystore and truststore variables are not required.

## Default

`false`

## Purpose

Master switch for everything TLS related: `SslSetterModule` enabling SSL on Tomcat, the custom mTLS
HTTP client build, and the secret loaders (env and Vault loaders skip themselves when it is
`false`). When `false`, keystore/truststore variables use defaults and are not required.

## Example

```bash
export NETWORK_MODULE_SSL_ENABLED=true
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkModuleBuilder` | `build()` — through `LxEnvironmentInt.parseBoolean()` |
| `SslSetterModule` | `customize()` — `ssl.setEnabled()` |
| `NetworkSecretsEnvLoaderModule` / `VaultSecretsEnvLoaderModule` | `execute()` |
| `CustomHttpClientBuilder` | `build()` |

## Stored in

`NetworkModule.NETWORK_MODULE_SSL_ENABLED`

## Related variables

- [NETWORK_MODULE_KEY_STORE_PATH.md](NETWORK_MODULE_KEY_STORE_PATH.md), [NETWORK_MODULE_TRUST_STORE_PATH.md](NETWORK_MODULE_TRUST_STORE_PATH.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
