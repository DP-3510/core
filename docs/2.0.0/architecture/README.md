# Architecture

Core is the **L0 infrastructure-first operational runtime**. Upper layers bootstrap it first, then
consume its configuration, secrets, HTTP clients, terminal integration, runtime status, and shared
module registry. It is not a web framework or Spring Boot replacement: Spring can provide web/dependency
injection above it, while core standardizes infrastructure preparation and runtime operability below the
application's domain logic.

## Package layout

```
io.github.dp3510.core.core             Composition root: CoreBootstrapModule, CoreStarterModule,
                                       ModuleManager (static facade), ModuleManagerModule (registry),
                                       BuilderRegistry, ModuleFactoryRegistry, CoreRuntimeStatus,
                                       CoreVersion, CoreBootstrapProgressModule
io.github.dp3510.core.modules          Configuration POJOs (XModule, LxConfigurableInt) + perf plane
io.github.dp3510.core.modules.perf    Adaptive policy, memory/GC monitoring, metrics registry
io.github.dp3510.core.builders         ModuleBuilderControllerModule + env/clients builders
io.github.dp3510.core.loaders          DataLoadControllerModule + env/remote secret loaders
io.github.dp3510.core.secrets          SecretManagerModule (LxSecretStoreInt)
io.github.dp3510.core.setters          CommandSetterModule, SslSetterModule
io.github.dp3510.core.terminal         TerminalModule, TerminalCommandControllerModule,
                                       available_commands/{main,status,modules_secrets_management}
io.github.dp3510.core.terminal.tools   ConsoleControllerModule, stream/probe helpers, footer types
io.github.dp3510.core.interfaces       Consumer-facing role contracts (Lx...Int, Processing),
                                       split into role subpackages: lifecycle, commands, terminal,
                                       progress, logging, execution, configuration, performance,
                                       modules, environment, network
io.github.dp3510.core.execution        Execution engine modules + models + spi (internal ...Int)
io.github.dp3510.core.lifecycle        ShutdownControllerModule, ShutdownHandler, lifecycle state
io.github.dp3510.core.processing       ProcessingControllerModule
io.github.dp3510.core.tools            EnvironmentModule, Parse, Output, debugging/ (+audit/),
                                       network/, performance/, progress/, security/, adapters/
```

Every service class is a `...Module` behind a role interface; see
[module-orientation.md](module-orientation.md) for the full role catalog, naming rule,
fixed-root boundary, and the orientation audit. The conventions index at
[../conventions/README.md](../conventions/README.md) collects this page together with
the command-naming, coding-style, and progress-reporting conventions.

The current root package is `io.github.dp3510.core`. The historical `1.4.x` compatibility line
used the old `core` package root for `1.3.x` consumers; that historical root must not be used for
new imports.

## Bootstrap API

The preferred upper-layer API is `CoreBootstrapModule`:

```java
ProcessingResult<Boolean> result = CoreBootstrapModule.builder()
    .appVersion("1.0.0")
    .environment(EnvironmentModule.system())
    .startTerminal(false)
    .build()
    .start();
```

`CoreBootstrapModule` delegates the core boot sequence to `CoreStarterModule` and returns a
`ProcessingResult<Boolean>` instead of forcing upper layers to infer success from logs and nullable
registry state. `Builder.property(key, value)` overlays a single environment value; `Builder.environment(...)`
accepts any `LxEnvironmentInt` (e.g. `EnvironmentModule.of(map)` for tests).

For lower-level control, call `new CoreStarterModule(appVersion, environment).processingWithResult()`
directly, or `processing(environment)` to override the environment for one run.

## Boot phases

The whole sequence runs inside one `core-bootstrap` progress session
(`CoreBootstrapProgressModule`, 14 step units) that finalizes exactly once before startup returns.
Because the terminal starts only after core bootstrap, the session uses the pre-terminal renderer:
best-effort transient frames on a real TTY and final-output-only behavior in simple/non-interactive
mode. Progress never changes bootstrap results or terminal startup order.

