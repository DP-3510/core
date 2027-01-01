# VariablesModule

`io.github.dp3510.core.tools.VariablesModule` — immutable injectable configuration source and typed
variables parser.

```java
VariablesModule processVariables = VariablesModule.system();
VariablesModule isolated = VariablesModule.of(values);
VariablesModule overlaid = isolated.with("MAIN_MODULE_CORE_AUTO_START", "false");
```

## Source API

- `get(key)` returns a raw value or `null`;
- `isSet(key)` returns true when the value exists and is not empty;
- `with(key, value)` returns an immutable overlaid copy;
- `withAll(map)` returns an immutable copy with multiple overrides;
- `withFileLayer(map)` returns an immutable copy carrying values resolved
  from the app-owned file configuration layers (`.conf` /
  `application.properties` overlay sets): genuinely var-sourced keys are
  never overwritten (real var wins), overridden keys are re-supplied for
  reloads, declared secret keys are never injected, and the applied keys
  are tracked as file-layer-sourced;
- `asMap()` returns the immutable backing map;
- `isOverridden(key)` reports whether the value came from an overlay (`with`, `withAll`,
  `withFileLayer`, `ModuleManager.setVariable`) rather than the underlying source;
- `fetchOverriddenKeys()` returns the set of overridden keys;
- `fetchFileLayerKeys()` returns the subset of overridden keys whose current
  value came from a file configuration layer — `with`/`withAll` clear the
  mark when they re-supply a key, so the origin always describes how the
  current value arrived.

Override tracking lets inspection commands such as `$ var` and `$ var-var` mark variables edited at
runtime without comparing values. `$ var`/`$ var-var` render the STATE column as `system`
(underlying variables), `file` (app `.conf`/properties file layer), `override` (runtime
edit) or `secret-var` (live-only declared secret, masked).

Since secret-zero s4, `VariablesModule.system()` excludes the declared secret var keys
(`tools.SecretVarKeys`: `VAULT_MODULE_SECRET_PATH`, `VAULT_MODULE_SECRET_TOKEN`,
`NETWORK_MODULE_KEY_STORE_PWD`, `NETWORK_MODULE_TRUST_STORE_PWD`) from the snapshot entirely —
`get`/`isSet`/`asMap` treat them as absent so core retains no second `String` copy. Secret
consumers read them through `readSecretCharArray(key)` (default method on `LxVariablesInt`),
which `VariablesModule` resolves live via `tools.SecretVarProbe` — a one-shot
`/proc/self/environ` byte-parse producing caller-owned `char[]` (wiped source bytes, no `String`
for the value; `System.getenv` fallback only when `/proc` is unreadable). Runtime `with`/`withAll`
overrides of declared keys still land in the snapshot and take precedence — a documented,
operator-initiated `String` residual; the JVM's own `ProcessEnvironment` copies remain the floor
either way. `$ var` renders live-only declared keys as masked `secret-var` rows
(`VALUE=<hidden>`, `LEN=-`); `ModuleManager.existsVariable` probes the live source for
them so `$ var-edit` still finds them.

All variables configuration builders accept an `LxVariablesInt` (implemented by `VariablesModule`)
through their constructor and expose `build()` via `LxBuildableInt`, so tests and upper layers do not
need to mutate process variables — for example
`new DebuggingModuleBuilder(variables).build()`. `CoreStarterModule` and `CoreBootstrapModule`
also accept one.

During bootstrap the selected `LxVariablesInt` is also passed through `DataLoadControllerModule` into
`NetworkSecretsVarLoaderModule` and `VaultSecretsVarLoaderModule`, so `NETWORK_MODULE_KEY_STORE_PWD`, `NETWORK_MODULE_TRUST_STORE_PWD`,
`VAULT_MODULE_SECRET_PATH`, and `VAULT_MODULE_SECRET_TOKEN` can be supplied programmatically without
process variables. No-argument runtime entry points read the runtime variables stored in
`ModuleManager`; since 1.5.0 `$ var-edit` can update existing values in that module.

## Runtime variables module

Since 1.5.0, bootstrap stores the selected `LxVariablesInt` in `ModuleManager`. The process variables
itself cannot be changed inside a running JVM, so terminal edits update this runtime module instead.
`ModuleManager.setVariable(name, value)` overlays one value immutably, and
`ModuleManager.getVariables()` exposes the current immutable runtime source. Core builders and
loaders use this source by default so `$ rb-modules` and secret reload operations observe edits.
Upper layers should do the same when they rebuild or reload their own variables-driven modules.

## Typed parsing API

`VariablesModule` delegates validation to `Parse` but removes repeated raw `System.getenv` plumbing:

```java
VariablesModule variables = VariablesModule.system();

ProcessingResult<Boolean> featureEnabled =
    variables.parseBoolean("FEATURE_ENABLED", false);
ProcessingResult<Integer> workerCount =
    variables.parseInt("WORKER_COUNT", 4);
ProcessingResult<Integer> appPort =
    variables.parsePort("MAIN_MODULE_APP_PORT", 8080);
ProcessingResult<Long> timeoutMs =
    variables.parseLong("TIMEOUT_MS", 30000);
ProcessingResult<String> mode =
    variables.parseString("APP_MODE", "standalone");
ProcessingResult<char[]> secret =
    variables.parseCharArray("APP_SECRET");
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
