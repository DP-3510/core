# SSL_ENABLED

## Name

`SSL_ENABLED`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

Network configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true`.

## Purpose

Master switch for everything TLS related: `SslSetter` enabling SSL on Tomcat, the custom mTLS
HTTP client build, and the secret loaders (env and Vault loaders skip themselves when it is
`false`). When `false`, the keystore/truststore variables below are still required by the
builder — set placeholders.

## Example

```bash
export SSL_ENABLED=true
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkConfigurationsBuilder` | `tryToBuild()` — via `Parse.toBoolean()` |
| `SslSetter` | `customize()` — `ssl.setEnabled()` |
| `NetworkSecretsEnvLoader` / `VaultSecretsEnvLoader` | `tryToLoad()` / `processing()` |
| `CustomHttpClientBuilder` | `tryToBuild()` |

## Stored in

`NetworkConfigurations.SSL_ENABLED`

## Related variables

- [KEY_STORE_PATH.md](KEY_STORE_PATH.md), [TRUST_STORE_PATH.md](TRUST_STORE_PATH.md)
