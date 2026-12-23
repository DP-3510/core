# Environment & secrets contracts

**Source:** `io.github.dp3510.core.interfaces.environment`
**Audience:** consumers of env vars, secrets, and remote data loads
**Built-in implementations:** `EnvironmentModule`, `SecretManagerModule`,
`DataLoadControllerModule`, `VaultServerAdapterModule`

## `LxEnvironmentInt`

```java
public interface LxEnvironmentInt {
    public String get(String key);
    public boolean isSet(String key);
    public ProcessingResult<String>  parseString(String key);
    public ProcessingResult<String>  parseString(String key, String defaultValue);
    public ProcessingResult<char[]>  parseCharArray(String key);
    public ProcessingResult<Integer> parseInt(String key);
    public ProcessingResult<Integer> parseInt(String key, int defaultValue);
    public ProcessingResult<Integer> parsePort(String key);
    public ProcessingResult<Integer> parsePort(String key, int defaultValue);
    public ProcessingResult<Long>    parseLong(String key);
    public ProcessingResult<Long>    parseLong(String key, long defaultValue);
    public ProcessingResult<Long>    parseBytes(String key);
    public ProcessingResult<Long>    parseBytes(String key, long defaultValue);
    public ProcessingResult<Boolean> parseBoolean(String key);
    public ProcessingResult<Boolean> parseBoolean(String key, boolean defaultValue);
    public default ProcessingResult<char[]> getSecretCharArray(String key);   // c-07
    public default ProcessingResult<char[]> readSecretCharArray(String key);  // secret-zero s4
    public LxEnvironmentInt with(String key, String value);
    public LxEnvironmentInt withAll(Map<String, String> overrides);
    public Map<String, String> asMap();
    public boolean isOverridden(String key);
    public Set<String> fetchOverriddenKeys();
}
```

Typed view over process environment variables plus test/runtime overrides.
Every `parse*` returns a `ProcessingResult` — check `getSuccess()` before using
the value; the two-arg overloads fall back to the supplied default when the
var is unset. `with`/`withAll` return a derived environment carrying
programmatic overrides; `isOverridden`/`fetchOverriddenKeys` distinguish
overridden vars from real env vars. `parseCharArray` exists for secret-shaped
values (zero-able char arrays, see `LxSecretStoreInt`);
`getSecretCharArray(key)` (default method, c-07) is the dedicated
secret-consumer seam — it returns the value as an owned `char[]` the caller
can wipe. `readSecretCharArray(key)` (default method, secret-zero s4) is the
secret-grade read: implementations MAY source the value live instead of the
retained snapshot. `EnvironmentModule` overrides it so the declared secret
keys (`tools.SecretEnvKeys` — `VAULT_MODULE_SECRET_PATH`,
`VAULT_MODULE_SECRET_TOKEN`, `NETWORK_MODULE_KEY_STORE_PWD`,
`NETWORK_MODULE_TRUST_STORE_PWD`) resolve through a one-shot
`tools.SecretEnvProbe` that produces `char[]` directly with no `String` for
the value and nothing retained; keys present only as runtime overrides
(`with`/`withAll`) still resolve through the snapshot — that `String`-typed
override is a documented, operator-initiated residual. The default
delegates to `getSecretCharArray`, so custom implementations are unaffected
(BC-safe additive method).

Since secret-zero s4, `EnvironmentModule.system()` also EXCLUDES the declared
secret keys from its snapshot entirely — `get`/`isSet`/`asMap` treat them as
absent so core retains no second `String` copy. The JVM floor remains:
`ProcessEnvironment` holds `String` copies for the process lifetime
(see [core/secret-lifecycle.md](../../core/secret-lifecycle.md)).

Obtain via `ModuleManager.getEnvironment()`; the env builders under
`builders/env/**` are the canonical consumers.

**Usage** — the real builder pattern (`builders/env/modules/VaultModuleBuilder.java`):

```java
LxEnvironmentInt environment = ModuleManager.getEnvironment();

ProcessingResult<Boolean> vaultUseResult =
    environment.parseBoolean("VAULT_MODULE_USE", false);
ProcessingResult<Integer> vaultPortResult =
    environment.parsePort("VAULT_MODULE_PORT", DEFAULT_VAULT_PORT);
ProcessingResult<String> vaultHostResult =
    environment.parseString("VAULT_MODULE_HOST");   // no default -> error when unset
```

## `LxSecretStoreInt`

```java
public interface LxSecretStoreInt {
    public ProcessingResult<Boolean> put(String key, char[] secret);
    public boolean exist(String key);
    public ProcessingResult<char[]> get(String key);
    public ProcessingResult<Boolean> remove(String key);
    public Set<String> keySet();
    public void clear();
    public void use(String key, SecretAction action);
    public void useAndClear(String key, SecretAction action);
    public default ProcessingResult<LxSecretHandleInt> openHandle(String key);   // c-07

    public interface SecretAction {
        public void execute(char[] secret);
    }
}
```

