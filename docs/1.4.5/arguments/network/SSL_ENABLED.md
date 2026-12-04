# SSL_ENABLED

## Name

`SSL_ENABLED`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

Network configuration

## Required when

Optional in Phase 2. When `false`, keystore and truststore variables are not required.

## Default

`false`

## Purpose

Master switch for everything TLS related: `SslSetter` enabling SSL on Tomcat, the custom mTLS
HTTP client build, and the secret loaders (env and Vault loaders skip themselves when it is
`false`). When `false`, keystore/truststore variables use defaults and are not required.

## Example

```bash
export SSL_ENABLED=true
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkConfigurationsBuilder` | `tryToBuild()` — through `Environment.parseBoolean()` |
| `SslSetter` | `customize()` — `ssl.setEnabled()` |
| `NetworkSecretsEnvLoader` / `VaultSecretsEnvLoader` | `tryToLoad()` / `processing()` |
| `CustomHttpClientBuilder` | `tryToBuild()` |

## Stored in

`NetworkConfigurations.SSL_ENABLED`

## Related variables

- [KEY_STORE_PATH.md](KEY_STORE_PATH.md), [TRUST_STORE_PATH.md](TRUST_STORE_PATH.md)
