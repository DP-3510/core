# Migration architecture — package, Maven coordinates, and dependencies

- initiative: `oss-readiness-core`
- section owner: migration architecture planner
- status: DRAFT planning section for orchestrator merge
- planning date: 2026-12-09
- implementation baseline: refreshed strict `origin/main` `eed7931cc889afc706bab2466c0042e1226e16a6` in `research/strict-main-baseline-refresh.md`, subject to the repeat-fetch/reanalysis hard gate
- planning constraint: this file is a plan only; it is not implementation approval and does not authorize publication by itself

## 1. Planning inputs and baseline corrections

Primary inputs:

1. `plan/oss-readiness-core/research/maven-java-coordinates.md`
2. `plan/oss-readiness-core/research/external-dependencies.md`
3. `plan/oss-readiness-core/research/downstream-integration-impact.md`
4. `plan/oss-readiness-core/research/core-current-state.md`
5. `plan/oss-readiness-core/research/strict-main-baseline-refresh.md`
6. `plan/oss-readiness-core/research/style-impl-migration.md`
7. Repository evidence in `core/pom.xml`, `README.md`, `.github/workflows/ci.yml`, production sources, test sources, and the two authorized downstream roots.

Strict-baseline correction to earlier feature-branch counts:

- Refreshed strict `origin/main` has 83 production Java files and 22 test Java files.
- Refreshed strict `origin/main` has 109 `@Test` annotations.
- Strict production rename surface measured from `origin/main`: 83 package declarations and 279 `import core.*` statements.
- Strict test rename surface measured from refreshed `origin/main`: 22 package declarations and 93 `import core.*` statements.
- Eight production imports are wildcard `import core.<subpackage>.*;` imports; there are no `import static core.*` imports.
- `core/src/test/java/core/tools/debugging/FileLoggingRebuildIntegrationTest.java` and the six former file-logging correction commits are included in refreshed strict `origin/main`, per `research/strict-main-baseline-refresh.md`.

## 2. Confirmed decisions this architecture must honor

1. Maven groupId direction is exactly `io.github.dp-3510`.
2. Java package root direction is exactly `io.github.dp3510.core.*` for core.
3. ArtifactId remains `core`; research recommends keeping it because it already follows Maven lowercase artifact conventions and changing it would add cost without technical benefit.
4. Version remains `1.5.0-SNAPSHOT` during this initiative despite the breaking migration. This is a user-approved product decision, not a claim of semantic-versioning correctness.
5. API cleanup is package rename only. Do not remove deprecated compatibility APIs and do not correct public typos such as `managment`, `setBuildInCommands`, `VaultServerAddapter`, `Command_Setter`, or `builBasicConfigModules`.
6. The implementation base is strict latest `origin/main`; the former file-logging correction commits are baseline content in the refreshed strict main.
7. Core, SDK, and infra-plane are sequential initiatives. This initiative does not modify downstream repositories.
8. Latest stable major dependency migration is in scope, but the migration must remain controlled and verifiable rather than chasing every newest minor artifact.
9. `// WRITE` remains valid only for genuine CRUD write sections. Core's four non-CRUD uses become `// IMPL` in the separately owned style migration; the package migration must not overwrite or conflict with that correction.
10. Open-source depth is maximum autonomous readiness, including Maven-Central-ready metadata/build guidance, but no real Central publication and no secret or credential use.

## 3. Target architecture and exact project/package structure

### 3.1 Project shape

The repository keeps its existing nested Maven project shape:

```text
<core-repository-root>/
├── core/
│   ├── pom.xml
│   └── src/
│       ├── main/
│       │   ├── java/io/github/dp3510/core/...
│       │   └── resources/core-version.properties
│       └── test/java/io/github/dp3510/core/...
├── README.md
├── docs/1.5.0/...
└── ...
```

Architecture decisions:

1. Do not add a root aggregator POM; none exists now and none is needed for this initiative.
2. Keep the Maven module directory name `core/`; it is a repository layout detail, not the Java package root.
3. Keep packaging as `jar`.
4. Do not add `module-info.java` in this initiative. Add only `Automatic-Module-Name` as described in section 4. A full explicit JPMS module descriptor would require a separate design for optional Spring dependencies, Jackson API exposure, downstream consumers, and runtime accessibility; that is larger than the confirmed package/coordinate migration.
5. Keep the single resource `core/src/main/resources/core-version.properties` unchanged in name and keep the property key `core.version` unchanged because artifactId remains `core` and this key is runtime metadata, not a Java package name.
6. Keep environment-variable names, terminal command names, module keys, and product/prose uses of the word `core` unchanged.

### 3.2 Package transformation rule

Every production and test type moves by the same prefixing rule:

```text
core<optional-subpackage>.<Type>
    -> io.github.dp3510.core<optional-subpackage>.<Type>
```

Examples:

```text
core.main.CoreStarter
    -> io.github.dp3510.core.main.CoreStarter

core.tools.debugging.ProcessingResult
    -> io.github.dp3510.core.tools.debugging.ProcessingResult

core.terminal.available_commands.configurations_secrets_managment.BuildConfigurationsModulesCommand
    -> io.github.dp3510.core.terminal.available_commands.configurations_secrets_managment.BuildConfigurationsModulesCommand
```

The misspelled package segment `configurations_secrets_managment` is intentionally preserved because the user approved package rename only, not public typo correction.

### 3.3 Exact strict-main package domains

Counts are `production files/test files` in strict `origin/main`.

| Current package | Future package | Files |
| --- | --- | ---: |
| `core` | `io.github.dp3510.core` | 0/6 |
| `core.builders` | `io.github.dp3510.core.builders` | 1/0 |
| `core.builders.clients` | `io.github.dp3510.core.builders.clients` | 3/1 |
| `core.builders.env.configurations` | `io.github.dp3510.core.builders.env.configurations` | 6/1 |
| `core.configs` | `io.github.dp3510.core.configs` | 6/0 |
| `core.interfaces` | `io.github.dp3510.core.interfaces` | 8/0 |
| `core.lifecycle` | `io.github.dp3510.core.lifecycle` | 4/0 |
| `core.loaders` | `io.github.dp3510.core.loaders` | 1/0 |
| `core.loaders.env.secrets` | `io.github.dp3510.core.loaders.env.secrets` | 2/0 |
| `core.loaders.remote.secrets` | `io.github.dp3510.core.loaders.remote.secrets` | 1/1 |
| `core.main` | `io.github.dp3510.core.main` | 4/0 |
| `core.processing` | `io.github.dp3510.core.processing` | 1/1 |
| `core.secrets` | `io.github.dp3510.core.secrets` | 1/1 |
| `core.setters` | `io.github.dp3510.core.setters` | 3/1 |
| `core.terminal` | `io.github.dp3510.core.terminal` | 2/2 |
| `core.terminal.available_commands.configurations_secrets_managment` | `io.github.dp3510.core.terminal.available_commands.configurations_secrets_managment` | 5/0 |
| `core.terminal.available_commands.main` | `io.github.dp3510.core.terminal.available_commands.main` | 6/0 |
| `core.terminal.available_commands.status` | `io.github.dp3510.core.terminal.available_commands.status` | 9/0 |
| `core.terminal.tools` | `io.github.dp3510.core.terminal.tools` | 3/1 |
| `core.tools` | `io.github.dp3510.core.tools` | 4/4 |
| `core.tools.adapters` | `io.github.dp3510.core.tools.adapters` | 2/0 |
| `core.tools.debugging` | `io.github.dp3510.core.tools.debugging` | 7/3 |
| `core.tools.other` | `io.github.dp3510.core.tools.other` | 3/0 |
| `core.tools.security` | `io.github.dp3510.core.tools.security` | 1/0 |
| **Total** | | **83/22** |

