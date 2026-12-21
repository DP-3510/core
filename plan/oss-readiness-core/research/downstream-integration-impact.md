# Downstream integration impact — core Maven/package rename

- initiative: `oss-readiness-core`
- research date: 2026-12-09
- target repository: `/home/main/Projects/Repositories/own/sdks/core`

Repository path abbreviations used below:

- `[core]` = `/home/main/Projects/Repositories/own/sdks/core`
- `[sdk]` = `/home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk`
- `[infra]` = `/home/main/Projects/Repositories/own/apps/infra-plane`

## 1. Mandate and scope

This artifact analyzes the downstream integration impact of renaming `core`'s public Maven coordinates and Java packages, focusing on:

- `infra-plane-integration-sdk` as the L1 downstream library consumer.
- `infra-plane` as the Spring Boot service consumer and runtime HTTP counterpart of the SDK.

Research questions covered:

1. Exactly how the SDK and infra-plane depend on core in Maven.
2. Exactly which core Java packages/classes they import or reference, with counts and representative evidence.
3. Whether package-rename ripple effects are mechanical or behavioral, including non-Java references.
4. Current downstream package naming and likely mappings under `io.github.dp3510.*`.
5. Required migration ordering and any chicken-and-egg build problem.
6. Downstream-user risks, relocation metadata, compatibility notes, and version bumps.

The initiative plan confirms the hybrid direction as Maven groupId `io.github.dp-3510` with Java packages under `io.github.dp3510.*`. The least-change working mapping is:

- `core.*` -> `io.github.dp3510.core.*`
- `infra_plane_integration_sdk.*` -> `io.github.dp3510.infra_plane_integration_sdk.*`
- `infra_plane.*` -> `io.github.dp3510.infra_plane.*`

No files were written and no build commands were run during this research. Important later intake caveat: the researcher inspected the currently checked-out feature branches. The user subsequently chose strict latest `main` as the initiative base, so planners must verify whether feature-only evidence differs from `origin/main` before implementation.

## 2. Confirmed facts

### 2.1 Current upstream core coordinates, compatibility contract, and package shape

1. Core's current Maven coordinates are `DP-3510-frameworks:core:1.5.0-SNAPSHOT`:
   - `[core]/core/pom.xml:8` — `<groupId>DP-3510-frameworks</groupId>`
   - `[core]/core/pom.xml:9` — `<artifactId>core</artifactId>`
   - `[core]/core/pom.xml:10` — `<version>1.5.0-SNAPSHOT</version>`
2. The current README explicitly says the `1.4.x` compatibility line keeps both the existing Maven coordinates and the `core.*` package structure:
   - `[core]/README.md:10-12` — existing `1.3.0` consumers keep `core.*`, Maven coordinates, legacy class names, and legacy method signatures.
   - `[core]/README.md:23` — reverse-DNS package migration is reserved for the future breaking line.
3. The changelog repeats that this is intentionally a future breaking-line migration:
   - `[core]/CHANGELOG.md:69-71` — `1.4.5` keeps `DP-3510-frameworks` and all Java packages under `core.*`; reverse-DNS migration remains reserved for a future breaking release line.
   - `[core]/CHANGELOG.md:3-4` — the project states that it uses semantic versioning once published.
4. Core currently has 83 production Java files with `package core...` declarations and 22 test Java files with such declarations. Production package distribution:
   - `core.builders` — 10 files
   - `core.configs` — 6
   - `core.interfaces` — 8
   - `core.lifecycle` — 4
   - `core.loaders` — 4
   - `core.main` — 4
   - `core.processing` — 1
   - `core.secrets` — 1
   - `core.setters` — 3
   - `core.terminal` — 25
   - `core.tools` — 17
5. Core also has a large internal rename surface: 279 `import core.*` statements in production sources and 93 in test sources. Those imports are in addition to the 83+22 package declarations.
6. Core's `spring-boot-starter-web` dependency is optional:
   - `[core]/core/pom.xml:66-70`
   - `[core]/docs/1.5.0/integration/README.md:30-31` — Spring applications provide their own Spring Boot dependency.
7. Core already contains Central publishing plumbing but no relocation metadata:
   - `[core]/core/pom.xml:169-177` — `central-publishing-maven-plugin`.
   - `[core]/core/pom.xml:181-235` — release profile with sources, javadocs, and GPG.
8. Local documentation says public release publication is not complete yet:
   - `[core]/docs/1.5.0/integration/README.md:13-18` — build and install locally “until public release publication is completed”.
   - `[sdk]/docs/1.5.0/integration/README.md:10-15` — “The artifact is not published to Maven Central. Install core first, then the SDK”.

### 2.2 Maven dependency graph

The dependency graph is a fan-out, not a chain:

```text
core ───────────────> infra-plane-integration-sdk
  └─────────────────> infra-plane
```

`infra-plane` does **not** consume `infra-plane-integration-sdk` as a Maven dependency.