Module construction is builder-driven: `ModuleBuilderControllerModule` registers the
`LxBuildableInt` builders for each module key and builds them in a fixed order. Basic module keys
are `debugging-module`, `file-logging-module`, `main-module`, `performance-module`,
`performance-tuning-module`, `execution-module`, `root-protection-module`,
`security-module`, `progress-module`; additional keys are
`vault-module`, `network-module`, `clients-module`.

### Phase 1 — always

1. Start the `core-bootstrap` progress session and store the selected `LxEnvironmentInt`
   in `ModuleManager`.
2. Build the basic modules (`DebuggingModule`, `FileLoggingModule`, `MainModule`,
   `PerformanceModule`, `PerformanceTuningModule`, `ExecutionModule`,
   `RootProtectionModule`, `SecurityModule`, `ProgressModule`) from that environment.
3. Build basic tools (`ObjectMapper`, a console `Scanner` when absent, the
   `TerminalProgressControllerModule` fixed root).
4. Stop immediately with an error result if any required step fails.
5. Initialize the app-activity controller (`AppActivityControllerModule`) so the
   `IS_APP_ACTIVE` watchdog can propagate the flag.
6. Create a `FileLoggingControllerModule` from the built file-logging configuration and start it.
   A disabled configuration is a successful no-op; an enabled configuration creates or recovers the
   run-folder structure before startup continues.
7. Store the file-logging controller, mark lifecycle as `BASIC_STARTED`, and emit the
   `<=== L0 CORE STARTED ===>` milestone.
8. When `MAIN_MODULE_CORE_AUTO_START=false`, bootstrap intentionally stops after this basic
   phase with a successful result.

### Phase 2 — only when `MAIN_MODULE_CORE_AUTO_START=true`

1. Build the additional modules (`VaultModule`, `NetworkModule`, `ClientsModule`).
2. Load environment-provided network secrets (`DataLoadControllerModule.loadEnvSecrets`).
3. Build the default secure HTTP client, then the trust-all client only when explicitly enabled.
4. Attempt an early custom-client build when it is configured, SSL is enabled, and its already
   available secrets are sufficient (`NETWORK_MODULE_TRUST_STORE_PWD`, plus `NETWORK_MODULE_KEY_STORE_PWD` when `NETWORK_MODULE_MTLS_ENABLED=true`).
   This early attempt lets Vault use the custom client; the final client build remains authoritative.
5. Load remote Vault network secrets (`loadRemoteSecrets`).
6. Build all configured HTTP clients (`buildHttpClientsWithResult`).
7. Register the `network-request-sender` fixed root (`initNetworkClient`).
8. Assemble the perf module (`assemblePerfModuleWithResult`) — live ceilings plus the
   coordinator registered as typed modules.
9. Mark lifecycle as `STARTED` only after all enabled phases succeed, emit
   `<=== L0 CORE LAYER LOGS ENDS HERE ===>`, and finalize the progress session.

Every phase failure updates `CoreLifecycleStatus` to `FAILED`, completes the progress session
as failed, and returns an error result. Startup no longer silently continues in a partially
initialized state.

## Runtime state and integration model

`ModuleManager` (in `core/`) remains the process-wide runtime registry. It is a thin static facade
over `ModuleManagerModule`, which implements `LxModuleRegistryInt` and owns both the typed
`TYPED_MODULES` map and the string-keyed `ADDITIONAL_MODULES` map. Upper layers can use either
dynamic string keys or type-safe registration:

```java
ModuleManager.addAdditionalModule("adapter-key", adapter);        // keyed, boolean status
boolean registered = ModuleManager.addModule(MyAdapter.class, adapter); // typed, boolean status

ProcessingResult<MyAdapter> adapterResult = ModuleManager.requireModule(MyAdapter.class);
ProcessingResult<MyAdapter> keyedResult =
    ModuleManager.requireAdditionalModule("adapter-key", MyAdapter.class);
```