### 3.4 API-preservation rules inside the renamed packages

The rename must not be used as a hidden API-cleanup exercise:

1. Simple class names remain unchanged.
2. Method names and signatures remain unchanged except where a dependency migration forces the type of an already-external dependency, such as Jackson `ObjectMapper`/`JsonNode`.
3. Deprecated compatibility classes and methods remain present, including `VaultServerAddapter`, `Command_Setter`, `builBasicConfigModules`, legacy void methods, and legacy plural additional-module methods.
4. `setBuildInCommands` remains spelled exactly as it is.
5. `BackwardCompatibilityTest` is mechanically moved and rewired but its compatibility-preservation intent is not weakened. Its simple-name reflection assertions should continue to pass under the new package root. Despite its historical name, it must not be presented as proof of old-package binary compatibility after the rename; it verifies the preserved legacy simple API surface only.
6. No dual-package compatibility layer is added. Research correctly rejects it as costly and incomplete because static methods, type identity, and static module state cannot be transparently bridged.
7. Internal import-section comments remain in the existing DP-3510 order. Inside core itself, core types remain `// own` imports even though their fully qualified names change.

## 4. Maven coordinate migration and publication architecture

### 4.1 Exact coordinate policy

| Coordinate item | Current | Target during this initiative | Notes |
| --- | --- | --- | --- |
| groupId | `DP-3510-frameworks` | `io.github.dp-3510` | Lowercase GitHub-mapped Maven Central namespace form. |
| artifactId | `core` | `core` | Unchanged. |
| version | `1.5.0-SNAPSHOT` | `1.5.0-SNAPSHOT` | User-approved despite breaking changes. |
| packaging | `jar` | `jar` | Unchanged. |
| Java release | `21` | `21` | Unchanged. |

Evidence: current coordinates are in `core/pom.xml:8-11`; the namespace and hybrid-coordinate analysis is in `research/maven-java-coordinates.md` sections 2.2-2.4 and 3.1.

Important interpretation of the version decision:

1. `1.5.0-SNAPSHOT` is acceptable as the development version for this initiative because no real publication is in scope.
2. It is not publishable as a Maven Central release version because Central rejects `-SNAPSHOT` releases.
3. The package and groupId migration is binary/source incompatible. If any real external consumers exist, semantic-versioning expectations would normally require a major-version signal. The user has chosen not to renumber now; documentation must state the incompatibility explicitly instead of hiding it.
4. A future real release requires a separate maintainer/user release-version decision. This plan does not silently choose `1.5.0` or `2.0.0`.

### 4.2 Required POM metadata

Current `core/pom.xml` already contains the Maven Central required metadata categories: name, description, URL, license, developer, and SCM (`core/pom.xml:13-38`). `issueManagement` is optional but already present (`core/pom.xml:40-43`). Therefore the metadata architecture is:

1. Change the groupId.
2. Keep the existing metadata structure.
3. Do not add relocation metadata to the new artifact POM.
4. Keep the existing `central-publishing-maven-plugin` arrangement.
5. Keep the release profile structure, with plugin versions updated as listed in section 5.

Relocation analysis:

- Maven relocation metadata belongs in a final artifact published under the old coordinates; it cannot preserve binary compatibility and cannot help pinned old versions.
- Local documentation says public release publication is incomplete, and the old groupId `DP-3510-frameworks` is not a plausible verifiable reverse-DNS Central namespace.
- Therefore no relocation work is planned unless the user/orchestrator proves that old artifacts were actually publicly distributed somewhere. This remains an open verification question, not an implementation task in the approved scope.

### 4.3 `Automatic-Module-Name` recommendation

Recommendation: add `Automatic-Module-Name: io.github.dp3510.core` to the main JAR manifest.

Justification:

1. Without the manifest entry, a classpath-oriented `core` JAR would receive an unstable/generic automatic module name derived from the JAR file name, effectively `core`.
2. `io.github.dp3510.core` is unique, matches the new package root, and does not split packages with the planned downstream roots `io.github.dp3510.infra_plane_integration_sdk` or `io.github.dp3510.infra_plane`.
3. The entry is useful to JPMS consumers without imposing a full module-info design on this initiative.
4. It does not change classpath behavior for existing build usage.

Implementation shape:

```xml
<plugin>
    <groupId>org.apache.maven.plugins</groupId>
    <artifactId>maven-jar-plugin</artifactId>
    <version>3.5.1</version>
    <configuration>
        <archive>
            <manifestEntries>
                <Automatic-Module-Name>io.github.dp3510.core</Automatic-Module-Name>
            </manifestEntries>
        </archive>
    </configuration>
</plugin>
```

Place this plugin declaration in `core/pom.xml` under `<build><plugins>` with the other build plugins. No explicit execution is needed because the standard `jar` lifecycle binding uses the declared jar-plugin configuration.

The frozen dependency research did not inventory `maven-jar-plugin` because it was not previously declared. A supplemental planner lookup of Maven Central metadata on 2026-12-09 found stable `3.5.1` and Maven-4 plugin lines still beta: `https://repo.maven.apache.org/maven2/org/apache/maven/plugins/maven-jar-plugin/maven-metadata.xml`. The implementer should revalidate the metadata immediately before editing; do not use the 4.x beta line in this initiative.

## 5. External dependency and build-plugin migration architecture

### 5.1 Exact target dependency set for core

Use the research-recommended Boot-aligned target set:

