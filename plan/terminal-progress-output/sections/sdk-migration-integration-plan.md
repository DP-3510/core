# Section plan — SDK migration and L1 progress integration

- initiative: `terminal-progress-output`
- ownership: SDK migration to current core, L1 progress integration, SDK verification/docs impact, cross-repository sequencing, publication safeguards
- `CORE`: `/home/main/Projects/Repositories/own/sdks/core`
- `SDK`: `/home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk`
- status: detailed planner-owned section for master-plan assembly

This section is aligned with the core-owned decisions in `sections/core-progress-architecture.md` and `sections/core-bootstrap-versioning-verification.md`, especially the exact `TerminalProgressController` / `TerminalProgressRunner` API shape, one-active-session rule, static bootstrap milestone model, and distinct `FAILED` versus `INTERRUPTED` visual semantics.

## 1. Confirmed decisions

1. **Migrate the SDK now; no progress-only shortcut.** The new progress API exists only in migrated `io.github.dp-3510:core` / `io.github.dp3510.core.*`. The SDK cannot use it while depending on legacy `DP-3510-frameworks:core` or while compiling legacy `core.*` imports. Keeping both artifacts is forbidden because each copy owns independent static `ModuleManager` state (`CORE/docs/1.5.0/migration.md:111-129`).
2. **SDK groupId stays unchanged.** Keep `DP-3510-frameworks:infra-plane-integration-sdk` and change only the version to exactly `1.5.1-beta-01-SNAPSHOT`. This is the justified minimal scope: the user approved migration to current core and exact version alignment, not a second public SDK groupId break. Reconsider only in a later publication-coordinate initiative.
3. **Core dependency is exact.** The SDK POM must depend on `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT` and no other core artifact.
4. **Dependency generation aligns with core.** Spring Boot BOM becomes `4.2.0`; Jackson becomes direct `tools.jackson.core:jackson-databind` managed by that BOM; the explicit JUnit `5.12.2` pin is removed so Boot manages JUnit `6.1.3`; Surefire becomes `3.6.1`, matching core. SDK has no production Spring imports, but this is still the correct dependency-generation alignment because core exposes Jackson 3 types and documents Boot 4 as its integration generation (`CORE/docs/1.5.0/migration.md:52-73`).
5. **Compile migration is completed before progress integration.** The first migrated SDK build must compile and pass existing tests with zero progress calls/imports. Progress wiring is a separate reviewed step.
6. **L0 and L1 use separate sequential layer-scoped progress sessions.** Core owns and finalizes the L0 session inside `CoreStarter`. SDK starts an L1 session only after successful L0 completion. There is no nested or continuous cross-layer bar and therefore no violation of the core controller's one-active-session rule.
7. **L1 uses the core `TerminalProgressRunner` contract.** SDK code must not implement ANSI, cursor control, footer geometry, rendering fallback, color logic, or its own progress runner. It composes the core-owned runner/task abstraction with an anonymous task class.
8. **`L1AppStarter` gains additive `processingWithResult()` and preserves void `processing()`.** The additive method is required, not optional: it exposes the honest aggregate bootstrap result that the runner naturally returns, while `LxAppStarterInt.processing()` remains source-compatible. The void method delegates to `processingWithResult()` and ignores the returned object after its normal logging side effect.
9. **Secret-loading result ignoring stops at the result/progress boundary, without changing control-flow order.** L1 still invokes environment-secret loading and then remote-secret loading in the existing order, even if the first fails, but captures both results. If either failed, the task returns an unsuccessful result at the end and the runner finalizes progress as `FAILED`, not green-successful and never `INTERRUPTED`.
10. **Absent terminal registration is warning-skipped and non-fatal.** Non-interactive library use is valid. If no terminal exists, command registration is explicitly skipped with a successful warning result; it does not by itself make L1 bootstrap failed. An exception/error during registration is a failed milestone but does not alter the existing continuation order.
11. **Docs remain in `docs/1.5.0/`.** This matches the core documentation-tree decision: the tree documents the coordinated unreleased `1.5.x` beta line, now at `1.5.1-beta-01-SNAPSHOT`. Do not copy/rename the tree.
12. **No publication is approved.** No commit, push, branch publication, pull request, merge, tag, release, or direct `main` commit is authorized by this plan.

## 2. Exact SDK migration scope

### 2.1 Maven coordinate and dependency edits

Current user-edited SDK POM facts (`SDK/infra-plane-integration-sdk/pom.xml`):

- SDK artifact: `DP-3510-frameworks:infra-plane-integration-sdk:1.5.0-beta-01-SNAPSHOT` at lines 7-10;
- legacy core dependency: `DP-3510-frameworks:core:1.5.0-SNAPSHOT` at lines 64-69;
- Spring Boot `3.5.11`, JUnit `5.12.2`, and direct Jackson 2 at lines 44-81.

Target coordinate:

```xml
<groupId>DP-3510-frameworks</groupId>
<artifactId>infra-plane-integration-sdk</artifactId>
<version>1.5.1-beta-01-SNAPSHOT</version>
```

Target direct core dependency:

```xml
<dependency>
    <groupId>io.github.dp-3510</groupId>
    <artifactId>core</artifactId>
    <version>1.5.1-beta-01-SNAPSHOT</version>
</dependency>
```

Exact POM edit list:

1. Change SDK `<version>` to `1.5.1-beta-01-SNAPSHOT`; do not change SDK `<groupId>` or `<artifactId>`.
2. Replace the legacy core dependency with the exact target dependency above.
3. Change `<spring-boot.version>` from `3.5.11` to `4.2.0`.
4. Replace `com.fasterxml.jackson.core:jackson-databind` with `tools.jackson.core:jackson-databind`; keep it direct because SDK public APIs expose `JsonNode`, but do not hardcode a version. Core documentation identifies the Boot-managed Jackson line as `3.1.8`.
5. Remove the `<junit.version>5.12.2</junit.version>` property and remove `<version>${junit.version}</version>` from `org.junit.jupiter:junit-jupiter`; Boot then manages JUnit `6.1.3`.
6. Change `maven-surefire-plugin` from `3.2.5` to `3.6.1` to match core's test-runner generation.
7. Keep Java 21 and the existing compiler/release configuration unchanged.
8. Do not otherwise modernize plugins, add enforcer rules, add a Jackson 2 bridge, add relocation metadata, or keep mixed core artifacts.

### 2.2 Exact source migration surface

SDK production has 22 Java files; 20 contain legacy core imports. SDK tests have 4 Java files; all 4 contain legacy core imports. Combined: **24 Java files and 101 legacy core import statements**. Eight files contain ten Jackson 2 import statements; because every Jackson 2 file also has legacy core imports, the union remains exactly those 24 files. Evidence: `research/sdk-migration-integration.md:103-157` and planning-time grep confirmation.

Production files, relative to `SDK/infra-plane-integration-sdk/src/main/java/infra_plane_integration_sdk/`:

| File | legacy core imports | Jackson/type risk |
| --- | ---: | --- |
| `commands/status/L1AllCommandStatus.java` | 4 | none |
| `commands/status/InfrastructureStatusCommand.java` | 5 | none |
| `commands/main/L1HelpCommand.java` | 6 | none |
| `main/L1AppStarter.java` | 6 | later progress integration |
| `builders/env/configurations/InfrastructureConfigurationsBuilder.java` | 4 | none |
| `loaders/env/secrets/InfrastructureSecretsEnvLoader.java` | 6 | none |
| `loaders/env/secrets/VaultSecretsEnvLoader.java` | 6 | none |
| `loaders/L1DataLoadController.java` | 4 | none |
| `builders/L1ModuleBuilderController.java` | 4 | none |
| `tools/infra_plane/main/InfraPlaneAdapter.java` | 6 | Jackson 2 `JsonNode`, public API type |
| `loaders/remote/secrets/InfrastructureSecretsLoader.java` | 6 | Jackson 2 `JsonNode`, one `asText()`, core Vault generic type |
| `tools/clients/HttpClientsFallbackHandler.java` | 3 | none |
| `tools/response_handlers/ResponseHandler.java` | 3 | Jackson 2 `JsonNode` + `ObjectMapper`, three `asText()` calls |
| `tools/infra_plane/request_builders/OwnedEntitesRequestsBuilder.java` | 5 | Jackson 2 `JsonNode`, public API type |
| `tools/infra_plane/request_builders/AdditionlRequestsBuilder.java` | 4 | none |
| `tools/infra_plane/request_builders/AnyDataRequestsBuilder.java` | 4 | Jackson 2 `JsonNode`, three `asText()` calls |
| `tools/infra_plane/request_builders/RequestBodyValidator.java` | 2 | Jackson 2 `JsonNode`, `isContainerNode()`, `isTextual()`, `asText()` |
| `setters/L1CommandSetter.java` | 4 | later result API |
| `commands/configurations_secrets_managment/LoadInfrastructureSecretsCommand.java` | 3 | none |
| `tools/infra_plane/recovery/DocumentsRecover.java` | 2 | Jackson 2 `JsonNode`, two `asText()` and two `elements()` calls |

Test files, relative to `SDK/infra-plane-integration-sdk/src/test/java/infra_plane_integration_sdk/`:

| File | legacy core imports | Jackson imports |
| --- | ---: | --- |
| `InfrastructureConfigurationsBuilderTest.java` | 3 | none |
| `HttpClientsFallbackHandlerTest.java` | 3 | none |
| `InfrastructureSecretsEnvLoaderTest.java` | 5 | none |
| `RequestsBuilderContractTest.java` | 3 | `JsonNode` + `ObjectMapper` |

Migration-neutral production files: `configs/EndPointConfigurations.java` and `configs/InfrastructureConfigurations.java`.

No non-import fully-qualified `core.*` use, reflection string, `scanBasePackages`, or `Class.forName` reference was found in SDK source (`research/sdk-migration-integration.md:157`).

### 2.3 Exact mechanical substitutions

In Java source only:

```text
import core.  ->  import io.github.dp3510.core.
import com.fasterxml.jackson.databind.JsonNode;      ->  import tools.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;  ->  import tools.jackson.databind.ObjectMapper;
```

Jackson method migrations:

```text
.asText()          ->  .asString()
.isTextual()       ->  .isString()
.isContainerNode() ->  .isContainer()
.elements()        ->  .values()
```

Exact current old-method call sites:

- `InfrastructureSecretsLoader.java:41` — `value.asText()`;
- `ResponseHandler.java:70,71,78` — three `asText()` calls;
- `AnyDataRequestsBuilder.java:50,108,276` — three `id.asText()` calls;
- `RequestBodyValidator.java:20` — `isContainerNode()`, `isTextual()`, and `asText().isEmpty()`;
- `DocumentsRecover.java:61,75` — two `asText()` calls; `DocumentsRecover.java:63,69` — two `elements()` calls.

