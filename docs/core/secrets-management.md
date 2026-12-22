# Secrets management

**Source:** `io.github.dp3510.core.secrets`, `io.github.dp3510.core.loaders.{env,remote}.secrets`, `io.github.dp3510.core.tools.adapters`, `io.github.dp3510.core.setters` — `SecretManagerModule`, `DataLoadControllerModule`, `NetworkSecretsEnvLoaderModule`, `VaultSecretsEnvLoaderModule`, `NetworkSecretsLoaderModule`, `VaultServerAdapterModule`, `SslSetterModule`
**API surface:** `LxSecretStoreInt` (`io.github.dp3510.core.interfaces.environment`), `LxRemoteSecretsSourceInt` (`io.github.dp3510.core.interfaces.environment`), `LxDataLoadControllerInt` (`io.github.dp3510.core.interfaces.environment`)
**Audience:** consumers, operators, contributors

## Purpose

Core keeps every secret — keystore/truststore passwords, Vault coordinates — in a
single process-scoped store behind `LxSecretStoreInt`, seeded as
`SecretManagerModule` under the typed key `LxSecretStoreInt.class` in the module
registry. At bootstrap, `DataLoadControllerModule` fills the store in a fixed
order: environment variables first, then (when Vault is enabled) the Vault
server coordinates, then the remote secrets themselves. Consumers never read env
vars for secrets directly — they fetch `char[]` copies through the store or use
the `use`/`useAndClear` scoped-access helpers. This page is the consolidated
feature doc; per-class mechanics live in
[SecretManagerModule.md](SecretManagerModule.md),
[VaultServerAdapterModule.md](VaultServerAdapterModule.md),
and [network/SslSetterModule.md](network/SslSetterModule.md).

## The store contract

`SecretManagerModule` backs `LxSecretStoreInt` with a
`ConcurrentHashMap<String, char[]>`. Every access that fetches or mutates a
stored array is serialized on the map monitor, so a stored array is never zeroed
while a copy is being made.

| Operation | Semantics |
|-----------|-----------|
| `put(key, secret)` | Stores a defensive copy and **zeroes the previously stored array** — the caller's input array is copied on the way in and never retained, so rotating a secret leaves no live copy of the old material. |
| `get(key)` | Returns a defensive copy of the stored array — callers never share a mutable buffer with the store; `WARNING` "not stored" result when absent. Process-scoped secrets may live for the application lifetime. |
| `use(key, action)` | Runs `SecretAction` on a private copy; stored secret untouched; copy zeroed in `finally`. No-op on null key/action or missing key. |
| `useAndClear(key, action)` | Removes the entry, zeroes the stored array inside the lock, runs the action on a private copy, zeroes the copy after. |
| `remove(key)` / `clear()` | Zero the removed array(s) inside the lock before releasing. |
| `exist(key)` / `keySet()` | Presence check / snapshot of key names (never values). |

Prefer `use()`/`useAndClear()` over `get()` — they keep `char[]` handling
centralized and are no-ops for missing keys. Known hygiene boundary: immutable
`String` escapes remain downstream (Spring `Ssl` setters, Vault URI/header
values, Jackson intermediates, `System.getenv`) — see
[operations/known-issues.md](../operations/known-issues.md) "Secret material in immutable
strings".

Related trust boundary: `NetworkRequestSenderModule` failure results embed the
deepest cause's `getMessage()` verbatim, and the consolidated final result is
emitted to the configured console/file sinks. Only the request target is
sanitized (Vault requests get the `/***` path marker). Exception message text
is consumer/peer-controlled, so every exception message that enters
`ExceptionDiagnostics` (each cause in the chain, plus the root-cause summary)
first passes through `SecretScrubber`, which replaces the values of
credential-bearing fragments — sensitive `key=value`/`key: value` pairs
(`password`, `token`, `secret`, `api_key`, session/cookie/JWT-style keys,
`Authorization` and the shared `Output` sensitive-name heuristics),
`Authorization`-style scheme credentials (`Basic`, `Digest`, `Bearer`,
`Negotiate`, `Token`, `AWS4-HMAC-SHA256`), bracket- and quote-wrapped values
(including quoted values with spaces), percent-encoded `%3D`/`%3A`
separators, and URI userinfo — with `<redacted>` while keeping the key name
and surrounding text.
Core never places its own managed secrets (the `X-Vault-Token` value, the
secret-store path) into these messages. Scrubbing is heuristic: a secret
embedded without a recognizable key name cannot be detected, so treat echoed
cause messages as untrusted log content.

