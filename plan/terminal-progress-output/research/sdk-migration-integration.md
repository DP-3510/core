# Research artifact — `sdk-migration-integration`

> Orchestrator persistence note: this artifact is a curated persistence of the read-only SDK research report, corrected with exact git facts already captured by the orchestrator. Paths use `CORE = /home/main/Projects/Repositories/own/sdks/core` and `SDK = /home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk`.

## 1. Mandate and scope

Research whether and how the SDK can be migrated and integrated enough to use the new core terminal progress tool while preserving existing uncommitted SDK work.

Required answers:

1. Exact SDK branch, uncommitted file state, and worktree safety.
2. Current dependency coordinates and package migration gap versus current core.
3. Count and categorize files/imports requiring migration, including Jackson 2 versus Jackson 3 and Spring Boot generation issues.
4. Exact L1 bootstrap phase sequence where progress milestones can be added.
5. Whether minimal progress-only migration is feasible or full compile migration is required.
6. Exact SDK verification commands and likely build blockers.
7. Documentation/test impact and risks planners must resolve.

Authorized roots inspected: `CORE` and `SDK` only. No secrets, foreign mailboxes, controller state, or other repositories were inspected. No files were modified and no git mutation occurred.

## 2. Confirmed facts with evidence

### 2.1 SDK branch, git state, and worktree safety

The SDK working checkout is on branch `feature/sdk-1.5.0-runtime-output-integration`, tracking `origin/feature/sdk-1.5.0-runtime-output-integration`. Evidence: `SDK/.git/HEAD:1`, `SDK/.git/config:27-30`.

Both local and locally recorded remote refs point to `ab48d25bbe64c131a1b856cbbf6d96c9e4748024`, whose message is `Expanded SDK usage documentation.`. Evidence: `SDK/.git/refs/heads/feature/sdk-1.5.0-runtime-output-integration:1`, `SDK/.git/refs/remotes/origin/feature/sdk-1.5.0-runtime-output-integration:1`, `SDK/.git/logs/HEAD:49-52`.

Exact orchestrator-captured `git status --porcelain=v1` on 2026-12-11 showed these pre-existing modified files:

- `.github/ISSUE_TEMPLATE/bug_report.yml`
- `CHANGELOG.md`
- `README.md`
- `docs/1.5.0/README.md`
- `docs/1.5.0/components/README.md`
- `docs/1.5.0/getting-started.md`
- `docs/1.5.0/integration/README.md`
- `docs/1.5.0/known-issues.md`
- `infra-plane-integration-sdk/pom.xml`

The visible diff already makes a coherent version/migration-debt amendment: SDK artifact version changed to `1.5.0-beta-01-SNAPSHOT` while documentation states that the legacy core dependency and Jackson/Spring generation migration remain deferred. Evidence examples:

- SDK POM version `1.5.0-beta-01-SNAPSHOT`: `SDK/infra-plane-integration-sdk/pom.xml:7-10`
- root README migration-debt warning: `SDK/README.md:14-23`
- changelog beta amendment/debt note: `SDK/CHANGELOG.md:5-20`
- versioned documentation debt note: `SDK/docs/1.5.0/README.md:15-22`
- integration guide debt note: `SDK/docs/1.5.0/integration/README.md:10-17`
- getting-started debt note: `SDK/docs/1.5.0/getting-started.md:3-6,20-24,44-51`

Worktree safety conclusion: unsafe for blind editing/broad rewrites, but safe for carefully scoped implementation after exact status/diff capture. Planners must require:

```bash
git -C /home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk status --short --branch
git -C /home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk diff --name-status
```

Do not checkout, clean, reset, wholesale reformat, or regenerate files. Edit POM/docs incrementally on top of existing user text. Never sweep pre-existing edits into implementation commits unless the user explicitly approves publication content and commit split.

### 2.2 Current SDK and core dependency coordinates

SDK artifact coordinates today:

```xml
<groupId>DP-3510-frameworks</groupId>
<artifactId>infra-plane-integration-sdk</artifactId>
<version>1.5.0-beta-01-SNAPSHOT</version>
```