| Consumer | Own current coordinates | Core dependency | Evidence |
| --- | --- | --- | --- |
| `infra-plane-integration-sdk` | `DP-3510-frameworks:infra-plane-integration-sdk:1.5.0-SNAPSHOT` | `DP-3510-frameworks:core:1.5.0-SNAPSHOT` | Own coordinates: `[sdk]/infra-plane-integration-sdk/pom.xml:7-9`; core dependency: `[sdk]/infra-plane-integration-sdk/pom.xml:65-69` |
| `infra-plane` | `DP-3510-frameworks:infra-plane:1.3.0-SNAPSHOT` | `DP-3510-frameworks:core:1.5.0-SNAPSHOT` | Own coordinates: `[infra]/infra-plane/pom.xml:15-17`; core dependency: `[infra]/infra-plane/pom.xml:27-31` |

Additional dependency facts:

1. The SDK POM dependency block contains core, Jackson, and JUnit only (`[sdk]/infra-plane-integration-sdk/pom.xml:64-82`).
2. The infra-plane dependency block contains core, Spring Web, and Spring Data MongoDB only (`[infra]/infra-plane/pom.xml:26-42`). No `infra-plane-integration-sdk` dependency or `infra_plane_integration_sdk` import exists anywhere in infra-plane.
3. Core and SDK both use Spring Boot BOM `3.5.11`; infra-plane uses Spring Boot parent `3.5.11`.
4. The SDK requires core to be installed locally during snapshot development:
   - `[sdk]/README.md:51-56`
   - `[sdk]/docs/1.5.0/getting-started.md:19-27`
   - `[sdk]/docs/1.5.0/integration/README.md:10-15`
5. The SDK CI workflow already encodes the local build ordering: checkout core, install core, then build the SDK:
   - `[sdk]/.github/workflows/ci.yml:19-23` — checkout `DP-3510/core` into `core-repo`.
   - `[sdk]/.github/workflows/ci.yml:32-36` — run `mvn ... core-repo/core/pom.xml clean install`, then `mvn ... infra-plane-integration-sdk/pom.xml clean verify`.

### 2.3 Exact Java import coupling

Counting method:

- Counted `^import core\.` over all `**/*.java` files in each downstream repository.
- Cross-checked with total `core\.` matches in Java sources.
- The total `core\.` count exactly equals the import count in both repositories: 101 for the SDK and 164 for infra-plane.
- Searches for `import static core.*` and wildcard `import core.*` returned zero.
- Therefore, within the inspected Java sources, core package references are concentrated in ordinary import statements; there are no additional fully qualified `core....` usages outside those imports.

File-level impact:

| Repository | Java files | Files importing core | Core import statements |
| --- | ---: | ---: | ---: |
| `infra-plane-integration-sdk` | 26 total: 22 main + 4 test | 24 total: 20 main + all 4 tests | 101 total: 87 main + 14 test |
| `infra-plane` | 66 main; no test tree found | 53 | 164 |

Representative file evidence:

- SDK `L1AppStarter` imports six core types at `[sdk]/infra-plane-integration-sdk/src/main/java/infra_plane_integration_sdk/main/L1AppStarter.java:5-10`.
- SDK `InfraPlaneAdapter` imports core module/configuration/secrets/HTTP types at `[sdk]/infra-plane-integration-sdk/src/main/java/infra_plane_integration_sdk/tools/infra_plane/main/InfraPlaneAdapter.java:11-16`.
- Infra-plane `Main` imports eight core types at `[infra]/infra-plane/src/main/java/infra_plane/Main.java:9-16`.
- Infra-plane `MongoDBSetter` imports core configuration/module/secrets types at `[infra]/infra-plane/src/main/java/infra_plane/additional_modules/setters/MongoDBSetter.java:24-28`.

Exact per-class import counts:

| Current core type | SDK imports | Infra-plane imports | Representative evidence |
| --- | ---: | ---: | --- |
| `core.tools.debugging.ProcessingResult` | 24 | 52 | SDK: `AnyDataRequestsBuilder.java:8`; infra: `repositories/interfaces/Universal_RepositoryInt.java:8` |
| `core.tools.debugging.ProcessingResult.LogStatus` | 21 | 42 | SDK: `AnyDataRequestsBuilder.java:9`; infra: `services/Universal_Service.java:10` |
| `core.tools.debugging.LogOutput` | 1 | 1 | SDK: `commands/main/L1HelpCommand.java:9`; infra: `additional_modules/command/main/L1HelpCommand.java:9` |
| `core.tools.Environment` | 8 | 6 | SDK: `L1AppStarter.java:7`; infra: `Main.java:11` |
| `core.tools.Output` | 2 | 10 | SDK: `L1HelpCommand.java:8`; infra: `additional_modules/command/main/L1HelpCommand.java:8` |
| `core.tools.Parse` | 0 | 5 | Infra: `controllers/Universal_Controller.java:17` |
| `core.tools.security.Sensitive` | 0 | 2 | Infra: `models/token/Token_Model.java:8` |
| `core.tools.adapters.VaultServerAdapter` | 1 | 1 | SDK: `loaders/remote/secrets/InfrastructureSecretsLoader.java:12`; infra: `additional_modules/loaders/remote/AdditionalSecrets_Loader.java:13` |
| `core.tools.other.HttpRequestSender` | 1 | 0 | SDK: `InfraPlaneAdapter.java:16` |
| `core.main.ModuleManager` | 16 | 15 | SDK: `L1AppStarter.java:10`; infra: `Main.java:14` |
| `core.main.CoreStarter` | 1 | 0 | SDK: `L1AppStarter.java:9` |
| `core.main.CoreBootstrap` | 0 | 1 | Infra: `Main.java:13` |
| `core.configs.MainConfigurations` | 5 | 0 | SDK: `InfraPlaneAdapter.java:13` |
| `core.configs.VaultConfigurations` | 4 | 3 | SDK: `InfrastructureSecretsLoader.java:9`; infra: `AdditionalSecrets_Loader.java:12` |
| `core.configs.NetworkConfigurations` | 0 | 1 | Infra: `MongoDBSetter.java:26` |
| `core.configs.ClientsConfigurations` | 0 | 1 | Infra: `AdditionalSecrets_Loader.java:11` |
| `core.secrets.SecretManager` | 9 | 5 | SDK: `InfraPlaneAdapter.java:12`; infra: `AdditionalSecrets_Loader.java:10` |
| `core.interfaces.LxNonInteractiveCommandInt` | 3 | 8 | SDK and infra command implementations |
| `core.interfaces.LxCommandInt` | 1 | 5 | SDK and infra command implementations |
| `core.interfaces.LxAppStarterInt` | 1 | 1 | SDK `L1AppStarter`; infra `L2AppStarterImpl` |
| `core.interfaces.LxDataLoadControllerInt` | 0 | 1 | Infra `AdditionalDataLoadController_Impl` |
| `core.terminal.Terminal` | 1 | 2 | SDK and infra command setters / startup |
| `core.terminal.available_commands.main.HelpCommand` | 1 | 1 | SDK and infra help commands |
| `core.terminal.available_commands.status.AllStatusCommand` | 1 | 0 | SDK `L1AllCommandStatus` |
| `core.lifecycle.ShutdownController` | 0 | 1 | Infra `Main` |
| **Total** | **101** | **164** | |

Grouped by core package:

| Core package group | SDK imports | Infra-plane imports |
| --- | ---: | ---: |
| `core.tools.debugging` | 46 | 95 |
| `core.main` | 17 | 16 |
| `core.interfaces` | 5 | 15 |
| `core.configs` | 9 | 5 |
| `core.secrets` | 9 | 5 |
| `core.terminal` | 3 | 3 |
| `core.lifecycle` | 0 | 1 |
| Other `core.tools*` | 12 | 24 |
| **Total** | **101** | **164** |

### 2.4 Core types are part of downstream public APIs, not only implementation details

The rename is not confined to private method bodies.

SDK examples:

1. `L1AppStarter` directly implements `LxAppStarterInt` and starts `CoreStarter`.
2. `L1DataLoadController` exposes `ProcessingResult<Boolean>` return types.
3. `AnyDataRequestsBuilder` exposes core types in its public constructor and result types.
4. `InfraPlaneAdapter` exposes many public `ProcessingResult<JsonNode>` operations.
5. SDK tests instantiate core types directly, for example `new MainConfigurations()` and `new SecretManager()`.

Infra-plane examples:

1. `L2AppStarterImpl` implements `LxAppStarterInt` and exposes `ProcessingResult<Boolean> processingWithResult()`.
2. `AdditionalDataLoadController_Impl` implements `LxDataLoadControllerInt`.
3. Repository interfaces expose `ProcessingResult` throughout their public method signatures.
4. Services expose the same type.
5. Spring controllers directly return `ProcessingResult` over HTTP.

Consequence: even if method names and simple class names remain unchanged, the fully qualified types in downstream public signatures change. Downstream users of the SDK must recompile and update their own imports; a new core JAR is not a binary-compatible drop-in replacement.

### 2.5 Mechanical versus behavioral ripple effects

#### Mostly mechanical

For a pure package rename with no API behavioral changes, most downstream edits are mechanical:

1. Update Maven dependency groupId/version coordinates.
2. Rewrite `import core....` statements to the new core package root.
3. Recompile; there are no static core imports, wildcard core imports, or additional fully qualified core usages in downstream Java sources.
4. No downstream legacy compatibility names were found. Searches for `VaultServerAddapter`, `Command_Setter`, `builBasicConfigModules`, `addAdditionalModules`, `replaceAdditionalModules`, and `removeAdditionalModules` returned zero matches in both downstream repositories.