Type-safe registration and the singular string-keyed registration methods return explicit boolean
status; `replaceModule`/`replaceAdditionalModule`/`removeModule`/`removeAdditionalModule` mirror
them. Required access operations return `ProcessingResult<T>` so upper layers can stop startup
immediately when a dependency module is missing or has the wrong type. The four fixed-root keys
(`module-registry`, `terminal`, `terminal-progress-controller`, `network-request-sender`) cannot be
overridden through the keyed or typed replace/remove paths.

`CoreRuntimeStatus.capture()` exposes a live operational snapshot (public final fields) of lifecycle,
terminal/scanner/object-mapper availability, HTTP clients, module registrations, and secret keys
without exposing secret values. The `$ rtm-stats` terminal command prints the same operational view.

The process-wide model means one core context per JVM. Instance-isolated multi-context bootstraps in
one JVM remain out of scope for this line.

## Configuration model

Configuration objects (`XModule` classes under `modules/`) are immutable after construction, expose
public final fields, and implement the `LxConfigurableInt` marker role. The named exceptions are
`MainModule.CORE_AUTO_START` and `MainModule.IS_APP_ACTIVE`, which are mutable `volatile`
runtime-control fields. Configuration rebuilds replace configuration objects rather than mutating
their final fields. Builders (`LxBuildableInt<XModule>`) parse values through `EnvironmentModule`
typed methods and read from an immutable `LxEnvironmentInt` abstraction:

- `EnvironmentModule.system()` reads process environment variables.
- `ModuleManager.getEnvironment()` exposes the runtime source selected during bootstrap (an
  `LxEnvironmentInt`) and editable through `$ env-edit`.
- `EnvironmentModule.of(map)` creates isolated test/application configuration.
- `environment.with(key, value)` and `withAll(map)` create overlaid copies that track overridden
  keys (`isOverridden`, `fetchOverriddenKeys`, `asMap`).
- `environment.parseBoolean/parseInt/parsePort/parseLong/parseBytes/parseString/parseCharArray` parse typed
  values through the same `ProcessingResult` validation model, with optional defaults.

Core's own configuration builders use these typed environment methods, and upper layers can use the
same API instead of repeating raw `System.getenv` and parse calls.

## Logging and output model

`ProcessingResult<T>` (`tools.debugging`) is the universal operational result type. Creating a
result also emits its configured log entry; `successWithoutOutput`/`errorWithoutOutput` variants
support hot paths that must not log. `LogOutputModule` (a singleton behind
`LogOutputModule.getInstance()`) is the synchronized process output boundary used by
`ProcessingResult`; it implements `LxLoggerInt` and `LxLogSinkInt` and delegates to a swappable
`LxLogSinkInt` (`ConsoleLogSinkModule` by default, `FileLogSinkModule` when file output is
attached, set via `setSink`/`setFileSink`):

- normal statuses write to standard output;
- `ERROR`, `EXCEPTION`, and `SECURITY` write to standard error;
- a single lock prevents partial line interleaving.

`Output` formats arrays, maps, collections, and objects into bounded readable trees. It detects
circular references and redacts sensitive values based on `@Sensitive` annotations
(`tools.security`) and secret-like variable, field, map-key, or section names.

## Secrets and Vault fallback order

`SecretManagerModule` (registered under the `LxSecretStoreInt` type and exposed via
`ModuleManager.getSecretManager()`) stores defensive `char[]` copies, supports `exist`,
`get`, `put`, `remove`, `use`, `use-and-clear` operations, and avoids printing secret values.

Vault loading tries clients in this order, each gated by its
`*_HTTP_CLIENT_FALLBACK_ENABLED` flag on `ClientsModule`:

1. custom HTTP client, when built and `CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED=true` (default);
2. default secure client, when built and `DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED=true` (default);
3. trust-all client, only when `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=true` **and**
   `TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED=true` (default `false` — opt-in).

The trust-all fallback emits a `SECURITY` log whenever used. It exists for Vault servers with custom
certificates but must not be a substitute for proper truststore configuration.

## Terminal model