| Area | Target | Exact policy |
| --- | --- | --- |
| Java release | `21` | Unchanged. |
| Spring Boot BOM | `org.springframework.boot:spring-boot-dependencies:4.2.0` | Update `spring-boot.version` from `3.5.11` to `4.2.0`. |
| Spring web integration | `org.springframework.boot:spring-boot-starter-webmvc` | Replace optional `spring-boot-starter-web`; keep `<optional>true</optional>` and no explicit version. |
| Jackson | `tools.jackson.core:jackson-databind` | Replace `com.fasterxml.jackson.core:jackson-databind`; no explicit version so Boot `4.2.0` manages Jackson `3.1.8`. |
| JUnit Jupiter | `org.junit.jupiter:junit-jupiter` | Remove the redundant `${junit.version}` pin so Boot `4.2.0` manages JUnit `6.1.3`; keep test scope. |
| MongoDB artifacts | none | No core dependency; downstream-only concern. |

Strict-main JUnit source usage is mainstream Jupiter only: `org.junit.jupiter.api.Test`, `AfterEach`, `io.TempDir`, `function.Executable`, and `Assertions` static imports. No JUnit 4/vintage imports were found, so the expected JUnit 6 source migration surface is zero unless compile verification exposes a behavioral/API edge.

Do not target Jackson `3.3.0` for the initial migration even though it is newer: it is not the Jackson-designated LTS line, while `3.1.x` is the LTS line and Boot `4.2.0` aligns with `3.1.8`. Do not independently override to the already visible newer LTS patch `3.1.9` in the first controlled migration; research deliberately prefers Boot-tested alignment unless the user/orchestrator explicitly reconfirms otherwise. Immediately before implementation, recheck whether a security-patched Jackson `3.1.10+` or a Boot patch release managing such a fixed Jackson version has become available. Do not silently override the frozen plan; escalate/reconfirm if the security situation has changed. If a Jackson patch override is explicitly approved, the Maven mechanism is to import `tools.jackson:jackson-bom:<approved-version>` before the Spring Boot BOM in `dependencyManagement`, not to rely on a property override through an import-scoped Boot BOM.

### 5.2 Exact target plugin set for core

| Plugin | Current | Target |
| --- | ---: | ---: |
| `maven-enforcer-plugin` | `3.4.1` | `3.7.0` |
| `maven-resources-plugin` | `3.3.1` | `3.5.0` |
| `maven-compiler-plugin` | `3.11.0` | `3.16.0` |
| `maven-surefire-plugin` | `3.2.5` | `3.6.1` |
| `jacoco-maven-plugin` | `0.8.12` | `0.8.16` |
| `central-publishing-maven-plugin` | `0.12.0` | `0.12.0` unchanged |
| `maven-source-plugin` release profile | `3.3.1` | `3.4.0` |
| `maven-javadoc-plugin` release profile | `3.11.2` | `3.12.0` |
| `maven-gpg-plugin` release profile | `3.2.7` | `3.2.8` |
| `maven-jar-plugin` | not declared | `3.5.1` for the manifest entry, subject to implementation-time revalidation |

Additional plugin/build policy:

1. Do not use Maven 4 or Maven-4 beta plugin lines in this initiative.
2. Keep the Java enforcer range `[21,22)` unless a separate user decision changes the supported Java baseline.
3. Keep the Maven enforcer floor `[3.8,)` for now because Boot 4 does not require raising it. Separately decide in documentation whether to recommend/test Maven `3.10.2`, the latest stable research found.
4. Keep `-Xlint:all` and `-Werror`; warnings becoming build failures is desirable for open-source readiness but is a compile-risk amplifier.
5. Ordering policy: the general plugin upgrade intentionally occurs after the package and external-dependency migrations in this section. The current compiler/surefire versions are sufficient for the pre-migration baseline and satisfy JUnit 6's minimum Surefire requirement, so keeping them fixed through the earlier gates reduces confounding variables; new warnings then become attributable to the isolated plugin step.

### 5.3 Core source migration required by Spring Boot 4

Exact compile surface:

1. `core/src/main/java/core/setters/SslSetter.java:5` currently imports `org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory`.
2. `core/src/test/java/core/setters/SslSetterTest.java:7` repeats that import.
3. Boot 4 target import is `org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory`.
4. `org.springframework.boot.web.server.Ssl` and `org.springframework.boot.web.server.WebServerFactoryCustomizer` remain valid in Boot `4.2.0` according to the research and the current Spring API documentation evidence.
5. Do not replace the starter with the narrower `spring-boot-tomcat` module in the initial migration. Research identifies that only as a later compile-verified optimization; `spring-boot-starter-webmvc` is the low-risk Boot-endorsed target.

### 5.4 Core source migration required by Jackson 3

Sequencing note: in the authoritative order, the Spring Boot migration and the JUnit pin removal complete before the Jackson gate. After the Boot migration and before the Jackson gate, the local compile tree can temporarily contain direct Jackson 2 plus transitive Jackson 3 from the Boot webmvc starter. Because their Java packages differ, that transitional coexistence is expected and is not the final architecture. The same Boot BOM switch also temporarily moves the direct Jackson 2 resolution from `2.19.4` to Boot-managed `2.21.8`; treat that as a known transient side effect when isolating any Spring-gate test failure. The Jackson gate removes the direct Jackson 2 dependency and migrates core source usage; final verification must show no resolved `com.fasterxml.jackson.core:jackson-databind` artifact.

Exact production files with Jackson coupling in strict `origin/main`:

1. `core/src/main/java/core/builders/ModuleBuilderController.java` — imports and instantiates `ObjectMapper`.
2. `core/src/main/java/core/main/ModuleManager.java` — exposes `ObjectMapper` in public static getter/setter signatures.
3. `core/src/main/java/core/loaders/remote/secrets/NetworkSecretsLoader.java` — stores `JsonNode`, returns `ProcessingResult<JsonNode>`, and uses `asText()`.
4. `core/src/main/java/core/tools/adapters/VaultServerAdapter.java` — exposes `ProcessingResult<JsonNode>`, uses `ObjectMapper.readTree(...)`.
5. `core/src/main/java/core/tools/adapters/VaultServerAddapter.java` — deprecated compatibility subclass with `ProcessingResult<JsonNode>` in the override signature.

Exact test files with Jackson coupling:

1. `core/src/test/java/core/ColdStartBootstrapTest.java`
2. `core/src/test/java/core/loaders/remote/secrets/NetworkSecretsLoaderTest.java`

Required migration shape:

1. Replace `com.fasterxml.jackson.databind.*` imports with `tools.jackson.databind.*` imports.
2. Replace `JsonNode.asText()` usage with `JsonNode.asString()`.
3. `isMissingNode()`, `isNull()`, `get(...)`, `at(...)`, and `ObjectMapper.readTree(String)` remain available in the Jackson 3 line based on the migration/source evidence, but compile verification is mandatory.
4. Keep public signatures using `ObjectMapper` and `JsonNode` simple type names. Their fully qualified external types necessarily change from Jackson 2 to Jackson 3.
5. Minimal construction policy: keep `new ObjectMapper()` exactly as the constructor expression, because the `jackson-databind` `3.1.8` source retains the public no-argument constructor and current core performs no mapper customization. Do not add `JsonMapper`, builders, modules, or settings merely for style. If compilation or review proves this frozen assumption wrong, stop and escalate rather than redesigning mapper construction.
6. Do not migrate `isTextual()`, `isContainerNode()`, or `elements()` in core because strict core sources do not use them. They are downstream SDK migration risks (`asText()`, `isTextual()`, `isContainerNode()`, `elements()`), documented in `research/external-dependencies.md` section 3.5.