The import rewrite may be scripted only when anchored to `src/main/java` and `src/test/java`. Jackson method edits must be reviewed file-by-file. Do not rewrite documentation in the same mechanical step and do not rename the SDK package `infra_plane_integration_sdk`.

### 2.4 Non-mechanical type/API risks

1. `ModuleManager.getObjectMapper()` in migrated core returns `tools.jackson.databind.ObjectMapper` (`CORE/core/src/main/java/io/github/dp3510/core/main/ModuleManager.java:335-346`), so `ResponseHandler` cannot merely keep a Jackson 2 import.
2. `VaultServerAdapter.fetchSecrets(...)` returns `ProcessingResult<tools.jackson.databind.JsonNode>` (`CORE/core/src/main/java/io/github/dp3510/core/tools/adapters/VaultServerAdapter.java:22-30,85-86`), so `InfrastructureSecretsLoader` generics must migrate as one type system.
3. `JsonNode` is part of SDK public signatures in `InfraPlaneAdapter`, request builders, `ResponseHandler`, and `DocumentsRecover`. Migrating it is a downstream source/API break for L2 services. Document it; do not hide it behind a dual Jackson bridge.
4. Behavior of the renamed string/container/iteration methods must be covered by fixture tests. Core itself already uses `asString()` (`CORE/core/src/main/java/io/github/dp3510/core/loaders/remote/secrets/NetworkSecretsLoader.java:81-88`).
5. The compiler uses `-Xlint:all -Werror`. Fix only migration-caused warnings; do not use this initiative for unrelated cleanup.
6. Live infra-plane cross-process verification is outside the two authorized repositories. Fixture/contract tests are in scope; live server verification remains an operational follow-up.

## 3. Mandatory implementation ordering

1. Finish and independently review core progress implementation, core bootstrap integration, core version `1.5.1-beta-01-SNAPSHOT`, and core verification.
2. Install core locally:
   ```bash
   cd /home/main/Projects/Repositories/own/sdks/core && mvn -B -ntp -f core/pom.xml clean install
   ```
3. Recapture/compare SDK pre-existing user edits before any SDK edit.
4. Migrate the SDK POM.
5. Migrate all 24 Java files and Jackson types/methods.
6. Run compile-first SDK verification with no progress integration present.
7. Add migration regression tests.
8. Add the additive L1 result API and runner-based progress integration.
9. Add L1 result/progress tests.
10. Transform docs incrementally.
11. Run final cross-repository verification.
12. Only then consider the separately approved publication gate.

Reviewer gate: a migration diff containing progress calls/imports is not a valid compile-first migration step. A progress diff built before the exact core artifact is locally installed is not a valid SDK progress step.

## 4. L1 progress composition and exact behavior

### 4.1 Exact core API to use

Use the core-approved contracts from `sections/core-progress-architecture.md`:

- `TerminalProgressController.fetchOrCreate()`;
- `new TerminalProgressRunner(controller)`;
- `runner.processing(String name, int totalSteps, LxTerminalProgressTaskInt task)`;
- inside the anonymous task, `LxTerminalProgressInt.step()` after each completed/attempted milestone.

Exact progress session name: **`l1-bootstrap`**.

Do not instantiate or implement `LxTerminalProgressRendererInt` in the SDK. Do not call `System.out` for progress. Do not emit ANSI or cursor-control sequences from SDK code. Renderer choice remains core-owned.

### 4.2 Layer sequencing

`L1AppStarter.processingWithResult()` must first execute core bootstrap exactly as today:

```java
CoreStarter coreStarter = new CoreStarter(null, environment);
ProcessingResult<Boolean> coreStartResult = coreStarter.processingWithResult();
```

If `coreStartResult` is unsuccessful, return the high-level core failure result and do not start L1 progress. Only after successful core startup create/fetch the progress controller and invoke the L1 runner. This makes the sessions strictly sequential: core's `core-bootstrap` session finishes before `l1-bootstrap` starts.

### 4.3 Static six-step milestone model

Use static total **6**, consistent with the core bootstrap static-superset model:

| Step | Milestone | When `step()` is called |
| ---: | --- | --- |
| 1 | L1 start marker reached | after `<=== L1 INFRA-PLANE-INTEGRATION-SDK STARTED ===>` is emitted |
| 2 | L1 additional configuration modules attempted | after `L1ModuleBuilderController.buildAdditionalConfigModules()` returns, including when it returns failure |
| 3 | L1 terminal command registration attempted/skipped | after `L1CommandSetter.processingWithResult()` returns, including warning skip |
| 4 | infra-plane adapter registration attempted | after `ModuleManager.addAdditionalModule(...)` returns or an existing valid adapter is recognized |
| 5 | L1 environment-secret loading attempted | after `L1DataLoadController.loadEnvSecrets()` returns |
| 6 | L1 remote-secret loading attempted | after `L1DataLoadController.loadRemoteSecrets()` returns |

When `CORE_AUTO_START=false`, the task returns success immediately after step 1. The runner's normal completion forces the final bar to 100%, exactly as the approved core bootstrap model does after its early auto-start exit. Interpretation: 100% means the configured bootstrap path finalized successfully, not that disabled optional steps executed.

The total is 6 rather than 7 because remote-secret loading is the final substantive L1 operation. The layer-end marker is an operator boundary log, not independent work, and the runner itself emits the final progress state after task completion. Adding a marker-only step would create cosmetic progress without improving honesty.

Failure advancement rule: if a phase returns failure rather than throwing, call `step()` first because the attempt completed, then propagate/record failure. If an exception escapes before a phase returns, do not advance that phase; runner failure finalization occurs at the last completed milestone.