The terminal owns interactive console input while running. `TerminalModule` (fixed root `terminal`)
owns the command registry: command names are normalized (whitespace/case plus ONE cosmetic
leading `$`) to bare lowercase kebab keys `[a-z0-9][a-z0-9-]*` and stored in a
concurrent map; `placeCommand`/`replaceCommand`/`removeCommand`/`fetchCommand`/`fetchCommandNames`
expose dynamic registration, replacement, removal and snapshot listing, while
`placeMetaFlag`/`fetchMetaFlags` manage the meta-flag registry (`-y`, `--help`, `--change-args`).
`start()` is
idempotent; `stop()` closes the interruptible session input stream so the blocked console read wakes
and the terminal thread terminates deterministically; `stopAndWait(timeoutMs)` joins it within the
timeout.

The terminal input loop does not execute command logic directly: every submitted line is parsed by
the `terminal/engine/` command-line engine (whitespace tokenization, declared-argument binding,
`&&`/`&&*` chain operators, meta flags and the approval flow) and dispatched through
`TerminalChainExecutorModule` onto dedicated command threads, so the `> ` prompt stays available
while commands run. `TerminalCommandControllerModule` starts each command on its own
`terminal-command-<name>` thread keyed by invocation id, routes non-`$` input into the active
input-consuming command before parsing, and supports cooperative interruption through `$ interrupt`.
Commands implement `LxCommandInt` — `processing(TerminalCommandInvocation) →
ProcessingResult<Boolean>` whose boolean data gates `&&` successors; interactive-slot eligibility
is declared by `fetchInteractiveInput()` (default `false` since the 2.0.0 BC break — interactive commands opt in with `true`; the removed
`LxNonInteractiveCommandInt`/`LxInterruptibleCommandInt` markers folded into it and the
`interrupt()` hook), and `TerminalProgressCommandAdapter` adapts progress-aware commands onto the
same contract.

Since `2.0.0-beta-01-SNAPSHOT` the console footer also carries an optional progress row: when a
`TerminalProgressControllerModule` session (fixed root `terminal-progress-controller`) is active,
the progress line and the `> ` input row are composed into one footer block that is erased and
redrawn atomically through `ConsoleControllerModule`. The position is a continuously recomposed
footer adjacent to input, not a fixed scroll-region row. `$ interrupt` keeps its existing mechanics;
correct red interrupted progress for commands is supplied by `TerminalProgressCommandAdapter`,
while synchronous compositions use `TerminalProgressRunnerModule`. See
[../components/TerminalProgress.md](../components/TerminalProgress.md).

## Execution engine

`execution/` hosts the workload/task/cycle execution engine: consumer-facing contracts
(`LxWorkloadInt`, `LxTaskInt`, `LxCycleProcessorInt`, contexts, listeners, metrics, cancellation)
live in `interfaces/`; engine-internal orchestration SPI (`...Int` without the `Lx` prefix) lives
in `execution/spi/`; run models live in `execution/models/`. `ExecutionManagerModule`
(`LxExecutionManagerInt`) is the composition-root façade reached via
`ModuleManager.getExecutionManager()`; `ExecutionModule` (`modules/`) carries the
`EXECUTION_MODULE_*` configuration. See [module-orientation.md](module-orientation.md) for the
contract split.

## Shutdown and lifecycle

`ShutdownControllerModule` (`lifecycle/`, `LxStoppableInt`) isolates process termination behind the
`ShutdownHandler` interface. `$ terminate` uses this boundary rather than directly calling
`System.exit`, allowing embedded hosts to replace shutdown behavior via
`ShutdownControllerModule.setShutdownHandler(...)`.

`CoreLifecycleStatus` exposes the current lifecycle state (`NOT_STARTED`, `BASIC_STARTED`,
`STARTED`, `FAILED`) and message through `ModuleManager.getCoreLifecycleStatus()`.
`$ main-stats` and `$ rtm-stats` include it.

## Versions

Application version is supplied in code through `CoreBootstrapModule`, `CoreStarterModule`, or
`ModuleManager.setAppVersion`. Core version is Maven-filtered into `core-version.properties` and
read by `CoreVersion` (`core/`) at runtime.