## Bootstrap load order

`CoreStarterModule.processing` invokes the loaders through
`DataLoadControllerModule` at fixed points (see
[bootstrap-and-lifecycle.md](bootstrap-and-lifecycle.md)):

1. **Guard:** if `NETWORK_MODULE.SSL_ENABLED` and no `LxSecretStoreInt` is
   registered, bootstrap fails (`FAILED`) before any secret path runs.
2. `loadEnvSecrets()` → `NetworkSecretsEnvLoaderModule` (gates evaluated in
   this order — `execute()` checks `VAULT_MODULE_USE` first, then `tryToLoad()`):
   - Skipped (`INFO` success) when `VAULT_MODULE.USE` is true — env
     secrets are the non-Vault path.
   - Fails (`ERROR`) when `NETWORK_MODULE` is missing — checked before the
     SSL gate inside `tryToLoad`.
   - Skipped (`INFO` success) when `NETWORK_MODULE_SSL_ENABLED` is false.
   - Fails (`ERROR`) when no `LxSecretStoreInt` is seeded — reachable only on
     the SSL-enabled path (the bootstrap SSL guard normally fails earlier).
   - Loads `NETWORK_MODULE_KEY_STORE_PWD` and `NETWORK_MODULE_TRUST_STORE_PWD` via
     `environment.parseCharArray` **only when the key is not already in the
     store**; a missing/unparseable var fails the step (`ERROR`).
3. HTTP clients are built (`DEFAULT`, `TRUST_EVERY_ONE`, then `CUSTOM` — the
   custom client may be built early here when its secrets are already
   available, so Vault can be reached through it).
4. `loadRemoteSecrets()`:
   - `VaultSecretsEnvLoaderModule` — requires `VAULT_MODULE_USE` **and**
     `NETWORK_MODULE_SSL_ENABLED`; reads `VAULT_MODULE_SECRET_PATH` and `VAULT_MODULE_SECRET_TOKEN`
     from env as `char[]` and stores them under the `NTW_VAULT_SECRET_*`
     coordinate keys (the Vault *coordinates*, not the secrets).
   - `NetworkSecretsLoaderModule` — requires `NETWORK_MODULE_SSL_ENABLED`, `VAULT_MODULE_USE`, and
     both coordinate keys present; fetches the `KEY_STORE_PWD`/`TRUST_STORE_PWD` fields
     from Vault and **removes the coordinate keys afterwards**.

A failed loader fails bootstrap — core never starts with half-loaded secrets.

### Vault fetch

`VaultServerAdapterModule.fetchSecrets` issues
`GET {VAULT_ADDR}/v1/{secret-path}` with the `X-Vault-Token` header through an
`LxNetworkClientInt`, requires HTTP 200, and reads the `/data/data` JSON node.
Failures are `LogStatus.SECURITY` (auth/permission class), not `ERROR`.

### HTTP client fallback chain

`NetworkSecretsLoaderModule` tries clients in order **CUSTOM → DEFAULT →
TRUST_EVERY_ONE**, each gated by its `*_FALLBACK_ENABLED` flag. When
`CLIENTS_MODULE` is missing or `ARE_SET` is false the secure defaults apply:
custom+default enabled, trust-every-one **disabled**. Identical client instances
are de-duplicated. If the insecure client is the one that succeeds, a
`LogStatus.SECURITY` message records the fallback — see
[http-clients.md](http-clients.md).

## Configuration

Vault connection (parsed by `builders/env/modules/VaultModuleBuilder.java` into
`modules/VaultModule.java`; per-var pages under
[reference/configuration/variables/vault/](../reference/configuration/variables/vault/) and
[reference/configuration/variables/secrets/](../reference/configuration/variables/secrets/)):

| Variable | Default | Since | Notes |
|----------|---------|-------|-------|
| `VAULT_MODULE_USE` | `false` | 2.0 | Enables the Vault path; disables env-secret loading. |
| `VAULT_MODULE_PROTOCOL` | `https` | 2.0 | Only `http`/`https` accepted (case-insensitive, stored lowercase). |
| `VAULT_MODULE_PORT` | `8200` | 2.0 | Parsed via `parsePort`. |
| `VAULT_MODULE_HOST` | required when `VAULT_MODULE_USE=true` | 2.0 | `VAULT_ADDR` = `protocol://host:port`. |

Secret env vars (no defaults — required on their respective paths):

