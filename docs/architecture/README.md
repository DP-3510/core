# Architecture

Core is the **L0 infrastructure-first operational runtime**. Upper layers bootstrap it first, then
consume its configuration, secrets, HTTP clients, terminal integration, runtime status, and shared
module registry. It is not a web framework or Spring Boot replacement: Spring can provide web/dependency
injection above it, while core standardizes infrastructure preparation and runtime operability below the
application's domain logic.

This is the current-line architecture page, copied from the frozen
[README.md](README.md) snapshot per
[MIGRATION_MAP.md](../MIGRATION_MAP.md); it is the page that evolves from here on.

## Package layout

```text
io.github.dp3510.core.core             Composition root: CoreBootstrapModule, CoreStarterModule,
                                       ModuleManager (static facade), ModuleManagerModule (registry),
                                       BuilderRegistry, ModuleFactoryRegistry, CoreRuntimeStatus,
                                       CoreVersion, CoreBootstrapProgressModule,
                                       RegistryBootstrapModule
io.github.dp3510.core.registry         Universal registry contracts' implementation:
                                       RegistryModule, RegistryManagerModule,
                                       RegistryOperationEvent(Emitter)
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
                                       modules, environment, network, registry
io.github.dp3510.core.execution        Execution engine modules + models + spi (internal ...Int)
io.github.dp3510.core.lifecycle        ShutdownControllerModule, ShutdownHandler, lifecycle state
io.github.dp3510.core.processing       ProcessingControllerModule
io.github.dp3510.core.tools            EnvironmentModule, Parse, Output, debugging/ (+audit/),
                                       network/, performance/, progress/, security/, adapters/
```

Every service class is a `...Module` behind a role interface; see
[module-orientation.md](module-orientation.md) for the full role catalog, naming rule,
fixed-root boundary, and the orientation audit. The conventions index at
[reference/conventions/README.md](../reference/conventions/README.md) collects this page together with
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

Right after the environment is stored, `RegistryBootstrapModule.processing()` opens the
**registry bootstrap window** (ur-03): the universal-registry manager is created and the
module-registry stores are registered while builders and fixed roots are still mutable. The window
closes via `completeBootstrap()` on every exit path — early, when
`MAIN_MODULE_CORE_AUTO_START=false`, and again before `STARTED` — after which the root registry
locks itself against further registrations. See
[core/universal-registry.md](../core/universal-registry.md).

```mermaid
flowchart TD
    A["validateSeededModules: LxEnvironmentInt registered"] --> B["initTerminalProgressController + start core-bootstrap progress session (14 units)"]
    B --> C["ModuleManager.setEnvironment"]
    C --> D["RegistryBootstrapModule.processing: open registry bootstrap window"]
    D --> E["buildBasicModules: debugging, file-logging, main, performance, performance-tuning, execution, root-protection, security, progress"]
    E --> F["buildBasicTools: ObjectMapper, Scanner, progress controller fixed root"]
    F --> G["initAppActivity + FileLoggingControllerModule.start"]
    G --> H["BASIC_STARTED + &lt;=== L0 CORE STARTED ===&gt;"]
    H --> I{"MAIN_MODULE.CORE_AUTO_START?"}
    I -- "false (default)" --> J["registryBootstrap.completeBootstrap + skipFullBootstrapUnits + success return"]
    I -- "true" --> K["buildAdditionalModules: vault, network, clients"]
    K --> L["SSL guard: NETWORK_MODULE_SSL_ENABLED requires LxSecretStoreInt"]
    L --> M["loadEnvSecrets"]
    M --> N["build DEFAULT_HTTP_CLIENT, then TRUST_EVERY_ONE when enabled"]
    N --> O["early CUSTOM_HTTP_CLIENT attempt when configured + secrets already present"]
    O --> P["loadRemoteSecrets (Vault)"]
    P --> Q["buildHttpClientsWithResult + initNetworkClient fixed root"]
    Q --> R["assemblePerfModuleWithResult"]
    R --> S["registryBootstrap.completeBootstrap"]
    S --> T["STARTED + &lt;=== L0 CORE LAYER LOGS ENDS HERE ===&gt;"]
    A -.->|any step fails| X["CoreLifecycleStatus FAILED + completeFailed + error result"]
    D -.->|fails| X
    E -.->|fails| X
    F -.->|fails| X
    G -.->|fails| X
    K -.->|fails| X
    L -.->|fails| X
    M -.->|fails| X
    N -.->|fails| X
    O -.->|fails| X
    P -.->|fails| X
    Q -.->|fails| X
    R -.->|fails| X
```

