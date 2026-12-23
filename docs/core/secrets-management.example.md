# Example — secrets loading: env vs Vault

Core keeps every secret behind `LxSecretStoreInt` (`SecretManagerModule`),
seeded at bootstrap by `DataLoadControllerModule` in a fixed order: env vars
first, then Vault coordinates, then the remote secrets themselves. This page
walks both supported paths. Contract:
[secrets-management.md](secrets-management.md).

## Path A — environment secrets (no Vault)

Used when `VAULT_MODULE_USE=false` (the default). `NetworkSecretsEnvLoaderModule`
runs only when `NETWORK_MODULE.SSL_ENABLED` is true; it loads the two store
passwords from env:

```bash
export NETWORK_MODULE_SSL_ENABLED=true
export NETWORK_MODULE_KEY_STORE_PATH=/etc/myapp/keystore.p12
export NETWORK_MODULE_KEY_STORE_TYPE=PKCS12
export NETWORK_MODULE_KEY_STORE_ALIAS=myapp-key
export NETWORK_MODULE_TRUST_STORE_PATH=/etc/myapp/truststore.p12
export NETWORK_MODULE_TRUST_STORE_TYPE=PKCS12

# the only secret env vars on this path
export NETWORK_MODULE_KEY_STORE_PWD=change-me-keystore
export NETWORK_MODULE_TRUST_STORE_PWD=change-me-truststore
```

Rules (verified against `NetworkSecretsEnvLoaderModule`):

- `NETWORK_MODULE_KEY_STORE_PWD` and `NETWORK_MODULE_TRUST_STORE_PWD` are read via
  `environment.readSecretCharArray` (secret-zero s4 — the declared secret keys
  are excluded from the environment snapshot and probed live as `char[]`)
  and stored as `char[]` — **only when the key is
  not already in the store** (a pre-seeded key wins).
- A missing or unparseable var fails the step (`ERROR`) and bootstrap aborts —
  core never starts with half-loaded secrets.
- With `NETWORK_MODULE_SSL_ENABLED=false` the loader is skipped entirely (`INFO` success).

## Path B — Vault secrets

When `VAULT_MODULE_USE=true`, env-secret loading is **skipped** and the passwords are
fetched from Vault instead. `VAULT_MODULE` coordinates (`VaultModuleBuilder`):

| Variable | Default | Notes |
|----------|---------|-------|
| `VAULT_MODULE_USE` | `false` | Enables the Vault path; disables env-secret loading. |
| `VAULT_MODULE_PROTOCOL` | `https` | Only `http`/`https` (case-insensitive, stored lowercase). |
| `VAULT_MODULE_HOST` | required when `VAULT_MODULE_USE=true` | `VAULT_ADDR` = `protocol://host:port`. |
| `VAULT_MODULE_PORT` | `8200` | Parsed via `parsePort`. |

```bash
export VAULT_MODULE_USE=true
export VAULT_MODULE_PROTOCOL=https
export VAULT_MODULE_HOST=vault.example.internal
export VAULT_MODULE_PORT=8200

# Vault coordinates — stored as char[] by VaultSecretsEnvLoaderModule,
# requires VAULT_MODULE_USE=true AND NETWORK_MODULE_SSL_ENABLED=true
export VAULT_MODULE_SECRET_PATH=secret/data/myapp   # KV path; embedded in the request URI
export VAULT_MODULE_SECRET_TOKEN=hvs.xxxxxxxxxxxxxxxx # sent as X-Vault-Token header
# Example credentials must be placeholders or already-revoked tokens —
# never commit a live secret, even as a "practical example".

# SSL must still be enabled — the Vault fetch itself goes through an
# LxNetworkClientInt over TLS
export NETWORK_MODULE_SSL_ENABLED=true
export NETWORK_MODULE_KEY_STORE_PATH=/etc/myapp/keystore.p12
export NETWORK_MODULE_KEY_STORE_TYPE=PKCS12
export NETWORK_MODULE_KEY_STORE_ALIAS=myapp-key
export NETWORK_MODULE_TRUST_STORE_PATH=/etc/myapp/truststore.p12
export NETWORK_MODULE_TRUST_STORE_TYPE=PKCS12
# NOTE: do NOT export NETWORK_MODULE_KEY_STORE_PWD / NETWORK_MODULE_TRUST_STORE_PWD here — they are the
# values Vault is supposed to return.
```

Fetch flow (`NetworkSecretsLoaderModule` + `VaultServerAdapterModule`):

