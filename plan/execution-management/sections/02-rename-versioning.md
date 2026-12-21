# Section 02 — VERY DEEP rename: configs→modules + version bump to 2.0.0

Scope (confirmed reqs. 3, 6, 8, 15, 24): rename the whole "configs" terminology to
"modules" — package, classes, builders, ModuleManager accessors, terminal commands,
AND env var names — bump core to `2.0.0-beta-01-SNAPSHOT`, rename `docs/1.5.0/` to
`docs/2.0.0/` keeping only actual docs, update all 84 test files. NO backward
compatibility: old names disappear entirely.

This section is the MECHANICAL phase. It MUST complete before module-orientation
section 01 steps FND-04a..FND-11 (they extract interfaces on final names). See
"Sequencing" at the end.

## 1. Rename mapping — classes & packages

Root package stays `io.github.dp3510.core`.

| Old | New |
|---|---|
| `configs/` package | `modules/` package |
| `configs/MainConfigurations.java` | `modules/MainModule.java` |
| `configs/DebuggingConfigurations.java` | `modules/DebuggingModule.java` |
| `configs/FileLoggingConfigurations.java` | `modules/FileLoggingModuleConfig.java`? — **see OQ-R1** |
| `configs/NetworkConfigurations.java` | `modules/NetworkModule.java` |
| `configs/VaultConfigurations.java` | `modules/VaultModule.java` |
| `configs/ClientsConfigurations.java` | `modules/ClientsModule.java` |
| `configs/PerformanceConfigurations.java` | `modules/PerformanceModule.java`? — **see OQ-R2** |
| `builders/env/configurations/` package | `builders/env/modules/` |
| `builders/env/configurations/XConfigurationsBuilder.java` | `builders/env/modules/XModuleBuilder.java` |
| `builders/ModuleBuilderController.buildBasicConfigModules()` | `buildBasicModules()` |
| `builders/ModuleBuilderController.buildAdditionalConfigModules()` | `buildAdditionalModules()` |
| `interfaces/LxModuleBuilderControllerInt.buildLxConfigurationModules()` | `buildLxModules()` |
| `ModuleManager.getMainConfigurations()/setMainConfigurations()` | `getMainModule()/setMainModule()` |
| `ModuleManager.getDebuggingConfigurations()/set...` | `getDebuggingModule()/setDebuggingModule()` |
| `ModuleManager.getFileLoggingConfigurations()/set...` | `getFileLoggingModule()/setFileLoggingModule()` |
| `ModuleManager.getNetworkConfigurations()/set...` | `getNetworkModule()/setNetworkModule()` |
| `ModuleManager.getVaultConfigurations()/set...` | `getVaultModule()/setVaultModule()` |
| `ModuleManager.getClientsConfigurations()/set...` | `getClientsModule()/setClientsModule()` |
| `ModuleManager.getPerformanceConfigurations()/set...` | `getPerformanceModule()/setPerformanceModule()` |
| `terminal/available_commands/configurations_secrets_managment/` package | `terminal/available_commands/modules_secrets_managment/` |
| `BuildConfigurationsModulesCommand` (`$ rb-config`) | `BuildModulesCommand` (`$ rb-modules`) |
| `FileLoggingConfigurations.hasSameLifecycleSettings/hasSameSettings` | moved to `FileLoggingModule` equivalents (names unchanged) |
| Log/section strings containing "configurations module(s)" | reworded to "module(s)" (e.g. `"Failed to build the X module."` already OK; audit all `"...config..."` messages) |
| `builders/env/configurations` test package | `builders/env/modules` |
| Any `*ConfigurationsTest` | `*ModuleTest` |

### Naming collision warnings (must resolve at REN-01 review)

- **OQ-R1**: `FileLoggingModule` will collide semantically with section-01's planned
  `FileLoggingModule` service class (the logging controller). Proposal: config POJO
  = `FileLoggingModuleConfig`? That reintroduces "Config". ALTERNATIVE (preferred):
  config POJOs implement `LxConfigurableInt` and are named `XModule`; the logging
  SERVICE class in FND-06a becomes `FileLoggingServiceModule` or
  `FileLoggingControllerModule` (it already is `FileLoggingController` →
  `FileLoggingControllerModule` — NO collision actually: service keeps
  `...ControllerModule` name). RESOLVED: service = `FileLoggingControllerModule`,
  config = `FileLoggingModule`. Same pattern everywhere: `XModule` (config POJO) vs
  `XxxControllerModule`/`XxxMonitorModule` (services). Document this rule in
  module-orientation.md.
