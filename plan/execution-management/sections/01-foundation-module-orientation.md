# Section 01 — Module-orientation refactor (foundation)

Scope: convert EVERY class in `io.github.dp3510.core` into a module behind a role-based
interface (`Lx...Int` in `interfaces/`), move root/composition classes into a new
`core` directory, give builders interfaces + registers, evolve `ModuleManager` into a
module registry, and keep terminal / progress bars / universal network adapter as a
FIXED non-replaceable root. No backward compatibility (confirmed req. 24).

This section defines the contract catalog and decomposition. It MUST be sequenced
AFTER the mechanical rename in `02-rename-versioning.md` (see §Sequencing) so
interface extraction works on final class names. ALL FND steps are gated on
**REN-08** (full rename-phase completion) — no FND step may start while REN-03/04/06
edits are in flight, because every FND step touches files those steps rename.

## 1. Design decisions (proposed, need approval at gate)

### 1.1 Role-based interface catalog

Interfaces are ROLE contracts, not API mirrors. A class composes the roles it needs.
Proposed initial catalog (names follow existing `Lx...Int` convention):

| Interface | Role | Typical implementors |
|---|---|---|
| `LxExecutableInt` | `ProcessingResult<Boolean> execute()` — one-shot work unit | loaders, audit visitors, command adapters |
| `LxProcessingInt` | `void processing()` — legacy entry shape | starters |
| `LxInitializableInt` | `ProcessingResult<Boolean> initialize()` | modules needing explicit init |
| `LxStartableInt` | `ProcessingResult<Boolean> start()` | FileLoggingControllerModule, TerminalModule |
| `LxStoppableInt` | `ProcessingResult<Boolean> stop()` | FileLoggingControllerModule, PerformanceMonitorModule, TerminalModule |
| `LxBuildableInt<T>` | `ProcessingResult<T> build(...)` — generic builder contract | all `XModuleBuilder`s, HTTP client builders |
| `LxConfigurableInt` | marker/role for module-owned configuration access | config POJOs (`XModule` classes) |
| `LxCommandInt` (redesigned) | extends `LxExecutableInt`; `void processing()` kept for terminal dispatch | all `*Command` classes |
| `LxNonInteractiveCommandInt`, `LxInterruptibleCommandInt` | keep, re-based on `LxExecutableInt` | command classes |
| `LxProgressSessionInt` | progress-bar session role | `TerminalProgressModule` |
| `LxProgressControllerInt` | progress session factory/registry role | `TerminalProgressControllerModule` |
| `LxLoggerInt` / `LxLogSinkInt` | logging output roles | `LogOutputModule`, `FileLogSinkModule`, `ConsoleLogSinkModule` |
| `LxMetricsRowProviderInt` (name TBD) | live metrics footer row role | `PerformanceMonitorModule` |
| `LxNetworkClientInt` | universal request-sender role | `NetworkRequestSenderModule` (see 03) |
| `LxSecretStoreInt` | secret storage role | `SecretManagerModule` |
| `LxEnvironmentInt` | env overlay/parsing role | `EnvironmentModule` |
| `LxModuleRegistryInt` | typed+keyed module registry role | `ModuleManagerModule` |
| `LxTerminalInt` | terminal role | `TerminalModule` |
| `LxCommandControllerInt` | command dispatch/input role | `TerminalCommandControllerModule` |

Existing interfaces (`LxAppStarterInt`, `LxDataLoadControllerInt`,
`LxModuleBuilderControllerInt`, `LxTerminalProgress*Int`, `LxPerformanceMonitorInt`,
`LxTerminalLeaseOwnerInt`, renderer Ints, `Processing`) are redesigned freely onto the
role catalog — e.g. `LxAppStarterInt extends LxExecutableInt`,
`LxPerformanceMonitorInt` becomes `LxStartableInt + LxStoppableInt + metrics role`.
Exact final signatures are decided per-package in the steps below; the catalog above
is the contract vocabulary, not a frozen API.

### 1.2 Naming & placement