Evidence: `SDK/infra-plane-integration-sdk/pom.xml:7-10`.

SDK direct core dependency today:

```xml
<groupId>DP-3510-frameworks</groupId>
<artifactId>core</artifactId>
<version>1.5.0-SNAPSHOT</version>
```

Evidence: `SDK/infra-plane-integration-sdk/pom.xml:64-69`.

SDK dependency-generation pins today: Spring Boot BOM `3.5.11` (`pom.xml:44-60`), explicit JUnit `5.12.2` (`pom.xml:48-50,76-81`), direct Jackson 2 `com.fasterxml.jackson.core:jackson-databind` (`pom.xml:71-74`).

Current core coordinates before this initiative are `io.github.dp-3510:core:1.5.0-beta-01-SNAPSHOT`; the initiative target is exactly `1.5.1-beta-01-SNAPSHOT`. Evidence: `CORE/core/pom.xml:8-11`, `CORE/plan/terminal-progress-output/PLAN.md:21`.

Current core uses Java 21, Spring Boot BOM `4.2.0`, optional `spring-boot-starter-webmvc`, Jackson 3 `tools.jackson.core:jackson-databind`, and package root `io.github.dp3510.core.*`. Evidence: `CORE/core/pom.xml:45-74,147-155`, `CORE/core/src/main/java/io/github/dp3510/core/main/CoreStarter.java:1`.

Core docs explicitly state old coordinate `DP-3510-frameworks:core`, new coordinate `io.github.dp-3510:core`, old package root `core.*`, and new package root `io.github.dp3510.core.*`. Evidence: `CORE/README.md:14-28`, `CORE/docs/1.5.0/migration.md:22-31`.

### 2.3 Migration gap and mixed-artifact hazard

Core documentation states old source imports do not compile against only the new artifact and there is no dual-package compatibility layer. Evidence: `CORE/docs/1.5.0/migration.md:41-50`.

It warns old and new artifacts can coexist as distinct Maven artifacts while owning independent static `ModuleManager` state, splitting environment, secrets, terminal ownership, modules, and lifecycle state. Evidence: `CORE/docs/1.5.0/migration.md:111-129`, shorter warning `CORE/README.md:119-124`.

Therefore:

1. SDK cannot use the new progress tool while depending on legacy core.
2. Changing only dependency coordinate without rewriting imports cannot compile.
3. Keeping both artifacts is not a valid shortcut because process-wide core/terminal state can split.
4. SDK package `infra_plane_integration_sdk` itself does not require a Java package rename for this migration.
5. User confirmed SDK artifact version alignment to `1.5.1-beta-01-SNAPSHOT`; whether SDK groupId remains `DP-3510-frameworks` or migrates to `io.github.dp-3510` remains a separate open publication/design question. The user-approved scope was migration to current core coordinates enough to use the tool, not necessarily SDK groupId migration.

### 2.4 Exact migration surface: files and imports

SDK production tree contains 22 `.java` files:

- 20 production files contain legacy `core.*` imports;
- 87 production legacy-core import statements exist;
- 7 production files contain Jackson 2 imports;
- 8 production Jackson 2 import statements exist;
- 2 production files have no core/Jackson imports and are migration-neutral: `configs/EndPointConfigurations.java`, `configs/InfrastructureConfigurations.java`.

SDK test tree contains 4 `.java` files:

- all 4 contain legacy `core.*` imports;
- 14 test legacy-core import statements exist;
- 1 test file contains 2 Jackson 2 imports.

Combined totals: 24 Java files contain legacy core imports; 101 legacy core import statements exist; 8 files contain Jackson 2 imports; 10 Jackson 2 import statements exist. Because every Jackson 2 file also has legacy core imports, the union is 24 Java files requiring migration.

Production legacy-core imports by file:

