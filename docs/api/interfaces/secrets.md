# Secrets & data-load contracts

**Source:** `io.github.dp3510.core.interfaces.secrets`
**Audience:** consumers of secrets, remote secret sources, and remote data loads
**Built-in implementations:** `SecretManagerModule`,
`DataLoadControllerModule`, `VaultServerAdapterModule`

The unified variable store contract (`LxVariablesInt`) lives in the sibling
`interfaces.variables` package — see
[variables.md](variables.md).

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
the shared `HttpClient`, the secret store, and the var keys holding the mount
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
`interfaces.secrets`): remote secrets are fetched as a list of entries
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
    public ProcessingResult<Boolean> loadVarData();
    public ProcessingResult<Boolean> loadRemoteData();
    public ProcessingResult<Boolean> loadVarSecrets();
    public ProcessingResult<Boolean> loadRemoteSecrets();
}
```

Four-phase data-load shape contract: var data, remote data, var secrets,
remote secrets — kept separate so layers can run subsets. Implemented by
`DataLoadControllerModule`; upper layers may implement the same shape for
their own loaders (see
[guides/integration/interfaces.md](../../guides/integration/interfaces.md)).

---

**Last verified:** 2.1.0-SNAPSHOT — 2026-12-30
