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
values (zero-able char arrays, see `LxSecretStoreInt`).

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

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