| Production file | Count |
| --- | ---: |
| `commands/status/L1AllCommandStatus.java` | 4 |
| `commands/status/InfrastructureStatusCommand.java` | 5 |
| `commands/main/L1HelpCommand.java` | 6 |
| `main/L1AppStarter.java` | 6 |
| `builders/env/configurations/InfrastructureConfigurationsBuilder.java` | 4 |
| `loaders/env/secrets/InfrastructureSecretsEnvLoader.java` | 6 |
| `loaders/env/secrets/VaultSecretsEnvLoader.java` | 6 |
| `loaders/L1DataLoadController.java` | 4 |
| `builders/L1ModuleBuilderController.java` | 4 |
| `tools/infra_plane/main/InfraPlaneAdapter.java` | 6 |
| `loaders/remote/secrets/InfrastructureSecretsLoader.java` | 6 |
| `tools/clients/HttpClientsFallbackHandler.java` | 3 |
| `tools/response_handlers/ResponseHandler.java` | 3 |
| `tools/infra_plane/request_builders/OwnedEntitesRequestsBuilder.java` | 5 |
| `tools/infra_plane/request_builders/AdditionlRequestsBuilder.java` | 4 |
| `tools/infra_plane/request_builders/AnyDataRequestsBuilder.java` | 4 |
| `tools/infra_plane/request_builders/RequestBodyValidator.java` | 2 |
| `setters/L1CommandSetter.java` | 4 |
| `commands/configurations_secrets_managment/LoadInfrastructureSecretsCommand.java` | 3 |
| `tools/infra_plane/recovery/DocumentsRecover.java` | 2 |

Test legacy-core imports:

| Test file | Count |
| --- | ---: |
| `InfrastructureConfigurationsBuilderTest.java` | 3 |
| `HttpClientsFallbackHandlerTest.java` | 3 |
| `InfrastructureSecretsEnvLoaderTest.java` | 5 |
| `RequestsBuilderContractTest.java` | 3 |

Import categories across main+test: `ProcessingResult` 24, `LogStatus` 21, `ModuleManager` 16, `SecretManager` 9, explicit configs 9, `Environment` 8, interfaces 5, terminal types 3, `Output` 2, `LogOutput` 1, `CoreStarter` 1, `VaultServerAdapter` 1, `HttpRequestSender` 1; total 101.

No fully-qualified non-import `core.*` uses, reflection strings, `scanBasePackages`, or `Class.forName` references were found in SDK source. The migration surface is import-based in Java source.

### 2.5 Jackson migration surface and compile/type conflicts

Production files with Jackson 2 imports: `InfraPlaneAdapter`, `InfrastructureSecretsLoader`, `ResponseHandler` (two), `OwnedEntitesRequestsBuilder`, `AnyDataRequestsBuilder`, `RequestBodyValidator`, `DocumentsRecover`. Test file: `RequestsBuilderContractTest` (two).

Current core exposes Jackson 3 types:

- `ModuleManager` imports/returns `tools.jackson.databind.ObjectMapper`: `CORE/core/src/main/java/io/github/dp3510/core/main/ModuleManager.java:9,335-346`;
- core creates `new ObjectMapper()` as basic tool: `CORE/core/src/main/java/io/github/dp3510/core/builders/ModuleBuilderController.java:137-149`;
- `VaultServerAdapter.fetchSecrets(...)` returns `ProcessingResult<tools.jackson.databind.JsonNode>`: `CORE/core/src/main/java/io/github/dp3510/core/tools/adapters/VaultServerAdapter.java:22-30,85-86`.

SDK `ResponseHandler` currently imports Jackson 2 `ObjectMapper` and assigns `ModuleManager.getObjectMapper()` to it. Evidence: `SDK/infra-plane-integration-sdk/src/main/java/infra_plane_integration_sdk/tools/response_handlers/ResponseHandler.java:5-6,65-68`. After only package migration this remains a compile error because core returns Jackson 3.

`InfrastructureSecretsLoader` uses Jackson 2 `JsonNode` with `VaultServerAdapter.fetchSecrets(...)`. Evidence: `SDK/.../InfrastructureSecretsLoader.java:5,76-80`; current core return type above.

