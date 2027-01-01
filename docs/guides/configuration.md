# Configuration usage

## Runtime Variables

`io.github.dp3510.core.tools.VariablesModule` is the immutable configuration source (requires core `2.1.0`, published on Maven Central; on the `2.0.x` line the same contract is named `EnvironmentModule` / `LxEnvironmentInt` with `ModuleManager.getEnvironment()`). `VariablesModule.system()` reads process variables; `VariablesModule.of(map)` creates an explicit source; `with(key, value)` returns a new overlaid instance.

Core bootstrap stores the selected instance in `ModuleManager`. Builders and loaders consume that runtime source, so terminal edits can be observed without mutating the JVM process variables.

## Configuration objects and mutability

Core builds sixteen configuration objects (`modules/` package): main, debugging, file-logging, network, Vault, clients, performance, performance-tuning, execution, root-protection, security, progress, terminal-configurations, runtime-resilience-configurations, variables-configurations, and module-building (the cross-module preset-fallback flag carrier). Most configuration state is immutable after construction and is held in `public final` fields. The exceptions are `MainModule.CORE_AUTO_START` and `MainModule.IS_APP_ACTIVE`, which are mutable `volatile` runtime-control fields. Rebuilding configuration creates replacement objects rather than editing final fields.

## Safe defaults and required values

Configuration objects have safe default states. Most values are optional until their feature is enabled. Important exact defaults and requirements are:

- `FILE_LOGGING_BASE_DIRECTORY` is required only when `FILE_LOGGING_ENABLED=true`;
- `NETWORK_MODULE_SSL_CONTEXT_NAME` defaults to `TLS`. It is not required merely because `NETWORK_MODULE_SSL_ENABLED=true`, but it must name a valid SSL context when the custom HTTP client uses it;
- `NETWORK_MODULE_KEY_STORE_TYPE` and `NETWORK_MODULE_TRUST_STORE_TYPE` default to `PKCS12` when `NETWORK_MODULE_SSL_ENABLED=true`. Store paths do not independently default to usable files;
- `VAULT_MODULE_HOST` has no independent host default. When `VAULT_MODULE_USE=false` the stored host is `not-set`; when `VAULT_MODULE_USE=true`, an explicit non-empty host is required;
- client timeouts matter only when the corresponding client is built.

Invalid feature configuration fails the build clearly instead of silently falling back to an unsafe value.

## Custom HTTP client TLS requirements

`CustomHttpClientBuilder` supports one-way TLS and mTLS through the same custom-client module:

| `NETWORK_MODULE_SSL_ENABLED` | `NETWORK_MODULE_MTLS_ENABLED` | Required secret material for the client builder | Result |
|---------------|----------------|-------------------------------------------------|--------|
| `false` | any | none sufficient | client is not built |
| `true` | `false` | `NETWORK_MODULE_TRUST_STORE_PWD` plus a readable truststore | one-way TLS client |
| `true` | `true` | `NETWORK_MODULE_TRUST_STORE_PWD`, `NETWORK_MODULE_KEY_STORE_PWD`, a readable truststore, and a readable keystore | mTLS client |

This is the client-builder boundary. Network configuration parsing still reads both store path values whenever SSL is enabled, the variables network-secret loader attempts to load both store passwords when SSL is enabled and Vault is disabled, and server-side `SslSetterModule` wiring uses both stores.

Minimal mode snippets are:

```bash
# One-way TLS custom client
BUILD_CUSTOM_HTTP_CLIENT=true
NETWORK_MODULE_SSL_ENABLED=true
NETWORK_MODULE_MTLS_ENABLED=false
```

```bash
# Mutual-TLS custom client
BUILD_CUSTOM_HTTP_CLIENT=true
NETWORK_MODULE_SSL_ENABLED=true
NETWORK_MODULE_MTLS_ENABLED=true
```

The snippets show mode selection only; store paths, store types, secrets, and Vault/variables secret loading still use the exact requirements described above.

## Editing at runtime

```text
$ var-set
$ rb-modules
```

`$ var-set` updates the immutable runtime variables by replacing it with an overlaid instance. `$ rb-modules` rebuilds modules. File-logging output-toggle-only changes are applied without creating a new run folder; lifecycle changes restart file logging.

## Secrets

Secret values are loaded separately from ordinary configuration. Variables secrets are read first; remote Vault loading can then provide additional secret material. Output tooling redacts secret-like values, but applications must still avoid printing raw Vault responses or secret-bearing objects.
**Last verified:** 2.1.1-SNAPSHOT — 2027-01-02