#### Behavioral trap: Spring component scanning

The major non-mechanical integration point is infra-plane's Spring scan declaration:

```java
@ComponentScan(basePackages = {"infra_plane", "core"})
```

Evidence: `[infra]/infra-plane/src/main/java/infra_plane/Main.java:20`.

This is a string, not an import, so compiler-driven rename refactoring can miss it. It is behaviorally important because core's `SslSetter` is a Spring `@Configuration` and `WebServerFactoryCustomizer`:

- `[core]/core/src/main/java/core/setters/SslSetter.java:13-14`
- `[core]/core/src/main/java/core/setters/SslSetter.java:24-58` — applies SSL, trust/key stores, protocol, mTLS client auth, and application port.

Core documentation explicitly warns that failing to scan/import this class silently changes runtime behavior:

- `[core]/docs/1.5.0/components/SslSetter.md:10-17` — consuming applications must include `core` in the component scan or import `core.setters.SslSetter`; otherwise Tomcat starts on its default port with SSL off.
- `[core]/docs/1.5.0/integration/README.md:35-40` — current documentation tells Spring users to scan `"core"`.

If core moves to `io.github.dp3510.core` but infra-plane keeps scanning `"core"`, the application can still compile and start while silently losing the core web-server customizer. If an old-core JAR also remains on the classpath, scanning `"core"` can discover the old `SslSetter`, which will read the old copy of `ModuleManager` rather than the new one.

#### Behavioral risk: duplicate logical core runtimes

`ModuleManager` is static shared state:

- Environment: `[core]/core/src/main/java/core/main/ModuleManager.java:23-41`
- Configuration objects: `ModuleManager.java:73-82`
- Additional/typed module registries: `ModuleManager.java:175-176`

Because the old and new Maven coordinates are different artifacts and the old/new Java packages are different binary type names, Maven and the JVM can load both copies simultaneously. They will not conflict as duplicate class files, but they will behave as two separate logical core runtimes with separate static configuration, secrets, terminal, and module registries. That is a runtime integration hazard, especially for Spring scanning and module lookup.

#### Observable-output changes

Even a pure package rename changes fully qualified class names visible in operational output:

- Runtime status prints typed module class names through `Class.getName()`.
- Additional-module stats do the same.
- Exception diagnostics print exception class names.
- `ModuleManager` error messages include type names.

This does not change control flow, but it is observable in logs, terminal output, and serialized stack traces.

#### HTTP wire contract appears package-independent, but this is inference

Confirmed evidence:

1. Infra-plane controllers return `ProcessingResult` objects directly.
2. The SDK does not deserialize the Java type by name. `ResponseHandler` parses JSON fields `success`, `logStatus`, `message`, `data`, and optional `stackTrace`.
3. `ProcessingResult` has no Jackson type-name annotations.
4. `ProcessingResult`'s contract fields are ordinary properties: `success`, `createdAt`, `logStatus`, `message`, `log`, `stackTrace`, and `data`.

Inference: a pure Java-package rename should not change the HTTP JSON field names, so an old SDK client and a new infra-plane server may remain wire-compatible if no other behavioral changes are introduced. This is not confirmed by an end-to-end test and should be explicitly verified. Stack traces and fully qualified class names embedded in message payloads can still differ.

#### No other structural Java hooks found

Within the three authorized roots:

- No `module-info.java` files were found.
- No `META-INF` resource trees were found.
- No Java serialization usage was found.
- No downstream `Class.forName`, package-name reflection, or fully qualified class-name string references were found, apart from the Spring scan string discussed above.

### 2.6 Current downstream package naming and likely mappings

Current package roots:

| Repository | Current root | File count | Evidence |
| --- | --- | ---: | --- |
| core | `core` / `core.*` | 83 main + 22 test | Example: `[core]/core/src/main/java/core/setters/SslSetter.java:1` |
| SDK | `infra_plane_integration_sdk.*` | 22 main + 4 test | Example: `[sdk]/.../main/L1AppStarter.java:1` |
| infra-plane | `infra_plane` / `infra_plane.*` | 66 main | Example: `[infra]/infra-plane/src/main/java/infra_plane/Main.java:1` |

Likely least-change mappings under the confirmed root direction:

| Current package | Least-change future package | Rationale |
| --- | --- | --- |
| `core` / `core.*` | `io.github.dp3510.core` / `io.github.dp3510.core.*` | Prefixes the existing root and preserves all existing subpackage names. Example: `core.main.ModuleManager` -> `io.github.dp3510.core.main.ModuleManager`. |
| `infra_plane_integration_sdk.*` | `io.github.dp3510.infra_plane_integration_sdk.*` | Preserves the established snake_case artifact-aligned root. |
| `infra_plane.*` | `io.github.dp3510.infra_plane.*` | Preserves the established snake_case service root. |

If downstream own packages are renamed in their later initiatives, the additional mechanical surface is substantial:

- SDK has 26 package declarations and 40 internal `import infra_plane_integration_sdk.*` statements.
- Infra-plane has 66 package declarations and 122 internal `import infra_plane.*` statements.
- Both repositories use some wildcard internal imports: 8 in each repository. These are mechanical but must be included in rename validation.

### 2.7 Non-Java references and files

#### Maven POMs

The primary non-Java references are the three POM coordinate blocks already listed in section 2.2. If the artifactId remains `core`, the only core-dependency coordinate line requiring a groupId change is the `<groupId>` line in each downstream POM; if the artifactId or version also changes, those lines must change too.

Do not confuse unrelated “core” strings:

- `com.fasterxml.jackson.core` is unrelated to DP-3510 core.
- `core.git` in GitHub SCM URLs is a repository coordinate, not Maven or Java package coordinates.
- `DP-3510/core` in CI is a GitHub repository coordinate.

#### Markdown documentation

Measured documentation references:

1. Core repository markdown contains 98 matches for `core.<name>` and 24 `import core.` examples. Examples:
   - `[core]/README.md:87-95` — imports `core.main.CoreBootstrap` and `core.tools.debugging.ProcessingResult`.
   - `[core]/docs/1.5.0/integration/README.md:35-40` — documents `core.*` compatibility and scanning `"core"`.
2. SDK markdown contains:
   - 8 `DP-3510-frameworks` references.
   - 11 `core.<name>` references.
   - 7 `import core.` snippets.
   Examples include `[sdk]/README.md:70-81` and `[sdk]/docs/1.5.0/getting-started.md:31-39`.
3. SDK markdown also contains 17 fully qualified `infra_plane_integration_sdk....` references, including 6 import snippets. These matter for the later SDK package rename.
4. Infra-plane markdown has no core Java package references. Its only non-Java core dependency reference is the POM artifact line.

#### GitHub workflows and repository automation

SDK CI is the only downstream workflow found:

- `[sdk]/.github/workflows/ci.yml:19-36` — checkout core, install core, build SDK.

This workflow does not name the Maven groupId, but it creates a temporal coupling to core's checked-out default branch. If core's breaking rename lands on that branch before the SDK migration, the SDK build will fail even before any SDK workflow edit.

Pre-existing copied-core automation/documentation defects:

- `[sdk]/.github/dependabot.yml:3-7` — Maven directory is `/core`, although the SDK project lives in `/infra-plane-integration-sdk`.
- `[sdk]/.github/PULL_REQUEST_TEMPLATE.md:15` — verification says `cd core && mvn clean verify`.
- `[sdk]/CONTRIBUTING.md:10-16` and `:34` — also refer to `cd core` and `core/target`.
- `[sdk]/.github/ISSUE_TEMPLATE/bug_report.yml` and `feature_request.yml` — describe “core” behavior/improvements.

These are not caused by the package rename, but they will confuse migration verification unless corrected in the SDK initiative.

Infra-plane has no `.github` workflow directory, no tests, and no documented build command in its README.

#### Docker, scripts, resources, and configuration

1. No Dockerfile, shell script, docker-compose file, `src/main/resources`, or application properties/yaml files were found in the authorized SDK or infra-plane trees.
2. Core has one docker-compose template at `[core]/docker/java-21/docker-compose.yml`. It references env files and a runnable application JAR, not Java packages.
3. Core's Docker documentation explicitly states that package names do not affect Docker configuration.
4. Core has one resource file, `core-version.properties`, containing `core.version=${project.version}`. It is loaded by resource name and property key, not by Java package.
5. No `META-INF` service-loader or Spring auto-configuration resource exists in any of the three repositories. Spring discovery currently depends on component scanning/import rather than resource metadata.

## 3. Implementation implications for planners

### 3.1 Treat this as a breaking ecosystem migration

A simultaneous Maven groupId and Java package rename is a breaking change at three levels:

1. **Dependency resolution** — old Maven coordinates do not resolve the new artifact unless relocation metadata exists and is honored.
2. **Source compatibility** — all downstream `import core....` statements fail until rewritten.
3. **Binary compatibility** — precompiled downstream classes reference the old fully qualified type identities and cannot link against the renamed types.

User decision on 2026-12-09: keep version `1.5.0-SNAPSHOT` despite the breaking migration. This is a user-approved product/versioning decision and must be documented as such; it conflicts with strict semantic-versioning expectations if real external consumers exist, but may be acceptable if the artifact has never been publicly released.

### 3.2 Separate dependency-coordinate migration from behavioral dependency upgrades

The wider initiative also contemplates external dependency upgrades. Do not validate a major external dependency migration and the package/coordinate rename in one indistinguishable step if it can be avoided. The rename already creates a large compile surface and one silent Spring runtime trap. A controlled sequence should first prove the pure rename with the existing Spring Boot/Jackson versions, then perform separate dependency-upgrade steps.

### 3.3 Required downstream edit inventory