### 5.5 Compile-risk register

| Risk | Severity | Exact area | Required treatment |
| --- | --- | --- | --- |
| Boot Tomcat factory package relocation | High compile | `SslSetter`, `SslSetterTest` | Update both imports; run full suite. |
| Optional Spring dependency hides Boot lockstep | High runtime/downstream | consumers scanning/using `SslSetter` | Document Boot 4 requirement for consumers that scan or instantiate `SslSetter`; verify downstream later. |
| Jackson package/group change | High compile/public API | five production files and two test files listed above | Migrate imports and dependency together. |
| Jackson deprecated alias use under `-Werror` | High compile | `NetworkSecretsLoader.asText()` | Use `asString()`; do not rely on deprecated aliases. |
| Jackson `ObjectMapper` immutability/default changes | Medium behavior | Vault parsing and consumers configuring the shared mapper | Keep construction minimal; run Vault stub tests; document immutable/builder-configured Jackson 3 behavior. |
| Jackson serialization defaults | Medium data-contract | downstream Spring serialization of `ProcessingResult`, especially `createdAt` and property ordering | Pure package rename does not change JSON field names, but Boot/Jackson migration requires a downstream wire-contract test before claims are made. |
| JUnit 6 migration | Low/medium test compile | all strict tests | Mainstream Jupiter annotations/assertions are expected to migrate cleanly; compiler/test failures must be fixed in the test migration step. |
| Compiler plugin upgrade plus `-Werror` | Medium compile | all production/test sources | Treat new warnings as migration work; escalate if a warning requires broad redesign rather than a minimal style-preserving correction. |
| Release-profile behavior | Medium packaging | source/javadoc/gpg plugins | Validate source/javadoc artifact creation without secrets; real signing/publication remains outside scope. |
| Maven plugin version drift | Low build | all plugins | Revalidate availability/security immediately before implementation, especially the supplemental jar-plugin version. Do not chase a newer non-security version silently; escalate/reconfirm if the frozen versions no longer match the latest stable metadata. |

## 6. Public API, runtime, and data-contract consequences

### 6.1 Source and binary incompatibility

`core.main.CoreStarter` and `io.github.dp3510.core.main.CoreStarter` are different Java types. Therefore:

1. Old source imports do not compile against the new artifact alone.
2. Already compiled downstream bytecode cannot link against the new artifact alone.
3. Maven treats `DP-3510-frameworks:core` and `io.github.dp-3510:core` as different artifacts, not as two versions of one artifact.
4. Keeping version `1.5.0-SNAPSHOT` does not reduce incompatibility; it only preserves the user-chosen development version line.
5. Because `jackson-databind` is a non-optional direct dependency, consumers also stop receiving Jackson 2 transitively and start receiving Jackson 3. That dependency-graph break is intentional, but it affects even consumers that never name Jackson types themselves.
6. Independent of the core package rename, the Boot 4 migration changes the fully qualified Tomcat factory type in `SslSetter.customize(...)`; consumers that scan, instantiate, subclass, or reflect on `SslSetter` must align with the Boot 4 web-server artifact line.

### 6.2 Static `ModuleManager` split-brain risk

`ModuleManager` is process-wide static mutable state. Because old and new copies of core have different Java binary names and different Maven coordinates, both can be present in one application without ordinary duplicate-class detection. That creates two independent logical core runtimes:

1. independent environments and configuration objects;
2. independent secrets;
3. independent typed/additional module registries;
4. independent terminal state;
5. independent HTTP client and object-mapper state.

The danger is amplified in Spring applications. If an application scans the old `"core"` package while loading the new core artifact, one of these outcomes can occur:

1. no `SslSetter` is found and Tomcat silently starts without the core port/SSL/mTLS customization;
2. an old-core JAR is also present and the old `SslSetter` is discovered, reading the old copy of `ModuleManager` rather than the new one.

Mitigation is downstream verification and documentation, not a core code workaround:

1. exactly one core artifact must be present in each downstream dependency tree;
2. zero `DP-3510-frameworks:core` artifacts may remain;
3. Spring scan/import configuration must be updated in the later infra-plane initiative;
4. users must be warned never to mix old and new core artifacts on one application classpath.

### 6.3 Downstream migration ordering

There is no cyclic Maven dependency: SDK and infra-plane both depend directly on core, while infra-plane does not depend on the SDK. The user-confirmed sequential order remains:

1. **Core first** — migrate, verify, and locally install core.
2. **infra-plane-integration-sdk second** — in its own later initiative, update core coordinates/imports and its own coordinates/packages.
3. **infra-plane third** — in its own later initiative, update core coordinates/imports and Spring scan configuration.

Core initiative acceptance must not require unmodified downstream repositories to compile. Their failure against renamed core is expected until their own initiatives. Conversely, downstream compilation must not be run as a write-producing build inside the core initiative because both downstream roots are read-only evidence sources here.

Downstream contract facts for later initiatives:

1. SDK feature-tree evidence has 101 `import core.*` statements across 24 files; strict-main counts must be re-measured in the SDK initiative.
2. infra-plane feature-tree evidence has 164 `import core.*` statements across 53 files; strict-main counts must be re-measured in the infra-plane initiative.
3. SDK CI currently checks out `DP-3510/core` and installs core before building. If migrated core lands on the default branch before SDK migration, SDK CI can enter a broken window.
4. infra-plane's current Spring scan string is `{"infra_plane", "core"}` at `infra-plane/src/main/java/infra_plane/Main.java:20` in the inspected evidence tree. Interim migration after only core has moved should conceptually scan `{"infra_plane", "io.github.dp3510.core"}`. Final migration after infra-plane's own package rename should conceptually scan `{"io.github.dp3510.infra_plane", "io.github.dp3510.core"}`. Whether to replace string scanning with compile-time-safe explicit import is an open downstream design question.

### 6.4 Runtime and data contracts

No intentional core runtime/data-contract changes are part of the pure package rename:

1. environment-variable names stay unchanged;
2. terminal command names stay unchanged;
3. additional-module keys stay unchanged;
4. resource name `core-version.properties` and property key `core.version` stay unchanged, so `MainConfigurations.CORE_VERSION` continues to come from the filtered project version;
5. default file-logging filename `core.log` stays unchanged;
6. artifactId stays `core`;
7. `ProcessingResult` logical fields and factory methods stay unchanged;
8. Vault KV response path parsing `/data/data` stays unchanged.