- Interfaces: `io.github.dp3510.core.interfaces.Lx...Int` (existing package kept).
- Concrete implementations: `...Module` suffix, placed in the SAME package as today
  (e.g. `tools/debugging/FileLoggingController.java` →
  `tools/debugging/FileLoggingControllerModule.java`; `Terminal.java` →
  `terminal/TerminalModule.java`).
- **Naming rule (binding, coordinated via section 02 NAMING DECISION):**
  config/settings POJOs = `XModule` under `modules/` package implementing
  `LxConfigurableInt`; service classes = role-named `...Module` in their own
  packages. The two families never share a simple name — if a collision appears,
  the service picks a domain-qualified name. Sibling planners' new config POJOs
  MUST follow `XModule` and MUST NOT use `*Configurations` (see 02 §NAMING DECISION).
- Root/composition classes move to NEW package `io.github.dp3510.core.core` (directory
  `core/src/main/java/io/github/dp3510/core/core/`): `ModuleManager`, `CoreStarter`,
  `CoreBootstrap`, `CoreRuntimeStatus`, `CoreBootstrapProgressController`,
  `CoreVersion` (resource reader — moved here as composition-root-adjacent; final
  call in FND-02a, default = move).
- Immutable value types/enums (`ProcessingResult`, `LogStatus`,
  `TerminalProgressState`, `CoreLifecycleState`, `LogEntry`, `Environment` overlay
  value semantics, `Parse` statics, `Output` statics) keep concrete form — see OQ-1.

### 1.3 ModuleManager evolution + self-hosting bootstrap order

Keep BOTH existing registries (typed `TYPED_MODULES` + string-keyed
`ADDITIONAL_MODULES`) — they already work and are documented
(`docs/1.5.0/architecture/README.md:94-118`, research/configuration-system.md §6).

**Self-hosting bootstrap (FND-02b design constraint):** `ModuleManagerModule` is
the registry's own implementation, so it cannot be fetched from the registry before
it exists. Order: (1) `ModuleManager` static facade holds
`private static volatile ModuleManagerModule REGISTRY` initially null; (2) first
facade call (or explicit `ModuleManagerModule.ensureInitialized()` invoked from
`CoreBootstrapModule.start()` step 0) constructs `new ModuleManagerModule()` which
in its constructor seeds the two `ConcurrentHashMap`s AND registers ITSELF via
`addModule(ModuleManagerModule.class, this)` plus a reserved fixed key
`"module-registry"`; (3) all subsequent facade calls delegate to `REGISTRY`.
Double-checked locking under `ModuleManager.class` (existing style,
research/execution-lifecycle §1). Upper layers never construct it — they fetch
`LxModuleRegistryInt` via `ModuleManager.getModuleRegistry()`.

- NEW REGISTERS (confirmed req.): a registry OF builders and module factories so
  upper layers can reconstruct/replace modules:
  - `BuilderRegistry`: maps module key → `LxBuildableInt` builder instance
    (populated by `ModuleBuilderControllerModule` steps; enables `$ rb-modules` to
    re-run registered builders instead of hardcoded list).
  - `ModuleFactoryRegistry`: maps module key → factory producing the module
    instance; used by fixed-root wiring and upper-layer replacement.
  - Fixed root modules (terminal, progress controller, network request sender,
    the registry itself) are registered under FIXED reserved keys that
    `replaceModule`/`addAdditionalModule` cannot override — enforced inside
    `ModuleManagerModule`.

### 1.4 Fixed vs replaceable boundary (confirmed)

| Fixed root (non-replaceable, owned by `core/`) | Replaceable (typed registry) |
|---|---|
| `TerminalModule` (+ `TerminalCommandControllerModule`, console/input tools) | All config POJOs (`XModule` classes) |
| `TerminalProgressControllerModule` + `TerminalProgressModule` (+ renderers) | `FileLoggingControllerModule`/`FileLogSinkModule` |
| `NetworkRequestSenderModule` (universal request sender) | `SecretManagerModule`, `EnvironmentModule` |
| `ModuleManagerModule` itself | Loaders, HTTP client builders' products, perf monitor, audit tooling, all `tools/*` helpers, all commands |