Jackson 3 migration is not pure import rewrite. SDK production contains 10 `JsonNode.asText()` call sites, 1 `isTextual()`, 1 `isContainerNode()`, and 2 `elements()` call sites. Important locations: `InfrastructureSecretsLoader.java:35-42`, `ResponseHandler.java:69-78`, `AnyDataRequestsBuilder.java:50,108,276`, `RequestBodyValidator.java:16-21`, `DocumentsRecover.java:54-75`.

Expected Jackson 3 migration direction, confirmed by current core use of `asString()`: `asText()` -> `asString()`, `isTextual()` -> `isString()`, `isContainerNode()` -> `isContainer()`, `elements()` -> `values()`. Evidence: `CORE/core/src/main/java/io/github/dp3510/core/loaders/remote/secrets/NetworkSecretsLoader.java:82-87` plus Jackson migration references inspected by researcher.

### 2.6 Spring Boot and dependency-generation issues

SDK imports Spring Boot `3.5.11`; core imports Boot `4.2.0`. Core `SslSetter` compiles against Boot 4 package locations. Evidence: `CORE/core/src/main/java/io/github/dp3510/core/setters/SslSetter.java:4-14`.

Core migration documentation says Boot 3 consumers are not compatible with this integration surface and Jackson types are Jackson 3. Evidence: `CORE/docs/1.5.0/migration.md:52-73`.

SDK itself has no Spring imports, so Boot alignment is not the first compile blocker for SDK source. It is nevertheless dependency-generation debt and should be aligned or explicitly justified.

JUnit is generation-mismatched: SDK explicitly pins JUnit `5.12.2`; current core uses Boot-managed JUnit `6.1.3`. This is not necessarily a compile blocker but must be deliberate.

### 2.7 Exact L1 bootstrap phase sequence

`L1AppStarter.processing()` currently executes:

| Step | Behavior | Evidence |
| --- | --- | --- |
| 1 | Creates `CoreStarter(null, environment)` | `SDK/.../main/L1AppStarter.java:31-34` |
| 2 | Runs core bootstrap through `processingWithResult()` | `L1AppStarter.java:33-35` |
| 3 | If core startup fails, logs and returns | `L1AppStarter.java:36-39` |
| 4 | Logs `<=== L1 INFRA-PLANE-INTEGRATION-SDK STARTED ===>` | `L1AppStarter.java:41` |
| 5 | Checks `CORE_AUTO_START`; all later L1 startup inside gate | `L1AppStarter.java:43-60` |
| 6 | Builds L1 additional config modules | `L1AppStarter.java:43-45` |
| 7 | If config build fails, logs and returns | `L1AppStarter.java:46-49` |
| 8 | Runs `new L1CommandSetter().processing()` | `L1AppStarter.java:51` |
| 9 | Registers `infra-plane-adapter`; boolean ignored | `L1AppStarter.java:53` |
| 10 | Creates `L1DataLoadController` | `L1AppStarter.java:55` |
| 11 | Calls `loadEnvSecrets()`; result ignored | `L1AppStarter.java:56` |
| 12 | Calls `loadRemoteSecrets()`; result ignored | `L1AppStarter.java:57` |
| 13 | Logs L1 layer-end marker | `L1AppStarter.java:59` |
| 14 | Exceptions caught/logged; method remains void | `L1AppStarter.java:61-65` |

Nested module-builder sequence: build `InfrastructureConfigurations`, register it, register `infra-plane-response-parser`, return success. Evidence: `SDK/.../builders/L1ModuleBuilderController.java:28-47`.

Nested command registration: fetch terminal; if null, log and return; replace `$ help`/`$ all-stats`; register `$ infrastructure-stats`/`$ infr-stats`/`$ load-infr-secrets`. Evidence: `SDK/.../setters/L1CommandSetter.java:16-46`.

Nested secret loading: `loadEnvSecrets()` delegates to infrastructure env loader; `loadRemoteSecrets()` runs vault coordinate loader then infrastructure remote loader. Evidence: `SDK/.../loaders/L1DataLoadController.java:27-51`.

### 2.8 Bootstrap/progress architectural facts

`CoreBootstrap.start()` starts core first and only afterward initializes/starts terminal when requested. Evidence: `CORE/core/src/main/java/io/github/dp3510/core/main/CoreBootstrap.java:27-48`.

