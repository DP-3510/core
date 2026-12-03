# SecretManager

`core.secrets.SecretManager` — in-memory `Map<String, char[]>`, fetched from
`ModuleManager.getSecretManager()`.

```java
secretManager.put("KEY", valueCharArray);
secretManager.exist("KEY");
secretManager.get("KEY");                 // null when absent; see known-issues for get(null)

secretManager.use("KEY", new SecretManager.SecretAction() {
    @Override
    public void execute(char[] secret) { /* use it */ }
});

secretManager.useAndClear("KEY", action);  // zeroes the array after use, key stays
secretManager.remove("KEY");                // zeroes the array, removes the key
secretManager.keySet();
secretManager.clear();                      // zeroes everything
```

Prefer `use()` / `useAndClear()` over `get()` — they are no-ops for missing keys and keep the
`char[]` handling centralized.