In-memory secret store holding `char[]` (not `String`) so values can be zeroed.
All fetch/mutate paths are serialized on the store monitor (fix-04): `put`
zeroes the replaced array, `get`/`use` hand out private copies, `remove`/
`useAndClear` zero removed arrays. `use`/`useAndClear` run the consumer
`SecretAction` **outside** the lock on the private copy; `useAndClear` also
removes the entry afterwards.

Obtain via `ModuleManager.getSecretManager()`.

**Usage** — loader write + builder read (`loaders/remote/secrets/NetworkSecretsLoaderModule.java`,
`builders/clients/CustomHttpClientBuilder.java`):

```java
LxSecretStoreInt secretManager = ModuleManager.getSecretManager();

secretManager.put("KEY_STORE_PWD", keyStorePassword.toCharArray());

if (secretManager.exist("TRUST_STORE_PWD")) {
    ProcessingResult<char[]> pwdResult = secretManager.get("TRUST_STORE_PWD");
    // pwdResult.getData() is a private copy — zero it when done:
    // Arrays.fill(pwdResult.getData(), '\0');
}
```

`openHandle(key)` (default method, c-07) returns an `LxSecretHandleInt` — the
dedicated container for secret material that must be held across a scope
longer than one callback (e.g. Vault credentials crossing the `String`-based
HTTP boundary). The default wraps the defensive `get` copy; the caller owns
the handle and MUST call `destroy()` after its last legitimate use. See
[core/secret-lifecycle.md](../../core/secret-lifecycle.md) and
[interfaces/security.md](security.md#lxsecrethandleint--secret-material-container-c-07).

## `LxRemoteSecretsSourceInt`

```java
public interface LxRemoteSecretsSourceInt {
    public ProcessingResult<JsonNode> fetchSecrets(
        HttpClient client,
        LxSecretStoreInt secretManager,
        String fullPathKey,
        String tokenKey
    );
}
```

Consumer-implemented role for remote secret backends (e.g. Vault). Receives
the shared `HttpClient`, the secret store, and the env keys holding the mount
path and token; returns the fetched secrets as a `JsonNode` for the loader to
store. Implemented by `VaultServerAdapterModule`.

**Legacy contract note (secret-zero s1):** the `JsonNode` return is
`String`-valued by definition — the documented contract-forced `String`
residual for EXTERNAL callers. The signature is unchanged for backward
compatibility, but core's internal path no longer calls it; new consumers
should prefer `LxRemoteSecretsEntriesInt` below.

## `LxRemoteSecretsEntriesInt` + `RemoteSecretEntry`

```java
public interface LxRemoteSecretsEntriesInt {
    public ProcessingResult<List<RemoteSecretEntry>> fetchSecretEntries(
        HttpClient client,
        LxSecretStoreInt secretManager,
        String fullPathKey,
        String tokenKey
    );
}

public final class RemoteSecretEntry {
    public RemoteSecretEntry(String key, char[] secret);
    public String key();
    public char[] secret();
    public void wipe();   // idempotent
}
```

The String-minimizing sibling of `LxRemoteSecretsSourceInt` (secret-zero s1,
`interfaces/environment`): remote secrets are fetched as a list of entries
whose values are caller-owned wipeable `char[]`, never `String`-materialized
`JsonNode` values. Implementations send the response body as `byte[]` and
stream-parse secret fields directly into `char[]`. The result data is `null`
when the remote document lacks the secrets object node — callers MUST
distinguish "node absent" (`null` data) from "node present but empty" (empty
list) — and MUST wipe every returned entry after use (`put` keeps defensive
copies, so wiping never corrupts stored state). `RemoteSecretEntry.key()` is
a configuration identifier (safe to log); `secret()` is the live secret
array owned by the entry. Implemented by `VaultServerAdapterModule`
alongside the legacy contract.

## `LxDataLoadControllerInt`

```java
public interface LxDataLoadControllerInt {
    public ProcessingResult<Boolean> loadEnvData();
    public ProcessingResult<Boolean> loadRemoteData();
    public ProcessingResult<Boolean> loadEnvSecrets();
    public ProcessingResult<Boolean> loadRemoteSecrets();
}
```

Four-phase data-load shape contract: env data, remote data, env secrets,
remote secrets — kept separate so layers can run subsets. Implemented by
`DataLoadControllerModule`; upper layers may implement the same shape for
their own loaders (see
[guides/integration/interfaces.md](../../guides/integration/interfaces.md)).

---

**Last verified:** 2.0.0 — 2026-12-23