### Phase 1 — always

1. Start the `core-bootstrap` progress session and store the selected `LxEnvironmentInt`
   in `ModuleManager`.
2. Open the registry bootstrap window (`RegistryBootstrapModule`).
3. Build the basic modules (`DebuggingModule`, `FileLoggingModule`, `MainModule`,
   `PerformanceModule`, `PerformanceTuningModule`, `ExecutionModule`,
   `RootProtectionModule`, `SecurityModule`, `ProgressModule`) from that environment.
4. Build basic tools (`ObjectMapper`, a console `Scanner` when absent, the
   `TerminalProgressControllerModule` fixed root).
5. Stop immediately with an error result if any required step fails.
6. Initialize the app-activity controller (`AppActivityControllerModule`) so the
   `IS_APP_ACTIVE` watchdog can propagate the flag.
7. Create a `FileLoggingControllerModule` from the built file-logging configuration and start it.
   A disabled configuration is a successful no-op; an enabled configuration creates or recovers the
   run-folder structure before startup continues.
8. Store the file-logging controller, mark lifecycle as `BASIC_STARTED`, and emit the
   `<=== L0 CORE STARTED ===>` milestone.
9. When `MAIN_MODULE_CORE_AUTO_START=false`, bootstrap intentionally stops after this basic
   phase with a successful result (the registry window closes first).

### Phase 2 — only when `MAIN_MODULE_CORE_AUTO_START=true`

1. Build the additional modules (`VaultModule`, `NetworkModule`, `ClientsModule`).
2. Guard: `NETWORK_MODULE.SSL_ENABLED` requires a registered `LxSecretStoreInt`.
3. Load environment-provided network secrets (`DataLoadControllerModule.loadEnvSecrets`).
4. Build the default secure HTTP client, then the trust-all client only when explicitly enabled.
5. Attempt an early custom-client build when it is configured, SSL is enabled, and its already
   available secrets are sufficient (`NETWORK_MODULE_TRUST_STORE_PWD`, plus `NETWORK_MODULE_KEY_STORE_PWD` when `NETWORK_MODULE_MTLS_ENABLED=true`).
   This early attempt lets Vault use the custom client; the final client build remains authoritative.
6. Load remote Vault network secrets (`loadRemoteSecrets`).
7. Build all configured HTTP clients (`buildHttpClientsWithResult`).
8. Register the `network-request-sender` fixed root (`initNetworkClient`).
9. Assemble the perf module (`assemblePerfModuleWithResult`) — live ceilings plus the
   coordinator registered as typed modules.
10. Close the registry bootstrap window (`completeBootstrap`), mark lifecycle as `STARTED` only
    after all enabled phases succeed, emit `<=== L0 CORE LAYER LOGS ENDS HERE ===>`, and finalize
    the progress session.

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
immediately when a dependency module is missing or has the wrong type. The five fixed-root keys
(`module-registry`, `terminal`, `terminal-progress-controller`, `network-request-sender`,
`registry-manager`) cannot be overridden through the keyed or typed replace/remove paths;
`registry-manager` is a keyed-only fixed root populated by the bootstrap path (see
[module-orientation.md](module-orientation.md) §Fixed vs replaceable boundary).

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
same API instead of repeating raw `System.getenv` and parse calls. Every env knob with its real
default is indexed in [reference/configuration/README.md](../reference/configuration/README.md).

## Logging and output model