Observable-output consequences still exist:

1. fully qualified class names in exception diagnostics, typed-module status, additional-module status, and error messages change;
2. serialized stack traces and log payloads can therefore differ even when behavior is unchanged;
3. `ObjectMapper` and `JsonNode` become Jackson 3 types, so public API consumers using those signatures must migrate even if they do not care about the core package rename;
4. Jackson 3 makes `ObjectMapper` immutable/builder-configured and changes some default settings. Core itself performs no customization, but external consumers that mutate the shared mapper or depend on exact default serialization behavior must re-verify;
5. the HTTP JSON schema used between SDK and infra-plane is inferred to remain field-compatible because no Java type names are deserialized by name. `ProcessingResult` exposes ordinary properties `success`, `createdAt`, `logStatus`, `message`, `log`, `stackTrace`, and `data`; the SDK currently parses the subset `success`, `logStatus`, `message`, `data`, and optional `stackTrace`. This is not proven by an end-to-end test. A downstream contract test is mandatory before claiming rolling-upgrade compatibility.

## 7. Exact migration surfaces and non-mechanical traps

### 7.1 Mechanical source/test rename surface

Strict `origin/main` mechanical surface:

1. Move all 83 production files from `core/src/main/java/core/**` to `core/src/main/java/io/github/dp3510/core/**`.
2. Move all 22 strict test files from `core/src/test/java/core/**` to `core/src/test/java/io/github/dp3510/core/**`.
3. Rewrite 83 production package declarations and 22 test package declarations.
4. Rewrite 279 production `import core.*` statements and 93 test `import core.*` statements.
5. Include the eight production wildcard imports in the rewrite; do not use the migration as a wildcard-import cleanup unless a separately owned style step already covers it.
6. There are no static core imports.
7. Within production/test Java sources, there are no additional fully qualified core type references outside package declarations, imports, and the explicit string literals listed below.
8. Preserve each file's subpackage-relative path exactly; only prefix the directory/root package. Do not flatten or otherwise reorganize packages.
9. Rewrite only anchored package/import forms (`^package core...`, `^import core...`) plus the explicitly named `CallerUtil` string literals. Never run a global replacement for the bare word `core`.
10. Preserve the existing wildcard/import ordering shape except for the added prefix; import cleanup belongs to separately owned style work.

### 7.2 Non-mechanical traps

| File | Current evidence | Required treatment |
| --- | --- | --- |
| `core/src/main/java/core/tools/debugging/CallerUtil.java:17-21` | Exact string literals `core.tools.debugging.CallerUtil`, `core.tools.debugging.ProcessingResult`, `core.tools.debugging.ExceptionDiagnostics` filter stack frames. | Update all three literals to the new fully qualified names. Missing this breaks caller/diagnostic attribution without necessarily failing compilation. |
| `core/src/main/java/core/setters/SslSetter.java:5` | Boot 3 Tomcat factory import. | Update to Boot 4 `org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory`. |
| `core/src/test/java/core/setters/SslSetterTest.java:7` | Same Boot 3 import. | Same migration. |
| Jackson files listed in section 5.4 | Jackson 2 group/package and `asText()`. | Migrate dependency and source together; treat public API breakage as intentional controlled breakage. |
| `core/src/test/java/core/BackwardCompatibilityTest.java` | Verifies legacy simple class/method names. | Move/rename imports only. Do not remove or “correct” legacy APIs. |
| `core/src/main/java/core/tools/CoreVersion.java:29` and `core/src/main/resources/core-version.properties` | Uses property key `core.version`. | Do not rename; it is artifact metadata, not a package reference. |
| `core/src/main/java/core/configs/FileLoggingConfigurations.java:29`, `core/src/main/java/core/builders/env/configurations/FileLoggingConfigurationsBuilder.java:60`, file-logging tests | Use default literal `core.log`. | Do not rename; it is a log filename, not a package reference. |
| `core/src/main/java/core/main/CoreStarter.java:147-148` | Prose `starting core.` | Do not rewrite as part of package migration. |
| `core/src/main/java/core/tools/Output.java:69`, `core/src/main/java/core/terminal/tools/ConsoleController.java:126`, `core/src/main/java/core/terminal/tools/ConsoleController.java:260`, `core/src/main/java/core/terminal/tools/CommandInputStream.java:122` | Four non-CRUD `// WRITE` section comments. | The separately owned style migration changes exactly these to `// IMPL`. The package migration must preserve that correction and must not run concurrently in a conflicting way. |
| `core/src/main/java/core/terminal/available_commands/status/RuntimeStatusCommand.java`, `AdditionalModulesStatsCommand.java`, and `core/src/main/java/core/tools/debugging/ExceptionDiagnostics.java` | Emit runtime class names through reflection. | No code change solely for rename, but expect observable output differences. |

### 7.3 Documentation/build metadata surface

Strict `origin/main` markdown surface measured by planner git scans:

1. Four markdown files contain 24 `import core.` snippets: `README.md`, `docs/1.5.0/README.md`, `docs/1.5.0/getting-started.md`, and `docs/1.5.0/integration/interfaces.md`.
2. Five markdown files plus `core/pom.xml` contain `DP-3510-frameworks` references requiring manual classification as active copy-paste guidance versus historical/migration explanatory text: `CHANGELOG.md`, `README.md`, `docs/1.5.0/README.md`, `docs/1.5.0/getting-started.md`, and `docs/1.5.0/integration/README.md`. That is eight markdown occurrences plus one POM occurrence, nine total strict-main matches.
3. A broader scan for package-like `core.*`/`core.<...>` tokens, excluding `core.log` filename uses and sentence-ending prose, finds 99 candidate occurrences in 36 markdown files. Counts by file are: `CHANGELOG.md` 1; `README.md` 10; `docs/1.5.0/README.md` 2; `docs/1.5.0/architecture/README.md` 12; `docs/1.5.0/components/README.md` 27; `docs/1.5.0/getting-started.md` 11; `docs/1.5.0/integration/README.md` 1; `docs/1.5.0/integration/interfaces.md` 5; `docs/1.5.0/known-issues.md` 1; `docs/1.5.0/terminal/README.md` 2; `docs/1.5.0/usage/configuration.md` 1; `docs/1.5.0/components/SslSetter.md` 2; and one each in `docs/1.5.0/components/{CallerUtil,CommandSetter,Configurations,ConsoleController,CoreBootstrap,CoreLifecycleStatus,CoreRuntimeStatus,CoreStarter,DataLoadController,Environment,ExceptionDiagnostics,HttpClients,HttpRequestSender,LogOutput,ModuleBuilderController,ModuleManager,Output,Parse,ProcessingResult,SecretManager,Sensitive,ShutdownController,TerminalInputStream,VaultServerAdapter}.md`.
4. Count reconciliation: a raw alphanumeric `core.<name>` scan finds 97 lines because it includes three `core.log` filename lines and excludes the five `core.*` compatibility statements. The 99-candidate inventory above deliberately does the opposite classification: it excludes `core.log` as non-package data and includes `core.*` because those statements describe package migration compatibility.
5. Those 99 candidates are not blind rewrite targets. Historical statements about the old `1.3.x`/`1.4.x` lines may remain factual, while active package tables, component type names, copy-paste imports, `@Import` examples, and Spring scan examples must use the new root. The implementer must classify each candidate instead of running a global replacement.
6. Spring scan documentation appears in at least `docs/1.5.0/README.md:70`, `docs/1.5.0/components/SslSetter.md:13-16`, and `docs/1.5.0/integration/README.md:39`; these must use the new package root.
7. Historical CHANGELOG entries must not be rewritten as if old releases used new coordinates. Add a new migration entry instead.