SDK documentation instead tells consumers to initialize terminal before `L1AppStarter` so commands can register. Evidence: `SDK/docs/1.5.0/integration/README.md:44-56`.

`L1CommandSetter` skips registration after logging if terminal is null. Evidence: `SDK/.../setters/L1CommandSetter.java:16-22`.

`L1AppStarter.processing()` is fixed to `void` by `LxAppStarterInt`. Evidence: `CORE/core/src/main/java/io/github/dp3510/core/interfaces/LxAppStarterInt.java:6-8`, `SDK/.../main/L1AppStarter.java:17,31`. A result-returning L1 API must be additive.

Existing L1 bootstrap does not propagate secret-loading failures: `loadEnvSecrets()` and `loadRemoteSecrets()` results are ignored. Evidence: `SDK/.../main/L1AppStarter.java:55-57`; controller methods `SDK/.../loaders/L1DataLoadController.java:27-51`. Progress completion/failure semantics are misleading unless this is resolved or explicitly preserved.

### 2.9 Feasibility of a “minimal” migration

Minimal progress-only integration is not feasible while keeping legacy core dependency.

Smallest correct migration sequence:

1. Capture user worktree state first.
2. Implement and verify core progress tool; bump/install core as `1.5.1-beta-01-SNAPSHOT`.
3. Update SDK core dependency to `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT`.
4. Rewrite `import core.` to `import io.github.dp3510.core.` in main/test sources.
5. Migrate Jackson dependency/imports and method renames.
6. Decide and document Boot/JUnit alignment.
7. Compile before adding progress behavior.
8. Add L1 progress integration as separate reviewed step.
9. Update tests/docs as separate logical steps and commit groups only after explicit approval.

### 2.10 Verification commands

SDK README documents:

```bash
cd infra-plane-integration-sdk
mvn clean verify
```

Evidence: `SDK/README.md:70-75`.

SDK CI uses:

```bash
mvn -B -ntp -f core-repo/core/pom.xml clean install -DskipTests
mvn -B -ntp -f infra-plane-integration-sdk/pom.xml clean verify
```

Evidence: `SDK/.github/workflows/ci.yml:32-36`.

Correct likely local sequence after core implementation:

```bash
# from CORE
mvn -B -ntp -f core/pom.xml clean install

# from SDK
mvn -B -ntp -f infra-plane-integration-sdk/pom.xml clean verify
```

The install step is required because target `1.5.1-beta-01-SNAPSHOT` is a local unpublished snapshot.

### 2.11 Current verification/build blockers

1. Dependency-resolution blocker: SDK declares legacy core coordinate; current core produces new coordinate/version.
2. Source package blocker: 101 legacy `core.*` imports across 24 Java files cannot compile against only new core.
3. Jackson type blocker: `ModuleManager.getObjectMapper()`/`VaultServerAdapter.fetchSecrets()` expose Jackson 3 types while SDK uses Jackson 2.
4. Jackson method blocker: `asText`, `isTextual`, `isContainerNode`, `elements` call sites need migration.
5. CI blocker: SDK CI checks out `DP-3510/core` without selecting matching branch/ref and cannot see unpublished purpose-branch progress implementation. Evidence: `SDK/.github/workflows/ci.yml:19-23`.
6. CI trigger limitation: SDK CI triggers only pushes/PRs targeting `main` plus manual dispatch. Evidence: `SDK/.github/workflows/ci.yml:3-8`.
7. Documentation command inconsistency: `SDK/CONTRIBUTING.md` and PR template incorrectly say `cd core && mvn clean verify` even though SDK project directory is `infra-plane-integration-sdk`. Evidence: `SDK/CONTRIBUTING.md:8-16,32-36`, `SDK/.github/PULL_REQUEST_TEMPLATE.md:13-17`.
8. No Maven build was run during research; compile blockers are static evidence-backed predictions.

### 2.12 Existing tests and test impact