`ProcessingResult<T>` (`tools.debugging`) is the universal operational result type. Creating a
result also emits its configured log entry; `successWithoutOutput`/`errorWithoutOutput` variants
support hot paths that must not log. `LogOutputModule` (a singleton behind
`LogOutputModule.getInstance()`) is the synchronized process output boundary used by
`ProcessingResult`; it implements `LxLoggerInt` and `LxLogSinkInt` and delegates to a swappable
`LxLogSinkInt` (`ConsoleLogSinkModule` by default, `FileLogSinkModule` when file output is
attached, set via `setSink`/`setFileSink`). The full emit pipeline — `LogEvent` generation,
interceptor chain, console/file gating, named-route sinks — is diagrammed in
[core/universal-registry.md](../core/universal-registry.md) §"Logging interception pipeline":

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
The bootstrap load order and the client fallback chain are diagrammed in
[core/secrets-management.md](../core/secrets-management.md) and
[core/http-clients.md](../core/http-clients.md).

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
`placeMetaFlag`/`fetchMetaFlags` manage the meta-flag registry (`-y`, `--help`, `--opt`, `--change-args`).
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
[core/terminal/TerminalProgress.md](../core/terminal/TerminalProgress.md).

## Execution engine

`execution/` hosts the workload/task/cycle execution engine: consumer-facing contracts
(`LxWorkloadInt`, `LxTaskInt`, `LxCycleProcessorInt`, contexts, listeners, metrics, cancellation)
live in `interfaces/`; engine-internal orchestration SPI (`...Int` without the `Lx` prefix) lives
in `execution/spi/`; run models live in `execution/models/`. `ExecutionManagerModule`
(`LxExecutionManagerInt`) is the composition-root façade reached via
`ModuleManager.getExecutionManager()`; `ExecutionModule` (`modules/`) carries the
`EXECUTION_MODULE_*` configuration. See [module-orientation.md](module-orientation.md) for the
contract split. Feature deep-dives live under
[core/execution/](../core/execution/).

Runtime flow, verified against `ExecutionManagerModule.runWorkload`,
`ExecutionSchedulerModule.scheduleWorkload`, and `ExecutionWorkerPoolModule`:

```mermaid
flowchart TD
    A["runWorkload(workloadId)"] --> B["validate id + EXECUTION_MODULE_ENABLED + not shutdown + workload registered"]
    B --> C["advisory ceiling fast-path: inFlightRuns vs EXECUTION_MODULE_MAX_WORKLOADS (<=0 = unlimited)"]
    C --> D["build WorkloadRun + LifecycleControllerModule: REGISTERED to READY to RUNNING"]
    D --> E["create cancellation token + build task runs/contexts + attach listeners"]
    E --> F{"tryReserveInFlightSlot: atomic CAS admission"}
    F -- "rejected" --> G["discardUnadmittedRun: FAILED onWorkloadFinished exactly once, no slot consumed"]
    F -- "reserved" --> H["activeRuns.put + owner token + RunAggregationListener"]
    H --> I{"pre-dispatch build error / empty run?"}
    I -- "build error" --> J["reconcileUndispatchedTaskRuns: every slot marked REJECTED + FAILED synchronously"]
    I -- "empty" --> K["completeEmptyRun: synthesized terminal notification"]
    I -- "tasks" --> L["scheduler.scheduleWorkload (arms shared pendingTaskCount)"]
    L --> LS{"schedule result"}
    LS -- "error" --> LR["mark-based reconcile: REJECTED slots FAILED once; ACCEPTED/ambiguous slots untouched (foreign unmarked runs stay tracked until force-finalize)"]
    LS -- "accepted" --> M{"strategy type"}
    M -- "SEQUENTIAL_SINGLE" --> N["SEQUENTIAL TaskSchedulerInt.scheduleTasks"]
    M -- "other" --> O["ExecutionStrategyInt.executeWorkload by type"]
    N --> P["workerPool.submit per task run — atomic accept/reject: tryMarkDispatchAccepted / tryMarkDispatchRejected"]
    O --> P
    P --> Q["runSubmittedTask: acquirePermit (Semaphore sized to live ceiling, tighten-only) then task.run"]
    Q --> R["terminal task notification exactly once + listener events"]
    R --> S["RunAggregationListener aggregates outcomes"]
    S --> T["fireWorkloadFinished: activeRuns.remove + inFlightRuns decrement + latch countdown"]
    T --> U["runWorkloadSync / awaitTermination unblocks"]
```