### 4.4 Failure, interruption, and fallback semantics

Use the core visual/semantic contract exactly:

- successful completion is green at 100%;
- sticky interruption is red for `#` cells and numeric percent;
- `FAILED` is not interruption-red: core keeps progress cells green and numeric percent yellow while the error `ProcessingResult` prefix/message communicates failure;
- SDK must call/return failure normally through the runner and must never misuse `interrupt()` for ordinary failure;
- L1 bootstrap is not made interruptible through `$ interrupt`; existing `$ interrupt` semantics are unchanged;
- non-TTY/simple rendering is core's `SimpleTerminalProgressRenderer` concern and must not change L1 business behavior.

Do not build an SDK-side fallback if the progress controller or runner itself fails. Core bootstrap already relies on the same core progress module; an unexpected controller/runner failure is an integration error and must be returned/escalated, not hidden by a parallel SDK progress implementation. Ordinary absence of a TTY is not a controller failure and is already handled by core renderer selection.

## 5. Exact L1 API behavior

### 5.1 `L1AppStarter`

Add:

```java
public ProcessingResult<Boolean> processingWithResult()
```

Keep:

```java
public void processing() {
    processingWithResult();
}
```

Do not change `LxAppStarterInt` and do not deprecate the interface-required void method.

Exact behavior:

1. Run `new CoreStarter(null, environment).processingWithResult()` before creating L1 progress.
2. If core startup fails, return `ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to start core layer.", false)`.
3. After core startup succeeds, fetch `TerminalProgressController` through `TerminalProgressController.fetchOrCreate()`.
4. If controller fetch fails, return `ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to initialize terminal progress controller.", false)`. Do not implement a fallback in SDK.
5. Invoke `new TerminalProgressRunner(controller).processing("l1-bootstrap", 6, new LxTerminalProgressTaskInt() { ... })` with an anonymous class, not a lambda.
6. Inside the task:
   - emit the existing L1 start marker, then step 1;
   - if `CORE_AUTO_START=false`, return `ProcessingResult.success(LogStatus.MESSAGE, "L1 bootstrap completed successfully. Full bootstrap is disabled.", true)` and let the runner force completion;
   - build L1 config modules, step 2, and if failed return `ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to build L1 additional config modules.", false)` immediately, preserving the existing early return;
   - invoke `new L1CommandSetter().processingWithResult()`, capture it, then step 3;
   - invoke `ModuleManager.addAdditionalModule("infra-plane-adapter", new InfraPlaneAdapter())`, capture the boolean, then step 4;
   - invoke `loadEnvSecrets()`, capture it, then step 5;
   - invoke `loadRemoteSecrets()`, capture it, then step 6;
   - emit the existing L1 layer-end marker when this point is reached;
   - return success only if every required result succeeded or was an allowed skip.
7. Adapter registration honesty: `false` from `addAdditionalModule` is failure unless `ModuleManager.getAdditionalModules("infra-plane-adapter") instanceof InfraPlaneAdapter` is true. For an already registered valid adapter, emit `ProcessingResult.success(LogStatus.WARNING, "The infra-plane adapter is already registered.", true)` and treat registration as idempotently satisfied. For a missing/wrong-type adapter, emit `ProcessingResult.error(LogStatus.ERROR, "Failed to register the infra-plane adapter.")` and treat registration as failed.
8. Terminal registration honesty: absent terminal is an allowed warning skip. An unsuccessful registration result other than that explicit skip is a failed milestone.
9. Secret honesty: capture both loader results. If either failed, or adapter/registration failed, return `ProcessingResult.error(LogStatus.ERROR, "L1 bootstrap completed with failed integration steps.", false)` after the same attempt sequence. The runner then finalizes progress as `FAILED`.
10. Full success returns `ProcessingResult.success(LogStatus.MESSAGE, "L1 bootstrap completed successfully.", true)`.
11. Exceptions inside the task are caught according to DP-3510 style and returned as `ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting L1AppStarter.", e)`. Because the task returns an unsuccessful result, the runner finalizes failure through its normal contract. Do not throw across the boundary.

### 5.2 `L1CommandSetter`

Add:

```java
public ProcessingResult<Boolean> processingWithResult()
```

Keep void `processing()` as a delegating compatibility/entry method.

Exact behavior:

1. Fetch `ModuleManager.getTerminal()`.
2. If terminal is null, return `ProcessingResult.success(LogStatus.WARNING, "Terminal module is null. L1 terminal command registration was skipped.", false)`.
3. If terminal exists, perform exactly the current registrations:
   - replace `$ help` with `L1HelpCommand`;
   - replace `$ all-stats` with `L1AllCommandStatus`;
   - place `$ infrastructure-stats` and `$ infr-stats`;
   - place `$ load-infr-secrets`.
4. Return `ProcessingResult.success(LogStatus.INFO, "L1 terminal commands were registered.", true)` after the terminal API calls have been invoked. Because terminal `placeCommand`/`replaceCommand` return void, this means invocation through the existing API, not external validation of every command.
5. Catch exceptions into `ProcessingResult.error(LogStatus.EXCEPTION, "Exception while setting L1 terminal commands.", e)`.

## 6. Pre-existing SDK user edits: exact preservation protocol

The authoritative baseline is `research/sdk-preexisting-worktree-capture.txt`. At planning time, SDK is on `feature/sdk-1.5.0-runtime-output-integration` with exactly nine user-owned modified files:

- `.github/ISSUE_TEMPLATE/bug_report.yml`
- `CHANGELOG.md`
- `README.md`
- `docs/1.5.0/README.md`
- `docs/1.5.0/components/README.md`
- `docs/1.5.0/getting-started.md`
- `docs/1.5.0/integration/README.md`
- `docs/1.5.0/known-issues.md`
- `infra-plane-integration-sdk/pom.xml`

Mandatory safeguards:

1. Before editing, run:
   ```bash
   git -C /home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk status --short --branch
   git -C /home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk diff --name-status
   ```
   Persist output in `CORE/plan/terminal-progress-output/research/sdk-preimplementation-worktree-capture.txt` or another orchestrator-approved evidence location.
2. If the modified-file list differs, stop before editing and escalate. Do not inspect unrelated content beyond the status/name list needed for the safety decision.
3. If the list matches exactly, capture a backup patch of only those known non-secret documentation/POM files:
   ```bash
   git -C /home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk diff --binary -- \
     .github/ISSUE_TEMPLATE/bug_report.yml CHANGELOG.md README.md \
     docs/1.5.0/README.md docs/1.5.0/components/README.md \
     docs/1.5.0/getting-started.md docs/1.5.0/integration/README.md \
     docs/1.5.0/known-issues.md infra-plane-integration-sdk/pom.xml \
     > /home/main/Projects/Repositories/own/sdks/core/plan/terminal-progress-output/research/sdk-user-edits-preimplementation.patch
   ```
4. Never `checkout`, `clean`, `reset`, broadly regenerate, or wholesale reformat SDK files. Edit the current working tree incrementally.
5. Preserve user-added structure and historical narrative. Replace only statements that become false after migration and examples/versions that must be current.
6. Do not stage or commit during implementation.
7. If publication is later approved, ask explicitly whether the user-owned baseline amendment may be published. If yes, reconstruct it as a separate first SDK commit from the captured patch before implementation commits. If no, publication is blocked until the user decides how to retain/separate those overlapping edits. Never sweep them silently into implementation commits.

## 7. Verification plan

### Core prerequisite

```bash
cd /home/main/Projects/Repositories/own/sdks/core && git diff --check
cd /home/main/Projects/Repositories/own/sdks/core && mvn -B -ntp -f core/pom.xml clean install
```

`clean install` includes `verify` and must install exactly `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT`.

### SDK compile-first and final verification

```bash
cd /home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk && git diff --check
cd /home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk && mvn -B -ntp -f infra-plane-integration-sdk/pom.xml clean verify
```

### Migration sweeps

Run from `SDK/infra-plane-integration-sdk`; each must produce no output:

```bash
grep -RIn '^import core\.' src/main/java src/test/java --include='*.java' || true
grep -RIn 'com\.fasterxml\.jackson' src pom.xml || true
grep -RInE '\.asText\(|\.isTextual\(|\.isContainerNode\(|\.elements\(' src/main/java src/test/java --include='*.java' || true
```

Run from `SDK` and inspect:

```bash
mvn -B -ntp -f infra-plane-integration-sdk/pom.xml dependency:tree
```

Expected tree facts:

- `io.github.dp-3510:core` exactly `1.5.1-beta-01-SNAPSHOT` present;
- `tools.jackson.core:jackson-databind` present at the Boot-managed Jackson 3 line, expected `3.1.8`;
- JUnit Jupiter present at the Boot-managed line, expected `6.1.3`;
- no `DP-3510-frameworks:core` anywhere;
- no `com.fasterxml.jackson.core:jackson-databind` anywhere.

### Targeted tests

Existing migration regression suite:

```bash
cd /home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk && \
mvn -B -ntp -f infra-plane-integration-sdk/pom.xml \
  -Dtest=HttpClientsFallbackHandlerTest,InfrastructureConfigurationsBuilderTest,InfrastructureSecretsEnvLoaderTest,RequestsBuilderContractTest \
  test
```

Added Jackson tests:

```bash
cd /home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk && \
mvn -B -ntp -f infra-plane-integration-sdk/pom.xml \
  -Dtest=ResponseHandlerTest,RequestBodyValidatorTest,DocumentsRecoverTest \
  test
```

Added L1 tests:

```bash
cd /home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk && \
mvn -B -ntp -f infra-plane-integration-sdk/pom.xml \
  -Dtest=L1AppStarterTest,L1CommandSetterTest \
  test
```

### CI limitations

SDK CI triggers only `main` pushes/PRs plus manual dispatch and checks out `DP-3510/core` without a branch/ref (`SDK/.github/workflows/ci.yml:3-8,19-23`). Therefore it cannot see the unpublished purpose-branch core implementation. Do not claim remote CI success until the exact core change is available to that checkout. Preferred publication sequencing is core first, SDK second, with SDK CI rerun after core is available. Do not hardcode a temporary branch in CI unless the user separately approves that CI behavior change.

## 8. Documentation impact

Keep `docs/1.5.0/` in place as the coordinated `1.5.x` beta documentation tree. Transform the currently accurate migration-debt notes only after migration verification; do not revert user edits to `HEAD` and do not delete the user's historical framing.

Required edits:

1. `README.md` — current artifact becomes `1.5.1-beta-01-SNAPSHOT`; current debt warning becomes completed migration truth; requirements become `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT`; examples use `io.github.dp3510.core.*`; document Jackson 3 public API impact, additive result API, and progress.
2. `CHANGELOG.md` — transform/add the unreleased `1.5.1-beta-01-SNAPSHOT` entry while preserving historical `1.5.0-SNAPSHOT` and `1.4.5` entries.
3. `docs/1.5.0/README.md` — exact current version/dependency, completed migration facts, migrated examples, and the `1.5.x` tree note.
4. `docs/1.5.0/getting-started.md` — portable local install commands matching the repository layouts, not machine-specific absolute paths:
   ```bash
   cd core/core
   mvn -B -ntp clean install

   cd infra-plane-integration-sdk/infra-plane-integration-sdk
   mvn -B -ntp clean install
   ```
   plus migrated imports and `processingWithResult()` usage. The implementation verification log still uses the machine-absolute commands in section 7.
5. `docs/1.5.0/integration/README.md` — migrated dependency/imports; consumer-owned terminal ordering remains valid; document absent-terminal warning skip and sequential L0-then-L1 progress.
6. `docs/1.5.0/components/README.md` — current version `1.5.1-beta-01-SNAPSHOT`.
7. `docs/1.5.0/components/L1AppStarter.md` — correct the stale `new CoreStarter().processing()` description; document `new CoreStarter(null, environment).processingWithResult()`, additive result API, six-step runner model, failure semantics, and secret-result capture.
8. `docs/1.5.0/components/L1CommandSetter.md` — document additive result API and warning-skipped absent terminal behavior.
9. `docs/1.5.0/components/InfraPlaneAdapter.md`, `RequestBuilders.md`, `DocumentsRecover.md`, `ResponseHandler.md`, and `RequestBodyValidator.md` — state that public `JsonNode`/`ObjectMapper` types are Jackson 3 `tools.jackson.databind.*` types wherever those documents expose or mention them.
10. `docs/1.5.0/known-issues.md` — update current line; keep historical fixed-in notes; add the Jackson 3 downstream API break and live-infra-plane verification limitation.
11. `.github/ISSUE_TEMPLATE/bug_report.yml` — placeholder `1.5.1-beta-01-SNAPSHOT`.
12. `CONTRIBUTING.md` and `.github/PULL_REQUEST_TEMPLATE.md` — correct the copied `cd core` command to `mvn -B -ntp -f infra-plane-integration-sdk/pom.xml clean verify` from the SDK repository root and fix the JaCoCo path wording. This narrow correction is required because the existing instructions are objectively wrong for this repository.
13. Do not edit `.github/workflows/ci.yml` in this initiative unless the user separately approves a CI behavior change.

Documentation acceptance: no current-tense claim that migration is deferred; no current Java example uses `import core.`; no current dependency example uses `DP-3510-frameworks:core`; no current Jackson example uses `com.fasterxml.jackson` or the migrated-away method names; historical legacy references are clearly labeled historical.

## 9. Minimal SDK step decomposition

External gate `core-progress-approved-and-installed` means the core progress/version work is independently approved and exact core `1.5.1-beta-01-SNAPSHOT` has been installed locally with the command in section 7.

No separate SDK ecosystem-example step is included because the SDK repository has no `expl/` example tree. Consumer-facing examples are documentation scope here; executable consumer-example verification belongs to the core-owned `expl/consumer-maven` planning surface.

### Step sdk-00-worktree-preflight — Capture SDK user worktree safety state

- id: sdk-00-worktree-preflight
- stage: implementation
- title: Capture SDK user worktree safety state
- goal: Verify the exact pre-existing user-edited SDK state before any implementation edit.
- depends_on: []
- touches: [no SDK implementation files, `CORE/plan/terminal-progress-output/research/sdk-preimplementation-worktree-capture.txt`, `CORE/plan/terminal-progress-output/research/sdk-user-edits-preimplementation.patch`]
- inputs: [`research/sdk-preexisting-worktree-capture.txt`, SDK working tree]
- outputs: [fresh status capture, exact nine-file backup patch when safe]
- acceptance:
  - status and name-status commands in section 6 are run and recorded;
  - any difference from the nine-file baseline stops implementation as ESCALATED before editing;
  - no checkout/clean/reset/reformat occurs.
- size: one operational safeguard

### Step sdk-01-pom-migration — Migrate SDK dependency generation

- id: sdk-01-pom-migration
- stage: implementation
- title: Migrate SDK dependency generation
- goal: Update only the SDK POM to exact core/version/Boot/Jackson/JUnit/Surefire targets.
- depends_on: [sdk-00-worktree-preflight, core-progress-approved-and-installed]
- touches: [`SDK/infra-plane-integration-sdk/pom.xml`]
- inputs: [section 2.1, current user-edited POM, core migration documentation]
- outputs: [migrated SDK POM]
- acceptance:
  - SDK coordinate is `DP-3510-frameworks:infra-plane-integration-sdk:1.5.1-beta-01-SNAPSHOT`;
  - core dependency is exactly `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT`;
  - Boot is `4.2.0`, Jackson is `tools.jackson.core:jackson-databind`, JUnit is Boot-managed, Surefire is `3.6.1`;
  - no `.java` file is modified.
- size: one build file

### Step sdk-02-source-migration — Migrate source and prove compile-first baseline

- id: sdk-02-source-migration
- stage: implementation
- title: Migrate source and prove compile-first baseline
- goal: Perform all core/Jackson source migrations and pass the pre-progress SDK build.
- depends_on: [sdk-01-pom-migration]
- touches: [the 24 Java files listed in section 2.2]
- inputs: [sections 2.2-2.4, migrated POM, installed core]
- outputs: [migrated compiling production/test source with zero progress behavior]
- acceptance:
  - all migration sweep commands in section 7 produce no output;
  - `mvn -B -ntp -f infra-plane-integration-sdk/pom.xml clean verify` passes from the SDK root;
  - existing four-test targeted command in section 7 passes;
  - diff inspection proves no progress import/call and no `processingWithResult` addition is present;
  - `git diff --check` passes.
