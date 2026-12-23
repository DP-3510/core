# EnvironmentModule

`io.github.dp3510.core.tools.EnvironmentModule` — immutable injectable configuration source and typed
environment parser.

```java
EnvironmentModule processEnvironment = EnvironmentModule.system();
EnvironmentModule isolated = EnvironmentModule.of(values);
EnvironmentModule overlaid = isolated.with("MAIN_MODULE_CORE_AUTO_START", "false");
```

## Source API

- `get(key)` returns a raw value or `null`;
- `isSet(key)` returns true when the value exists and is not empty;
- `with(key, value)` returns an immutable overlaid copy;
- `withAll(map)` returns an immutable copy with multiple overrides;
- `asMap()` returns the immutable backing map;
- `isOverridden(key)` reports whether the value came from an overlay (`with`, `withAll`,
  `ModuleManager.setEnvironmentVariable`) rather than the underlying source;
- `fetchOverriddenKeys()` returns the set of overridden keys.

Override tracking lets inspection commands such as `$ env` and `$ env-var` mark variables edited at
runtime without comparing values.

Since secret-zero s4, `EnvironmentModule.system()` excludes the declared secret env keys
(`tools.SecretEnvKeys`: `VAULT_MODULE_SECRET_PATH`, `VAULT_MODULE_SECRET_TOKEN`,
`NETWORK_MODULE_KEY_STORE_PWD`, `NETWORK_MODULE_TRUST_STORE_PWD`) from the snapshot entirely —
`get`/`isSet`/`asMap` treat them as absent so core retains no second `String` copy. Secret
consumers read them through `readSecretCharArray(key)` (default method on `LxEnvironmentInt`),
which `EnvironmentModule` resolves live via `tools.SecretEnvProbe` — a one-shot
`/proc/self/environ` byte-parse producing caller-owned `char[]` (wiped source bytes, no `String`
for the value; `System.getenv` fallback only when `/proc` is unreadable). Runtime `with`/`withAll`
overrides of declared keys still land in the snapshot and take precedence — a documented,
operator-initiated `String` residual; the JVM's own `ProcessEnvironment` copies remain the floor
either way. `$ env` renders live-only declared keys as masked `secret-env` rows
(`VALUE=<hidden>`, `LEN=-`); `ModuleManager.existEnvironmentVariable` probes the live source for
them so `$ env-edit` still finds them.

All environment configuration builders accept an `LxEnvironmentInt` (implemented by `EnvironmentModule`)
through their constructor and expose `build()` via `LxBuildableInt`, so tests and upper layers do not
need to mutate process environment variables — for example
`new DebuggingModuleBuilder(environment).build()`. `CoreStarterModule` and `CoreBootstrapModule`
also accept one.

During bootstrap the selected `LxEnvironmentInt` is also passed through `DataLoadControllerModule` into
`NetworkSecretsEnvLoaderModule` and `VaultSecretsEnvLoaderModule`, so `NETWORK_MODULE_KEY_STORE_PWD`, `NETWORK_MODULE_TRUST_STORE_PWD`,
`VAULT_MODULE_SECRET_PATH`, and `VAULT_MODULE_SECRET_TOKEN` can be supplied programmatically without
process environment variables. No-argument runtime entry points read the runtime environment stored in
`ModuleManager`; since 1.5.0 `$ env-edit` can update existing values in that module.

## Runtime environment module

Since 1.5.0, bootstrap stores the selected `LxEnvironmentInt` in `ModuleManager`. The process environment
itself cannot be changed inside a running JVM, so terminal edits update this runtime module instead.
`ModuleManager.setEnvironmentVariable(name, value)` overlays one value immutably, and
`ModuleManager.getEnvironment()` exposes the current immutable runtime source. Core builders and
loaders use this source by default so `$ rb-modules` and secret reload operations observe edits.
Upper layers should do the same when they rebuild or reload their own environment-driven modules.

## Typed parsing API

`EnvironmentModule` delegates validation to `Parse` but removes repeated raw `System.getenv` plumbing:

```java
EnvironmentModule environment = EnvironmentModule.system();

ProcessingResult<Boolean> featureEnabled =
    environment.parseBoolean("FEATURE_ENABLED", false);
ProcessingResult<Integer> workerCount =
    environment.parseInt("WORKER_COUNT", 4);
ProcessingResult<Integer> appPort =
    environment.parsePort("MAIN_MODULE_APP_PORT", 8080);
ProcessingResult<Long> timeoutMs =
    environment.parseLong("TIMEOUT_MS", 30000);
ProcessingResult<String> mode =
    environment.parseString("APP_MODE", "standalone");
ProcessingResult<char[]> secret =
    environment.parseCharArray("APP_SECRET");
```

Available methods:

- `parseString(key)` / `parseString(key, defaultValue)`
- `parseCharArray(key)`
- `readSecretCharArray(key)` / `getSecretCharArray(key)` — secret-grade `char[]` reads;
  `readSecretCharArray` may resolve declared secret keys live (see above)
- `parseInt(key)` / `parseInt(key, defaultValue)`
- `parsePort(key)` / `parsePort(key, defaultValue)`
- `parseLong(key)` / `parseLong(key, defaultValue)`
- `parseBytes(key)` / `parseBytes(key, defaultValue)` — byte sizes; plain integer = bytes, `KB`/`MB`/`GB` decimal suffixes allowed
- `parseBoolean(key)` / `parseBoolean(key, defaultValue)`

No-default methods fail when the value is missing, empty, or invalid. Default methods use the default
only when the value is missing or empty; invalid supplied values still fail validation. This preserves
core's explicit `ProcessingResult` error model while reducing repeated infrastructure code in upper
layers.