Dispatch correctness is tracked independently of terminal events: each
`TaskRun` carries an engine-internal `TaskDispatchState`
(`NOT_SUBMITTED`/`SUBMISSION_IN_PROGRESS`/`ACCEPTED`/`REJECTED`) claimed around
every atomic `WorkerPoolInt.submit`, and each `WorkloadRun` a shared
`pendingTaskCount`; the schedule-error reconcile above trusts those marks, so
a possibly-accepted task is never finalized by a dispatch error — an
unmarked foreign scheduler that returns error leaves the run tracked until
real terminal events or explicit force-finalization.

Each run and task carries a `LifecycleControllerModule` enforcing the
`ExecutionLifecycleState` transition table (`execution/models/`); the detailed
per-run state machine is:

```mermaid
stateDiagram-v2
    [*] --> REGISTERED
    REGISTERED --> READY
    REGISTERED --> FAILED
    READY --> RUNNING
    READY --> FAILED
    RUNNING --> COMPLETED
    RUNNING --> FAILED
    RUNNING --> STOP_REQUESTED
    STOP_REQUESTED --> STOPPING
    STOP_REQUESTED --> FAILED
    STOPPING --> STOPPED
    STOPPING --> FAILED
    STOPPED --> [*]
    COMPLETED --> [*]
    FAILED --> [*]
```

Transitions are check-and-set under a per-controller lock; terminal states have
no outgoing edges (no restart contract). Only `ExecutionManagerModule` drives
transitions, including the `driveLifecycleToTerminal` walker that completes the
STOP_REQUESTED → STOPPING → STOPPED drain.

## Performance plane (memory / GC / adaptive)

`ModuleBuilderControllerModule.assemblePerfModuleWithResult` runs as the last
build step before `STARTED`. It registers five typed engines plus the
coordinator into `ModuleManager` (add-or-replace, so repeated bootstraps stay
idempotent), then calls `PerfCoordinatorModule.start()`:

```mermaid
flowchart LR
    PT["PerformanceTuningModule (PERF_* config)"] --> PC["PerformanceConstraintsModule: LxPerformanceConstraintsInt live ceilings"]
    PT --> PM["PerfMetricsRegistryModule: LxPerfMetricsInt headless metrics (PERF_WORKLOAD_METRICS_ENABLED, default ON)"]
    PT --> MM["MemoryManagerModule: LxMemoryManagementInt always-on sampler daemon"]
    PT --> GC["GcControllerModule: LxGcMonitoringInt (PERF_GC_MONITOR_ENABLED)"]
    PT --> AP["AdaptivePolicyEngineModule: LxAdaptivePolicyInt (PERF_ADAPTIVE_ENABLED, default OFF)"]
    PC --> CO["PerfCoordinatorModule: LxPerfModuleInt start/stop orchestration"]
    MM --> CO
    GC --> CO
    AP --> CO
    CO --> REG["ModuleManager typed registry"]
```

The memory engine feeds live ceilings back to the execution worker pool's
permit gate (tighten-only: held permits are never revoked mid-run); the GC and
adaptive engines read sibling engines live through `ModuleManager` lookups.
See [core/performance/](../core/performance/) for the feature deep-dive.

## Shutdown and lifecycle

`ShutdownControllerModule` (`lifecycle/`, `LxStoppableInt`) isolates process termination behind the
`ShutdownHandler` interface. `$ terminate` uses this boundary rather than directly calling
`System.exit`, allowing embedded hosts to replace shutdown behavior via
`ShutdownControllerModule.setShutdownHandler(...)`. The once-only step order is
diagrammed in [core/bootstrap-and-lifecycle.md](../core/bootstrap-and-lifecycle.md).

`CoreLifecycleStatus` exposes the current lifecycle state through
`ModuleManager.getCoreLifecycleStatus()`; the transition rules are documented on
the same page. `$ main-stats` and `$ rtm-stats` include it.

## Versions

Application version is supplied in code through `CoreBootstrapModule`, `CoreStarterModule`, or
`ModuleManager.setAppVersion`. Core version is Maven-filtered into `core-version.properties` and
read by `CoreVersion` (`core/`) at runtime.

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