SDK has exactly four test classes: `HttpClientsFallbackHandlerTest`, `InfrastructureConfigurationsBuilderTest`, `InfrastructureSecretsEnvLoaderTest`, `RequestsBuilderContractTest`. All import legacy core packages; `RequestsBuilderContractTest` also imports Jackson 2.

Regression coverage already exists for HTTP fallback ordering/reuse/no-client behavior, environment-driven configuration/remote-report regression, environment secrets loading/missing auth key, PUT contract, and token header ordering.

There is no `L1AppStarter` or bootstrap-progress test.

Static-state isolation is a risk: tests already mutate process-global `ModuleManager` state. Progress/bootstrap tests need explicit cleanup/reset discipline.

### 2.13 Documentation impact

Documentation already contains accurate warnings that migration is deferred. Those warnings become stale after migration and must be rewritten carefully without destroying user work:

- `SDK/README.md:14-23,62-68,80-100`
- `SDK/CHANGELOG.md:5-20`
- `SDK/docs/1.5.0/README.md:15-22,72-77`
- `SDK/docs/1.5.0/integration/README.md:8-17,34-38`
- `SDK/docs/1.5.0/getting-started.md:3-6,20-24,44-51`

Legacy imports remain in examples in root README, integration guide, getting started, and versioned docs quick start.

A documentation contradiction already exists: `docs/1.5.0/components/L1AppStarter.md` says step 1 is `new CoreStarter().processing()`, but implementation uses `new CoreStarter(null, environment).processingWithResult()`. Evidence: `SDK/docs/1.5.0/components/L1AppStarter.md:9-18`, `SDK/.../main/L1AppStarter.java:31-35`.

## 3. Implementation implications for planners

### 3.1 Required migration sequencing

Recommended minimal correct sequence:

1. Capture SDK user worktree state first.
2. Implement/verify core progress tool and bump core to `1.5.1-beta-01-SNAPSHOT`.
3. Install core locally.
4. Update SDK core dependency to `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT` and SDK artifact version to `1.5.1-beta-01-SNAPSHOT`.
5. Mechanically rewrite core imports.
6. Migrate Jackson dependency/imports/method calls.
7. Align Boot/JUnit deliberately; preferred plan alignment is core’s Boot 4.2.0 generation unless implementation evidence proves otherwise.
8. Compile before adding progress behavior.
9. Add L1 progress integration separately.
10. Update tests/docs as separate reviewed steps.

### 3.2 Progress milestone placement in L1

Natural L1 milestone decomposition:

1. L0 core bootstrap invocation started/completed.
2. L1 start marker reached.
3. L1 configuration modules built.
4. L1 terminal commands registered.
5. Infra-plane adapter registered.
6. L1 environment secrets loaded.
7. L1 remote secrets loaded.
8. L1 completion marker reached.

Because `CORE_AUTO_START=false` skips all L1-specific module/secret steps after the L1 started marker, progress must define whether that is immediate successful completion, skipped steps, or a separate partial bootstrap mode.

### 3.3 Architectural choices planners must make explicitly

1. Terminal ownership/order across consumer, `CoreBootstrap`, and L1 bootstrap.
2. Whether `L1AppStarter` gains additive `processingWithResult()`.
3. Failure semantics distinct from interruption red.
4. Whether L1 secret-loading failures become bootstrap failures or current ignore-and-continue behavior is preserved.
5. Whether absent terminal/command registration is warning skip, success, or failure.
6. Progress module ownership: SDK must call the core-owned progress abstraction, not implement its own ANSI/footer logic.
7. Fallback behavior must degrade exactly as core does in simple/non-interactive mode.

### 3.4 Worktree/publication safeguards

Implementation commits must be split so user-owned uncommitted edits are not swept in accidentally. Minimum logical commit groups if publication is later approved:

1. core progress implementation;
2. core version/build metadata;
3. core tests;
4. core documentation/examples;
5. SDK dependency/source migration;
6. SDK progress integration;
7. SDK tests;
8. SDK documentation migration/progress updates.

No commit/push/PR is approved yet.

## 4. Contradictions, risks, and open questions

### 4.1 Open product/design questions

