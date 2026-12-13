# Architecture

Core is the **L0 infrastructure-first operational runtime**. Upper layers bootstrap it first, then
consume its configuration, secrets, HTTP clients, terminal integration, runtime status, and shared
module registry. It is not a web framework or Spring Boot replacement: Spring can provide web/dependency
injection above it, while core standardizes infrastructure preparation and runtime operability below the
application's domain logic.

## Package layout

```
io.github.dp3510.core.main              CoreStarter, CoreBootstrap, ModuleManager, CoreRuntimeStatus
io.github.dp3510.core.configs           Configuration objects, mostly immutable after construction
io.github.dp3510.core.builders          Configuration and HTTP-client builders
io.github.dp3510.core.loaders           Environment/Vault secret loading orchestration
io.github.dp3510.core.secrets           Thread-safe SecretManager
io.github.dp3510.core.setters           CommandSetter and Spring SslSetter
io.github.dp3510.core.terminal          Terminal and built-in commands
io.github.dp3510.core.terminal.tools    ConsoleController, TerminalInputStream, and CommandInputStream
io.github.dp3510.core.interfaces        Contracts used by core and upper layers
io.github.dp3510.core.lifecycle         Shutdown boundary and core lifecycle status
io.github.dp3510.core.tools             Environment, Parse, Output, debugging, HTTP utilities
io.github.dp3510.core.tools.progress    Terminal progress sessions, renderers, and runner
io.github.dp3510.core.processing        Business activation loop
```

The current root package is `io.github.dp3510.core`. The historical `1.4.x` compatibility line
used the old `core` package root for `1.3.x` consumers; that historical root must not be used for
new imports.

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
registry state. The legacy no-argument `CoreStarter.processing()` remains `void` for `1.3.x`
compatibility. Use `processingWithResult()` or the `processing(Environment)` overload when startup
status is needed.

For lower-level control, call `new CoreStarter(appVersion, environment).processingWithResult()` directly.

## Boot phases

### Phase 1 — always

1. Store the selected `Environment` in `ModuleManager`.
2. Build `DebuggingConfigurations`, `FileLoggingConfigurations`, and `MainConfigurations` from that
   environment, in that order.
3. Build basic tools (`ObjectMapper` and a console scanner when absent).
4. Create a `FileLoggingController` from the built file-logging configuration and start it. A disabled
   configuration is a successful no-op; an enabled configuration creates or recovers the run-folder
   structure before startup continues.
5. Store the file-logging controller, mark lifecycle as `BASIC_STARTED`, and emit the core-started
   milestone.
6. Stop immediately with an error result if any required step fails.

Missing variables use safe defaults. Invalid supplied values fail the builder that consumes them. When
`CORE_AUTO_START=false`, bootstrap intentionally stops after this basic phase with a successful result.

### Phase 2 — only when `CORE_AUTO_START=true`

1. Build Vault, network, and client configurations.
2. Load environment-provided network secrets when required.
3. Build the default secure HTTP client.
4. Build the trust-all client only when explicitly enabled.
5. Attempt an early custom-client build when it is configured, SSL is enabled, and its already available
   secrets are sufficient (`TRUST_STORE_PWD`, plus `KEY_STORE_PWD` when `mTLS_ENABLED=true`). This early
   attempt lets Vault use the custom client; the final client build remains authoritative.
6. Load remote Vault network secrets.
7. Build all configured HTTP clients.
8. Mark lifecycle as `STARTED` only after all enabled phases succeed.

Every phase failure updates `CoreLifecycleStatus` to `FAILED` and returns an error result. Startup no
longer silently continues in a partially initialized state.

Since `1.5.1-beta-01-SNAPSHOT` the whole boot sequence is wrapped in one `core-bootstrap` progress
session (13 step-mode units, owned by `CoreBootstrapProgressController`) that finalizes exactly once
before startup returns. Because the terminal starts only after core bootstrap, the session uses the
pre-terminal renderer: best-effort transient frames on a real TTY and final-output-only behavior in
simple/non-interactive mode. Progress never changes bootstrap results or terminal startup order.

## Runtime state and integration model

`ModuleManager` remains the process-wide runtime registry in `1.4.5`. It is protected by volatile
references and concurrent module maps. Upper layers can use either dynamic string keys or type-safe
registration:

```java
ModuleManager.addAdditionalModules("legacy-adapter-key", adapter);
boolean registered = ModuleManager.addAdditionalModule("adapter-key", adapter);
ModuleManager.addModule(MyAdapter.class, adapter);

ProcessingResult<MyAdapter> adapterResult = ModuleManager.requireModule(MyAdapter.class);
ProcessingResult<MyAdapter> keyedResult =
    ModuleManager.requireAdditionalModule("adapter-key", MyAdapter.class);
```

Type-safe registration and the singular string-keyed registration methods return explicit boolean
status. The legacy plural string-keyed methods keep their original `void` signatures. Required access
operations return `ProcessingResult<T>` so upper layers can stop startup immediately when a dependency
module is missing or has the wrong type.

`CoreRuntimeStatus.capture()` exposes a live operational snapshot of lifecycle, terminal/scanner/object
mapper availability, HTTP clients, module registrations, and secret keys without exposing secret values.
The `$ runtime-stats` terminal command prints the same operational view.

The process-wide model means one core context per JVM. Instance-isolated multi-context bootstraps in
one JVM remain out of scope for this line.

## Configuration model

Most configuration objects are immutable after construction and expose public final fields. The named
exceptions are `MainConfigurations.CORE_AUTO_START` and `MainConfigurations.IS_APP_ACTIVE`, which are
mutable `volatile` runtime-control fields. Configuration rebuilds replace configuration objects rather
than mutating their final fields. Builders parse values through `Parse` and read from an immutable
`Environment` abstraction:

- `Environment.system()` reads process environment variables.
- `ModuleManager.getEnvironment()` exposes the runtime source selected during bootstrap and editable
  through `$ edit-env-var` since 1.5.0.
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

1. custom HTTP client, when built;
2. default secure client, when built;
3. trust-all client, only when `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=true`.

The trust-all fallback emits a `SECURITY` log whenever used. It exists for Vault servers with custom
certificates but must not be a substitute for proper truststore configuration.

## Terminal model

The terminal owns interactive console input while running. Command names are normalized
case-insensitively and stored in a concurrent map. `Terminal` supports dynamic registration,
replacement, removal, idempotent startup, and optional daemon-thread creation.

Since 1.5.0 the terminal input loop does not execute command logic directly. `TerminalCommandController`
starts command modules on separate command threads, keeps the `> ` prompt available, routes non-command
input into the active input-consuming command, and supports cooperative interruption through `$ interrupt`.
`Terminal.invokeCommand(...)` exposes the same asynchronous invocation boundary programmatically for
upper layers and future control-plane implementations.

Since `1.5.1-beta-01-SNAPSHOT` the console footer also carries an optional progress row: when a
`TerminalProgressController` session is active, the progress line and the `> ` input row are composed
into one footer block that is erased and redrawn atomically through `ConsoleController`. The position
is a continuously recomposed footer adjacent to input, not a fixed scroll-region row. `$ interrupt`
keeps its existing mechanics; correct red interrupted progress for commands is supplied by
`TerminalProgressCommandAdapter`, while synchronous compositions use `TerminalProgressRunner`. See
[../components/TerminalProgress.md](../components/TerminalProgress.md).

`Terminal.stop()` closes the interruptible session input stream, so the blocked console read wakes
and the terminal thread terminates deterministically; `stopAndWait(timeoutMs)` joins it within the
timeout.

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