Rationale: fixed root = the substrate every other module needs to exist (I/O,
progress rendering, network egress, the registry itself). Everything else may be
replaced by upper layers via `replaceModule`/`addAdditionalModule`.

### 1.5 CoreStarter / bootstrap changes

- `CoreStarter.processing()` keeps its 13-step order (research/execution-lifecycle §2)
  but each step resolves modules through role interfaces: e.g. file-logging start via
  `LxStartableInt`, progress via `LxProgressControllerInt`. `CoreBootstrapProgressController`
  itself becomes `CoreBootstrapProgressModule` in `core/` implementing progress roles.
- `CoreBootstrap` becomes `CoreBootstrapModule` (builder + `start()`), still the only
  public entry; `LxAppStarterInt` remains the starter contract for upper layers.
- Deprecated APIs are REMOVED, not kept: plural `addAdditionalModules*` family,
  `Command_Setter`, `CoreStarter.processing()` deprecated overload,
  `buil*` deprecated methods in `ModuleBuilderController`, `deprecated void processing()`
  in loaders (research/execution-lifecycle §8 list). Removal happens inside the
  per-package steps that own those files.

### 1.6 Test impact

84 test files mirror main packages. Every rename/interface step must update the
mirroring test package in the SAME step (tests are part of `touches`). Test style
stays: JUnit 5, static Assertions, `@AfterEach` ModuleManager state restore,
`TestSupport` helpers (research/execution-lifecycle §8). Tests referencing
`ModuleManager.getXModule()` (post-REN names) switch to interface getters where the
step introduces them; direct `new` of a `*Module` remains legal in unit tests.

## 2. Sequencing vs the configs→modules rename (CRITICAL)

The rename (section 02) and this refactor touch the same files. DECISION:

1. **Rename first, mechanically, repo-wide** (REN-* steps): `configs/`→`modules/`,
   `XConfigurations`→`XModule`, builders, accessors, env vars, commands, docs,
   version bump, PLUS `expl/` consumer example migration (FND-11 runs last because
   it consumes BOTH renames and moved packages). Pure renames — no design
   invention, one mechanical concern per step.
2. **Module-orientation second, per package** (FND-* steps): each step extracts role
   interfaces + `Module` suffix for ONE package subtree, on already-final names.
   **GATE: every FND-* step has `depends_on` including REN-08** (or the specific
   REN ids it needs, but REN-08 transitively covers all) — no FND step may run in
   the same wave as any REN step. `touches` domains are disjoint per step → several
   FND steps can run in parallel waves after REN-08.
3. **Network adapter last** (NET-* steps, section 03): the move
   `tools/other`→`tools/network` + interface + `Module` suffix + exception taxonomy
   is done as ONE coherent step after FND catalog + root + loaders/adapters exist;
   it depends on the loaders step (its consumer must already use role interfaces to
   avoid double-editing).
4. **expl/ consumer-maven LAST** (FND-11): separate Maven module pinned to the core
   snapshot; only compiles against the FINAL API — depends on FND-10 + NET-04.

Rationale: doing orientation first would force every REN step to re-resolve renamed
symbols inside freshly-written interfaces; doing rename first keeps REN steps
compile-verifiable in isolation and gives FND steps stable names. Per-package
combined steps were rejected: they re-couple mechanical rename risk with design
risk in one review.

## 3. Steps

### Step FND-01 — Role-interface catalog skeleton
- id: FND-01
- stage: implementation
- title: Create role interfaces and Module-suffix conventions skeleton
- goal: Add the §1.1 role interfaces (minimal signatures agreed in review) to
  `interfaces/`, plus `LxModuleRegistryInt`; document the catalog + naming rule in
  `docs/2.0.0/architecture/module-orientation.md`.
- depends_on: [REN-08]
  // REN-08 transitively covers REN-07 (docs tree exists for module-orientation.md).
  // NMT-01 deliberately EXCLUDED: NMT-01→AUD-02→FND-08→FND-02b→FND-01 was a
  // dependency cycle (critic C1); FND-01 does not reference the naming doc.
- touches: [core/src/main/java/io/github/dp3510/core/interfaces/,
  docs/2.0.0/architecture/module-orientation.md]
