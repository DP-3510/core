# Example — mTLS / SSL setup

`NETWORK_MODULE` carries the TLS material for the embedded server (Tomcat via
`SslSetterModule`) and for the `CUSTOM_HTTP_CLIENT`. This walkthrough configures
server-side SSL with optional mutual TLS, and the secret-store passwords the
material depends on. Contracts: [network/SslSetterModule.md](../SslSetterModule.md),
[secrets-management.md](../../secrets-management.md),
[network/README.md](../README.md).

## Configuration surface

All parsed by `builders/variables/modules/NetworkModuleBuilder.java`:

| Variable | Default | Notes |
|----------|---------|-------|
| `MAIN_MODULE_APP_PORT` | `8080` | Parsed via `parsePort`; becomes `NetworkModule.APP_PORT` applied by `SslSetterModule`. |
| `NETWORK_MODULE_SSL_ENABLED` | `false` | Gates the whole SSL block **and** the secret-loading paths. |
| `NETWORK_MODULE_SSL_CONTEXT_NAME` | `"TLS"` | `SSLContext` name used by `CustomHttpClientBuilder`. |
| `NETWORK_MODULE_TLS_VERSION` | `"TLSv1.3"` | Only `TLSv1.2` / `TLSv1.3` accepted; applied as the single enabled protocol. |
| `NETWORK_MODULE_MTLS_ENABLED` | `false` | Sets the connector's certificate verification to `required` — client certificate **required** at handshake (secret-zero s5). |
| `NETWORK_MODULE_KEY_STORE_PATH` | required when `NETWORK_MODULE_SSL_ENABLED` | PKCS12 keystore holding the server/client key. |
| `NETWORK_MODULE_KEY_STORE_TYPE` | `"PKCS12"` | |
| `NETWORK_MODULE_KEY_STORE_ALIAS` | required when `NETWORK_MODULE_SSL_ENABLED` | Key alias inside the keystore. |
| `NETWORK_MODULE_TRUST_STORE_PATH` | required when `NETWORK_MODULE_SSL_ENABLED` | PKCS12 truststore for peer verification. |
| `NETWORK_MODULE_TRUST_STORE_TYPE` | `"PKCS12"` | |

When `NETWORK_MODULE_SSL_ENABLED=false` the builder short-circuits: keystore/truststore vars
are never read and all store fields stay `"not-set"`.

## Passwords come from the secret store, not raw var reads

`NETWORK_MODULE_KEY_STORE_PWD` and `NETWORK_MODULE_TRUST_STORE_PWD` are loaded at bootstrap into
`SecretManagerModule` (`LxSecretStoreInt`) — either from variables via
`NetworkSecretsVarLoaderModule`, or fetched from Vault via
`NetworkSecretsLoaderModule` when `VAULT_MODULE_USE=true` (see
[../../secrets-management.example.md](../../secrets-management.example.md)).
`SslSetterModule` and `CustomHttpClientBuilder` consume them through
`secretManager.use("KEY_STORE_PWD", …)` scoped actions — never `System.getenv`
directly.

## Non-Vault example — var secrets

```bash
# server TLS
export MAIN_MODULE_APP_PORT=8443
export NETWORK_MODULE_SSL_ENABLED=true
export NETWORK_MODULE_SSL_CONTEXT_NAME=TLS
export NETWORK_MODULE_TLS_VERSION=TLSv1.3
export NETWORK_MODULE_MTLS_ENABLED=true            # require client certificates

export NETWORK_MODULE_KEY_STORE_PATH=/etc/myapp/keystore.p12
export NETWORK_MODULE_KEY_STORE_TYPE=PKCS12
export NETWORK_MODULE_KEY_STORE_ALIAS=myapp-key
export NETWORK_MODULE_TRUST_STORE_PATH=/etc/myapp/truststore.p12
export NETWORK_MODULE_TRUST_STORE_TYPE=PKCS12

# passwords — read into the secret store by NetworkSecretsVarLoaderModule
export NETWORK_MODULE_KEY_STORE_PWD=change-me-keystore
export NETWORK_MODULE_TRUST_STORE_PWD=change-me-truststore
```

With `VAULT_MODULE_USE` unset/false, `NetworkSecretsVarLoaderModule` reads
`NETWORK_MODULE_KEY_STORE_PWD`/`NETWORK_MODULE_TRUST_STORE_PWD` via
`variables.readSecretCharArray` **only when
the key is not already in the store**; a missing or unparseable var fails the
load step and bootstrap aborts. `SslSetterModule` then wires the embedded
Tomcat factory — since secret-zero s5 there is no `Ssl` bean; passwords stay
`char[]`, the stores/`SSLContext` are built via `TlsContextSupport`, and a
connector customizer hands Tomcat a `CoreTlsSSLImplementation`:

```java
// simplified view of SslSetterModule.customize — passwords as char[], wiped in finally
factory.setPort(networkModule.APP_PORT);
// SSL enabled:
KeyStore keyStore   = TlsContextSupport.loadKeyStore(KEY_STORE_PATH,   KEY_STORE_TYPE,   keyStorePassword);
KeyStore trustStore = TlsContextSupport.loadKeyStore(TRUST_STORE_PATH, TRUST_STORE_TYPE, trustStorePassword);
// key alias wraps the key manager (JSSEKeyManager); TLS_VERSION is the single enabled protocol
SSLContext sslContext = TlsContextSupport.buildSslContext(SSL_CONTEXT_NAME, keyManagers, trustManagers);
factory.addConnectorCustomizers(connector -> {
    // HTTPS on protocol + connector, SSLHostConfig with enabledProtocols=[TLS_VERSION],
    // certificateVerification="required" when MTLS_ENABLED, CoreTlsCertificate(sslContext,...)
    // consumed through CoreTlsSSLImplementation — no password String reaches Tomcat
});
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
`NETWORK_MODULE_SSL_ENABLED`, `LxSecretStoreInt` registered, `NETWORK_MODULE_TRUST_STORE_PWD` present, and
`NETWORK_MODULE_KEY_STORE_PWD` present when `NETWORK_MODULE_MTLS_ENABLED`. Keystore passwords are fetched as
`char[]` and zeroed in `finally`.

## Verification

- `NETWORK_MODULE_SSL_ENABLED=true` with a missing `LxSecretStoreInt` fails bootstrap before
  any secret path runs (`FAILED`).
- `NETWORK_MODULE_TLS_VERSION` outside `TLSv1.2`/`TLSv1.3` fails the `NETWORK_MODULE` build.
- `NETWORK_MODULE_MTLS_ENABLED=true` requires `KEY_STORE_*` material — without it the custom
  client cannot build and outbound calls fall back to `DEFAULT_HTTP_CLIENT`.
- `SslSetterModule` is a Spring `WebServerFactoryCustomizer` — import it via
  `@Import(SslSetterModule.class)` or scan `io.github.dp3510.core` exactly;
  see [../SslSetterModule.md](../SslSetterModule.md) for the scan-string pitfall.
- Hygiene boundary: `SslSetterModule` keeps passwords as `char[]` end-to-end
  (secret-zero s5); remaining `String` escapes are JVM/TLS-internal copies —
  see [../../../operations/known-issues.md](../../../operations/known-issues.md).

**Last verified:** 2.0.0 — 2026-12-30