#### SDK initiative inventory

1. Maven:
   - Update core dependency groupId/version at `[sdk]/infra-plane-integration-sdk/pom.xml:65-69`.
   - In the SDK's own public-coordinate migration, also update its own groupId.
2. Core imports:
   - Rewrite 101 `import core.*` statements across 24 files.
   - Expected pattern if the least-change mapping is approved: `import core.` -> `import io.github.dp3510.core.`.
3. SDK package migration, if included in the later SDK initiative:
   - Rewrite 26 package declarations and 40 internal SDK imports.
   - Move source directories accordingly.
4. Documentation:
   - Update all old Maven coordinate snippets and Java imports in README/docs/changelog.
   - Update fully qualified SDK package references if the SDK root changes.
   - Fix copied-core build instructions in `CONTRIBUTING.md`, PR template, and dependabot configuration as migration hygiene.
5. CI:
   - Keep or deliberately replace the source-install ordering in `[sdk]/.github/workflows/ci.yml:19-36`.
   - Pin the core checkout to a released tag, stable coordinate, or explicitly controlled migration ref; otherwise core's default branch can break SDK CI without any SDK commit.

#### Infra-plane initiative inventory

1. Maven:
   - Update core dependency groupId/version.
   - In infra-plane's own public-coordinate migration, update its own groupId.
2. Core imports:
   - Rewrite 164 `import core.*` statements across 53 files.
3. Spring scanning:
   - Immediately update `[infra]/infra-plane/src/main/java/infra_plane/Main.java:20` when core's package changes.
   - If only core has migrated but infra-plane's own package has not, the interim scan should conceptually be `{"infra_plane", "io.github.dp3510.core"}`.
   - If infra-plane later migrates to `io.github.dp3510.infra_plane`, the final least-change scan would be `{"io.github.dp3510.infra_plane", "io.github.dp3510.core"}`.
   - Prefer a compile-time-safe alternative such as importing the configuration class, if planners accept that design change. Core documentation already mentions `@Import(core.setters.SslSetter.class)` as an alternative.
4. Infra-plane own package migration, if included:
   - Rewrite 66 package declarations and 122 internal `import infra_plane.*` statements.
   - Move source directories accordingly.
5. Verification gap:
   - Add at least a minimal build/test verification path because the repository currently has no tests, no CI, and no documented build command.

### 3.4 Migration ordering and chicken-and-egg analysis

There is **no cyclic Maven dependency** and therefore no true compile-time circular dependency:

- Core does not depend on the SDK or infra-plane.
- SDK depends directly on core.
- Infra-plane depends directly on core.
- Infra-plane does not depend on the SDK.

The chicken-and-egg risk is instead a **publication/CI ordering problem**:

1. Current artifacts are snapshots installed locally, not resolvable public releases.
2. The SDK cannot compile against renamed core until a renamed core artifact is installed locally or otherwise resolvable.
3. The SDK CI currently checks out core's default branch and installs it. If core's breaking migration is merged/published there before the SDK migration, SDK CI enters a broken window.
4. If core migration remains on an unmerged purpose branch, the current SDK workflow has no way to know that branch unless the workflow is changed or a versioned core artifact is made available.
5. Infra-plane has the same local artifact requirement but no CI workflow to expose the problem.

The user-confirmed sequential order remains feasible:

#### Stage 1 — core

1. Implement core coordinate/package rename in core only.
2. Verify core:

```bash
cd /home/main/Projects/Repositories/own/sdks/core/core
mvn clean verify
mvn clean install
```

3. Do not treat compilation of unmodified downstream repositories against renamed core as a pass criterion during the core initiative; failure is expected until their own initiatives.
4. Publish or otherwise make the renamed core artifact available only through the approved publication stage.

#### Stage 2 — SDK

1. Update the SDK POM, imports, tests, docs, and workflow in the SDK initiative.
2. Ensure the renamed core is installed locally first.
3. Verify and install:

```bash
cd /home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk/infra-plane-integration-sdk
mvn clean verify
mvn clean install
```

#### Stage 3 — infra-plane

1. Update infra-plane's POM, imports, and Spring scan string.
2. Ensure the renamed core is installed locally first.
3. Run the Maven verification build from the project directory:

```bash
cd /home/main/Projects/Repositories/own/apps/infra-plane/infra-plane
mvn clean verify
```

This exact command is not documented in the repository; it is the standard Maven lifecycle inference from the existing POM. Because infra-plane has no test tree or CI, planners should treat this as a verification gap and add a smoke/integration check rather than relying on compilation alone.

Strictly technically, SDK and infra-plane could migrate in parallel after core because both depend directly on core. The sequential SDK-second/infra-third order is a release-management choice, not a Maven graph requirement.

### 3.5 Recommended verification gates

Static migration gates after each downstream migration:

1. No old core imports remain:

```text
^import core\.
```