- inputs: [this section §1.1-1.4, research/execution-lifecycle-current.md §3,7]
- outputs: [interfaces/LxExecutableInt.java, LxInitializableInt.java,
  LxStartableInt.java, LxStoppableInt.java, LxBuildableInt.java,
  LxConfigurableInt.java, LxModuleRegistryInt.java, LxSecretStoreInt.java,
  LxEnvironmentInt.java, LxNetworkClientInt.java (+ catalog additions),
  docs/2.0.0/architecture/module-orientation.md]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green (new interfaces unused = safe)
  - every interface follows DP-3510 style (ProcessingResult returns, section comments)
  - doc lists role→implementor mapping table + the XModule-vs-service-Module naming rule
- size: one contract group

### Step FND-02a — Core root package move (mechanical)
- id: FND-02a
- stage: implementation
- title: Move root classes into new `core` package (pure move, no redesign)
- goal: Create `io.github.dp3510.core.core`; `git mv`-equivalent move of
  `ModuleManager`, `CoreStarter`, `CoreBootstrap`, `CoreRuntimeStatus`,
  `CoreBootstrapProgressController`, `CoreVersion`(? — final call here; default move);
  update ALL imports repo-wide (main+test). NO interface/registry redesign in this
  step — classes keep names/shape, only package changes.
- depends_on: [REN-08]
- touches: [core/src/main/java/io/github/dp3510/core/core/ (new),
  core/src/main/java/io/github/dp3510/core/main/ (old locations),
  repo-wide import updates incl. tests]
- inputs: [this section §1.2, research/execution-lifecycle-current.md §1-2]
- outputs: [moved classes under core/core/, green build]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - `grep -rn "io.github.dp3510.core.main.ModuleManager" core/src` returns only
    intended references inside core/core/
- size: one package move

### Step FND-02b — ModuleManagerModule registry core
- id: FND-02b
- stage: implementation
- title: ModuleManagerModule implements LxModuleRegistryInt + registers + fixed-root keys
- goal: Introduce `ModuleManagerModule implements LxModuleRegistryInt` owning both
  registries per §1.3 self-hosting order; `ModuleManager` becomes thin static
  facade delegating to it; add reserved fixed-root keys rejection; NEW
  BuilderRegistry/ModuleFactoryRegistry slots (populated in FND-03); remove
  deprecated plural additional-module APIs; rename moved classes to `*Module`
  where they are composition modules (`CoreBootstrapModule`,
  `CoreBootstrapProgressModule`; `CoreStarter`/`CoreRuntimeStatus` per §1.2/OQ-1).
