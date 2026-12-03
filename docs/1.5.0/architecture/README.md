# Architecture

Core is the **L0 infrastructure-first operational runtime**. Upper layers bootstrap it first, then
consume its configuration, secrets, HTTP clients, terminal integration, runtime status, and shared
module registry. It is not a web framework or Spring Boot replacement: Spring can provide web/dependency
injection above it, while core standardizes infrastructure preparation and runtime operability below the
application's domain logic.

## Package layout

```
io.github.dp3510.core.main              CoreStarter, CoreBootstrap, ModuleManager, CoreRuntimeStatus
io.github.dp3510.core.configs           Immutable configuration objects
io.github.dp3510.core.builders          Configuration and HTTP-client builders
io.github.dp3510.core.loaders           Environment/Vault secret loading orchestration
io.github.dp3510.core.secrets           Thread-safe SecretManager
io.github.dp3510.core.setters           CommandSetter and Spring SslSetter
io.github.dp3510.core.terminal          Terminal and built-in commands
io.github.dp3510.core.terminal.tools    ConsoleController and TerminalInputStream
io.github.dp3510.core.interfaces        Contracts used by core and upper layers
io.github.dp3510.core.lifecycle         Shutdown boundary and core lifecycle status
io.github.dp3510.core.tools             Environment, Parse, Output, debugging, HTTP utilities
io.github.dp3510.core.processing        Business activation loop
```

The root package is reverse-DNS based: `io.github.dp3510.core`. This is an intentional breaking
change in `1.5.0`; older `core.*` imports must be migrated.

## Bootstrap API

The preferred upper-layer API is `CoreBootstrap`:

```java
ProcessingResult<Boolean> result = CoreBootstrap.builder()
    .appVersion("1.0.0")
    .environment(Environment.system())
    .startTerminal(false)
    .build()
    .start();
```

`CoreBootstrap` delegates the core boot sequence to `CoreStarter` and returns a
`ProcessingResult<Boolean>` instead of forcing upper layers to infer success from logs and nullable
registry state. `CoreStarter.processing()` also returns `ProcessingResult<Boolean>` in `1.5.0`.

For lower-level control, call `new CoreStarter(appVersion, environment).processing()` directly.

## Boot phases

### Phase 1 — always

1. Build `DebuggingConfigurations` and `MainConfigurations` from the selected `Environment`.
2. Build basic tools (`ObjectMapper` and a console scanner when absent).
3. Mark lifecycle as `BASIC_STARTED` after successful basic bootstrap.
4. Stop immediately with an error result if any required step fails.

Missing variables use safe defaults. Invalid supplied values fail the builder that consumes them.

### Phase 2 — only when `CORE_AUTO_START=true`

1. Build Vault, network, and client configurations.
2. Load environment-provided network secrets when required.
3. Build the default secure HTTP client.
4. Build the trust-all client only when explicitly enabled.
5. Load remote Vault network secrets.
6. Build configured HTTP clients.
7. Mark lifecycle as `STARTED` only after all enabled phases succeed.

Every phase failure updates `CoreLifecycleStatus` to `FAILED` and returns an error result. Startup no
longer silently continues in a partially initialized state.

## Runtime state and integration model

`ModuleManager` remains the process-wide runtime registry in `1.5.0`. It is protected by volatile
references and concurrent module maps. Upper layers can use either dynamic string keys or type-safe
registration:

```java
boolean registered = ModuleManager.addAdditionalModules("adapter-key", adapter);
ModuleManager.addModule(MyAdapter.class, adapter);

ProcessingResult<MyAdapter> adapterResult = ModuleManager.requireModule(MyAdapter.class);
ProcessingResult<MyAdapter> keyedResult =
    ModuleManager.requireAdditionalModule("adapter-key", MyAdapter.class);
```

Registration operations return explicit boolean status. Required access operations return
`ProcessingResult<T>` so upper layers can stop startup immediately when a dependency module is missing
or has the wrong type.

`CoreRuntimeStatus.capture()` exposes a live operational snapshot of lifecycle, terminal/scanner/object
mapper availability, HTTP clients, module registrations, and secret keys without exposing secret values.
The `$ runtime-stats` terminal command prints the same operational view.

The process-wide model means one core context per JVM. Instance-isolated multi-context bootstraps in
one JVM remain out of scope for this line.

## Configuration model

Configuration objects are immutable POJOs with public final fields. Builders parse values through
`Parse` and read from an immutable `Environment` abstraction:

- `Environment.system()` reads process environment variables.
- `Environment.of(map)` creates isolated test/application configuration.
- `environment.with(key, value)` and `withAll(map)` create overlaid immutable copies.
- `environment.parseBoolean/parseInt/parsePort/parseLong/parseString/parseCharArray` parse typed values
  through the same `ProcessingResult` validation model, with optional defaults.

Core's own configuration builders use these typed environment methods, and upper layers can use the same
API instead of repeating raw `System.getenv` and parse calls.

## Logging and output model

`ProcessingResult<T>` is the universal operational result type. Creating a result also emits its
configured log entry. `LogOutput` is the synchronized process output boundary used by
`ProcessingResult`:

- normal statuses write to standard output;
- `ERROR`, `EXCEPTION`, and `SECURITY` write to standard error;
- upper layers and tests can install a custom `LogOutput.Sink`;
- a single lock prevents partial line interleaving.

`Output` formats arrays, maps, collections, and objects into bounded readable trees. It detects
circular references and redacts sensitive values based on `@Sensitive` annotations and secret-like
variable, field, map-key, or section names.

## Secrets and Vault fallback order

`SecretManager` stores defensive `char[]` copies, supports use-and-clear operations, and avoids
printing secret values.

Vault loading tries clients in this order:

1. custom mTLS client, when built;
2. default secure client, when built;
3. trust-all client, only when `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=true`.

The trust-all fallback emits a `SECURITY` log whenever used. It exists for Vault servers with custom
certificates but must not be a substitute for proper truststore configuration.

## Terminal model

The terminal owns interactive console input while running. Command names are normalized
case-insensitively and stored in a concurrent map. `Terminal` supports dynamic registration,
replacement, removal, idempotent startup, and optional daemon-thread creation.

Interactive input streams can block while waiting for console input. Hosts that need deterministic
shutdown should either avoid the terminal or provide controlled input.

## Shutdown and lifecycle

`ShutdownController` isolates process termination behind `ShutdownHandler`. `$ terminate` uses this
boundary rather than directly calling `System.exit`, allowing embedded hosts to replace shutdown
behavior.

`CoreLifecycleStatus` exposes the current lifecycle state and message through
`ModuleManager.getCoreLifecycleStatus()`. `$ main-stats` includes it.

## Versions

Application version is supplied in code through `CoreBootstrap`, `CoreStarter`, or
`ModuleManager.setAppVersion`. Core version is Maven-filtered into `core-version.properties` and
read by `CoreVersion` at runtime.