### 7.4 Explicit do-not-rename list

Do not blindly replace the word `core`. In particular, do not rename solely because of this migration:

1. artifactId `core` unless a future user decision changes it;
2. Maven module directory `core/`;
3. resource key `core.version` and resource file `core-version.properties`;
4. default log filename `core.log`;
5. environment variables such as `CORE_AUTO_START`;
6. Docker `core-env` directory names;
7. GitHub repository names/URLs such as `DP-3510/core`;
8. product prose such as “core layer” or “starting core”;
9. `com.fasterxml.jackson.core` as part of the package rename step — the direct Jackson databind coordinate/package is handled only in the separate Jackson migration, while the Jackson 3 `jackson-annotations` compatibility exception may legitimately remain transitive;
10. terminal command names and module keys;
11. the `docs/1.5.0` directory name, because the initiative intentionally keeps the `1.5.0-SNAPSHOT` development version;
12. public typo names explicitly preserved by the user decision.

## 8. Implementation-step breakdown for this planning area

The authoritative ordering is fixed for master-plan integration:

1. strict-main baseline validation;
2. the separately owned persistent `// WRITE`/`// IMPL` guidance correction;
3. the four non-CRUD core comment corrections;
4. env/template public hygiene;
5. one atomic pure package-plus-coordinate migration on the existing dependency/plugin generation;
6. Spring Boot migration;
7. JUnit migration;
8. Jackson migration;
9. general plugin modernization plus `Automatic-Module-Name` metadata;
10. tests, documentation, EXPL artifacts, and final verification.

This ordering resolves the earlier integration contradiction: general plugin modernization is deliberately after the source/dependency migrations so new warnings are attributable to that isolated step. Spring/JUnit and Jackson remain separate controlled gates from one another; no gate merge may hide which migration failed. The pure rename is one atomic master-plan boundary because partial package trees are not independently compilable, but it must preserve the production-compile intermediate proof in its command log before the test-tree move is completed.

External ordering constraint: the separately owned `// WRITE` -> `// IMPL` migration touches `Output.java`, `ConsoleController.java`, and `CommandInputStream.java`, all inside the Java rename surface. It must complete before the package migration and must not run concurrently with it. Env/template hygiene is path-disjoint but is also fixed before the rename in the authoritative master order.

### Step MA-00 — Validate strict-main baseline

- id: `MA-00`
- stage: implementation
- title: Validate strict-main baseline
- goal: Prove that the exact approved strict `origin/main` baseline is current and buildable before any migration edit.
- depends_on: []
- touches: [git branch metadata for the approved purpose branch, Maven `core/target` output, `STATUS.md` evidence log]
- inputs: [`research/strict-main-baseline-refresh.md`, verification section `## 2. Exact baseline-validation implementation step`]
- outputs: [recorded immutable baseline commit hash, baseline build result, go/no-go decision]
- acceptance:
  - Fresh `origin/main` is `eed7931cc889afc706bab2466c0042e1226e16a6` unless it advanced again; any difference at retry requires stopping and repeating delta research.
  - The approved `impr` branch is exactly at that immutable baseline, and the immutable hash is recorded for later rollback/evidence use.
  - `mvn -B -ntp -f core/pom.xml clean verify` ends in `BUILD SUCCESS` before production changes.
  - If the baseline build fails, stop and escalate; do not import out-of-baseline fixes silently.
- size: one verification gate

### Step MA-01 — Perform pure package and coordinate migration

- id: `MA-01`
- stage: implementation
- title: Perform pure package and coordinate migration
- goal: Move production and test sources to `io.github.dp3510.core.*`, rewrite anchored package/import forms and the three `CallerUtil` literals, and change only the Maven groupId while keeping artifactId/version and the existing dependency/plugin generation unchanged.
- depends_on: [`MA-00`, external style-comment step, external env-hygiene step]
- touches: [`core/pom.xml`, `core/src/main/java`, `core/src/test/java`]
- inputs: [sections 3, 4.1, and 7 of this document, `research/maven-java-coordinates.md`, strict-main package/import inventory]
- outputs: [83 moved production files, 22 moved strict-main test files, rewritten package declarations/imports, three updated `CallerUtil` literals, groupId `io.github.dp-3510`]
- acceptance:
  - The implementer command log preserves a production-only intermediate proof: after moving production sources and before accepting the complete test-tree move, `mvn -B -ntp -f core/pom.xml compile` is run and its result is recorded. If it fails, the step stops for correction rather than mixing the failure into later migration work.
  - `find core/src/main/java/io/github/dp3510/core -name '*.java' | wc -l` reports `83` and `find core/src/test/java/io/github/dp3510/core -name '*.java' | wc -l` reports `22` unless approved baseline reanalysis updated those counts.
  - `test ! -d core/src/main/java/core && test ! -d core/src/test/java/core` succeeds.
  - No matches remain for anchored `^package core...` or `^import core...` under `core/src`.
  - `CallerUtil` contains exactly the three new `io.github.dp3510.core.tools.debugging.*` literals and none of the old literals.
  - `core/pom.xml` contains `<groupId>io.github.dp-3510</groupId>`, `<artifactId>core</artifactId>`, and `<version>1.5.0-SNAPSHOT</version>`; no relocation block is added.
  - `mvn -B -ntp -f core/pom.xml clean verify` passes with the still-old external dependency/plugin generation.
  - No `Automatic-Module-Name` plugin configuration is added in this step; that metadata belongs to the later isolated plugin-modernization gate.
  - No deprecated compatibility APIs, wildcard imports, or public typo names are removed/corrected.
- size: one atomic mechanical coordinate/package refactor

### Step MA-02 — Migrate Spring Boot compile surface to 4.2.0

