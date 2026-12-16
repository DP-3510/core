# SecretManagerModule

`io.github.dp3510.core.secrets.SecretManagerModule` — in-memory `Map<String, char[]>`, fetched from
`ModuleManager.getSecretManager()`.

```java
secretManager.put("KEY", valueCharArray);
secretManager.exist("KEY");
secretManager.get("KEY");                 // defensive copy, null when absent

secretManager.use("KEY", new LxSecretStoreInt.SecretAction() {
    @Override
    public void execute(char[] secret) { /* use it */ }
});

secretManager.useAndClear("KEY", action);  // removes and zeroes the stored secret after use
secretManager.remove("KEY");                // zeroes the array, removes the key
secretManager.keySet();
secretManager.clear();                      // zeroes everything
```

Prefer `use()` / `useAndClear()` over `get()` — they are no-ops for missing keys and keep the
`char[]` handling centralized.

## Storage and wipe semantics

All access to a stored `char[]` is serialized on the secrets map monitor, so a stored array is
never zeroed while a copy is being made and `get`/`use`/`useAndClear` always return a fully
populated copy or a not-found error — never a partially cleared array.

- `put(key, secret)` stores a defensive copy and **zeroes the previously stored array** —
  rotating a secret leaves no live copy of the old material in the heap. Empty keys are
  rejected with an `ERROR` result (the backing universal registry refuses `""` keys; the
  pre-registry `ConcurrentHashMap` silently accepted them).
- `remove(key)`, `clear()`, and `useAndClear(key, action)` zero the removed array inside the
  lock before releasing it; the action still runs outside the lock on the private copy, which
  is zeroed afterwards.
- `get(key)` copies inside the lock and builds its result after release; `use(key, action)`
  hands the action a private copy — the stored array is never exposed or mutated.

## Hygiene boundary

The `char[]` discipline above covers every secret core controls, but immutable
`String` escapes remain unavoidable downstream: Spring `Ssl` password setters,
`HttpRequest` URI/header values for Vault calls, Jackson `asString()`
intermediates, and `System.getenv` values cannot be cleared on the JVM. Log
output is sanitized separately — `NetworkRequestSenderModule` redacts the URI
path of requests carrying `X-Vault-Token`, and `NetworkSecretsLoaderModule`
keeps the Vault JSON response method-local. See
[known issues — Secret material in immutable strings](../operations/known-issues.md#secret-material-in-immutable-strings)
for the full enumeration.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