1. Should SDK groupId remain `DP-3510-frameworks` or migrate to `io.github.dp-3510` in this initiative? User-approved scope proves only core dependency migration, not SDK groupId migration.
2. Should `docs/1.5.0/` remain current documentation tree, be updated in place, or be copied/renamed for a `1.5.1` line?
3. Should Boot and JUnit be fully aligned now, or is only Jackson migration mandatory for compile?
4. Should `L1AppStarter` gain result-returning `processingWithResult()` while preserving `processing()`?
5. Should L1 secret-loading failures become bootstrap failures, or is ignore-and-continue intentional?
6. Should absent terminal/command registration be warning skip, success, or failure?
7. How should progress represent `CORE_AUTO_START=false`?
8. What exact color/state should ordinary bootstrap failure use, distinct from interruption red?
9. Should L0 and L1 use one continuous combined progress bar or separate layer-scoped progress sessions?
10. Who owns terminal initialization in target architecture: consumer, `CoreBootstrap`, or L1 bootstrap?
11. How will CI obtain matching core `1.5.1-beta-01-SNAPSHOT` before publication?

### 4.2 Risks

1. User-work overwrite risk: files needing migration documentation edits are also pre-existing user-edited files.
2. Mixed-core static-state risk: using both artifacts can split terminal ownership, modules, secrets, environment, lifecycle.
3. Public API break: migrating SDK `JsonNode` signatures to Jackson 3 is a downstream API break for L2 services.
4. Hidden behavioral change in JSON parsing: tests must cover response parsing and Vault extraction, not only compilation.
5. Bootstrap progress honesty risk: current L1 ignores secret-loading failures and command-registration failure, so green 100% could falsely imply successful integration.
6. Terminal ordering risk: command registration requires pre-existing terminal, while core facade starts terminal after core startup.
7. CI reproducibility risk: SDK CI cannot resolve unpublished purpose-branch core progress implementation.
8. Static test contamination risk: `ModuleManager` is process-global.
9. Documentation truth risk: debt notes are currently accurate and must be removed/rewritten only after migration compiles and passes tests.
10. Wire-contract risk: HTTP `ProcessingResult` JSON compatibility with infra-plane should be proven by cross-process contract tests.

## 5. Sources inspected

### Initiative/core planning artifacts

- `CORE/plan/terminal-progress-output/PLAN.md`
- `CORE/plan/terminal-progress-output/STATUS.md`
- `CORE/plan/terminal-progress-output/research/core-terminal-integration.md`

### Core build/docs/source

- `CORE/core/pom.xml`, `CORE/README.md`, `CORE/docs/1.5.0/migration.md`, `CORE/.github/workflows/ci.yml`
- core bootstrap/starter/module manager/builders/loaders/config/interfaces/secrets/terminal/tools source listed in the core artifacts
- `CORE/core/src/main/resources/core-version.properties`

### SDK git metadata

- `SDK/.git/HEAD`, `SDK/.git/config`, branch/remote refs, reflogs
- exact orchestrator-captured `git status --porcelain=v1` listed above

### SDK build/docs

- `SDK/infra-plane-integration-sdk/pom.xml`
- `SDK/README.md`, `SDK/CHANGELOG.md`, `SDK/CONTRIBUTING.md`
- `SDK/.github/workflows/ci.yml`, `SDK/.github/PULL_REQUEST_TEMPLATE.md`, `SDK/.github/dependabot.yml`, `SDK/.gitignore`
- `SDK/docs/1.5.0/README.md`, `getting-started.md`, `integration/README.md`, `known-issues.md`, `components/L1AppStarter.md`

### SDK production source/tests

All 22 production `.java` files and all 4 test files were inspected or searched, including builders, commands, configs, loaders, `L1AppStarter`, setters, client fallback, infra-plane adapter/recovery/request builders, response handler, and tests.

### External Jackson references

- FasterXML Jackson 3 migration guide
- Jackson databind issue `#4879`, string/text rename
- Jackson core issue `#1401`, `isContainerNode()` rename
- Jackson databind PR `#4873`, `elements()` -> `values()` documentation