- id: `MA-02`
- stage: implementation
- title: Migrate Spring Boot compile surface
- goal: Move core's optional Spring integration compile surface to Boot `4.2.0` without performing the Jackson source/direct-dependency migration in the same edit.
- depends_on: [`MA-01`]
- touches: [`core/pom.xml`, `core/src/main/java/io/github/dp3510/core/setters/SslSetter.java`, `core/src/test/java/io/github/dp3510/core/setters/SslSetterTest.java`]
- inputs: [`research/external-dependencies.md` sections 2.4 and 3.1-3.3, section 5.3 of this document]
- outputs: [`spring-boot.version` `4.2.0`, optional `spring-boot-starter-webmvc`, Boot 4 Tomcat factory imports]
- acceptance:
  - `spring-boot-starter-web` is absent from active dependencies and optional `spring-boot-starter-webmvc` is present.
  - No source import remains for `org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory`; both SSL files import `org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory`.
  - Dependency-tree inspection shows Boot `4.2.0` artifacts.
  - `mvn -B -ntp -f core/pom.xml clean verify` passes. This Spring proof must be visible independently of the later Jackson proof.
- size: one Spring integration migration

### Step MA-03 — Migrate JUnit to BOM-managed 6.x

- id: `MA-03`
- stage: implementation
- title: Migrate JUnit to BOM-managed 6.x
- goal: Remove the stale explicit JUnit 5 pin and prove the strict test suite on JUnit `6.1.3` as managed by Boot `4.2.0`.
- depends_on: [`MA-02`]
- touches: [`core/pom.xml`, `core/src/test/java` only if compilation requires minimal JUnit 6 fixes]
- inputs: [`research/external-dependencies.md` sections 2.4.4 and 3.1]
- outputs: [no `junit.version` property/pin, BOM-managed `org.junit.jupiter:junit-jupiter:6.1.3`, any necessary minimal test-source migration]
- acceptance:
  - `core/pom.xml` contains no `junit.version` property and no explicit JUnit dependency version.
  - Dependency-tree output shows JUnit Jupiter `6.1.3`.
  - `mvn -B -ntp -f core/pom.xml clean verify` passes. This JUnit proof must be visible independently of the later Jackson proof.
- size: one test dependency migration

### Step MA-04 — Migrate Jackson usage to Jackson 3

- id: `MA-04`
- stage: implementation
- title: Migrate Jackson usage to Jackson 3
- goal: Replace the Jackson 2 dependency and all core Jackson usage with the Boot-aligned Jackson 3 LTS line while preserving the logical public API shape.
- depends_on: [`MA-03`]
- touches: [`core/pom.xml`, `core/src/main/java/io/github/dp3510/core/builders/ModuleBuilderController.java`, `core/src/main/java/io/github/dp3510/core/main/ModuleManager.java`, `core/src/main/java/io/github/dp3510/core/loaders/remote/secrets/NetworkSecretsLoader.java`, `core/src/main/java/io/github/dp3510/core/tools/adapters/VaultServerAdapter.java`, `core/src/main/java/io/github/dp3510/core/tools/adapters/VaultServerAddapter.java`, `core/src/test/java/io/github/dp3510/core/ColdStartBootstrapTest.java`, `core/src/test/java/io/github/dp3510/core/loaders/remote/secrets/NetworkSecretsLoaderTest.java`]
- inputs: [`research/external-dependencies.md` sections 2.4.3 and 3.3-3.4, section 5.4 of this document, Jackson 3 migration guide facts cited there]
- outputs: [`tools.jackson.core:jackson-databind` dependency, migrated imports, `asString()` usage, preserved `ObjectMapper`/`JsonNode` public signature roles]
- acceptance:
  - The Jackson CVE/version gate in verification section `### 7.3 Jackson CVE timing` is resolved immediately before implementation.
  - No `com.fasterxml.jackson.databind` import remains in production or test Java sources.
  - XML inspection proves the old `com.fasterxml.jackson.core` + `jackson-databind` dependency pair is absent and exactly one `tools.jackson.core` + `jackson-databind` dependency pair is present.
  - No `.asText(` call remains; `NetworkSecretsLoader` uses `asString()`.
  - Dependency-tree inspection shows `tools.jackson.core:jackson-databind` from the Boot-managed Jackson 3 line and no resolved `com.fasterxml.jackson.core:jackson-databind` artifact.
  - `mvn -B -ntp -f core/pom.xml clean verify` passes, including Vault stub coverage.
- size: one external public-type migration

### Step MA-05 — Upgrade build and release plugins and JAR metadata

- id: `MA-05`
- stage: implementation
- title: Upgrade build and release plugins and JAR metadata
- goal: Apply the exact frozen stable plugin set, add maven-jar-plugin configuration for `Automatic-Module-Name: io.github.dp3510.core`, and isolate any warnings-as-errors fallout after all source/dependency migrations.
- depends_on: [`MA-04`]
- touches: [`core/pom.xml`, minimal warning-correction source files only if the upgraded compiler makes an existing warning fatal]
- inputs: [`research/external-dependencies.md` section 3.2, sections 4.3 and 5.2 of this document]
- outputs: [updated plugin versions, no Maven-4 beta plugin lines, exact automatic-module manifest configuration, build passing with `-Xlint:all -Werror`]
- acceptance:
  - Plugin versions match section 5.2 exactly unless implementation-time revalidation identifies a security correction explicitly approved by the orchestrator/user.
  - `central-publishing-maven-plugin` remains `0.12.0`; maven-jar-plugin `3.5.1` is revalidated before use.
  - `mvn -B -ntp -f core/pom.xml clean verify` passes.
  - The built JAR manifest contains exactly one `Automatic-Module-Name: io.github.dp3510.core` entry.
  - If a compiler warning requires broad redesign rather than a minimal DP-style correction, stop and escalate instead of expanding scope.
- size: one build-plugin/metadata concern

### Step MA-06 — Verify final dependency tree and release artifact shape

- id: `MA-06`
- stage: tests
- title: Verify dependency tree and release artifact shape
- goal: Prove the final resolved dependency graph and artifact shape required for Maven Central without real publication or secret use.
- depends_on: [`MA-05`]
- touches: [Maven `core/target` outputs, local Maven repository verification artifact, verification evidence]
- inputs: [final migrated `core/pom.xml`, verification sections `### 3.2 V-BUILD`, `### 3.3 V-DEPS`, and `### 3.11 V-RELEASE`]
- outputs: [effective-POM/dependency-tree evidence, main/sources/javadoc artifacts, manifest evidence, local-install evidence, explicit unsigned-dry-run limitation]
- acceptance:
  - Effective-POM/dependency-tree inspection shows project groupId `io.github.dp-3510`, Boot `4.2.0`, `tools.jackson.core` Jackson 3, JUnit 6, no `DP-3510-frameworks` Maven coordinate, and no resolved `com.fasterxml.jackson.core:jackson-databind` artifact.
  - Main, sources, and Javadoc artifacts exist in the approved verification flow.
  - The main JAR manifest contains exactly `Automatic-Module-Name: io.github.dp3510.core` and the filtered resource remains `core.version=1.5.0-SNAPSHOT`.
  - Final `clean install` proves the consumer-local artifact path without publishing anything.
  - Evidence explicitly states that GPG signatures and real publication were not tested.