| Variable | Loaded by | Since | Notes |
|----------|-----------|-------|-------|
| `NETWORK_MODULE_KEY_STORE_PWD` | `NetworkSecretsEnvLoaderModule` or Vault | 2.0 | mTLS client key when `NETWORK_MODULE_MTLS_ENABLED`. |
| `NETWORK_MODULE_TRUST_STORE_PWD` | `NetworkSecretsEnvLoaderModule` or Vault | 2.0 | Always required for `CUSTOM_HTTP_CLIENT` and Tomcat SSL. |
| `VAULT_MODULE_SECRET_PATH` | `VaultSecretsEnvLoaderModule` | 2.0 | Vault KV path; embedded in request URI. |
| `VAULT_MODULE_SECRET_TOKEN` | `VaultSecretsEnvLoaderModule` | 2.0 | Sent as `X-Vault-Token`. |

## Usage

```java
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;

LxSecretStoreInt secrets = ModuleManager.getSecretManager();

// scoped use — preferred; copy is zeroed after the action
secrets.use("KEY_STORE_PWD", secret -> {
    // secret is a private char[] copy
});

// fetch a copy when you must hold it (clear it yourself afterwards)
ProcessingResult<char[]> pwd = secrets.get("TRUST_STORE_PWD");
```

Operators: `$ sec-stats` prints the secret status (key names only, never
values — `status/AllSecretsStatusCommand`), `$ ld-ntw-sec` reloads network
secrets, and `$ rm-sec` removes secrets — all registered in
`setters/CommandSetterModule.java` under
`terminal/available_commands/{status,modules_secrets_management}/`.

## Behavior notes

- Store access is monitor-serialized per operation; `ProcessingResult` objects
  are constructed **outside** the lock (T-0002 rule).
- `get` on a missing key returns `WARNING`, not `ERROR` — absence is
  expected-but-unusual, not a crash.
- `use`/`useAndClear` swallow a throwing `SecretAction` into an `EXCEPTION`
  result — a hostile callback cannot crash the manager, but a blocking one
  holds the calling thread.
- After a successful remote load the coordinate keys are removed, so a second
  `loadRemoteSecrets` fails fast with "Vault coordinates are missing" instead
  of silently reusing stale coordinates.
- `SslSetterModule` (Spring `WebServerFactoryCustomizer`) consumes
  `NETWORK_MODULE_KEY_STORE_PWD`/`NETWORK_MODULE_TRUST_STORE_PWD` via `use()`; `NETWORK_MODULE_MTLS_ENABLED` maps to
  `Ssl.ClientAuth.NEED`.

## Trust boundaries

Core trusts its secret inputs at face value — there is no content validation
anywhere in the pipeline:

- **Environment variables are trusted wholesale.** The env loaders
  (`NetworkSecretsEnvLoaderModule`, `VaultSecretsEnvLoaderModule`) store
  `environment.parseCharArray(...)` output verbatim — any non-empty env value
  becomes the secret; there are no format, length, or entropy checks. Whoever
  controls the process environment controls the stored secrets.
  Operator-facing surfaces (`$ env`, `$ env-var`, and the `*-stats` sections)
  redact values whose names look secret-like via `Output.isSensitiveName`
  (password/pwd/token/secret/credential/private-key/api-key/access-key). When
  introducing a consumer secret env var, **name it with a sensitive keyword**
  so the heuristic redaction applies — a secret under a non-matching name
  prints in full (see
  [operations/known-issues.md](../operations/known-issues.md) "Output redaction
  is heuristic plus annotation-based").
- **Vault responses are trusted as secret material.** `VaultServerAdapterModule.fetchSecrets`
  reads the entire response body with `HttpResponse.BodyHandlers.ofString()`
  (no size cap), requires only HTTP 200, and returns the `/data/data` `JsonNode`.
  `NetworkSecretsLoaderModule` validates only that the node exists and that
  each required key is a non-empty string (`requireText`) — response size,
  unexpected keys, and value content are unchecked. A compromised or
  misconfigured Vault server (or a MITM on an `http://` endpoint, see
  `VAULT_MODULE_PROTOCOL`) can therefore inject arbitrary secret material.
- **`SecretAction` callbacks are synchronous and unbounded.** `use()` /
  `useAndClear()` invoke `action.execute(secretCopy)` on the calling thread;
  a blocking callback holds that thread until it returns. The callback runs
  *outside* the store monitor (`SECRET_LOCK`), so it does not stall other
  store operations — but it can stall whatever called `use()`, including
  bootstrap or an HTTP request path.
- **Vault adapter `String`-copy lifetime.** `VaultServerAdapterModule` must
  hand the `char[]` coordinates to `HttpRequest`'s `String`-only URI/header
  APIs, so `buildVaultRequest` creates immutable `String` copies of the secret
  path and token — the narrowest scope the API allows. Both `char[]` copies
  are wiped in `finally` on every path (each local is assigned right after
  its own `get()` returns, so a mid-sequence throwable still covers the first
  secret), and the `String` references are nulled immediately after use. The
  residual exposure cannot be eliminated with `String`-based APIs: immutable
  copies stay reachable through the built `HttpRequest` (URI + `X-Vault-Token`
  header) until it is garbage-collected. `buildVaultRequest` never propagates
  a throwable — `URISyntaxException`/`IllegalArgumentException` messages can
  embed the secret path/token verbatim, so only a static error message is
  emitted and no secret value reaches any `ProcessingResult`, stack trace, or
  log line from that method.

## Diagrams

Bootstrap secret-load order (`CoreStarterModule.processing` →
`DataLoadControllerModule`; verified against `loadEnvSecrets` /
`loadRemoteSecrets` and the two env loaders):

```mermaid
flowchart TD
    A["SSL guard: NETWORK_MODULE.SSL_ENABLED requires LxSecretStoreInt registered"] --> B["loadEnvSecrets: NetworkSecretsEnvLoaderModule"]
    B --> C{"skipped?"}
    C -- "VAULT_MODULE_USE=true" --> D["env path skipped — Vault coordinates come next"]
    C -- "NETWORK_MODULE_SSL_ENABLED=false" --> D
    C -- "otherwise" --> C2{"NETWORK_MODULE present + LxSecretStoreInt seeded?"}
    C2 -- "no" --> CE["ERROR: NETWORK_MODULE not built / secret store missing — fails bootstrap"]
    C2 -- "yes" --> E["store KEY_STORE_PWD + TRUST_STORE_PWD from env via parseCharArray (only when key absent; failure fails bootstrap)"]
    E --> F
    D --> F["build DEFAULT_HTTP_CLIENT, then TRUST_EVERY_ONE when enabled; early CUSTOM attempt when secrets already suffice"]
    F --> G["loadRemoteSecrets step 1: VaultSecretsEnvLoaderModule stores NTW_VAULT_SECRET_PATH + NTW_VAULT_SECRET_TOKEN coordinates — skipped unless VAULT_MODULE_USE + NETWORK_MODULE_SSL_ENABLED"]
    G --> H{"NetworkSecretsLoaderModule gates"}
    H -- "NETWORK_MODULE_SSL_ENABLED=false or VAULT_MODULE_USE=false" --> Z["remote load skipped (success)"]
    H -- "VAULT_MODULE_USE + NETWORK_MODULE_SSL_ENABLED" --> I{"coordinate keys present?"}
    I -- "no" --> Y["ERROR: Vault coordinates are missing — fails bootstrap"]
    I -- "yes" --> J["fetchSecrets: GET VAULT_ADDR/v1/path with X-Vault-Token via LxNetworkClientInt"]
    J --> K{"client fallback chain"}
    K -- "1st" --> L["CUSTOM_HTTP_CLIENT when CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED"]
    L -- "fallback" --> M["DEFAULT_HTTP_CLIENT when DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED"]
    M -- "fallback" --> N["TRUST_EVERY_ONE_HTTP_CLIENT only when built AND TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED (SECURITY-logged)"]
    N --> O["validate /data/data node, store KEY_STORE_PWD + TRUST_STORE_PWD, remove the coordinate keys"]
```

Any loader failure fails bootstrap — core never starts with half-loaded secrets.

## Related

- [secrets-management.example.md](secrets-management.example.md) — runnable
  env-vs-Vault loading walkthrough
- [SecretManagerModule.md](SecretManagerModule.md),
  [VaultServerAdapterModule.md](VaultServerAdapterModule.md),
  [network/SslSetterModule.md](network/SslSetterModule.md)
- [reference/configuration/variables/secrets/](../reference/configuration/variables/secrets/),
  [reference/configuration/variables/vault/](../reference/configuration/variables/vault/),
  [reference/configuration/variables/clients/](../reference/configuration/variables/clients/)
- [expl/vault/vault-expectations.md](../../expl/vault/vault-expectations.md)
- [http-clients.md](http-clients.md), [network-request-sender.md](network-request-sender.md),
  [bootstrap-and-lifecycle.md](bootstrap-and-lifecycle.md)

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
