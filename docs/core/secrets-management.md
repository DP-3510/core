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
| `openHandle(key)` | Default `LxSecretStoreInt` method (c-07): returns an `LxSecretHandleInt` — the dedicated container for secret material crossing module boundaries — wrapping an independent copy; the caller must `destroy()` it. `VaultServerAdapterModule` uses this seam for the Vault coordinates. |
| `remove(key)` / `clear()` | Zero the removed array(s) inside the lock before releasing. |
| `exist(key)` / `keySet()` | Presence check / snapshot of key names (never values). |

Prefer `use()`/`useAndClear()` over `get()` — they keep `char[]` handling
centralized and are no-ops for missing keys. Known hygiene boundary: immutable
`String` escapes remain downstream, narrowed by the secret-zero initiative to
the request-build URI/token header inside the `HttpRequest` (until GC), the
JVM env floor, the legacy `JsonNode` fetch contract for external callers, and
TLS/JVM internals — see
[operations/known-issues.md](../operations/known-issues.md) "Secret material in immutable
strings" and [secret-lifecycle.md](secret-lifecycle.md).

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
     `environment.readSecretCharArray` **only when the key is not already in the
     store**; a missing/unparseable var fails the step (`ERROR`). Declared
     secret keys resolve live through `SecretEnvProbe` (secret-zero s4).
3. HTTP clients are built (`DEFAULT`, `TRUST_EVERY_ONE`, then `CUSTOM` — the
   custom client may be built early here when its secrets are already
   available, so Vault can be reached through it).
4. `loadRemoteSecrets()`:
   - `VaultSecretsEnvLoaderModule` — requires `VAULT_MODULE_USE` **and**
     `NETWORK_MODULE_SSL_ENABLED`; reads `VAULT_MODULE_SECRET_PATH` and `VAULT_MODULE_SECRET_TOKEN`
     from env as `char[]` via `readSecretCharArray` and stores them under the `NTW_VAULT_SECRET_*`
     coordinate keys (the Vault *coordinates*, not the secrets).
   - `NetworkSecretsLoaderModule` — requires `NETWORK_MODULE_SSL_ENABLED`, `VAULT_MODULE_USE`, and
     both coordinate keys present; fetches the `KEY_STORE_PWD`/`TRUST_STORE_PWD` fields
     from Vault and **removes the coordinate keys afterwards**.

A failed loader fails bootstrap — core never starts with half-loaded secrets.

### Vault fetch

`VaultServerAdapterModule.fetchSecretEntries` (the `LxRemoteSecretsEntriesInt`
contract, secret-zero s1 — the legacy `fetchSecrets → JsonNode` stays for BC
but core no longer calls it) issues
`GET {VAULT_ADDR}/v1/{secret-path}` with the `X-Vault-Token` header through an
`LxNetworkClientInt`, requires HTTP 200, and reads the `/data/data` node via a
streaming Jackson parse (`VaultSecretEntriesParser`) that copies secret values
out of the parser's text buffer directly into caller-owned `char[]` entries —
bounded by 128 entries / 4096 chars per value, wiped on overflow. The response
body travels as `byte[]` (`BodyHandlers.ofByteArray()`) and is wiped on every
path after parsing; the only `String` residuals are the request URI + token
header inside the immutable `HttpRequest` until GC. Failures are
`LogStatus.SECURITY` (auth/permission class), not `ERROR`.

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
  `NETWORK_MODULE_KEY_STORE_PWD`/`NETWORK_MODULE_TRUST_STORE_PWD` as `char[]`
  via `secretManager.get` and hands Tomcat a core-built `SSLContext` through
  a connector customizer (secret-zero s5 — no `Ssl` bean, no password
  `String`s); `NETWORK_MODULE_MTLS_ENABLED` maps to Tomcat's
  `certificateVerification="required"`.

## Trust boundaries

Core trusts its secret inputs at face value — there is no content validation
anywhere in the pipeline:

- **Environment variables are trusted wholesale.** The env loaders
  (`NetworkSecretsEnvLoaderModule`, `VaultSecretsEnvLoaderModule`) store
  `environment.readSecretCharArray(...)` output verbatim — any non-empty env
  value becomes the secret; there are no format, length, or entropy checks.
  Whoever controls the process environment controls the stored secrets. The
  four declared secret keys are excluded from the `EnvironmentModule.system()`
  snapshot (secret-zero s4) and read live through `SecretEnvProbe`, so core
  retains no second `String` copy of them.
  Operator-facing surfaces (`$ env`, `$ env-var`, and the `*-stats` sections)
  redact values whose names look secret-like via `Output.isSensitiveName`
  (password/pwd/token/secret/credential/private-key/api-key/access-key), and
  declared secret keys are masked unconditionally — live-only ones render as
  `VALUE=<hidden>`/`STATE=secret-env` in `$ env`. When
  introducing a consumer secret env var, **name it with a sensitive keyword**
  so the heuristic redaction applies — a secret under a non-matching name
  prints in full (see
  [operations/known-issues.md](../operations/known-issues.md) "Output redaction
  is heuristic plus annotation-based").
- **Vault responses are trusted as secret material.** `VaultServerAdapterModule.fetchSecretEntries`
  reads the response body as `byte[]` via `HttpResponse.BodyHandlers.ofByteArray()`
  (no `String` materialization; the body is wiped after parsing), requires only
  HTTP 200, and stream-parses the `/data/data` node through
  `VaultSecretEntriesParser` — bounded by 128 entries / 4096 chars per value.
  `NetworkSecretsLoaderModule` requires only that the secrets node exists and
  that each required key yields a non-empty value — response size beyond the
  parser caps, unexpected keys, and value content are unchecked. A compromised
  or misconfigured Vault server (or a MITM on an `http://` endpoint, see
  `VAULT_MODULE_PROTOCOL`) can therefore inject arbitrary secret material.
- **`SecretAction` callbacks are synchronous and unbounded.** `use()` /
  `useAndClear()` invoke `action.execute(secretCopy)` on the calling thread;
  a blocking callback holds that thread until it returns. The callback runs
  *outside* the store monitor (`SECRET_LOCK`), so it does not stall other
  store operations — but it can stall whatever called `use()`, including
  bootstrap or an HTTP request path.
- **Vault adapter `String`-copy lifetime.** `VaultServerAdapterModule` must
  hand the secret coordinates to `HttpRequest`'s `String`-only URI/header
  APIs — the documented minimal residual (secret-zero s1). Since
  lifecycle-hardening c-07 the coordinates cross the module boundary as
  `LxSecretHandleInt` handles (opened via
  `LxSecretStoreInt.openHandle`, destroyed in `finally` on every path) and
  are copied into `char[]` buffers only at the `String` boundary —
  `buildVaultRequest` creates immutable `String` copies of the secret
  path and token inside the narrowest scope the API allows, nulls both
  references immediately after use, and never propagates a throwable —
  `URISyntaxException`/`IllegalArgumentException` messages can embed the
  secret path/token verbatim, so only a static error message is emitted
  and no secret value reaches any `ProcessingResult`, stack trace, or log
  line from that method. The built request is consumed immediately by
  `trySend` and never stored in a field, collection or result, so the
  residual exposure is the immutable `HttpRequest`'s URI + `X-Vault-Token`
  header `String`s until GC — the smallest surface the `String`-only
  request API allows.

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
    C2 -- "yes" --> E["store KEY_STORE_PWD + TRUST_STORE_PWD from env via readSecretCharArray (only when key absent; failure fails bootstrap)"]
    E --> F
    D --> F["build DEFAULT_HTTP_CLIENT, then TRUST_EVERY_ONE when enabled; early CUSTOM attempt when secrets already suffice"]
    F --> G["loadRemoteSecrets step 1: VaultSecretsEnvLoaderModule stores NTW_VAULT_SECRET_PATH + NTW_VAULT_SECRET_TOKEN coordinates — skipped unless VAULT_MODULE_USE + NETWORK_MODULE_SSL_ENABLED"]
    G --> H{"NetworkSecretsLoaderModule gates"}
    H -- "NETWORK_MODULE_SSL_ENABLED=false or VAULT_MODULE_USE=false" --> Z["remote load skipped (success)"]
    H -- "VAULT_MODULE_USE + NETWORK_MODULE_SSL_ENABLED" --> I{"coordinate keys present?"}
    I -- "no" --> Y["ERROR: Vault coordinates are missing — fails bootstrap"]
    I -- "yes" --> J["fetchSecretEntries: GET VAULT_ADDR/v1/path with X-Vault-Token via LxNetworkClientInt — byte[] body, streaming char[] parse"]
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
- [secret-lifecycle.md](secret-lifecycle.md) — central JVM-erasure-limits doc
  (per-area representation, wipe guarantees, residuals)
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

**Last verified:** 2.0.0 — 2026-12-23