2. No structurally significant `"core"` Java string remains, except deliberate prose:
   - In infra-plane, the scan string at `Main.java:20` must no longer be `"core"`.
   - Log messages such as “failed to start core layer” are product language and do not need renaming.
3. No old Maven group remains in active dependency coordinates:

```text
DP-3510-frameworks
```

Be careful not to reject unrelated text such as `com.fasterxml.jackson.core`, GitHub `DP-3510/core` repository coordinates, `core-env` Docker directory names, or `CORE_AUTO_START` environment variable names.

4. Maven dependency-tree checks should prove:
   - no `DP-3510-frameworks:core` artifact remains;
   - exactly one new core artifact/version is present;
   - no mixed old/new core graph exists.

5. For SDK:
   - run the full existing JUnit suite through `mvn clean verify`;
   - keep the request-builder contract tests green because they directly instantiate core types.
6. For infra-plane:
   - compile/package successfully;
   - add or perform a Spring context smoke check proving that the `SslSetter`/`WebServerFactoryCustomizer` path is active after the package rename;
   - ideally test with `SSL_ENABLED` and `mTLS_ENABLED` because core documentation identifies silent loss of this customizer as a common integration mistake.
7. For cross-process compatibility:
   - add or run an integration contract test in which infra-plane returns a `ProcessingResult` JSON response and the SDK `ResponseHandler` parses it.
   - If rolling upgrades matter, test both directions: old SDK against new server and new SDK against old server. Package-renamed Java types cannot be mixed inside one JVM, but the HTTP schema may remain compatible.

### 3.6 Relocation metadata and compatibility notes

External Maven evidence relevant to the decision:

- Sonatype's coordinate guide says GitHub namespaces use `io.github.<username>` and hyphens are acceptable in groupIds even when invalid in Java package names.
- Maven's relocation guide describes publishing minimal relocation POMs under old coordinates.
- Java library best-practice guidance discusses renaming Maven coordinates and packages together for breaking changes.

Implications:

1. Relocation metadata redirects **artifact coordinates only**. It cannot make `core.tools.debugging.ProcessingResult` and `io.github.dp3510.core.tools.debugging.ProcessingResult` the same Java type.
2. If the old `DP-3510-frameworks:core` artifact was never published, relocation metadata is largely moot. Local documentation says publication is not complete.
3. The old groupId `DP-3510-frameworks` is not a reverse-DNS namespace the project can plausibly verify for new Maven Central publication. If no legacy artifact already exists on Central, publishing a relocation POM under that group may be impossible as well as unnecessary.
4. If old artifacts were published anywhere outside Central, a relocation POM in that repository would still be useful for dependency resolution, but compatibility notes remain mandatory.
5. Regardless of relocation, downstream users need a compatibility matrix similar to:

| Line | Maven coordinate | Java package root | Compatibility |
| --- | --- | --- | --- |
| Legacy | `DP-3510-frameworks:core` | `core.*` | Legacy source/binary line |
| Renamed breaking line | `io.github.dp-3510:core` | `io.github.dp3510.core.*` | Requires recompilation and import migration |

6. Downstream users should be explicitly warned not to put old and new core artifacts on the same application classpath. Unlike ordinary duplicate classes, renamed packages can coexist while creating two disconnected static `ModuleManager` runtimes.

## 4. Contradictions, risks, and open questions

### Contradictions and pre-existing inconsistencies

1. Core's documentation has version wording inconsistencies:
   - README describes `1.4.5` while the current artifact is `1.5.0-SNAPSHOT`.
   - Integration guide says “consume ... version `1.4.5`” but shows dependency `1.5.0-SNAPSHOT`.
   This must be settled before writing final migration/compatibility notes.
2. SDK changelog has two adjacent `1.5.0-SNAPSHOT` headings, which complicates versioned migration documentation.
3. SDK contributor/automation files incorrectly reference a `core` project directory even though they live in the SDK repository.
4. Infra-plane README calls the service “containerized”, but no Dockerfile or docker-compose file exists in the authorized tree.
5. Infra-plane has no test tree, no CI workflow, and no documented build command. Compilation alone will not catch the silent Spring component-scan regression.
6. User chose to keep `1.5.0-SNAPSHOT` despite the breaking migration; this is a product decision but conflicts with strict semantic-versioning expectations if external consumers exist.

### Risks

1. **Silent Spring misconfiguration** — failure to update the `"core"` scan string can disable port/SSL/mTLS customization without a compile error.
2. **Mixed old/new core runtime** — old and new artifacts can coexist because both Maven coordinates and Java binary names differ, but each copy has independent static state.
3. **Transitive public API breakage** — SDK users must migrate too because core types appear in SDK method signatures and constructors.
4. **Broken CI window** — SDK CI tracks the core repository's default branch, so upstream merging can break SDK before the SDK initiative starts.
5. **Documentation drift** — core and SDK docs contain many fully qualified imports and old coordinates; missing them will produce incorrect public examples.
6. **Overbroad search/replace** — naive replacement of the word `core` would damage unrelated things such as `com.fasterxml.jackson.core`, GitHub repository names, `core-env` Docker concepts, `CORE_AUTO_START`, and ordinary prose.
7. **Unverified wire compatibility** — the inference that HTTP JSON remains compatible is strong but untested; only a contract test can confirm it.

