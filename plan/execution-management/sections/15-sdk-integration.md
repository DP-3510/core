# Section 15 — SDK integration: infra-plane-integration-sdk migration to core 2.0.0

- Initiative: execution-management
- Scope: second target repo `/home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk`
- Status: DRAFT (planning)

## 1. Why this section exists

Core 2.0.0 is a **breaking, no-backward-compatibility** refactor (requirement 24). Three coupled refactors hit the SDK:

1. **Deep rename configs→modules** (requirements 3, 6): `core.configs.*` package → `core.modules.*` (name TBD by the rename step owner), `XConfigurations` → `XModule`, `...Builder` contracts, env var names, and terminal command names all renamed.
2. **Module-orientation mandate** (requirements 20–21): every core class gets a role-based interface (`interfaces/` + `Lx...Int`), concrete implementations get `Module` suffix, root classes move to a new `core` root dir, new registers for builders/modules, fixed non-replaceable root (terminal, progress bars, universal network adapter).
3. **Feature additions** the SDK may optionally adopt: execution framework (`EXE-01..EXE-17` steps), perf-module (`PERF-01..PERF-11`), new log tree + audit commands (`LOG-01..LOG-07`, `AUD-01..AUD-03`), network adapter move to its own `tools/network/` dir (`NET-01..NET-04`).

The SDK compiles against `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT` (`infra-plane-integration-sdk/pom.xml:71-75`) and imports **22 distinct core types** in main sources and **13** in tests (inventory in §3; counts verified by critic round 1). Every one of those imports is a migration touch point.

## 2. Confirmed decisions this section encodes

