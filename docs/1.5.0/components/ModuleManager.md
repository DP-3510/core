# ModuleManager

`io.github.dp3510.core.main.ModuleManager` — static registry of every built module. Registry fields are `volatile`;
additional-module storage is a concurrent map. Any layer can read or replace a module at runtime.

## Modules

| Module | Setter / Getter |
|--------|-----------------|
| `MainConfigurations`, `DebuggingConfigurations` | `set/getMainConfigurations`, `set/getDebuggingConfigurations` |
| `NetworkConfigurations`, `VaultConfigurations`, `ClientsConfigurations` | `set/get*Configurations` |
| `ObjectMapper`, `Scanner` | `set/getObjectMapper`, `set/getScanner` |
| `HttpClient` custom / default / trust-everything | `set/getCustomHttpClient`, `set/getDefaultHttpClient`, `set/getTrustEveryOneHttpClient` |
| `Terminal` | `initTerminal()`, `initTerminal(boolean)`, `getTerminal()` — initialization is idempotent |
| `SecretManager` | `getSecretManager()` |
| App version | `setAppVersion(String)`, `getAppVersion()` |
| Lifecycle | `getCoreLifecycleStatus()` |

Most accessors log at `INFO` level. This is silent with the default `INFO_OUT_PUT=false` but can be
noisy when info output is enabled.

## Additional modules

Cross-layer shared state, addressed by kebab-case keys:

```java
ModuleManager.addAdditionalModules("my-module", myObject);      // ignored if key exists
ModuleManager.replaceAdditionalModules("my-module", other);      // ignored if key missing
ModuleManager.getAdditionalModules("my-module");                 // cast to the expected type
ModuleManager.existAdditionalModules("my-module");
ModuleManager.removeAdditionalModules("my-module");
ModuleManager.getAdditionalModulesKeySet();                      // immutable snapshot copy
```

## App version

```java
ModuleManager.setAppVersion("2.5.0");   // also done by new CoreStarter("2.5.0")
ModuleManager.getAppVersion();          // "not-set" until set
```

Displayed by `$ main-stats`.


## Type-safe modules

Use class-based registration for concrete upper-layer contracts:

```java
ModuleManager.addModule(MyAdapter.class, adapter);
MyAdapter adapter = ModuleManager.getModule(MyAdapter.class);
ModuleManager.existModule(MyAdapter.class);
ModuleManager.removeModule(MyAdapter.class);
```

String-keyed modules remain useful for dynamic or cross-layer keys; class-based registration avoids
cast errors and accidental key collisions.