- **OQ-R2**: `PerformanceModule` (config POJO) vs the future perf-module concept
  (req. 16: app-level performance configuration module). The perf-module will
  likely BE `PerformanceModule`+policies — i.e. this rename may already create the
  perf-module's config half. Flag for the perf-module planner; no action in REN.
- **OQ-R3**: `MainModule.CORE_VERSION`/`IS_APP_ACTIVE`/`CORE_AUTO_START` field names
  — fields keep names (they're not "configurations" terminology). `CORE_VERSION`
  stays.
- **OQ-R4**: `ModuleManager` class name itself — "Manager" not "Configurations";
  stays (becomes facade in FND-02b). `ModuleBuilderController` stays.
- Misspelled dir `configurations_secrets_managment` → `modules_secrets_managment`
  (keep the existing `managment` typo? Language rule says fix obvious errors in OUR
  code — but renaming dirs is cheap now; propose `modules_secrets_management`
  corrected. Mark as minor decision, default = corrected spelling).

## 2. Env var rename mapping (VERY DEEP — proposed table)

Rule applied: every env var is prefixed by its owning module name
(`<MODULE>_...`) unless it is a core-runtime flag. Current vars without module
prefix get one; already-prefixed ones (`FILE_LOGGING_*`, `VAULT_*`, `KEY_STORE_*`,
`TRUST_STORE_*`, `SSL_*`, `*_HTTP_CLIENT_*`, `NTW_VAULT_*`, `APP_*`) are audited —
`APP_*` becomes `MAIN_MODULE_APP_*`? See OQ-R5.

| Old env var | New env var (proposed) | Owner module |
|---|---|---|
| `INFO_OUT_PUT` | `DEBUGGING_MODULE_INFO_OUT_PUT` | DebuggingModule |
| `MESSAGE_OUT_PUT` | `DEBUGGING_MODULE_MESSAGE_OUT_PUT` | DebuggingModule |
| `WARNING_OUT_PUT` | `DEBUGGING_MODULE_WARNING_OUT_PUT` | DebuggingModule |
| `ERROR_OUT_PUT` | `DEBUGGING_MODULE_ERROR_OUT_PUT` | DebuggingModule |
| `EXCEPTION_OUT_PUT` | `DEBUGGING_MODULE_EXCEPTION_OUT_PUT` | DebuggingModule |
| `SECURITY_OUT_PUT` | `DEBUGGING_MODULE_SECURITY_OUT_PUT` | DebuggingModule |
| `TOGGLE_TIME_HOURS` | `DEBUGGING_MODULE_TOGGLE_TIME_HOURS` | DebuggingModule |
| `APP_NAME` | `MAIN_MODULE_APP_NAME` | MainModule |
| `APP_PORT` | `MAIN_MODULE_APP_PORT` | MainModule |
| `APP_VERSION` (if env-parsed) | `MAIN_MODULE_APP_VERSION` | MainModule |
| `CORE_AUTO_START` | `MAIN_MODULE_CORE_AUTO_START` | MainModule |
| `IS_APP_ACTIVE` | `MAIN_MODULE_IS_APP_ACTIVE` | MainModule |
| `PERF_STATS_LOG_ENABLED` | `PERFORMANCE_MODULE_STATS_LOG_ENABLED` | PerformanceModule |
| `PERF_STATS_LOG_INTERVAL_MS` | `PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS` | PerformanceModule |
| `FILE_LOGGING_*` (all 11 vars) | unchanged — already module-prefixed | FileLoggingModule |
| `VAULT_*`, `KEY_STORE_*`, `TRUST_STORE_*`, `SSL_*`, `TLS_VERSION`, `SSL_CONTEXT_NAME`, `HTTP_REQUESTS_TIME_OUT_MS` | unchanged — domain-prefixed already; `HTTP_REQUESTS_TIME_OUT_MS` → `NETWORK_MODULE_HTTP_REQUESTS_TIME_OUT_MS`? see OQ-R5 | NetworkModule |
| `*_HTTP_CLIENT_*` (9 vars), `BUILD_*_HTTP_CLIENT` (3 vars) | unchanged — client-prefixed | ClientsModule |
| `NTW_VAULT_SECRET_PATH`, `NTW_VAULT_SECRET_TOKEN` | unchanged | NetworkSecrets loaders |

**OQ-R5**: full-prefix absolutism (every var gets `<MODULE>_` prefix, incl.
`FILE_LOGGING_`→`FILE_LOGGING_MODULE_`, `VAULT_`→`VAULT_MODULE_`) vs minimal rename
(only vars lacking module identity). Proposal: MINIMAL — vars already carrying a
module/domain prefix stay; only bare names get prefixed. This satisfies "env var
names renamed to module terminology" without gratuitous churn. **Needs gate
confirmation** — it is the most subjective mapping in the plan.

Env vars are parsed in `builders/env/modules/*Builder.java` and
`loaders/env/secrets/*EnvLoader.java` — all string literals updated in REN-03.
**Non-docs env files also carry the literals** (critic F1):
`docker/java-21/core-env/*.env.example` and `expl/environment/*.env.example`
must be updated in REN-03/REN-07 — they are NOT covered by `docs/` sweeps.
(`expl/consumer-maven`, the separate Maven module pinned to the core snapshot,
is migrated by FND-11 in section 01 — it is NOT part of REN.)

## 2a. NAMING DECISION (binding for ALL planners — must be honored by every step)

New configuration/settings POJOs introduced by ANY planner MUST follow the
post-rename convention and MUST NOT be named `*Configurations`:

- Config/settings POJO → `XModule` name, placed in the owning domain package,
  implementing `LxConfigurableInt` (section 01 §1.1).
- Service/behavior class → role-named `...Module` in its own package.
- The two families never share a bare name; on collision the service picks a
  domain-qualified name.

Concrete mandates for sibling planners' planned classes:

| Planned class (other planners' drafts) | REQUIRED name |
|---|---|
| `ExecutionConfigurations` (execution framework config POJO) | `ExecutionModule` |
| `PerfModuleConfigurations` / perf app-level config POJO | `PerformanceTuningModule` — core's `PerformanceConfigurations`→`PerformanceModule` rename (REN-01) already owns the bare `PerformanceModule` name for the stats-log config; the perf-module's broader policy config MUST differ |
| perf-module service umbrella (if any single facade) | NOT `PerformanceModule` — use domain names already assigned (`MemoryManagerModule`, `GcControllerModule`, `AdaptivePolicyEngineModule`, `PerfMetricsRegistryModule`, …) or `PerfCoordinatorModule` |
| per-workload runtime profile | keep the owning planner's contract naming (`WorkloadPerformanceProfile` per PERF-02 is fine — a profile contract, not a `*Configurations` POJO) |

If a planner needs a name not covered here, it must end in `Module` (POJO) or a
role suffix — never `*Configurations`, never bare `*Config`.

## 3. Terminal command renames

| Old | New |
|---|---|
| `$ rb-config` (`BuildConfigurationsModulesCommand`) | `$ rb-modules` (`BuildModulesCommand`) |
| package `configurations_secrets_managment` | `modules_secrets_management` (corrected spelling) |
| `$ env`, `$ env-var`, `$ env-edit`, `$ rb-tools`, `$ ld-ntw-sec`, `$ rm-sec`, all `*-stats` | unchanged (no "config" terminology in names) |

Help text in `HelpCommand` and any `"configurations"` strings updated.

## 4. Version bump

- `core/pom.xml:10` `<version>1.5.1-beta-01-SNAPSHOT</version>` → `2.0.0-beta-01-SNAPSHOT`
- `MainConfigurations.CORE_VERSION` is sourced from `CoreVersion.get()` which reads
  `core-version.properties` (`core/src/main/resources/core-version.properties` =
  `core.version=${project.version}`, maven-resources-plugin filtering=true,
  `core/pom.xml:91-96`) — **no code change needed**; version flows automatically.
  Verify no hardcoded `1.5.x` strings remain (`grep -rn "1\.5\." core/src docs`).
- Work branch is VERSION-NAMED for core 2.0.0 (req. 23) — publication plan records
  branch name TBD at gate (e.g. `2.0.0` or `feature/2.0.0-execution-management`).

## 5. Docs

- `git mv docs/1.5.0 docs/2.0.0` (or filesystem move; no commits by planner).
- Delete stale/non-doc content inside; keep only actual docs (req. 8).
- Update every `docs/1.5.0` reference repo-wide (READMEs, javadoc-free comments,
  `CoreVersion` docs, test resources if any).
- `docs/2.0.0/arguments/**` env-var pages renamed to new var names (REN-07).
- `docs/2.0.0/architecture/README.md` module-registry section updated for
  `modules/` package + `XModule` names.

## 6. Steps

### Step REN-01 — modules/ package + XModule classes
- id: REN-01
- stage: implementation
- title: Rename configs package and XConfigurations classes to modules/XModule
- goal: `git mv configs modules`; rename 7 classes per §1 table (apply OQ-R1
  resolution: `FileLoggingModule` config POJO; service collision deferred to FND-06a
  which names service `FileLoggingControllerModule`); update ALL imports
  repo-wide (main+test); rename fields' type references; keep field names.
- depends_on: []
- touches: [core/src/main/java/io/github/dp3510/core/configs→modules/,
  every file importing configs.* — repo-wide]
- inputs: [this section §1-2, research/configuration-system.md §1]
- outputs: [modules/{Main,Debugging,FileLogging,Network,Vault,Clients,Performance}Module.java,
  updated imports]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - `grep -rn "Configurations\b" core/src/main/java/io/github/dp3510/core/modules/` empty
    (module-internal references updated)
  - `find core/src -path "*configs*"` empty
- size: one package rename (mechanical but repo-wide — largest REN step)

### Step REN-02 — ModuleManager accessors + builder/controller renames
- id: REN-02
- stage: implementation
- title: Rename ModuleManager accessors and builder-layer names
- goal: `getXConfigurations`→`getXModule` etc. for all 7 modules (both getter and
  setter); `builders/env/configurations/`→`builders/env/modules/` +
  `XConfigurationsBuilder`→`XModuleBuilder`; `buildBasicConfigModules`→
  `buildBasicModules`, `buildAdditionalConfigModules`→`buildAdditionalModules`;
  `buildLxConfigurationModules`→`buildLxModules`; `ModuleBuilderController` internal
  messages reworded; static-seeded defaults in `ModuleManager` static block updated.
- depends_on: [REN-01]
- touches: [main/ModuleManager.java (pre-FND-02a location), builders/**,
  interfaces/LxModuleBuilderControllerInt.java, setters/CommandSetter.java,
  loaders/** (consume accessors), terminal commands consuming accessors, all tests]
- inputs: [this section §1, research/configuration-system.md §2,5]
- outputs: [renamed accessors/builders, green build]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - `grep -rn "Configurations" core/src/main/java` returns only unrelated hits
    (e.g. `core-version`, docs strings — audited list in commit/PR notes)
- size: one accessor+builder group

### Step REN-03 — Env var renames in builders/loaders
- id: REN-03
- stage: implementation
- title: Rename environment variable literals per mapping table
- goal: Apply §2 mapping in all `parse*` call sites and any docs/comments;
  keep `Environment`/`Parse` mechanics unchanged.
- depends_on: [REN-02]
- touches: [builders/env/modules/**, loaders/env/**, tools/Environment.java (if it
  references names), docker/java-21/core-env/**, expl/environment/**,
  tests asserting env names]
- inputs: [this section §2 table, OQ-R5 decision]
- outputs: [updated env literals in code AND .env.example files]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - `grep -rn "INFO_OUT_PUT\|TOGGLE_TIME_HOURS\|CORE_AUTO_START\|IS_APP_ACTIVE\|PERF_STATS_LOG" core/src docker expl/environment` shows only NEW names
  - `grep -rln "INFO_OUT_PUT\|CORE_AUTO_START\|IS_APP_ACTIVE" docker/java-21 expl/environment` empty
- size: one concern (literal rename)

### Step REN-04 — Terminal command + package renames
- id: REN-04
- stage: implementation
- title: Rename configurations_secrets_managment package and $ rb-config command
- goal: `git mv` command package → `modules_secrets_management`; rename
  `BuildConfigurationsModulesCommand`→`BuildModulesCommand`; command name
  `$ rb-config`→`$ rb-modules` in CommandSetter + help texts; update command tests.
- depends_on: [REN-02]
- touches: [terminal/available_commands/configurations_secrets_managment→modules_secrets_management/,
  setters/CommandSetter.java, terminal/available_commands/main/HelpCommand.java,
  tests]
- inputs: [this section §3]
- outputs: [renamed package/classes/command]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - `grep -rn "rb-config\|BuildConfigurationsModules" core/` empty
- size: one package+command

### Step REN-05 — Version bump 2.0.0-beta-01-SNAPSHOT
- id: REN-05
- stage: implementation
- title: Bump pom version and verify CORE_VERSION flow
- goal: `core/pom.xml` version → `2.0.0-beta-01-SNAPSHOT`; confirm
  `core-version.properties` filtering supplies it to `CoreVersion.get()` /
  `MainModule.CORE_VERSION`; grep for stale `1.5.x` literals.
- depends_on: []   // independent of renames; can run in parallel wave with REN-01
- touches: [core/pom.xml, any file containing "1.5." literals]
- inputs: [this section §4]
- outputs: [pom bump, verification note]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - `grep -rn "1\.5\.1-beta" core/src core/pom.xml` empty
- size: trivial

### Step REN-06 — Test-tree mechanical rename pass
- id: REN-06
- stage: tests
- title: Align all 84 test files with renamed packages/classes/vars
- goal: Mirror every REN-01..04 rename under `core/src/test` (package dirs,
  class names, accessor calls, env literals, command names); fix compile errors.
  (Most edits land inside REN-01..04 steps themselves since tests are in their
  `touches`; REN-06 is the sweep for stragglers + dedicated test-only concerns.)
- depends_on: [REN-01, REN-02, REN-03, REN-04]
- touches: [core/src/test/**]
- inputs: [REN-01..04 outputs]
- outputs: [green test compile+run]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green incl. surefire tests
  - `find core/src/test -path "*configs*"` empty
- size: one sweep

### Step REN-07 — Docs rename + env-var page updates
- id: REN-07
- stage: docs
- title: Rename docs/1.5.0→docs/2.0.0, purge stale docs, update references
- goal: Move docs tree; delete non-current content; update all `docs/1.5.0`
  references; rename `arguments/` pages to new env vars; update architecture docs
  for `modules/`+`XModule`; sweep `expl/environment/*.env.example` comments and
  `docker/` env examples for renamed vars (code literals done in REN-03 — this
  step covers prose/comments). The command-naming convention table is NOT created
  here — canonical owner is NMT-01 (planner D) at
  `docs/2.0.0/conventions/command-naming.md`; REN-07 only ensures no stale
  `docs/1.5.0` links point at it.
- depends_on: [REN-03, REN-04, REN-05]
- touches: [docs/**, README.md (root), expl/environment/**, docker/**,
  any md referencing docs/1.5.0 or old names]
- inputs: [this section §2-5, STATUS.md req. 18]
- outputs: [docs/2.0.0/** updated]
- acceptance:
  - `grep -rn "1\.5\.0\|Configurations" docs/ core/README.md` audited — only
    intentional historical mentions remain (documented list)
  - `grep -rn "INFO_OUT_PUT\|CORE_AUTO_START\|IS_APP_ACTIVE\|PERF_STATS_LOG" docker expl/environment` empty or only NEW names
  - command-naming doc existence is NMT-01's acceptance, not this step's
- size: one docs tree

### Step REN-08 — Rename-phase verification
- id: REN-08
- stage: tests
- title: Full verification + rename completeness audit
- goal: Run full build; audit greps proving zero `Configurations`-terminology
  remnants in code (allowlist: `core-version.properties`, unrelated words like
  "reconfiguration" in prose).
- depends_on: [REN-06, REN-07]
- touches: [plan/execution-management/STATUS.md evidence log]
- inputs: [all REN outputs]
- outputs: [verification evidence]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - audit grep outputs recorded in STATUS.md
- size: trivial

## 7. Sequencing (explicit)

```
REN-05 (version) ────────────── independent, any wave
REN-01 → REN-02 → {REN-03, REN-04} → REN-06 → REN-07 → REN-08
                                        └ REN-03 → REN-07
ALL FND-* steps depend_on REN-08 (hard gate — critic B4): no orientation step
        may run while any rename step is in flight.
FND-11 (expl/consumer-maven) is LAST overall: depends_on FND-10 + NET-04 —
        it is a separate Maven module outside core/pom.xml, invisible to the
        core build gate, so it needs its own verify command (see 01 §FND-11).
NET-01 (section 03) after FND-08b/FND-09a+FND-09b — see 03 §sequencing.
```

Conflict analysis: REN steps touch everything (import-wide, incl.
`docker/**`/`expl/environment/**` env literals in REN-03/07); FND steps touch
per-package. Running them concurrently guarantees merge conflicts → HARD
ordering: all REN-* DONE before any FND-* starts. Within REN: REN-01→02 strict;
REN-03/04 parallel-safe on main sources but both edit tests — keep sequential.
FND substeps may parallelize only where `touches` are disjoint AND all share
the REN-08 gate (see depends_on per step in section 01).

## 8. Open questions

- OQ-R1 RESOLVED in §1 (config `XModule` vs service `XxxControllerModule`).
- OQ-R2 RESOLVED by §2a NAMING DECISION: perf-module config POJO =
  `PerformanceTuningModule`; bare `PerformanceModule` belongs to the renamed
  stats-log config.
- OQ-R5: env-var prefix minimalism — NEEDS GATE CONFIRMATION (biggest judgment call).
- OQ-R6: `modules_secrets_managment` vs corrected `modules_secrets_management` —
  default corrected; confirm.
- OQ-R7: Are there env vars in `docs/` or consumer-facing docs beyond the parsed
  list (e.g. `APP_VERSION` set by CoreBootstrap not env)? Audit in REN-03.