- size: one mechanical migration surface

### Step sdk-03-jackson-tests — Add Jackson migration regression tests

- id: sdk-03-jackson-tests
- stage: tests
- title: Add Jackson migration regression tests
- goal: Prove Jackson 3 behavior in response parsing, body validation, and document recovery.
- depends_on: [sdk-02-source-migration]
- touches: [`SDK/infra-plane-integration-sdk/src/test/java/infra_plane_integration_sdk/ResponseHandlerTest.java`, `SDK/infra-plane-integration-sdk/src/test/java/infra_plane_integration_sdk/RequestBodyValidatorTest.java`, `SDK/infra-plane-integration-sdk/src/test/java/infra_plane_integration_sdk/DocumentsRecoverTest.java`]
- inputs: [section 2.4, migrated production classes, existing JUnit style]
- outputs: [three focused test classes]
- acceptance:
  - response success/failure envelope fixture tests cover string extraction and stackTrace presence/absence;
  - body validator tests cover null/missing, empty container, empty string, valid object, and valid scalar/string;
  - recovery tests cover nested object/array traversal through `values()`;
  - targeted Jackson test command in section 7 passes;
  - if a production migration defect is exposed, the step returns changes-requested to `sdk-02-source-migration` rather than mixing production fixes into the test step.
- size: one test concern

### Step sdk-04-l1-progress-result-integration — Add result API and runner progress

- id: sdk-04-l1-progress-result-integration
- stage: implementation
- title: Add result API and runner progress
- goal: Implement additive `processingWithResult()` APIs and exact sequential L1 progress integration through `TerminalProgressRunner`.
- depends_on: [sdk-03-jackson-tests]
- touches: [`SDK/infra-plane-integration-sdk/src/main/java/infra_plane_integration_sdk/main/L1AppStarter.java`, `SDK/infra-plane-integration-sdk/src/main/java/infra_plane_integration_sdk/setters/L1CommandSetter.java`]
- inputs: [sections 4-5, `sections/core-progress-architecture.md`, migrated SDK baseline]
- outputs: [result-returning L1 bootstrap and setter APIs, six-step `l1-bootstrap` progress integration]
- acceptance:
  - `processing()` remains void in both classes and delegates to `processingWithResult()`;
  - `LxAppStarterInt` is unchanged;
  - core bootstrap completes before the L1 runner starts;
  - progress name/total are exactly `l1-bootstrap` and `6`;
  - task uses an anonymous `LxTerminalProgressTaskInt`, not a lambda;
  - secret/adapter/registration outcomes follow section 5 exactly;
  - absent terminal is warning-skipped and non-fatal;
  - no ANSI, cursor sequence, direct progress `System.out`, or SDK renderer exists;
  - full `mvn -B -ntp -f infra-plane-integration-sdk/pom.xml clean verify` passes.
- size: one integration concern / two related classes

### Step sdk-05-l1-progress-tests — Add L1 result/progress tests

- id: sdk-05-l1-progress-tests
- stage: tests
- title: Add L1 result/progress tests
- goal: Verify additive APIs, honest outcomes, milestone behavior, and progress finalization without live infra-plane access.
- depends_on: [sdk-04-l1-progress-result-integration]
- touches: [`SDK/infra-plane-integration-sdk/src/test/java/infra_plane_integration_sdk/L1AppStarterTest.java`, `SDK/infra-plane-integration-sdk/src/test/java/infra_plane_integration_sdk/L1CommandSetterTest.java`]
- inputs: [sections 4-5, core test seams from `sections/core-progress-architecture.md`, existing SDK test style]
- outputs: [focused L1 tests]
- acceptance:
  - tests prove `processing()` is void and `processingWithResult()` returns `ProcessingResult<Boolean>`;
  - auto-start-disabled environment returns success and reaches runner completion after step 1;
  - valid full environment without terminal returns success, treats registration as warning-skipped, and exercises all six milestones;
  - missing `APP_AUTH_CLEAR_KEY` returns final failure and runner `FAILED` finalization, not `INTERRUPTED`, while preserving env-then-remote order;
  - `L1CommandSetterTest` proves null-terminal warning-skip behavior;
  - tests clean mutated static state using public APIs where available: environment, secrets, HTTP clients, additional module keys `"infrastructure-configurations"`, `"infra-plane-response-parser"`, `"infra-plane-adapter"`, typed `TerminalProgressController`, and log sinks;
  - tests do not call `ModuleManager.initTerminal()` because core currently exposes no public terminal reset; positive terminal registration remains documented behavior rather than an isolated unit-test requirement in this initiative;
  - no real TTY or live infra-plane is required;
  - targeted L1 command in section 7 and full `clean verify` pass.
- size: one test class group

A valid full-bootstrap test environment should use deterministic non-network values: `CORE_AUTO_START=true`, `APP_NAME=test-app`, `IS_APP_ACTIVE=false`, `FILE_LOGGING_ENABLED=false`, `SSL_ENABLED=false`, `VAULT_USE=false`, `IS_SERVICE=true`, `IS_SERVER=false`, `IS_CONNECTED_TO_INFRASTRUCTURE=true`, `INFRASTRUCTURE_SERVER_PROTOCOL=http`, `INFRASTRUCTURE_SERVER_HOST=localhost`, `INFRASTRUCTURE_SERVER_PORT=8080`, `HAS_REMOTE_CONFIG=true`, `REMOTE_CONFIG_NAME=test-config`, `REMOTE_CONFIG_AUTO_LOAD=true`, `HAS_REMOTE_SERVICE_REPORT=false`, `REMOTE_SERVICE_REPORT_NAME=test-report`, plus test `APP_AUTH_CLEAR_KEY` and `APP_ACCESS_TOKEN` values.