- size: one release-shape verification gate

### Step MA-07 — Audit migration documentation consequences

Cross-section ownership note: the master plan's documentation steps own the editorial writing. This architecture step is a content audit/fallback checklist only; do not run duplicate editorial passes over the same files.

- id: `MA-07`
- stage: docs
- title: Audit migration documentation consequences
- goal: Ensure active user-facing examples and migration notes use the new Maven coordinates, Java imports, Spring scan/import guidance, and dependency-compatibility expectations.
- depends_on: [`MA-06`]
- touches: [`README.md`, `CHANGELOG.md`, `docs/1.5.0/migration.md`, all strict-main `docs/1.5.0` files listed in the 99-candidate markdown inventory in section 7.3]
- inputs: [`research/downstream-integration-impact.md` sections 3.5-3.6, `research/maven-java-coordinates.md` section 3.5, sections 4-7 of this document]
- outputs: [migration-documentation audit result or fallback documentation corrections]
- acceptance:
  - Active copy-paste examples use `io.github.dp-3510:core` and `io.github.dp3510.core.*`.
  - Every file in the section 7.3 inventory is inspected; active package tables, component type names, imports, `@Import` examples, and scan examples are updated, while clearly historical statements and benign `core.log` references are not blindly rewritten.
  - Spring examples no longer tell users to scan plain `"core"`; they use `@Import(SslSetter.class)` or exact `io.github.dp3510.core` scan guidance.
  - A compatibility matrix states the recompilation/import requirement, mixed-artifact static-state hazard, Boot 4/Jackson 3 constraints, and conditional relocation position.
  - Historical changelog text is not falsified.
  - Old-reference sweeps use the corrected negative-prefix pattern `(^|[^A-Za-z0-9_.])core\.` or an equivalent scanner. The sweep must not treat correct `io.github.dp3510.core.*` references as old-core matches.
- size: one migration-documentation audit concern

## 9. Open questions and assumptions

### Open questions

1. Is `io.github.dp-3510` already verified in the Central Portal, and is `DP-3510` a personal account or organization? Research establishes the correct spelling but not ownership.
2. Were `DP-3510-frameworks` artifacts ever publicly distributed outside local development? This determines whether any relocation/compatibility notice is actually needed.
3. What exact non-SNAPSHOT version and release process will be approved for a real future Central release? This initiative keeps `1.5.0-SNAPSHOT` and performs no publication.
4. Immediately before implementation, has a fixed GA Jackson `3.1.10+` or a Boot patch release that manages a fixed Jackson version become available for CVE-2026-142546? Default remains Boot-managed `3.1.8` unless the orchestrator/user explicitly reconfirms a patch override.
5. Should public build documentation merely verify with Maven `3.10.2` or also raise the documented/enforced Maven floor above `3.8`? This is a small policy decision, not a dependency blocker.
6. Should a later optimization replace optional `spring-boot-starter-webmvc` with the narrower Boot 4 Tomcat module, or split Spring integration out of core? Not in this migration's initial low-risk scope.
7. Should infra-plane eventually replace string scanning with compile-time-safe explicit import of `SslSetter`? This is a downstream-initiative design question.
8. How will real GPG signing and Central credentials be validated without exposing secrets to agents? This initiative can validate only the unsigned release-artifact shape.
9. Is `maven-jar-plugin` `3.5.1` still the latest stable 3.x version immediately before implementation, and if not, is the difference security-relevant enough to justify an explicitly approved deviation? It was not part of the frozen plugin inventory and therefore requires a final revalidation.
10. Should migrated core land on its default branch before the downstream SDK/infra-plane initiatives, or should downstream CI pin a controlled pre-migration core ref to avoid the identified broken CI window? This is cross-initiative release coordination, not a core code-design question.

### Assumptions recorded explicitly

1. ArtifactId `core` remains unchanged because research recommends it and the user did not request an artifact rename.
2. `dp3510` is accepted as the deliberate lossy Java package normalization of `dp-3510`; do not mix it with `dp_3510`.
3. No full JPMS `module-info.java` is required for Maven Central; `Automatic-Module-Name` is sufficient for this initiative.
4. Pure rename verification uses the old external dependency set first; dependency migrations happen only after that gate, per the controlled sequencing recommendation in `research/downstream-integration-impact.md` section 3.2.
5. Downstream repositories are not compile gates for core implementation because they are read-only and expected to fail until their own initiatives.
6. Planning did not run the Maven build because this planner was permitted to write only this section file; strict-main baseline build health is therefore unproven until `MA-00` runs.

## 10. Evidence index

Most load-bearing evidence:

1. `core/pom.xml:8-11` — current coordinates/version/packaging.
2. `core/pom.xml:49-82` — current Boot BOM, optional web starter, Jackson 2 dependency, JUnit pin.
3. `core/pom.xml:93-177` — current build plugins and Central publishing plugin.
4. `core/pom.xml:181-235` — release-profile source/javadoc/GPG plugins.
5. `core/src/main/java/core/tools/debugging/CallerUtil.java:17-21` — fully qualified string-literal trap.
6. `core/src/main/java/core/setters/SslSetter.java:4-7` — Spring/Tomcat compile surface.
7. `core/src/main/java/core/main/ModuleManager.java` — static shared state and public `ObjectMapper` exposure.
8. `core/src/main/java/core/tools/adapters/VaultServerAdapter.java` and `core/src/main/java/core/loaders/remote/secrets/NetworkSecretsLoader.java` — public `JsonNode` exposure and Vault parse behavior.
9. `core/src/test/java/core/BackwardCompatibilityTest.java` — legacy compatibility surface that must be preserved.
10. `infra-plane/src/main/java/infra_plane/Main.java:20` in the authorized downstream evidence root — string-based Spring scan trap.
11. `infra-plane-integration-sdk/.github/workflows/ci.yml:19-36` in the authorized downstream evidence root — downstream CI dependency on installing core first.
12. `research/maven-java-coordinates.md` — coordinate validity, compatibility, relocation, JPMS, and migration-order analysis.
13. `research/external-dependencies.md` — exact dependency/plugin version recommendations and compile-risk analysis.
14. `research/downstream-integration-impact.md` — downstream coupling, split-brain risk, migration ordering, and verification gates.
15. `research/strict-main-baseline-refresh.md` — refreshed strict baseline, corrected file-logging baseline facts, and mandatory pre-implementation repeat-fetch validation.