### Open questions for planners

1. Is `io.github.dp-3510` verified in the Central Portal?
2. Does artifactId remain `core`? Research recommends yes.
3. Exact version policy now that the user chose to keep `1.5.0-SNAPSHOT` despite breaking changes: is this because no external consumers exist?
4. Whether core's migration branch is allowed to land before downstream migrations, or whether downstream CI should pin a specific core tag/ref to avoid broken windows.
5. Whether infra-plane should keep string-based scanning or move to compile-time-safe explicit import of `SslSetter`.
6. Whether relocation metadata is needed at all, given local evidence that the artifacts have not yet been publicly released.
7. Which facts are feature-branch-only rather than strict-`main` baseline facts.

## 5. Sources inspected

### Initiative and planning documents

- `[core]/plan/oss-readiness-core/PLAN.md`
- `[core]/plan/oss-readiness-core/STATUS.md`
- `[core]/plan/README.md`

### Core repository primary evidence

- `core/pom.xml`
- `README.md`
- `CHANGELOG.md`
- `docs/1.5.0/integration/README.md`
- `docs/1.5.0/integration/docker-java-21.md`
- `docs/1.5.0/components/SslSetter.md`
- `.github/workflows/ci.yml`
- `docker/java-21/docker-compose.yml`
- `core/src/main/resources/core-version.properties`
- `core/src/main/java/core/main/ModuleManager.java`
- `core/src/main/java/core/setters/SslSetter.java`
- `core/src/main/java/core/tools/CoreVersion.java`
- `core/src/main/java/core/tools/debugging/ProcessingResult.java`
- `core/src/main/java/core/tools/debugging/ExceptionDiagnostics.java`
- `core/src/main/java/core/terminal/available_commands/status/RuntimeStatusCommand.java`
- `core/src/main/java/core/terminal/available_commands/status/AdditionalModulesStatsCommand.java`
- `core/src/test/java/core/BackwardCompatibilityTest.java`

### SDK primary evidence

- `infra-plane-integration-sdk/pom.xml`
- `README.md`
- `CHANGELOG.md`
- `CONTRIBUTING.md`
- `.github/workflows/ci.yml`
- `.github/dependabot.yml`
- `.github/PULL_REQUEST_TEMPLATE.md`
- `docs/1.5.0/README.md`
- `docs/1.5.0/getting-started.md`
- `docs/1.5.0/integration/README.md`
- All SDK production and test Java files through repository-wide import/package searches, with detailed reads of `L1AppStarter`, `L1DataLoadController`, `InfrastructureSecretsLoader`, `L1CommandSetter`, `InfraPlaneAdapter`, `AnyDataRequestsBuilder`, `ResponseHandler`, and `RequestsBuilderContractTest`.

### Infra-plane primary evidence

- `infra-plane/pom.xml`
- `README.md`
- All infra-plane production Java files through repository-wide import/package searches, with detailed reads of `Main`, `L2AppStarterImpl`, `AdditionalDataLoadController_Impl`, `MongoDBSetter`, `AdditionalSecrets_Loader`, `Base_Controller`, `Universal_Controller`, `Token_Model`, `Universal_RepositoryInt`, and `Universal_Service`.

### Search sweeps performed

Within the authorized roots only, searches covered:

- Maven coordinate strings: `DP-3510-frameworks`, `<artifactId>core</artifactId>`
- Java imports: `^import core\.`, `^import infra_plane\.`, `^import infra_plane_integration_sdk\.`
- Package declarations: `^package core...`, `^package infra_plane...`, `^package infra_plane_integration_sdk...`
- Static/wildcard imports and fully qualified references
- Spring scan references: `ComponentScan`, `scanBasePackages`, `basePackages`
- Reflection and class-name lookup patterns
- Serialization patterns
- Legacy compatibility names
- `distributionManagement` and `relocation`
- Resource, Docker, script, workflow, `META-INF`, and `module-info.java` file inventories

### External orientation sources

- Sonatype Central coordinate requirements: https://central.sonatype.org/publish/requirements/coordinates/
- Maven relocation guide: https://maven.apache.org/guides/mini/guide-relocation.html
- Java library best practice on renaming artifacts and packages together: https://jlbp.dev/JLBP-6

### Access and verification gaps

- No secrets, `.env` files, private keys, foreign mailboxes, or controller-side state were read.
- No files were modified.
- No Maven builds were run because the researcher profile is read-only and builds would create `target/` output.
- Maven Central publication status was not authoritatively verified through a repository-manager query; local documentation says public release publication is not complete, but publication planning should verify this directly.
