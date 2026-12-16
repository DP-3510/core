# Example — mTLS / SSL setup

`NETWORK_MODULE` carries the TLS material for the embedded server (Tomcat via
`SslSetterModule`) and for the `CUSTOM_HTTP_CLIENT`. This walkthrough configures
server-side SSL with optional mutual TLS, and the secret-store passwords the
material depends on. Contracts: [network/SslSetterModule.md](../SslSetterModule.md),
[secrets-management.md](../../secrets-management.md),
[network/README.md](../README.md).

## Configuration surface

All parsed by `builders/env/modules/NetworkModuleBuilder.java`:

| Variable | Default | Notes |
|----------|---------|-------|
| `MAIN_MODULE_APP_PORT` | `8080` | Parsed via `parsePort`; becomes `NetworkModule.APP_PORT` applied by `SslSetterModule`. |
| `SSL_ENABLED` | `false` | Gates the whole SSL block **and** the secret-loading paths. |
| `SSL_CONTEXT_NAME` | `"TLS"` | `SSLContext` name used by `CustomHttpClientBuilder`. |
| `TLS_VERSION` | `"TLSv1.3"` | Only `TLSv1.2` / `TLSv1.3` accepted; applied as the single enabled protocol. |
| `mTLS_ENABLED` | `false` | Maps to `Ssl.ClientAuth.NEED` — client certificate **required** at handshake. |
| `KEY_STORE_PATH` | required when `SSL_ENABLED` | PKCS12 keystore holding the server/client key. |
| `KEY_STORE_TYPE` | `"PKCS12"` | |
| `KEY_STORE_ALIAS` | required when `SSL_ENABLED` | Key alias inside the keystore. |
| `TRUST_STORE_PATH` | required when `SSL_ENABLED` | PKCS12 truststore for peer verification. |
| `TRUST_STORE_TYPE` | `"PKCS12"` | |

When `SSL_ENABLED=false` the builder short-circuits: keystore/truststore vars
are never read and all store fields stay `"not-set"`.

## Passwords come from the secret store, not raw env reads

`KEY_STORE_PWD` and `TRUST_STORE_PWD` are loaded at bootstrap into
`SecretManagerModule` (`LxSecretStoreInt`) — either from env vars via
`NetworkSecretsEnvLoaderModule`, or fetched from Vault via
`NetworkSecretsLoaderModule` when `VAULT_USE=true` (see
[../../secrets-management.example.md](../../secrets-management.example.md)).
`SslSetterModule` and `CustomHttpClientBuilder` consume them through
`secretManager.use("KEY_STORE_PWD", …)` scoped actions — never `System.getenv`
directly.

## Non-Vault example — env secrets

```bash
# server TLS
export MAIN_MODULE_APP_PORT=8443
export SSL_ENABLED=true
export SSL_CONTEXT_NAME=TLS
export TLS_VERSION=TLSv1.3
export mTLS_ENABLED=true            # require client certificates

export KEY_STORE_PATH=/etc/myapp/keystore.p12
export KEY_STORE_TYPE=PKCS12
export KEY_STORE_ALIAS=myapp-key
export TRUST_STORE_PATH=/etc/myapp/truststore.p12
export TRUST_STORE_TYPE=PKCS12

# passwords — read into the secret store by NetworkSecretsEnvLoaderModule
export KEY_STORE_PWD=change-me-keystore
export TRUST_STORE_PWD=change-me-truststore
```

With `VAULT_USE` unset/false, `NetworkSecretsEnvLoaderModule` parses
`KEY_STORE_PWD`/`TRUST_STORE_PWD` via `environment.parseCharArray` **only when
the key is not already in the store**; a missing or unparseable var fails the
load step and bootstrap aborts. `SslSetterModule` then applies everything to
the embedded Tomcat factory:

```java
// simplified view of SslSetterModule.customize — passwords via scoped use()
ssl.setEnabled(networkModule.SSL_ENABLED);
ssl.setKeyStore(networkModule.KEY_STORE_PATH);
ssl.setTrustStore(networkModule.TRUST_STORE_PATH);
ssl.setKeyStoreType(networkModule.KEY_STORE_TYPE);
ssl.setTrustStoreType(networkModule.TRUST_STORE_TYPE);
ssl.setKeyAlias(networkModule.KEY_STORE_ALIAS);
ssl.setEnabledProtocols(new String[] { networkModule.TLS_VERSION });
if (networkModule.mTLS_ENABLED)
    ssl.setClientAuth(Ssl.ClientAuth.NEED);   // client cert REQUIRED
factory.setPort(networkModule.APP_PORT);
```

## Custom HTTP client with mTLS

To make outbound calls with the same client certificate, additionally enable
the custom client (see
[http-client-configuration.md](http-client-configuration.md)):

```bash
export BUILD_CUSTOM_HTTP_CLIENT=true
export CUSTOM_HTTP_CLIENT_TLS_VERSION=TLSv1.3
# CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED stays true (default) for the Vault chain
```

`CustomHttpClientBuilder` prerequisites (any failure → `WARNING`, client stays
`null`): `CLIENTS_MODULE` + `NETWORK_MODULE` built, `BUILD_CUSTOM_HTTP_CLIENT`,
`SSL_ENABLED`, `LxSecretStoreInt` registered, `TRUST_STORE_PWD` present, and
`KEY_STORE_PWD` present when `mTLS_ENABLED`. Keystore passwords are fetched as
`char[]` and zeroed in `finally`.

## Verification

- `SSL_ENABLED=true` with a missing `LxSecretStoreInt` fails bootstrap before
  any secret path runs (`FAILED`).
- `TLS_VERSION` outside `TLSv1.2`/`TLSv1.3` fails the `NETWORK_MODULE` build.
- `mTLS_ENABLED=true` requires `KEY_STORE_*` material — without it the custom
  client cannot build and outbound calls fall back to `DEFAULT_HTTP_CLIENT`.
- `SslSetterModule` is a Spring `WebServerFactoryCustomizer` — import it via
  `@Import(SslSetterModule.class)` or scan `io.github.dp3510.core` exactly;
  see [../SslSetterModule.md](../SslSetterModule.md) for the scan-string pitfall.
- Known hygiene boundary: `SslSetterModule` converts `char[]` passwords to
  `String` for Spring's `Ssl` setters — immutable `String` escapes remain;
  see [../../../operations/known-issues.md](../../../operations/known-issues.md).

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