- SDK scope is IN (user, requirement-scope addendum): this initiative covers core + infra-plane-integration-sdk.
- No backward compatibility (req 24): the SDK migrates in place; no deprecation shims, no dual API support.
- Core version target: `2.0.0-beta-01-SNAPSHOT` (req 15) — SDK pom dependency and SDK artifact version bump accordingly (SDK pom version is currently `1.5.1-beta-01-SNAPSHOT`, `pom.xml:9`; proposed → `2.0.0-beta-01-SNAPSHOT`, mirroring core's coordinated snapshot line per `RELEASING.md` convention).
- SDK repo has a `plan/` convention (`plan/<slug>/{PLAN.md,STATUS.md,sections/,reviews/}` — see `plan/sdk-optimization/`, `plan/leftovers/`), so a durable SDK-side plan tree is created (see §6).
- Publication: version-named branch (req 23), commit split by concern; see `17-verification-publication.md`. Branch base RESOLVED (critic B1): both repos branch from `dev` HEAD — core `dev` (`295d4cd`) is 8 commits ahead of `main` (`40ebac2`) and contains the nested-progress-bars/current-run/strict-commands baseline this plan depends on; SDK `dev` (`eeacbaa`) likewise. SDK branch base must be `dev`, decided BEFORE SDK-01 (OQ-VER-1 closed).

## 3. Core-API touch-point inventory (evidence: grep over `src/main/java` and `src/test/java`)

### 3.1 Main sources (`infra-plane-integration-sdk/src/main/java/io/github/dp3510/infra_plane_integration_sdk/`)

| Core import | Usage sites | Migration risk |
|---|---|---|
| `core.main.ModuleManager` (13 files) | `L1AppStarter.java:13,26,32,47,63,77,81`; `L1ModuleBuilderController.java:5,19,25,37,40`; `L1CommandSetter.java:5,22`; `HttpClientsFallbackHandler.java:20-22,50-52`; `ResponseHandler.java:74`; `InfraPlaneAdapter.java:54-57`; builders/loaders constructors | HIGH — static getters/setters will be re-shaped by module-orientation (`getMainConfigurations`, `getAdditionalModules`, `addAdditionalModule`, `getEnvironment`, `getTerminal`, `getSecretManager`, `getObjectMapper`, `getCustomHttpClient`/`getDefaultHttpClient`/`getTrustEveryOneHttpClient`). Exact new names are owned by the core module-orientation step; SDK step consumes whatever lands. |
| `core.configs.MainConfigurations` (5 files) | `OwnedEntitesRequestsBuilder.java:7,19`; `AdditionlRequestsBuilder.java:6,18`; `BaseRequestsBuilder.java:9,19,25`; `AnyDataRequestsBuilder.java:7,19`; `InfraPlaneAdapter.java:13,31,54` | HIGH — package `configs`→`modules`, class likely `MainModule` or role-interface based; `IS_APP_ACTIVE`/`CORE_AUTO_START` flag access path may change. |
| `core.configs.VaultConfigurations` (4 files) | loaders/env + remote secrets loaders, `InfraPlaneAdapter` | HIGH — same rename. |
| `core.interfaces.LxAppStarterInt` | `main/L1AppStarter.java:8,21` | MEDIUM — Lx*Int interfaces redesigned into role contracts (`LxExecutableInt` etc.); `processing()`/`processingWithResult()` signatures likely preserved as the entry-point contract but names may change. |
| `core.interfaces.LxCommandInt`, `LxNonInteractiveCommandInt` | all 4 command classes | MEDIUM — command role interfaces redesigned; `void processing()` contract expected to survive. |
| `core.interfaces.LxTerminalProgress{Controller,Task,Int}Int` | `L1AppStarter.java:9-11,47-54` | MEDIUM — progress interfaces may gain role split; `TerminalProgressRunner` usage and anonymous `LxTerminalProgressTaskInt` must adapt. |
| `core.main.CoreStarter` | `L1AppStarter.java:12,41` | HIGH — root classes move to new `core` root dir + `Module` suffix; constructor/factory shape may change (registers introduced). |
| `core.terminal.Terminal` | `L1CommandSetter.java:6,22` + `placeCommand`/`replaceCommand` calls | MEDIUM — Terminal is FIXED root (non-replaceable) but class may be renamed `TerminalModule`/accessed via register; `placeCommand`/`replaceCommand` API likely stable. |
| `core.terminal.available_commands.status.AllStatusCommand`, `...main.HelpCommand` | `L1AllCommandStatus.java:6,11`; `L1HelpCommand` (delegates) | MEDIUM — command classes get `Module` suffix and/or move; `$ all-stats`/`$ help` names may change per command-naming table. |
| `core.tools.debugging.{ProcessingResult, LogOutput}` (22+1 files) | everywhere | LOW-MEDIUM — `ProcessingResult`/`LogStatus` are foundational; expected to survive rename, but package may move under new root/`tools` layout. `LogOutput.setSink` used in tests. |
| `core.tools.Environment` (7 files) | starters, builders, loaders | LOW — likely stable tool; verify package. |
| `core.secrets.SecretManager` (8 files) | `InfraPlaneAdapter`, request builders, secret loaders | MEDIUM — gets interface + `Module` suffix; accessor via `ModuleManager.getSecretManager()` may return interface type. |
| `core.tools.adapters.VaultServerAdapter` | `VaultSecretsEnvLoader`/`InfrastructureSecretsLoader` | MEDIUM — adapter rename/move. |
| `core.tools.other.HttpRequestSender` | `tools/clients/HttpClientsFallbackHandler` area / request path | HIGH — moves to dedicated `tools/network/` dir (req 10) AND gets module treatment; exact new FQN owned by `NET-01..NET-04` steps. |
| `core.tools.progress.TerminalProgressRunner` | `L1AppStarter.java:14,52` | MEDIUM — progress subsystem may be re-homed under new root. |
| `core.tools.Output` (2 files) | status commands | LOW-MEDIUM. |

### 3.2 Test sources

14 core imports across 10 test files; same categories as main plus `core.tools.progress.{TerminalProgressStatus,TerminalProgressState,TerminalProgressMode}` and `core.configs.{MainConfigurations,VaultConfigurations}` used to fabricate fixtures. `ModuleManager` static state is touched in 10 test files — restore discipline already exists (`@AfterEach` patterns; see §5 of `execution-lifecycle-current.md` research).

### 3.3 SDK-owned surface that may ALSO be renamed (open question OQ-SDK-1)

Requirement 37 says rename "inside core". The SDK has its own `configs/` package (`configs/InfrastructureConfigurations.java`, `configs/EndPointConfigurations.java`), `builders/env/configurations/InfrastructureConfigurationsBuilder.java`, `builders/L1ModuleBuilderController.buildAdditionalConfigModules()`, module key `"infrastructure-configurations"`, command group `commands/configurations_secrets_managment/`, and docs tree `docs/1.5.0/`. Two coherent options:

- **Option A (recommended): mirror the rename in SDK** — `configs/`→`modules/`, `InfrastructureConfigurations`→`InfrastructureModule`, `buildAdditionalConfigModules`→`buildAdditionalModules`, key `"infrastructure-module"`, group dir `modules_secrets_management`, docs `docs/2.0.0/`. Rationale: the "module" terminology is now the ecosystem abstraction; L2 consumers read these names; consistency beats minimal diff. Req 24's "no backward compatibility anywhere" supports it.
- **Option B: keep SDK-internal names** — migrate only what core forces. Smaller diff, but leaves a permanent terminology fork.

This section plans **Option A**; flagged as OQ-SDK-1 for orchestrator/user confirmation before SDK rename steps execute.

SDK env vars (`INFR_VAULT_SECRET_PATH`, `INFR_VAULT_SECRET_TOKEN`, `INFRASTRUCTURE_SERVER_*`, `IS_SERVICE`, `IS_SERVER`, `IS_CONNECTED_TO_INFRASTRUCTURE`, `HAS_REMOTE_CONFIG`, `REMOTE_CONFIG_*`, `HAS_REMOTE_SERVICE_REPORT`, `REMOTE_SERVICE_REPORT_NAME`, `APP_AUTH_CLEAR_KEY`, `APP_ACCESS_TOKEN` — see `loaders/` and `configs/`) are SDK-owned; core's env-var rename mandate does not reach them. OQ-SDK-2: whether SDK env names also adopt module terminology — default NO (they describe infrastructure endpoints/secrets, not the configs→modules concept).

## 4. Migration step decomposition (SDK repo)

Steps live in the SDK plan tree (§6) and are summarized here for cross-referencing. All `depends_on` ids are concrete core step ids from sections 01–14 (verified against `STATUS.md` step table after critic round 1).

### Step SDK-01 — Core-API impact map and rename ledger
- id: SDK-01
- stage: expl
- title: Produce the definitive core-2.0.0 API ledger the SDK must target
- goal: A single mapping table (old FQN → new FQN/signature) covering every core type in §3, extracted from the BUILT core 2.0.0-beta-01-SNAPSHOT jar (not from plan text), plus the final `ModuleManager` accessor names, `Lx*Int` role contracts, `CoreStarter` construction path, command names, and `tools/network/` sender FQN.
- depends_on: [REN-08, FND-10, NET-04] — rename verification, module-orientation audit, and network verification must all be DONE so the built 2.0.0-beta-01-SNAPSHOT artifact is final
- touches: [`infra-plane-integration-sdk/plan/execution-management-sdk/sections/sdk-api-ledger.md`] (plan artifact only; no production code)
- inputs: [core 2.0.0-beta-01-SNAPSHOT installed artifact or `core/target/classes`, §3 inventory of this section]
- outputs: [API ledger markdown in SDK plan tree]
- acceptance:
  - Every import in §3.1/§3.2 has a resolved new target or an explicit "removed/renamed to X" entry.
  - Ledger lists exact new signatures for `ModuleManager` getters used by SDK, `CoreStarter` entry point, `Terminal` accessor, progress runner/task contracts, `HttpRequestSender` new location, `SecretManager`/`VaultServerAdapter`/`AllStatusCommand`/`HelpCommand` new names.
- size: one analysis document

### Step SDK-02 — Module-orientation migration: starters, setters, builders, loader plumbing
- id: SDK-02
- stage: implementation
- title: Pin core 2.0.0-beta-01-SNAPSHOT and migrate L1 bootstrap chain to new core contracts
- goal: FIRST SDK commit bumps `infra-plane-integration-sdk/pom.xml` core dependency `1.5.1-beta-01-SNAPSHOT` → `2.0.0-beta-01-SNAPSHOT` (hardcoded version, no `core.version` property — the pom edit and the API migration MUST land in the same commit or the build breaks; critic B2). Then `L1AppStarter`, `L1ModuleBuilderController`, `L1CommandSetter`, `L1DataLoadController`, all loaders, and `InfraPlaneAdapter` compile against core 2.0.0 module-orientation APIs (`ModuleManager` new accessors, `CoreStarter` new construction, role interfaces, `Module`-suffixed terminals/commands).
- depends_on: [SDK-01]
- touches: [`src/main/java/.../main/L1AppStarter.java`, `builders/**`, `setters/**`, `loaders/**`, `tools/infra_plane/main/InfraPlaneAdapter.java`]
- inputs: [SDK-01 ledger, core `interfaces/` role contracts]
- outputs: [migrated bootstrap chain]
- acceptance:
  - `mvn -B -ntp -f infra-plane-integration-sdk/pom.xml -DskipTests compile` passes against the pom-pinned core `2.0.0-beta-01-SNAPSHOT` (no property overrides — the dependency bump is part of this step's first commit).
  - Bootstrap still emits `<=== L1 INFRA-PLANE-INTEGRATION-SDK STARTED ===>` / `... LAYER LOGS ENDS HERE ===>` MESSAGE markers and 6-step `TerminalProgressRunner` shape (or updated step count if core contract changes).
  - `ModuleManager` additional-module keys used by SDK are unchanged unless OQ-SDK-1 Option A renames them (then all producers/consumers updated atomically).
- size: one package group (bootstrap chain)

### Step SDK-03 — Request builders, response handler, HTTP clients migration
- id: SDK-03
- stage: implementation
- title: Migrate infra-plane request/response/HTTP-client code to renamed core types
- goal: `BaseRequestsBuilder` + 4 subclasses, `ResponseHandler`, `HttpClientsFallbackHandler`, secret loaders compile against `MainModule`/`VaultModule` (new names), new `SecretManager`/`VaultServerAdapter` types, and the `tools/network/` request sender.
- depends_on: [SDK-01, SDK-02 (shared `ModuleManager` accessor decisions)]
- touches: [`src/main/java/.../tools/infra_plane/request_builders/**`, `tools/response_handlers/ResponseHandler.java`, `tools/clients/HttpClientsFallbackHandler.java`, `loaders/**`]
- inputs: [SDK-01 ledger]
- outputs: [migrated request pipeline]
- acceptance:
  - No import of `core.configs.*`, `core.tools.other.HttpRequestSender`, or removed `Lx*Int` names remains in main sources.
  - `ProcessingResult`-based error style preserved; network call sites use the new typed-exception adapter API landed by `NET-01..NET-04` — SDK consumes, does not re-wrap.
  - `compile` passes.
- size: one package group (tools/)

### Step SDK-04 — Command surface migration
- id: SDK-04
- stage: implementation
- title: Migrate `$` commands to new core command contracts and names
- goal: `L1HelpCommand`, `L1AllCommandStatus`, `InfrastructureStatusCommand`, `LoadInfrastructureSecretsCommand` implement the new command role interface(s); command names follow the core command-naming table (renamed built-ins like `$ all-stats`/`$ help` referenced correctly).
- depends_on: [SDK-02]
- touches: [`src/main/java/.../commands/**`, `setters/L1CommandSetter.java`]
- inputs: [SDK-01 ledger incl. command-name table, core `terminal/available_commands` final names]
- outputs: [migrated commands]
- acceptance:
  - `L1CommandSetter` registers against final core command names; `$ help` replacement still works.
  - `compile` passes.
- size: one package group (commands/)

### Step SDK-05 — SDK-internal module rename (conditional on OQ-SDK-1 = Option A)
- id: SDK-05
- stage: implementation
- title: Rename SDK configs→modules terminology end-to-end
- goal: `configs/`→`modules/`, `InfrastructureConfigurations`→`InfrastructureModule`, `EndPointConfigurations`→`EndPointModule`, `InfrastructureConfigurationsBuilder`→`InfrastructureModuleBuilder`, `buildAdditionalConfigModules`→`buildAdditionalModules`, module key `"infrastructure-configurations"`→`"infrastructure-module"`, command group `configurations_secrets_managment`→`modules_secrets_management`, log messages "config modules"→"modules".
- depends_on: [SDK-02, SDK-03, SDK-04]
- touches: [`src/main/java/**` (rename domains), `src/test/java/**` references]
- inputs: [OQ-SDK-1 decision]
- outputs: [renamed SDK surface]
- acceptance:
  - `grep -rn "Configurations\|configurations" src/main/java` returns only intentional remnants (none expected under Option A).
  - `compile` + `test` pass.
- size: one rename concern across the artifact
- NOTE: if OQ-SDK-1 resolves to Option B, this step is descoped to a no-op record in STATUS.

### Step SDK-06 — SDK artifact version bump
- id: SDK-06
- stage: implementation
- title: Bump SDK artifact to 2.0.0-beta-01-SNAPSHOT
- goal: SDK `<version>` → `2.0.0-beta-01-SNAPSHOT`; CHANGELOG entry. The core dependency bump already landed in SDK-02's first commit (critic B2) — this step bumps only the SDK's own coordinates.
- depends_on: [SDK-02, SDK-03, SDK-04, SDK-05]
- touches: [`infra-plane-integration-sdk/pom.xml` (`<version>` only), `CHANGELOG.md`]
- inputs: [core `2.0.0-beta-01-SNAPSHOT` installed to local repo (`mvn -B -ntp -f core/pom.xml clean install`)]
- outputs: [updated pom version + changelog]
- acceptance:
  - `mvn -B -ntp -f infra-plane-integration-sdk/pom.xml clean verify` resolves core 2.0.0-beta-01-SNAPSHOT and passes.
- size: one file concern

### Step SDK-07 — Test suite migration and ModuleManager state-restore audit
- id: SDK-07
- stage: tests
- title: Migrate all SDK tests to new core APIs and fixtures
- goal: All 13 test classes compile/pass: fixture configs become modules, `ModuleManager` restore in `@AfterEach` covers any new typed-module registrations SDK tests add, `LogOutput.setSink` capture still works under new logging tree.
- depends_on: [SDK-02..SDK-06]
- touches: [`src/test/java/**`]
- inputs: [SDK-01 ledger, existing test conventions]
- outputs: [green test suite]
- acceptance:
  - `mvn -B -ntp -f infra-plane-integration-sdk/pom.xml clean verify` green (includes jacoco report phase).
  - No test leaves `ModuleManager` additional/typed modules or `IS_APP_ACTIVE`-style flags mutated (restore verified by a second consecutive test run staying green).
- size: one test tree

### Step SDK-08 — SDK docs + examples refresh (conditional)
- id: SDK-08
- stage: docs
- title: Update SDK docs tree for 2.0.0
- goal: `docs/1.5.0/` → `docs/2.0.0/` (only actual docs kept, dir = version per core convention); update component docs for renamed classes, new core integration points, new command names; add consumer example of L1 bootstrap + infra adapter usage.
- depends_on: [SDK-05, SDK-06]
- touches: [`docs/**`, `README.md` links if they reference docs paths]
- inputs: [core docs/2.0.0 conventions from DOC-* steps]
- outputs: [updated docs tree]
- acceptance:
  - No stale `1.5.0` references remain; every renamed class has a doc entry or is removed from docs.
- size: one docs tree

### Step SDK-09 — SDK publication
- id: SDK-09
- stage: implementation (publication stage per pipeline)
- title: Commit split and push on version-named branch
- goal: SDK commits land on version-named branch (e.g. `2.0.0-beta-01`) in dependency order; push only at approved publication point. Commit split mirrors core: sdk-migration (API adaptation), sdk-rename (if Option A), sdk-tests, sdk-docs, sdk-version.
- depends_on: [SDK-07, SDK-08, PUB-01]
- touches: [git only]
- inputs: [17-verification-publication.md §4]
- outputs: [branch + commits + push record in SDK STATUS.md]
- acceptance:
  - Each commit builds (`compile` at minimum; final commit `verify` green).
  - No commit to `main`/`dev` without explicit approval.
- size: publication step

## 5. Sequencing and parallelism

- SDK-01 is the hard gate: nothing migrates until the real 2.0.0 API surface exists. It can start drafting against plan text but MUST be re-verified against the built artifact. SDK branch `2.0.0-beta-01` is cut from SDK `dev` HEAD BEFORE SDK-01 starts (OQ-VER-1 resolved).
- SDK-02 (which carries the core-dependency pom bump in its first commit) → {SDK-03, SDK-04} can parallelize after SDK-01 (disjoint `touches`); SDK-05 after all three; SDK-06/07/08 serial; SDK-09 last after PUB-01.
- Core-side coupling: SDK work cannot finish before core's rename + module-orientation + network steps are DONE (SDK-01 gate: REN-08, FND-10, NET-04) and `mvn -B -ntp -f core/pom.xml clean install` has produced the 2.0.0-beta-01-SNAPSHOT artifact locally. Record the core commit hash consumed in SDK STATUS.md.

## 6. SDK-side plan tree (created by this planning initiative)

Created at `/home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk/plan/execution-management-sdk/`:

```text
plan/execution-management-sdk/
├── PLAN.md        # compact master plan: goal, scope link to core plan, step table SDK-01..09
├── STATUS.md      # live state, verification log, publication record
└── sections/
    └── sdk-api-ledger.md   # filled by SDK-01
```

Rationale: the SDK migration is a full-artifact refactor with its own review/verification/publication lifecycle; the repo already uses this convention (`plan/sdk-optimization`, `plan/leftovers`). The core `execution-management` PLAN.md remains the single authority for the initiative; the SDK PLAN.md references it and owns only SDK-execution detail.

## 7. Open questions

- **OQ-SDK-1**: Option A vs B for SDK-internal configs→modules rename (§3.3). Planner recommends A.
- **OQ-SDK-2**: SDK env var names — default keep as-is.
- **OQ-SDK-3**: Does the SDK adopt the new execution framework (EXE-01..EXE-17) for its own loaders/commands? Default NO — out of scope; SDK remains L1 bootstrap + adapter. Consumers (L2) adopt execution.
- **OQ-SDK-4**: SDK docs tree rename to `docs/2.0.0/` — assumed yes for consistency (SDK-08); confirm.
- **OQ-SDK-5**: Exact new names for `ModuleManager` accessors, `CoreStarter`, root-dir classes — resolved by SDK-01 ledger, not guessed here.
