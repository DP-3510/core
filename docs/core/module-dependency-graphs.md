# Module dependency graphs

**Source:** `io.github.dp3510.core.core` — `CoreBootstrapModule`, `CoreStarterModule`, `ModuleBuilderControllerModule`, `ModuleManager`, `ModuleManagerModule`, `RegistryBootstrapModule`; `io.github.dp3510.core.builders.variables.modules`, `io.github.dp3510.core.builders.clients`, `io.github.dp3510.core.modules`, `io.github.dp3510.core.modules.perf`, `io.github.dp3510.core.execution`, `io.github.dp3510.core.loaders`, `io.github.dp3510.core.secrets`, `io.github.dp3510.core.terminal`, `io.github.dp3510.core.tools.network`, `io.github.dp3510.core.tools.adapters`
**API surface:** `LxModuleRegistryInt`, `LxModuleBuilderControllerInt`, `LxBuildableInt`, `LxModuleFactoryInt`, `LxRegistryManagerInt`, `LxVariablesInt`, `LxSecretStoreInt`, `LxNetworkClientInt`, `LxProgressControllerInt` (`io.github.dp3510.core.interfaces`) — wiring map for integrators and contributors; per-contract pages under [api/](../api/)
**Audience:** contributors, integrators

File references below are relative to `core/src/main/java/io/github/dp3510/core/`.
Every edge in the diagrams was verified against source; the
[edge verification table](#edge-verification) carries the `file:line` anchors.

## Purpose

This page maps **which module depends on which** — the composition and wiring
edges of the core framework, not Java package imports. Five edge kinds appear:

| Edge kind | Meaning | Mechanism |
|-----------|---------|-----------|
| Composition | A module is constructed with another as a ctor argument or owned field | `new XModule(dep)` |
| Registry store | A module POJO/instance is placed into or fetched from the `ModuleManagerModule` typed/keyed store | `storeModule`, `addModule`, `placeBuiltModule` |
| Fixed root | A reserved typed+keyed pair written only through `storeFixedRootModule` | `ModuleManagerModule.FIXED_ROOT_PAIRS` (`core/ModuleManagerModule.java:67-72`) |
| Lazy init | A facade getter installs the module on first use | `ModuleManager.init*()` (`core/ModuleManager.java:447-939`) |
| Runtime lookup | A running module resolves a sibling live through `ModuleManager.getModule(...)` on each use — the T-0002 pattern that keeps `replaceModule` swaps visible | `ModuleManager.getModule` call sites inside method bodies |

The storage contract behind registry/fixed-root edges (guards, seed batch,
`RegistryModule` stores, bootstrap UNLOCK/LOCK phases) is owned by
[module-registry.md](module-registry.md) and
[universal-registry.md](universal-registry.md) — this page references those
stores but does not re-document them. Multi-impl SPIs
(`ExecutionStrategyInt`, `TaskSchedulerInt`, `LxDataStrategyInt`) are
ctor-injected **lists**, not registry slots — see
[api/spi/execution-spi.md](../api/spi/execution-spi.md).

## Diagrams

### Bootstrap wiring — `CoreStarterModule.processing()` order

`CoreBootstrapModule.builder().start()` (`core/CoreBootstrapModule.java:27-49`)
delegates to `CoreStarterModule.processing(variables)`
(`core/CoreStarterModule.java:73-290`). Each arrow is one ordered bootstrap
step; a failed step sets `CoreLifecycleStatus` to `FAILED` and aborts.

```mermaid
flowchart TB
    CB["CoreBootstrapModule.start()<br/>core/CoreBootstrapModule.java:27-49"]
    CS["CoreStarterModule.processing()<br/>core/CoreStarterModule.java:73-290"]

    subgraph phase1["1 — tools + registry window"]
        TPI["initTerminalProgressController() -> TerminalProgressControllerModule<br/>fixed root [terminal-progress-controller]<br/>ModuleManager.java:551-566"]
        BP["CoreBootstrapProgressModule<br/>core/CoreStarterModule.java:86-87"]
        RBB["RegistryBootstrapModule.processing()<br/>core/RegistryBootstrapModule.java:56-97"]
        RMM["RegistryManagerModule + core-root<br/>keyed fixed root [registry-manager]<br/>RegistryBootstrapModule.java:62-75"]
        STORES["core-module-registry + core-builder-registry<br/>+ core-module-factory-registry -> manager<br/>RegistryBootstrapModule.java:167-199"]
    end

    subgraph phase2["2 — config modules + tools"]
        MBC["ModuleBuilderControllerModule<br/>builders/ModuleBuilderControllerModule.java:35"]
        BR["BuilderRegistry + ModuleFactoryRegistry<br/>core/BuilderRegistry.java:27, core/ModuleFactoryRegistry.java:27"]
        B6["basic modules x10<br/>debugging / file-logging / main /<br/>performance / performance-tuning / execution /<br/>root-protection / security / progress /<br/>terminal-configurations<br/>ModuleBuilderControllerModule.java:56-66,344-361"]
        BT["buildBasicToolsWithResult()<br/>ObjectMapper + Scanner<br/>ModuleBuilderControllerModule.java:232-246"]
        AA["initAppActivity() -> AppActivityControllerModule<br/>ModuleManager.java:616-633"]
        FLC["FileLoggingControllerModule(FileLoggingModule)<br/>core/CoreStarterModule.java:130-138"]
    end

    subgraph phase3["3 — additional modules + secrets + clients (CORE_AUTO_START gate :154-164)"]
        ADD["additional modules x3<br/>vault / network / clients<br/>ModuleBuilderControllerModule.java:61-65,334-336"]
        DLC["DataLoadControllerModule.loadVarSecrets()<br/>core/CoreStarterModule.java:189-197"]
        ESEC["NetworkSecretsVarLoaderModule<br/>loaders/variables/secrets/NetworkSecretsVarLoaderModule.java"]
        HTTP1["buildDefaultHttpClient + buildTrustEveryOneHttpClient<br/>conditional early buildCustomHttpClient<br/>core/CoreStarterModule.java:199-232"]
        DLC2["DataLoadControllerModule.loadRemoteSecrets()<br/>core/CoreStarterModule.java:234-241"]
        RSEC["sequential remote-secret loads:<br/>VaultSecretsVarLoaderModule, then NetworkSecretsLoaderModule<br/>loaders/DataLoadControllerModule.java:55-70"]
        HTTP2["buildHttpClientsWithResult()<br/>core/CoreStarterModule.java:243-250"]
        NC["initNetworkClient() -> NetworkRequestSenderModule<br/>fixed root [network-request-sender]<br/>ModuleManager.java:447-463"]
    end

    subgraph phase4["4 — perf assembly + close"]
        PERF["assemblePerfModuleWithResult()<br/>ModuleBuilderControllerModule.java:133-193"]
        DONE["RegistryBootstrapModule.completeBootstrap()<br/>root LOCK + phase COMPLETED<br/>RegistryBootstrapModule.java:113-132"]
    end

    CB --> CS
    CS --> TPI
    CS --> BP
    CS --> RBB
    RBB --> RMM
    RBB --> STORES
    CS --> MBC
    MBC --> BR
    MBC --> B6
    MBC --> BT
    CS --> AA
    CS --> FLC
    CS --> ADD
    CS --> DLC --> ESEC
    CS --> HTTP1
    CS --> DLC2 --> RSEC
    CS --> HTTP2
    CS --> NC
    CS --> PERF
    CS --> DONE
```

When `MAIN_MODULE.CORE_AUTO_START` is `false` (default), phase 3–4 are
skipped: `completeBootstrap()` runs early and bootstrap returns after
`BASIC_STARTED` (`core/CoreStarterModule.java:157-164`).

### `ModuleManager` facade — lazy-init dependency order

Every `getX()` getter first tries the typed store, then calls its `initX()`
which constructs the concrete module **outside** the `ModuleManager.class`
monitor (T-0002: constructors emit `ProcessingResult` logs) and stores it under
both the contract type and the concrete class. `initExecutionManager` is the
only multi-step init — its dependency order is pool → scheduler → cycle
controller → resolver → metrics → cancellation token → manager
(`core/ModuleManager.java:861-902`).

```mermaid
flowchart LR
    subgraph getters["ModuleManager getters (get-or-init)"]
        GNC["getNetworkClient()"]
        GPC["getTerminalProgressController()"]
        GAA["getAppActivity()"]
        GPM["getPerformanceMonitor()"]
        GEM["getExecutionManager()"]
        GEX["getExecutionScheduler/<br/>CycleController/Resolver/Metrics/<br/>CancellationToken()"]
        GT["Terminal.initTerminal(daemonThread)"]
    end

    subgraph fixed["fixed-root installs (storeFixedRootModule)"]
        NRS["NetworkRequestSenderModule<br/>[network-request-sender + LxNetworkClientInt]"]
        TPC["TerminalProgressControllerModule<br/>[terminal-progress-controller + LxProgressControllerInt]"]
        TM["TerminalModule<br/>[terminal + TerminalModule]"]
    end

    subgraph lazy["typed lazy installs"]
        AAC["AppActivityControllerModule<br/>+ start() watchdog"]
        PFM["PerformanceMonitorModule"]
        EWP["ExecutionWorkerPoolModule<br/>reads ExecutionModule + LxPerformanceConstraintsInt"]
        ESS["ExecutionSchedulerModule<br/>+ BatchDistribution/Partitioning strategies<br/>+ Sequential/Parallel schedulers"]
        ECC["CycleControllerModule<br/>+ 4 LxDataStrategyInt modules"]
        EPR["ExecutionProfileResolverModule"]
        EMM["ExecutionMetricsRegistryModule<br/>reads ExecutionModule flags"]
        ECT["ExecutionCancellationTokenModule<br/>stored under contract + concrete type"]
        EXM["ExecutionManagerModule<br/>ctor(workerPool, scheduler, cycleController, resolver)"]
    end

    GNC --> NRS
    GPC --> TPC
    GT --> TM
    GAA --> AAC
    GPM --> PFM
    GEM --> EXM
    GEX --> EWP
    GEX --> ESS
    GEX --> ECC
    GEX --> EPR
    GEX --> EMM
    GEX --> ECT
    EWP --> ESS
    EMM --> EXM
    ECT --> EXM
```

`getExecutionManager()` triggers the whole chain in order
(`core/ModuleManager.java:867-872`); the individual `getExecution*()` getters
only guarantee their own slot. `initTerminal()` is invoked by
`CoreBootstrapModule.start()` only when `startTerminal(true)`
(`core/CoreBootstrapModule.java:35-42`).

### Execution engine composition

`ExecutionManagerModule` is the composition root of the execution SPI set.
Constructor edges are fixed at init; everything else is a live
`ModuleManager.getModule(...)` lookup so `replaceModule` swaps and late perf
assembly stay visible.

```mermaid
flowchart TB
    subgraph ctor["ctor-injected at ModuleManager.initExecutionManager (ModuleManager.java:884-889)"]
        WP["WorkerPoolInt<br/>ExecutionWorkerPoolModule"]
        ES["ExecutionSchedulerInt<br/>ExecutionSchedulerModule"]
        CC["CycleControllerInt<br/>CycleControllerModule"]
        CR["ConfigurationResolverInt<br/>ExecutionProfileResolverModule"]
    end

    MGR["ExecutionManagerModule<br/>execution/ExecutionManagerModule.java:118-133"]

    subgraph spiLists["multi-impl SPI lists — ctor args, NOT registry slots"]
        STRAT["ExecutionStrategyInt x2<br/>BatchDistributionStrategyModule + PartitioningStrategyModule<br/>(each holds WorkerPoolInt)<br/>ModuleManager.java:792-794"]
        SCHED["TaskSchedulerInt x2<br/>SequentialTaskSchedulerModule + ParallelTaskSchedulerModule<br/>ModuleManager.java:796-798"]
        DSTRAT["LxDataStrategyInt x4<br/>SharedReadOnly / SharedMutable /<br/>CopyPerTask / ReloadPerTask<br/>ModuleManager.java:821-825"]
    end

    subgraph runtime["runtime ModuleManager lookups (per use, not ctor)"]
        CFG["ExecutionModule<br/>config POJO (:1368)"]
        PERF["LxPerformanceConstraintsInt (:398)"]
        MET["LxExecutionMetricsInt (:1397)"]
        TOK["ExecutionCancellationTokenModule (:1380-1384)"]
        APP["LxAppActivityInt (:1523)"]
        PRG["LxProgressControllerInt (:1461,:1493)"]
    end

    subgraph perRun["per-run objects (not ModuleManager modules)"]
        LC["LifecycleControllerModule(runId / taskRunId)<br/>execution/ExecutionManagerModule.java:341,424"]
        ADP["ExecutionTaskProcessorAdapter<br/>execution/ExecutionManagerModule.java:445"]
        TLS["ExecutionTaskLogSupport -> PerfMetricsFacade<br/>execution/ExecutionTaskLogSupport.java:49"]
    end

    subgraph stores["consumer-owned stores (see universal-registry.md)"]
        WR["core-execution-workload-registry<br/>RegistryModule :128, lazy register :1359"]
        AR["activeRuns ConcurrentHashMap<br/>deliberately NOT a registry (:105-112)"]
    end

    WP --> MGR
    ES --> MGR
    CC --> MGR
    CR --> MGR
    STRAT --> ES
    SCHED --> ES
    DSTRAT --> CC
    MGR --> runtime
    MGR --> perRun
    MGR --> stores
    CR -.->|"ExecutionStrategySelector.selectStrategy<br/>execution/ExecutionProfileResolverModule.java:421"| STRAT
```

`initExecutionManager` fails with an `ERROR` result when any of the four ctor
dependencies is absent after the init chain (`core/ModuleManager.java:879-882`).
`ExecutionWorkerPoolModule` resolves `ExecutionModule` and
`LxPerformanceConstraintsInt` in its constructor for pool ceiling/queue sizing
(`execution/ExecutionWorkerPoolModule.java:69-90,557`).

### Performance module assembly and engine wiring

`assemblePerfModuleWithResult()` runs late in bootstrap — after every config
module exists — and registers five typed modules, then starts the coordinator
(`builders/ModuleBuilderControllerModule.java:133-193`). Every engine receives
`PerformanceTuningModule` (live `ModuleManager` reads) and resolves sibling
engines through the registry at run time.

```mermaid
flowchart TB
    subgraph assemble["ModuleBuilderControllerModule.assemblePerfModuleWithResult (:133-193)"]
        PC["PerformanceConstraintsModule(tuning)<br/>-> LxPerformanceConstraintsInt"]
        PM["PerfMetricsRegistryModule(tuning)<br/>-> LxPerfMetricsInt"]
        MM["MemoryManagerModule(tuning)<br/>-> LxMemoryManagementInt"]
        GC["GcControllerModule(tuning)<br/>-> LxGcMonitoringInt"]
        AP["AdaptivePolicyEngineModule(tuning)<br/>-> LxAdaptivePolicyInt"]
        CO["PerfCoordinatorModule(constraints)<br/>-> LxPerfModuleInt + start()"]
    end

    subgraph engines["engines — resolved LIVE by coordinator fetchEngine (:74-98,168-181)"]
        E1["LxPerfMetricsInt<br/>gate: PERF_WORKLOAD_METRICS_ENABLED"]
        E2["LxMemoryManagementInt<br/>always-on (no enable flag)"]
        E3["LxGcMonitoringInt<br/>gate: PERF_GC_MONITOR_ENABLED"]
        E4["LxAdaptivePolicyInt<br/>gate: PERF_ADAPTIVE_ENABLED"]
    end

    subgraph internals["internal composition inside engines"]
        MC["MemoryManagerModule -> MemoryCaptureModule -><br/>ThreadAllocationProbeModule<br/>+ ALLOCATION_PROBE ThreadAllocationProbeModule<br/>modules/perf/MemoryManagerModule.java:96-99"]
        GM["GcControllerModule -> GcMonitorModule<br/>modules/perf/GcControllerModule.java:83"]
        PS["PerfMetricsRegistryModule -> PerfMetricsPersistenceModule(tuning)<br/>modules/perf/PerfMetricsRegistryModule.java:140"]
    end

    subgraph siblings["sibling lookups (replaceModule-safe)"]
        S1["MemoryManagerModule -> LxGcMonitoringInt (:305)"]
        S2["GcControllerModule -> LxMemoryManagementInt (:416)"]
        S3["PerfMetricsRegistryModule -> memory/gc/adaptive (:765,:805,:825)"]
        S4["AdaptivePolicyEngineModule -> constraints/memory/gc (:230,:269,:297)"]
        S5["PerfMetricsFacade -> all four engines<br/>used by ExecutionTaskLogSupport (:49) and PerfStatsCommand"]
        S6["PerformanceConstraintsModule -> getPerformanceTuningModule (:74)<br/>live ceilings for EXE-05/EXE-07"]
        S7["PerformanceMonitorModule -> LxPerfMetricsInt + PerformanceModule<br/>+ FileLoggingControllerModule + DebuggingModule<br/>tools/performance/PerformanceMonitorModule.java:202-284"]
    end

    PC --> CO
    PM --> E1
    MM --> E2
    GC --> E3
    AP --> E4
    E1 --> internals
    E2 --> internals
    E3 --> internals
    E4 --> internals
    CO --> engines
    engines --> siblings
```

`PerfCoordinatorModule.start()` starts engines in index order
(metrics → memory → GC → adaptive) skipping disabled/absent ones;
`stop()` unwinds `STARTED_ENGINES` in reverse
(`modules/perf/PerfCoordinatorModule.java:105-165`). Re-running
`assemblePerfModuleWithResult` upserts by type and stops a previous
`LxPerfModuleInt` first (`ModuleBuilderControllerModule.java:178-186`).

### Secrets loading and network egress

The secret pipeline runs between `buildAdditionalModules` and
`initNetworkClient`. `SecretManagerModule` is **seeded** as `LxSecretStoreInt`
(`core/ModuleManagerModule.java:592`) and owns the `core-secret-registry`
consumer store (`secrets/SecretManagerModule.java:36,324`).

```mermaid
flowchart TB
    subgraph starter["CoreStarterModule (core/CoreStarterModule.java)"]
        SSLG["SSL guard: NETWORK_MODULE_SSL_ENABLED requires LxSecretStoreInt (:178-187)"]
        VAR["loadVarSecrets() (:189-197)"]
        REM["loadRemoteSecrets() (:234-241)"]
        CLI["buildDefault/TrustEveryOne/(conditional Custom)HttpClient (:199-232)"]
        FIN["buildHttpClientsWithResult() (:243-250)"]
        NCI["initNetworkClient() -> fixed-root sender (:252)"]
    end

    subgraph loaders["loaders/ — LxExecutableInt one-shots"]
        NEL["NetworkSecretsVarLoaderModule<br/>reads LxSecretStoreInt + NetworkModule (:31-32)<br/>+ VaultModule (:74)"]
        VEL["VaultSecretsVarLoaderModule<br/>reads LxSecretStoreInt (:30)<br/>gates on VaultModule.VAULT_MODULE_USE + NetworkModule.NETWORK_MODULE_SSL_ENABLED (:50-53)"]
        NRL["NetworkSecretsLoaderModule<br/>loaders/remote/secrets/NetworkSecretsLoaderModule.java"]
    end

    subgraph egress["egress path"]
        VSA["VaultServerAdapterModule.fetchSecretEntries(client, secretManager, keys)<br/>implements LxRemoteSecretsEntriesInt + legacy LxRemoteSecretsSourceInt<br/>reads VaultModule + ObjectMapper"]
        SND1["new NetworkRequestSenderModule(client)<br/>tools/adapters/VaultServerAdapterModule.java<br/>per-client sender, NOT the fixed root"]
        SND2["fixed-root NetworkRequestSenderModule (no-arg)<br/>resolveClient -> getPreferredHttpClient()<br/>tools/network/NetworkRequestSenderModule.java:115-122"]
        PREF["getPreferredHttpClient(): CUSTOM -> DEFAULT -> TRUST_EVERY_ONE<br/>core/ModuleManager.java:426-436"]
        HCM["HttpClientModules holder slots<br/>core/ModuleManagerModule.java:605-618"]
        HCB["Default/Custom/TrustEveryOneHttpClientBuilder<br/>builders/clients/*.java"]
    end

    subgraph stores2["config + store modules"]
        NTM["NetworkModule (SSL/mTLS knobs)"]
        VTM["VaultModule (VAULT_MODULE_USE, paths)"]
        CLM["ClientsModule (BUILD_* + fallback flags)"]
        SCM["SecretManagerModule = LxSecretStoreInt<br/>char[] secret store"]
    end

    SSLG --> VAR
    VAR --> NEL
    REM --> VEL
    REM --> NRL
    CLI --> HCM
    HCB --> HCM
    FIN --> HCM
    NCI --> SND2
    SND2 --> PREF
    PREF --> HCM
    NRL --> VSA
    VSA --> SND1
    VSA --> stores2
    NEL --> stores2
    VEL --> stores2
    NRL --> CLM
```

`NetworkSecretsLoaderModule` tries the enabled `HttpClient`s in
CUSTOM → DEFAULT → TRUST_EVERY_ONE order honoring
`*_HTTP_CLIENT_FALLBACK_ENABLED` flags
(`loaders/remote/secrets/NetworkSecretsLoaderModule.java:22-55`); the insecure
fallback logs at `SECURITY` level when used. The no-arg fixed-root sender
re-resolves the preferred client per send, so it survives client rebuilds
(`tools/network/NetworkRequestSenderModule.java:69-76`).

### Terminal, command-triggered rebuilds, and the consumer boundary

`TerminalModule` is a fixed root installed only via
`ModuleManager.initTerminal()` — normally from
`CoreBootstrapModule.start()` with `startTerminal(true)`. Built-in commands are
registered by `CommandSetterModule` into the module's own
`core-terminal-command-registry` store; several commands re-enter the same
builder/loader wiring the bootstrap uses.

```mermaid
flowchart TB
    subgraph bootT["terminal install (fixed root pair)"]
        CBT["CoreBootstrapModule.start()<br/>startTerminal -> initTerminal -> terminal.start()<br/>core/CoreBootstrapModule.java:35-42"]
        TM["TerminalModule<br/>terminal/TerminalModule.java"]
    end

    subgraph tmInternals["TerminalModule internals"]
        TCC["TerminalCommandControllerModule<br/>ctor arg (:132,141)"]
        ENG["command-line engine (ctor fields :157-204):<br/>TerminalCommandLineParserModule +<br/>TerminalApprovalControllerModule +<br/>TerminalChainExecutorModule;<br/>meta flags -y/--help/--opt/--change-args<br/>registered via placeMetaFlag (:203-206)"]
        CSS["CommandSetterModule.setBuildInCommands(this)<br/>-> COMMAND_REGISTRY store"]
        CC["ConsoleControllerModule — lazy on start (:506-510)"]
        TIS["TerminalInputStreamModule / InterruptibleInputStreamModule (:519-549)<br/>+ TerminalCompletionProviderModule (:527-528)"]
        SCR["scanner.nextLine() input loop -> parser -><br/>approval -> chain executor (:679-851)"]
    end

    subgraph commands["commands that re-enter wiring"]
        BCM["$ rb-modules -> BuildModulesCommand<br/>new ModuleBuilderControllerModule -> buildBasicModulesWithResult<br/>+ buildAdditionalModulesWithResult + FileLoggingControllerModule restart"]
        RTC["$ rb-tools -> RebuildToolsCommand<br/>buildBasicToolsWithResult + buildHttpClientsWithResult"]
        LNC["$ ld-ntw-sec -> LoadNetworkSecretsCommand<br/>new DataLoadControllerModule -> loadVarSecrets+loadRemoteSecrets"]
        TRM["$ terminate -> TerminateCommand<br/>ShutdownControllerModule.shutdown(0)<br/>lifecycle/ShutdownControllerModule.java"]
        PST["$ perf-stats -> PerfStatsCommand<br/>initPerformanceMonitor() -> PerformanceMonitorModule<br/>terminal/available_commands/status/PerfStatsCommand.java:45-46"]
        TST["$ term-stats -> TerminalStatsCommand<br/>prints all effective TERMINAL_* values"]
    end

    subgraph boundary["NOT wired by core bootstrap — consumer/upper-layer instantiated"]
        PC["ProcessingControllerModule(LxProcessingInt)<br/>processing/ProcessingControllerModule.java:15-20<br/>constructed by the consumer with its processing loop"]
        SSL["SslSetterModule implements WebServerFactoryCustomizer<br/>setters/SslSetterModule.java:16<br/>Spring Boot SPI — instantiated by infra-plane config, never by core"]
        L2["L1AppStarter / L2AppStarter (other repos)<br/>call CoreBootstrapModule.start() then register<br/>their own modules via addAdditionalModule/storeModule"]
    end

    CBT --> TM
    TM --> tmInternals
    TM --> commands
    PST -.->|"lazy init"| boundary
    L2 -.->|"consumes"| CBT
```

`ShutdownControllerModule` is reachable only through the `$ terminate`
command or a direct static `shutdown(status)` call — it is a static
once-per-JVM sequence, not a `ModuleManager` module (see
[bootstrap-and-lifecycle.md](bootstrap-and-lifecycle.md)).

## Edge verification

Representative anchors for every edge kind above (paths relative to
`core/src/main/java/io/github/dp3510/core/`):

| Edge | Kind | Anchor |
|------|------|--------|
| starter → progress controller | lazy init / fixed root | `core/ModuleManager.java:551-566`, called at `core/CoreStarterModule.java:85` |
| starter → registry manager + root | composition / fixed root | `core/RegistryBootstrapModule.java:56-97` (`createWithRootRegistry` :62, keyed store :70) |
| starter → module builder controller | composition | `core/CoreStarterModule.java:104-109,166,199-257` |
| builder controller → 13 config builders | registry store | `builders/ModuleBuilderControllerModule.java:344-361` (`createModuleBuildEntries`), `:319` (registration), `:420-427` (`builder.build()` → `placeBuiltModule` → `storeModule` :461) |
| builder controller → HTTP client builders | registry store | `builders/ModuleBuilderControllerModule.java:464-474,535-571` |
| builder controller → perf assembly | composition | `builders/ModuleBuilderControllerModule.java:133-193` |
| starter → app activity | lazy init | `core/ModuleManager.java:616-633`, called at `core/CoreStarterModule.java:120` |
| starter → file logging controller | composition | `core/CoreStarterModule.java:130-138`; internals `tools/debugging/FileLoggingControllerModule.java:46,137-152` |
| starter → data load controller → secret loaders | composition | `core/CoreStarterModule.java:189-197,234-241`; `loaders/DataLoadControllerModule.java:40-70` |
| var/remote loaders → secret store + config modules | runtime lookup | `loaders/variables/secrets/NetworkSecretsVarLoaderModule.java:31-32,74`; `loaders/variables/secrets/VaultSecretsVarLoaderModule.java:30,50-53`; `loaders/remote/secrets/NetworkSecretsLoaderModule.java:22-28,121-147` |
| remote loader → vault adapter (entries contract) → per-client sender | composition | `loaders/remote/secrets/NetworkSecretsLoaderModule.java` (`new VaultServerAdapterModule`, `fetchSecretEntries`), `tools/adapters/VaultServerAdapterModule.java` |
| vault adapter → vault config + object mapper + secret store | runtime lookup | `tools/adapters/VaultServerAdapterModule.java` (`validateFetchContext`, `fetchResponseBytes`) |
| facade → network sender | lazy init / fixed root | `core/ModuleManager.java:447-463` |
| facade → terminal progress controller | lazy init / fixed root | `core/ModuleManager.java:551-566` |
| facade → terminal | lazy init / fixed root | `core/ModuleManager.java:922-939`, gated by `core/CoreBootstrapModule.java:35-42` |
| facade → performance monitor | lazy init | `core/ModuleManager.java:581-595`, triggered by `PerfStatsCommand.java:45` |
| facade → app activity | lazy init | `core/ModuleManager.java:616-633` |
| facade → execution metrics | lazy init + config read | `core/ModuleManager.java:645-673` (reads `ExecutionModule` :656-660) |
| facade → cancellation token | lazy init | `core/ModuleManager.java:687-705` |
| facade → worker pool | lazy init + config read | `core/ModuleManager.java:758-777`; `execution/ExecutionWorkerPoolModule.java:69-90,557` |
| facade → scheduler (+2 strategies, +2 schedulers) | lazy init / composition | `core/ModuleManager.java:779-813` |
| facade → cycle controller (+4 data strategies) | lazy init / composition | `core/ModuleManager.java:815-840` |
| facade → profile resolver | lazy init | `core/ModuleManager.java:842-859` |
| facade → execution manager | lazy init / composition | `core/ModuleManager.java:861-902` |
| manager → lifecycle controllers + task adapter | composition (per run) | `execution/ExecutionManagerModule.java:341,424,445` |
| manager/engines → sibling modules | runtime lookup | `execution/ExecutionManagerModule.java:398,1368,1380-1397,1461-1523`; `execution/CycleControllerModule.java:647,869-907`; `modules/perf/*` anchors in diagram 4 |
| perf assembly → 5 typed modules + coordinator | composition / registry store | `builders/ModuleBuilderControllerModule.java:135-188` |
| coordinator → engines | runtime lookup | `modules/perf/PerfCoordinatorModule.java:74-98,168-200` |
| engines → internal sub-modules | composition | `modules/perf/MemoryManagerModule.java:96-99`; `modules/perf/GcControllerModule.java:83`; `modules/perf/PerfMetricsRegistryModule.java:140`; `modules/perf/MemoryCaptureModule.java:51` |
| terminal → command controller / engine / setter / console / streams | composition + lazy | `terminal/TerminalModule.java:132-204` (ctor wiring), `:506-549` (lazy console/streams), `:527-528` (completion provider) |
| terminal commands → builder/loader/shutdown wiring | composition | `terminal/available_commands/modules_secrets_management/{BuildModulesCommand,RebuildToolsCommand,LoadNetworkSecretsCommand}.java`; `terminal/available_commands/main/TerminateCommand.java:10-11`; `terminal/available_commands/status/PerfStatsCommand.java:45-46` |
| consumer stores → registry-of-registries | runtime lookup (lazy) | `core/ModuleManager.java:111-132`; call sites `secrets/SecretManagerModule.java:324`, `terminal/TerminalModule.java:278-376` (command registry), `execution/ExecutionManagerModule.java:1359` |

## Configuration

N/A — no configuration surface. This page documents wiring, which is
hardcoded in the constructors and bootstrap sequence above; every tunable the
wired modules read is documented per module
([variables-and-module-builders.md](variables-and-module-builders.md),
[reference/configuration/](../reference/configuration/)).

## Usage

Consumers do not wire modules by hand — they either run
`CoreBootstrapModule.builder()...start()` or fetch already-registered modules:

```java
import io.github.dp3510.core.core.CoreBootstrapModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.execution.LxExecutionManagerInt;

CoreBootstrapModule.builder().appVersion("1.4.0").startTerminal(true).build().start();

// typed fetch — lazily initializes the whole execution chain on first use
LxExecutionManagerInt manager = ModuleManager.getExecutionManager();
```

## Behavior notes

- **Idempotent inits.** Every `initX()` checks the typed slot under
  `synchronized (ModuleManager.class)` and constructs outside the monitor, so
  concurrent first-uses cannot double-install; a lost race discards an inert
  instance (worker-pool threads spawn lazily on first submit).
- **`replaceModule` visibility.** Runtime lookups (not ctor capture) are why
  perf engines and the execution manager see swapped siblings — e.g.
  `PerfCoordinatorModule` resolves engines per `fetchEngine` call.
- **Fixed roots cannot be re-registered** through the public API; see
  [module-registry.md](module-registry.md) for the guard matrix.
- **`buildLxModules()`/`buildLxTools()`** on `ModuleBuilderControllerModule`
  are the `LxModuleBuilderControllerInt` contract entry points that compose
  the same registration+build steps (`buildBasicModulesWithResult` +
  `buildAdditionalModulesWithResult`, `buildBasicToolsWithResult` +
  `buildHttpClientsWithResult`) for upper-layer callers; the terminal
  commands `$ rb-modules` / `$ rb-tools` re-run those same sub-steps
  directly (`BuildModulesCommand.java:24-25`,
  `RebuildToolsCommand.java:16-17`).

## Related

- [module-registry.md](module-registry.md) — typed/keyed stores, fixed-root
  pairs, seed batch, builder/factory registries
- [universal-registry.md](universal-registry.md) — `RegistryModule` stores,
  bootstrap UNLOCK/LOCK phases, log pipeline (already-diagrammed; not repeated here)
- [bootstrap-and-lifecycle.md](bootstrap-and-lifecycle.md) — boot sequence and
  lifecycle states in prose
- [secrets-management.md](secrets-management.md),
  [http-clients.md](http-clients.md),
  [variables-and-module-builders.md](variables-and-module-builders.md),
  [network-request-sender.md](network-request-sender.md)
- [api/spi/execution-spi.md](../api/spi/execution-spi.md) — multi-impl SPI
  contracts behind the ctor-injected lists
- [architecture/module-orientation.md](../architecture/module-orientation.md)
  — role-interface catalog (frozen snapshot)

---

**Last verified:** 2.0.0 — 2026-12-30