### Step sdk-06-docs-transformation — Transform SDK migration/progress documentation

- id: sdk-06-docs-transformation
- stage: docs
- title: Transform SDK migration/progress documentation
- goal: Convert accurate pre-migration debt notes into truthful post-migration docs while preserving user-owned edits.
- depends_on: [sdk-05-l1-progress-tests]
- touches: [`SDK/README.md`, `SDK/CHANGELOG.md`, `SDK/docs/1.5.0/**`, `SDK/.github/ISSUE_TEMPLATE/bug_report.yml`, `SDK/CONTRIBUTING.md`, `SDK/.github/PULL_REQUEST_TEMPLATE.md`]
- inputs: [section 8, current user-edited docs, implemented/tested behavior]
- outputs: [truthful post-migration documentation]
- acceptance:
  - no current-tense deferred-migration claim remains;
  - no current Java example uses `import core.`;
  - no current dependency example uses `DP-3510-frameworks:core`;
  - current SDK version is exactly `1.5.1-beta-01-SNAPSHOT` and core dependency exactly `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT`;
  - Jackson 3 API break, result API, terminal warning skip, and L0/L1 progress sequencing are documented;
  - user-edited files are incrementally transformed, not reverted;
  - `git diff --check` passes.
- size: one documentation concern

### Step sdk-07-final-verification — Run final cross-repository verification

- id: sdk-07-final-verification
- stage: tests
- title: Run final cross-repository verification
- goal: Produce final evidence for core install, SDK verify, sweeps, targeted tests, dependency tree, and formatting.
- depends_on: [sdk-06-docs-transformation]
- touches: [no production/docs/build files; `STATUS.md` verification evidence only]
- inputs: [section 7, all previous outputs]
- outputs: [final verification evidence entries]
- acceptance:
  - core `git diff --check` and `mvn -B -ntp -f core/pom.xml clean install` pass;
  - SDK `git diff --check` and `mvn -B -ntp -f infra-plane-integration-sdk/pom.xml clean verify` pass;
  - all migration sweeps produce no output;
  - dependency-tree inspection satisfies every bullet in section 7;
  - all targeted existing/Jackson/L1 test commands pass;
  - exact command results are appended to `STATUS.md` by the responsible agents.
- size: one verification pass

## 10. Conditional publication plan

No publication is approved. This section only prepares for a later explicit gate.

### Ordering

1. Core implementation/review completes first; SDK implementation/review follows.
2. If publication is approved, core is published before SDK or SDK CI is otherwise made able to obtain the exact core implementation. Never publish SDK in a state whose CI cannot resolve the required core snapshot.
3. Commit, push, pull request, and merge are separate user approvals. None is inferred.

### Branches

- Core: existing user-confirmed `impr` branch; never `main` directly.
- SDK: do not mutate branches during uncommitted implementation; keep the current working tree on `feature/sdk-1.5.0-runtime-output-integration` to avoid disturbing user work. If publication is later approved, create/use an `impr` purpose branch from the same current branch base at that time and carry the uncommitted approved work forward safely. This is the practical base because the feature branch is already six related runtime-output-integration commits ahead of `main`; branching from `main` would omit the baseline being migrated. Any user-requested different branch is a plan deviation requiring explicit approval.

### Core commit split required before SDK publication

Owned in detail by core sections, but publication order must preserve logical separation:

1. core progress abstractions/rendering/terminal composition;
2. core bootstrap progress integration;
3. core version/build metadata and consumer-version alignment;
4. core tests;
5. core docs/examples.

### SDK commit split if publication is approved

1. User baseline preservation commit, only if the user explicitly approves publishing the pre-existing edits: exact captured nine-file amendment; suggested message `Amended coordinated beta version documentation.`
2. Migration implementation: POM plus 24-file core/Jackson migration as one compile concern; suggested message `Migrated the SDK to current core.`
3. L1 progress/result integration: additive APIs and runner wiring; suggested message `Added L1 bootstrap progress integration.`
4. SDK tests: Jackson regression and L1 progress/result tests; suggested message `Added SDK migration and progress tests.`
5. SDK docs: post-migration documentation/examples/templates/build instructions; suggested message `Updated SDK migration and progress documentation.`

If the user does not approve publishing the pre-existing edits, stop at the gate rather than sweeping or deleting them. Use the captured baseline patch and an explicitly directed clean temporary-worktree reconstruction if separation is required.

## 11. Open questions and limitations

No blocking SDK design question remains. The design decisions above are deliberate: unchanged SDK groupId, exact versions, compile-first migration, Boot/JUnit alignment, separate sequential progress sessions, static six-step L1 model, additive result API, honest secret failure aggregation, warning-skipped absent terminal, in-place docs tree, and conditional publication safeguards.

Non-blocking limitations:

1. Live infra-plane cross-process verification is outside the authorized repositories; fixture tests are the in-scope proof.
2. SDK CI cannot be honestly validated until the exact core implementation is available to its core checkout or core is published/merged first.
3. Actual publication actions remain unapproved governance gates, not design questions.
