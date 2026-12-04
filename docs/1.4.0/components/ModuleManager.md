# ModuleManager

`core.main.ModuleManager` — static registry of every built module. All getters/setters are
static `volatile` fields, so any layer can read or replace a module at runtime.

## Modules

| Module | Setter / Getter |
|--------|-----------------|
| `MainConfigurations`, `DebuggingConfigurations` | `set/getMainConfigurations`, `set/getDebuggingConfigurations` |
| `NetworkConfigurations`, `VaultConfigurations`, `ClientsConfigurations` | `set/get*Configurations` |
| `ObjectMapper`, `Scanner` | `set/getObjectMapper`, `set/getScanner` |
| `HttpClient` custom / default / trust-everything | `set/getCustomHttpClient`, `set/getDefaultHttpClient`, `set/getTrustEveryOneHttpClient` |
| `Terminal` | `initTerminal()`, `getTerminal()` |
| `SecretManager` | `getSecretManager()` |
| App version | `setAppVersion(String)`, `getAppVersion()` (new in 1.3.0) |

## Additional modules

Cross-layer shared state, addressed by kebab-case keys:

```java
ModuleManager.addAdditionalModules("my-module", myObject);   // ignored if key exists
ModuleManager.replaceAdditionalModules("my-module", other);   // ignored if key missing
ModuleManager.getAdditionalModules("my-module");              // cast to the expected type
ModuleManager.existAdditionalModules("my-module");
ModuleManager.removeAdditionalModules("my-module");
ModuleManager.getAdditionalModulesKeySet();
```

## App version

```java
ModuleManager.setAppVersion("2.5.0");   // also done by new CoreStarter("2.5.0")
ModuleManager.getAppVersion();          // "not-set" until set
```

Displayed by `$ main-stats`.