- depends_on: [FND-02a, FND-01]
- touches: [core/core/**, interfaces/LxModuleRegistryInt.java,
  repo-wide ModuleManager call-site updates for facade, mirroring tests]
- inputs: [this section §1.3-1.5, research/execution-lifecycle-current.md §1,8]
- outputs: [ModuleManagerModule, facade, registers, *Module renames in core/]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - `grep -rn "addAdditionalModules\|replaceAdditionalModules\|removeAdditionalModules" core/src` empty
  - unit test: fixed-root reserved key rejects replaceModule/addAdditionalModule
  - unit test: registry self-registers and `getModuleRegistry()` returns it
- size: one registry core (design-heavy; if review finds it too big, split
  facade+registers vs Module renames — flag at review)

### Step FND-03 — Builder registry population
- id: FND-03
- stage: implementation
- title: Populate BuilderRegistry/ModuleFactoryRegistry from ModuleBuilderController
- goal: `ModuleBuilderController` (→`ModuleBuilderControllerModule` in FND-09a —
  coordinate: this step introduces the REGISTRY USAGE; the controller's own
  Module-rename happens in FND-09a) registers each builder into BuilderRegistry
  when building; `$ rb-modules`/`$ rb-tools` re-run via registry.
- depends_on: [FND-02b, REN-08]
- touches: [builders/ModuleBuilderController.java, core/core/ModuleManagerModule.java
  (register accessors), setters/CommandSetter.java,
  terminal/available_commands/modules_secrets_management/Rebuild*Command.java]
- inputs: [research/configuration-system.md §2, this section §1.3]
- outputs: [registry-populated builder flow, updated rebuild commands]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - `$ rb-modules` works iterating the registry; test: fake builder discoverable
- size: one registry concern

### Step FND-04a — terminal core orientation (Terminal + command controller)
- id: FND-04a
- stage: implementation
- title: Module-orient Terminal and TerminalCommandController (fixed root)
- goal: `Terminal`→`TerminalModule implements LxTerminalInt + LxStartableInt +
  LxStoppableInt`; `TerminalCommandController`→`TerminalCommandControllerModule
  implements LxCommandControllerInt`; register under fixed-root keys; deprecated
  `Command_Setter` removed (setter-side in FND-04b if still present).
- depends_on: [FND-02b, FND-01, REN-08]
- touches: [terminal/Terminal.java, terminal/TerminalCommandController.java,
  terminal/tools/TerminalProgressCommandAdapter.java (progress-role alignment),
  interfaces/LxTerminal*.java, interfaces/LxCommandControllerInt.java,
  core/core/ModuleManagerModule.java (fixed-root registration), mirroring tests
  terminal/TerminalTest*, TerminalCommandControllerTest]
- inputs: [research/execution-lifecycle-current.md §4,6, observability §3]
- outputs: [TerminalModule, TerminalCommandControllerModule, fixed-root entries]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - replaceModule on terminal fixed keys rejected (test)
  - terminal read loop + interactive command dispatch unchanged (existing tests)
- size: two core classes + wiring

### Step FND-04b — terminal commands + ALL setters orientation
- id: FND-04b
- stage: implementation
- title: Module-orient available_commands, ALL of setters/, terminal/tools helpers
- goal: All `*Command` classes implement redesigned `LxCommandInt`
  (extends `LxExecutableInt`); `CommandSetter`→`CommandSetterModule implements
  LxExecutableInt`; **`SslSetter`→`SslSetterModule` is owned HERE** (all of
  `setters/` in one step — resolves the FND-04b/FND-08 boundary conflict, critic
  C3; FND-08 no longer touches setters/); `available_commands/**` package classes get `Module` suffix
  where they are behavior classes (commands may keep `*Command` names implementing
  the role — DECIDE per class: commands are already role-named; suffix `Module`
  NOT required for `*Command`/`Command` classes per naming rule exception —
  record decision in module-orientation.md); `terminal/tools/*` helpers
  (`ConsoleController`, `InterruptibleInputStream`, `CommandInputStream`,
  `TerminalInputStream`, `AnsiText`, `SttyCommandExecutor`, `TerminalWidthProbe`,
  `EnvironmentInspectorTool`, footer block/line + validator) get role interfaces
  where registry-held, `Module` suffix where service-like; value types per OQ-1.
- depends_on: [FND-04a, REN-08]
- touches: [terminal/available_commands/**, setters/**, terminal/tools/**,
  interfaces/, mirroring tests]
- inputs: [research/execution-lifecycle-current.md §6, observability §3]
- outputs: [oriented commands/setters/tools]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - all `$` commands registered; `$ help` output unchanged
  - `Command_Setter` absent
- size: one package subtree (commands+tools)

### Step FND-05 — tools/progress/ orientation (FIXED root)
- id: FND-05
- stage: implementation
- title: Module-orient progress bars package
- goal: `TerminalProgressController`→`TerminalProgressControllerModule implements
  LxProgressControllerInt`; `TerminalProgress`→`TerminalProgressModule implements
  LxProgressSessionInt`; renderers implement redesigned
  `LxTerminalProgressRendererInt`; `TerminalProgressRunner`→`...Module`;
  `TerminalProgressCommandAdapter` aligned to new progress roles (also touched by
  FND-04a — coordinate: FND-04a does ONLY the interrupt/command-adapter contract
  alignment; full rename here if not already done); state/mode/status enums
  unchanged (value types); `TransientProgressFooterController`,
  `TerminalProgressDisplayController`, `TerminalProgressLineBuilder`,
  `TerminalProgressFinalMessageContext` oriented per OQ-1.
- depends_on: [FND-02b, FND-01, REN-08]
- touches: [tools/progress/**, interfaces/LxTerminalProgress*.java,
  interfaces/LxProgress*.java, ModuleManager progress getters, mirroring tests]
- inputs: [research/observability-progress.md §1, this section §1.1]
- outputs: [*Module classes, role interfaces, interface-typed getters]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - nested progress behavior unchanged (existing tests updated for new names)
  - progress controller registered as fixed root; replacement rejected (test)
- size: one package subtree

### Step FND-06a — tools/debugging core orientation (logging pipeline)
- id: FND-06a
- stage: implementation
- title: Module-orient logging pipeline core
- goal: `ProcessingResult` stays concrete value type (OQ-1); modules:
  `LogOutput`→`LogOutputModule implements LxLoggerInt/LxLogSinkInt`,
  `FileLogSink`→`FileLogSinkModule`, `ConsoleLogSink`→`ConsoleLogSinkModule`,
  `FileLoggingController`→`FileLoggingControllerModule implements
  LxStartableInt+LxStoppableInt`, `TerminalSessionCaptureController`→`...Module`,
  `ExceptionDiagnostics`/`CallerUtil` oriented or classified stateless (OQ-1).
- depends_on: [FND-02b, FND-01, REN-08]
- touches: [tools/debugging/*.java (top level only, NOT audit/),
  interfaces/, ModuleManager file-logging getter, mirroring tests]
- inputs: [research/observability-progress.md §2, configuration-system.md §4]
- outputs: [*Module classes + interfaces]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - file logging start/stop/session-capture unchanged (existing tests)
  - no `ProcessingResult` constructed inside CAPTURE_LOCK (T-0002 invariant —
    review checklist)
- size: one package core (~10 files)

### Step FND-06b — tools/debugging/audit orientation
- id: FND-06b
- stage: implementation
- title: Module-orient log-audit subpackage
- goal: `LogAuditTargetResolver`, `LogFileReader`, `LogLineParser`,
  `LogAuditStatistics`, `LogAuditVisitorInt` (redesign) get role interfaces +
  `Module` suffix where behavior classes; `LogEntry` stays value type; `$ log-audit`
  command repoint handled in FND-04b if needed (coordinate via depends_on — put
  command repoint HERE if FND-04b already done: depends_on [FND-04b]).
- depends_on: [FND-06a, FND-04b, REN-08]
- touches: [tools/debugging/audit/**, interfaces/, mirroring tests,
  terminal/available_commands/status/LogsAuditCommand.java (repoint only)]
- inputs: [research/observability-progress.md §4, prior-initiatives core-audit]
- outputs: [oriented audit modules]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - `$ log-audit` still functions (existing audit tests pass)
- size: one subpackage (~6 files)

### Step FND-07 — tools/performance/ + tools/security/ + secrets/ + Environment orientation
- id: FND-07
- stage: implementation
- title: Module-orient performance monitor, security marker, secrets, environment
- goal: `PerformanceMonitor`→`PerformanceMonitorModule implements
  LxPerformanceMonitorInt (redesigned)`; `PerformanceMetrics`/`PerformanceLineBuilder`
  keep value/builder roles (`LxMetricsSnapshotInt`, `LxLineBuilderInt`? — decide
  minimal); `Sensitive` annotation stays; `SecretManager`→`SecretManagerModule
  implements LxSecretStoreInt`; `Environment`→`EnvironmentModule implements
  LxEnvironmentInt`; `Parse` stays static utility (stateless — OQ-1) or
  `ParseModule` if review prefers.
- depends_on: [FND-02b, FND-01, REN-08]
- touches: [tools/performance/**, tools/security/**, secrets/**, tools/Environment.java,
  tools/Parse.java, interfaces/, ModuleManager getters, mirroring tests]
- inputs: [research/performance-current.md §1,4, configuration-system.md §2]
- outputs: [*Module classes + interfaces]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - `$ prf-stats` toggle unchanged; `initPerformanceMonitor()` works via registry
- size: four small packages — one concern group

### Step FND-08 — processing/ + lifecycle/ orientation
- id: FND-08
- stage: implementation
- title: Module-orient processing and lifecycle
- goal: `ProcessingController`→`ProcessingControllerModule implements
  LxExecutableInt`-ish role; `CoreLifecycleStatus`/`CoreLifecycleState` value types
  stay (registered typed module); `ShutdownController`→`ShutdownControllerModule
  implements LxStoppableInt`-role (depends on FND-06a FileLoggingControllerModule
  + FND-07 PerformanceMonitorModule names); setters/ EXCLUDED — all owned by
  FND-04b; loaders EXCLUDED — moved to FND-08b.
- depends_on: [FND-02b, FND-06a, FND-07, REN-08]
- touches: [processing/**, lifecycle/**, interfaces/,
  mirroring tests]
- inputs: [research/execution-lifecycle-current.md §3-5,8]
- outputs: [*Module classes + interfaces]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - lifecycle states unchanged; shutdown order preserved (perf monitor → file
    logging → handler)
- size: two small packages

### Step FND-08b — loaders/ orientation (secret loaders)
- id: FND-08b
- stage: implementation
- title: Module-orient loaders with adapter/sender repoint
- goal: `DataLoadController`→`DataLoadControllerModule implements
  LxDataLoadControllerInt (redesigned)`; `NetworkSecretsEnvLoader`,
  `VaultSecretsEnvLoader`, `NetworkSecretsLoader`→`*LoaderModule implements
  LxExecutableInt`; deprecated `void processing()` removed. **Repoint ownership:**
  this step updates loader call sites to whatever names exist at its run time —
  adapter classes already final from FND-09a (depends_on), sender still concrete
  `tools.other.HttpRequestSender` until NET-01 (NET-01 owns that repoint).
- depends_on: [FND-08, FND-09a, FND-07, REN-08]
- touches: [loaders/**, interfaces/LxDataLoadControllerInt.java, mirroring tests]
- inputs: [research/configuration-system.md §3,5, execution-lifecycle §8]
- outputs: [*LoaderModule classes + interfaces]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - env→remote secrets load chain unchanged (existing loader tests pass)
  - no deprecated `processing()` overloads remain in loaders
- size: one package subtree (4 classes + controller)

### Step FND-09a — builders/ + modules/ config POJOs orientation
- id: FND-09a
- stage: implementation
- title: Module-orient builders and module config POJOs
- goal: Every `XModuleBuilder` implements `LxBuildableInt<XModule>`; config POJOs
  (`MainModule`, `DebuggingModule`, `FileLoggingModule`, `NetworkModule`,
  `VaultModule`, `ClientsModule`, `PerformanceModule`) implement `LxConfigurableInt`;
  `ModuleBuilderController`→`ModuleBuilderControllerModule implements
  LxModuleBuilderControllerInt (redesigned: buildLxModules)` — its Module-rename
  lands here (FND-03 only added registry usage); HTTP client builders
  (`CustomHttpClientBuilder`, `DefaultHttpClientBuilder`,
  `TrustEveryOneHttpClientBuilder`) implement `LxBuildableInt<HttpClient>`.
- depends_on: [FND-03, FND-02b, REN-08]
- touches: [builders/**, modules/**, interfaces/, mirroring tests]
- inputs: [research/configuration-system.md §1-2,5, this section §1.2 naming rule]
- outputs: [builders+POJOs on role interfaces]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - all seven config modules buildable via `LxBuildableInt` through BuilderRegistry
  - `ARE_SET` semantics preserved
- size: one package group (builders+modules)

### Step FND-09b — tools/adapters + root-adjacent tools orientation
- id: FND-09b
- stage: implementation
- title: Module-orient adapters and remaining tools helpers
- goal: `VaultServerAdapter`/`VaultServerAddapter` (typo duplicate — consolidate
  per OQ-3, recommended: keep `VaultServerAdapter`, delete typo'd file after
  repointing) get adapter role interface + `Module` suffix; `Output`, `CoreVersion`
  oriented or classified stateless utilities (OQ-1); **EXCLUDES tools/other trio**
  (`HttpRequestSender`, `BufferedHttpResponse`, `HttpResponseBodyReader`) — owned
  exclusively by NET-01.
- depends_on: [FND-02b, FND-01, REN-08]
- touches: [tools/adapters/**, tools/Output.java, tools/CoreVersion.java,
  interfaces/, mirroring tests]
- inputs: [research/configuration-system.md, this section §1.2]
- outputs: [oriented adapters + helpers]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - single VaultServerAdapter remains; all callers compile
- size: small package + 2 files

### Step FND-10 — Module-orientation verification & docs sweep
- id: FND-10
- stage: docs
- title: Verify full orientation, update architecture docs
- goal: Confirm EVERY public class in `core/src/main` is either a `*Module`
  implementing ≥1 role interface, a value type, an enum, or an annotation;
  `grep`-audit; update `docs/2.0.0/architecture/` module map + role catalog +
  fixed-root contract; REFERENCE `docs/2.0.0/conventions/command-naming.md`
  (canonical owner = NMT-01, planner D) — link only, do not create.
- depends_on: [FND-04b, FND-05, FND-06b, FND-07, FND-08b, FND-09a, FND-09b,
  NMT-01]
- touches: [docs/2.0.0/architecture/**, docs/2.0.0/conventions/ (link only),
  plan/execution-management/STATUS.md evidence]
- inputs: [all FND outputs, research/*]
- outputs: [docs updates, audit grep evidence in STATUS.md]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - audit output showing 0 non-conforming public classes (exceptions documented:
    value types/enums/annotations)
  - command-naming doc exists (created by NMT-01) and is linked, not duplicated
- size: one docs+audit concern

### Step FND-11 — expl/ consumer-maven migration
- id: FND-11
- stage: implementation
- title: Migrate expl/consumer-maven example to final 2.0.0 API
- goal: `expl/consumer-maven` is a SEPARATE Maven module
  (`expl/consumer-maven/pom.xml`, artifact `consumer-maven-example`, pinned
  `<version>1.5.1-beta-01-SNAPSHOT</version>` at pom.xml:27) importing
  `CoreBootstrap`, `ModuleManager`, progress runner/interfaces, `Environment`,
  `SslSetter` — all moved/renamed by REN+FND. Update its sources
  (`src/main/java/consumer_example/{Main,TerminalProgressExample}.java`,
  `src/test/java/.../CoreBootstrapConsumerTest.java`) to final package/class names;
  bump its core dependency to `2.0.0-beta-01-SNAPSHOT`; verify it compiles against
  installed core.
- depends_on: [FND-10, NET-04]
- touches: [expl/consumer-maven/**]
- inputs: [this section, sections/02 (final names), expl/consumer-maven sources]
- outputs: [migrated example, green standalone build]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml install -DskipTests` then
    `mvn -B -ntp -f expl/consumer-maven/pom.xml clean verify` green
  - example uses new `core.core` packages + `XModule` names + role interfaces
- size: one example module (~3 java files + pom)

## 4. Open questions (section-scoped)

- OQ-1: Do immutable value types (`ProcessingResult`, `LogEntry`,
  `TerminalProgressState`, `Environment` overlays, `CoreVersion`, `Parse`,
  `Output`) need interfaces? Proposal: NO for pure values/statics; YES (marker
  role) for registry-held modules. Needs gate approval.
- OQ-2: Keep `ModuleManager` static facade permanently or migrate all call sites to
  instance access? Proposal: facade stays as composition root; no NEW statics elsewhere.
- OQ-3: `VaultServerAdapter` vs `VaultServerAddapter` — RESOLVED in FND-09b
  (consolidate, keep `VaultServerAdapter`).
- OQ-4: `TerminalProgressCommandAdapter` is touched by both FND-04a (contract
  alignment) and FND-05 (progress roles) — split assigned: FND-04a does command/
  interrupt contract only; FND-05 does progress internals. Confirm no gap.
- OQ-5: `io.github.dp3510.core.core` package name literalness — kept per user
  "directory named core".
- OQ-6: `*Command` classes keep `Command` suffix (not `Module`) — role-named
  exception; confirm at FND-04b review.
