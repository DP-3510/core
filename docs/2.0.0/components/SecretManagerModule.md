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
