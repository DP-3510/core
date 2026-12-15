# Environment

`io.github.dp3510.core.tools.Environment` — immutable injectable configuration source and typed
environment parser.

```java
Environment processEnvironment = Environment.system();
Environment isolated = Environment.of(values);
Environment overlaid = isolated.with("CORE_AUTO_START", "false");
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

All environment configuration builders accept an `Environment`. `CoreStarter` and `CoreBootstrap`
also accept one, so tests and upper layers do not need to mutate process environment variables.
`DebuggingConfigurationsBuilder.processing()` is static for `1.3.x` compatibility; use
`DebuggingConfigurationsBuilder.processing(environment)` or `new DebuggingConfigurationsBuilder(environment).processingWithResult()`
when an injected environment is required.

During bootstrap the selected `Environment` is also passed through `DataLoadController` into
`NetworkSecretsEnvLoader` and `VaultSecretsEnvLoader`, so `KEY_STORE_PWD`, `TRUST_STORE_PWD`,
`NTW_VAULT_SECRET_PATH`, and `NTW_VAULT_SECRET_TOKEN` can be supplied programmatically without
process environment variables. No-argument runtime entry points read the runtime environment stored in
`ModuleManager`; since 1.5.0 `$ env-edit` can update existing values in that module.

## Runtime environment module

Since 1.5.0, bootstrap stores the selected `Environment` in `ModuleManager`. The process environment
itself cannot be changed inside a running JVM, so terminal edits update this runtime module instead.
`ModuleManager.setEnvironmentVariable(name, value)` overlays one value immutably, and
`ModuleManager.getEnvironment()` exposes the current immutable runtime source. Core builders and
loaders use this source by default so `$ rb-config` and secret reload operations observe edits.
Upper layers should do the same when they rebuild or reload their own environment-driven modules.

## Typed parsing API

`Environment` delegates validation to `Parse` but removes repeated raw `System.getenv` plumbing:

```java
Environment environment = Environment.system();

ProcessingResult<Boolean> featureEnabled =
    environment.parseBoolean("FEATURE_ENABLED", false);
ProcessingResult<Integer> workerCount =
    environment.parseInt("WORKER_COUNT", 4);
ProcessingResult<Integer> appPort =
    environment.parsePort("APP_PORT", 8080);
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
- `parseInt(key)` / `parseInt(key, defaultValue)`
- `parsePort(key)` / `parsePort(key, defaultValue)`
- `parseLong(key)` / `parseLong(key, defaultValue)`
- `parseBoolean(key)` / `parseBoolean(key, defaultValue)`

No-default methods fail when the value is missing, empty, or invalid. Default methods use the default
only when the value is missing or empty; invalid supplied values still fail validation. This preserves
core's explicit `ProcessingResult` error model while reducing repeated infrastructure code in upper
layers.