1. `VaultSecretsEnvLoaderModule` reads `VAULT_MODULE_SECRET_PATH` and
   `VAULT_MODULE_SECRET_TOKEN` from env as `char[]` (via
   `readSecretCharArray`/`SecretEnvProbe`) and stores them under the
   `NTW_VAULT_SECRET_*` coordinate keys.
2. `VaultServerAdapterModule.fetchSecretEntries` (the
   `LxRemoteSecretsEntriesInt` contract — secret-zero s1) issues
   `GET {VAULT_ADDR}/v1/{secret-path}` with the `X-Vault-Token` header through
   an `LxNetworkClientInt`, requires HTTP 200, and stream-parses the
   `/data/data` node — the `byte[]` body is wiped after parsing and secret
   values land directly in caller-owned `char[]` entries (never a `JsonNode`
   tree). The node must contain `KEY_STORE_PWD` and `TRUST_STORE_PWD` fields.
3. The client fallback chain tries **CUSTOM → DEFAULT → TRUST_EVERY_ONE**,
   each gated by its `*_HTTP_CLIENT_FALLBACK_ENABLED` flag; secure defaults
   (custom+default on, trust-every-one off) apply when `CLIENTS_MODULE` is
   absent. A `SECURITY`-level result records any insecure-client fallback.
4. On success the two passwords are stored as `char[]` and the coordinate
   keys are **removed** — a second `loadRemoteSecrets` fails fast with
   "Vault coordinates are missing" instead of reusing stale coordinates.

## Reading secrets from code

```java
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

LxSecretStoreInt secrets = ModuleManager.getSecretManager();

// preferred: scoped use — private char[] copy, zeroed in finally
secrets.use("KEY_STORE_PWD", secret -> {
    // secret is a private char[] copy — do not retain it
});

// fetch a copy only when you must hold it (zero it yourself afterwards)
ProcessingResult<char[]> pwd = secrets.get("TRUST_STORE_PWD");
```

`use`/`useAndClear` are no-ops for missing keys; `get` on a missing key returns
`WARNING`, not `ERROR`. Operators: `$ sec-stats` prints key names only (never
values), `$ ld-ntw-sec` reloads network secrets, `$ rm-sec` removes secrets —
all registered in `setters/CommandSetterModule.java`.

## ki-13 hygiene notes

- **`char[]` where core controls it:** env parsing (`readSecretCharArray`),
  store entries, `use`/`useAndClear` copies, the Vault response `byte[]`
  body, and the parsed `RemoteSecretEntry` values are all
  method-local/`char[]` — the entries list is never retained as a field and
  the coordinate keys are wiped after a successful fetch.
- **Documented `String` escapes (secret-zero residual set):** env vars
  arrive as `String` (`ProcessEnvironment` is the JVM floor — declared
  secret keys are excluded from the core snapshot and probed live), the
  Vault request URI/`X-Vault-Token` header carry `String` values inside the
  immutable `HttpRequest` until GC, the legacy
  `LxRemoteSecretsSourceInt.fetchSecrets → JsonNode` contract stays
  `String`-valued for external callers, TLS/JVM internals retain their own
  copies, runtime `with`/`withAll` overrides of declared secret keys are
  `String`-typed, and the terminal late-flag micro-window can leave one
  transient `String` — these are uncleanable by design. Treat anything printed
  through `Output` as redacted only when the *name* matches the sensitive
  heuristic (`password|pwd|token|secret|credential|privatekey|apikey|accesskey`);
  see [../operations/known-issues.md](../operations/known-issues.md) "Secret material
  in immutable strings".
- **Log redaction:** requests carrying `X-Vault-Token` get their URI path
  scrubbed to `/***` in sanitized log/progress targets (scheme/host/port kept);
  `$ env`/`$ env-var` redact sensitive values.

## Verification

- `VAULT_MODULE_USE=true` skips `NetworkSecretsEnvLoaderModule` entirely (`INFO`
  success) — env `NETWORK_MODULE_KEY_STORE_PWD`/`NETWORK_MODULE_TRUST_STORE_PWD` are ignored on that path.
- `VaultSecretsEnvLoaderModule` requires **both** `VAULT_MODULE_USE` and
  `NETWORK_MODULE_SSL_ENABLED`; missing `VAULT_MODULE_SECRET_PATH`/`TOKEN` fails the parse.
- `NetworkSecretsLoaderModule` requires `NETWORK_MODULE_SSL_ENABLED`, `VAULT_MODULE_USE`, and both
  coordinate keys present; any loader failure fails bootstrap.
- Vault auth/permission failures surface as `LogStatus.SECURITY`, not `ERROR`.

**Last verified:** 2.0.0 — 2026-12-23
