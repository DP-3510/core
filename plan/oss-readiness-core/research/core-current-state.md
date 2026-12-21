# Core current-state research — oss-readiness-core

- initiative: `oss-readiness-core`
- research topic: current state of the `core` repository for open-source readiness
- target repository: `/home/main/Projects/Repositories/own/sdks/core`
- research date: 2026-12-09
- researcher constraint: read-only; no files were written and no build/test command was executed

## 1. Mandate and scope

The mandate was to analyze the current state of only `/home/main/Projects/Repositories/own/sdks/core` for open-source readiness, especially:

1. Maven coordinates, Java version, dependencies, plugin versions, build/test/verification commands, and packaging metadata.
2. Java package tree, package/import conventions, and whether entry points sit outside the normal package tree.
3. Public documentation and open-source hygiene: README, docs, CHANGELOG, LICENSE, NOTICE, CONTRIBUTING, CODE_OF_CONDUCT, SECURITY, GitHub workflows/templates, and their currentness relative to implementation.
4. Existing tests and exact repository-evidenced commands for running them.
5. Existing plan files or legacy plans relevant to current state.
6. Open-source readiness gaps specific to `core`.

Boundary notes:

- Only the `core` repository was inspected.
- No `.env` or `*.env` file contents were read. Their file names and documentation references were inspected only.
- No secrets, private keys, foreign mailboxes, controller-side state, or sideways repository locations were inspected.
- Maven commands were not executed because even `mvn test` or `mvn verify` creates `target/` output and the research profile is read-only. Therefore test pass/fail state is unknown.
- Important later intake caveat: the researcher inspected the currently checked-out feature branch. The user subsequently chose strict latest `main` as the initiative base, so planners must verify whether feature-only evidence differs from `origin/main` before implementation.

## 2. Confirmed facts

### 2.1 Maven coordinates, Java, dependencies, plugins, and packaging

#### Coordinates and metadata

The only Maven project found is the nested project at `core/pom.xml`; the repository root itself has no aggregator POM.

Current coordinates and packaging:

- `groupId`: `DP-3510-frameworks` — `core/pom.xml:8`
- `artifactId`: `core` — `core/pom.xml:9`
- `version`: `1.5.0-SNAPSHOT` — `core/pom.xml:10`
- `packaging`: `jar` — `core/pom.xml:11`

POM public metadata already exists:

- name `DP-3510 Core` — `core/pom.xml:13`
- description — `core/pom.xml:14`
- URL `https://github.com/DP-3510/core` — `core/pom.xml:15`
- Apache-2.0 license metadata — `core/pom.xml:17-23`
- developer metadata — `core/pom.xml:25-31`
- SCM metadata — `core/pom.xml:33-38`
- GitHub issue-management metadata — `core/pom.xml:40-43`

#### Java and build requirements

- Java release is 21 — `core/pom.xml:45-47`
- source and reporting encoding are UTF-8 — `core/pom.xml:47-48`
- Maven Enforcer requires Java `[21,22)` and Maven `[3.8,)`, meaning exactly Java 21 rather than Java 21-or-newer — `core/pom.xml:94-116`
- README states Java 21 and Maven 3.8+ — `README.md:52-55`

There is no Maven wrapper (`mvnw`, `mvnw.cmd`, or `.mvn/`).

#### Dependency management and direct dependencies

The project imports the Spring Boot dependencies BOM version `3.5.11` — `core/pom.xml:49`, `core/pom.xml:53-63`.

Direct dependencies:

1. `org.springframework.boot:spring-boot-starter-web`, optional, version managed by the BOM — `core/pom.xml:66-70`. Production usage is concentrated in `core.setters.SslSetter`, which imports Spring Boot/Tomcat customization types — `core/src/main/java/core/setters/SslSetter.java:4-7`.
2. `com.fasterxml.jackson.core:jackson-databind`, version managed by the BOM — `core/pom.xml:72-75`. Jackson types are part of public or effectively public API surfaces: `ModuleManager.getObjectMapper()` exposes `ObjectMapper` — `core/src/main/java/core/main/ModuleManager.java:335-347`; `VaultServerAdapter.fetchSecrets` returns `ProcessingResult<JsonNode>` — `core/src/main/java/core/tools/adapters/VaultServerAdapter.java:22-27`.
3. `org.junit.jupiter:junit-jupiter` version `5.12.2`, test scope — `core/pom.xml:77-82`.

#### Build plugins

Current build plugins:

- `maven-enforcer-plugin` `3.4.1` — `core/pom.xml:94-116`
- `maven-resources-plugin` `3.3.1` — `core/pom.xml:118-125`
- `maven-compiler-plugin` `3.11.0`, with `-Xlint:all` and `-Werror` — `core/pom.xml:127-138`
- `maven-surefire-plugin` `3.2.5`, with `useModulePath=false` — `core/pom.xml:140-147`
- `jacoco-maven-plugin` `0.8.12` — `core/pom.xml:149-167`
- `central-publishing-maven-plugin` `0.12.0` — `core/pom.xml:169-177`

Release-profile-only plugins:

- `maven-source-plugin` `3.3.1` — `core/pom.xml:186-199`
- `maven-javadoc-plugin` `3.11.2` — `core/pom.xml:201-217`
- `maven-gpg-plugin` `3.2.7` — `core/pom.xml:219-232`

The release profile is not active by default; it is defined under profile id `release` — `core/pom.xml:181-185`.

#### Resource filtering and runtime version metadata

- All resources in `src/main/resources` are filtered — `core/pom.xml:85-91`.
- `core-version.properties` contains `core.version=${project.version}` — `core/src/main/resources/core-version.properties:1`.
- `CoreVersion` loads that resource at runtime — `core/src/main/java/core/tools/CoreVersion.java:21-38`.
- `MainConfigurations.CORE_VERSION` exposes `CoreVersion.get()` — `core/src/main/java/core/configs/MainConfigurations.java:9`.
- `CoreVersionTest` verifies that the value is neither `unknown` nor the unfiltered placeholder — `core/src/test/java/core/tools/CoreVersionTest.java:9-14`.

#### Module-system packaging state

- No `module-info.java` exists.
- No `Automatic-Module-Name` or `maven-jar-plugin` manifest configuration exists.
- The artifact is therefore a classpath-oriented JAR with no explicit JPMS module identity.

#### Build and verification commands evidenced by repository files

Primary documented build/test command:

```bash
cd core
mvn clean verify
```

Evidence: `README.md:57-65`, `CONTRIBUTING.md:8-16`, `.github/PULL_REQUEST_TEMPLATE.md:13-18`.

CI command from repository root:

```bash
mvn -B -ntp -f core/pom.xml clean verify
```

Evidence: `.github/workflows/ci.yml:26-27`.

Local installation command:

```bash
cd core
mvn clean install
```

Evidence: `README.md:67-72`, `docs/1.5.0/integration/README.md:11-18`.

There is a directory-shape documentation inconsistency: `docs/1.5.0/getting-started.md:39-44` says `cd core/core`, while the root README and contributor guide say `cd core` when already inside the repository. The actual Maven project is the child directory `core/` relative to the repository root, so `cd core` is correct from a clone root.

### 2.2 Java package tree, entry points, and conventions

#### Source tree and packages

Repository enumeration found:

- 83 production Java files under `core/src/main/java`
- 22 test Java files under `core/src/test/java`
- every production package declaration is under `core.*`
- every test package declaration is also under `core.*`

Representative production package declarations:

- `core.main` — `core/src/main/java/core/main/CoreBootstrap.java:1`
- `core.configs` — `core/src/main/java/core/configs/MainConfigurations.java:1`
- `core.terminal` — `core/src/main/java/core/terminal/Terminal.java:1`
- `core.tools` — `core/src/main/java/core/tools/Environment.java:1`
- `core.tools.debugging` — `core/src/main/java/core/tools/debugging/ProcessingResult.java:1`

The architecture document summarizes the intended package layout — `docs/1.5.0/architecture/README.md:9-24`.

The actual tree additionally distinguishes subpackages including:

- `core.builders.clients`
- `core.builders.env.configurations`
- `core.loaders.env.secrets`
- `core.loaders.remote.secrets`
- `core.terminal.available_commands.main`
- `core.terminal.available_commands.status`
- `core.terminal.available_commands.configurations_secrets_managment`
- `core.tools.adapters`
- `core.tools.debugging`
- `core.tools.other`
- `core.tools.security`

Notable naming facts:

- the terminal package segment is spelled `configurations_secrets_managment`, with `managment` misspelled;
- corrected public names `VaultServerAdapter` and `CommandSetter` exist beside deprecated compatibility names `VaultServerAddapter` and `Command_Setter`;
- the builder compatibility typo `builBasicConfigModules` remains as a deprecated API;
- the current command registration method is still spelled `setBuildInCommands` rather than `setBuiltInCommands`.

#### Entry points and absence of an application `Main`

No production or test Java file contains `public static void main`, and no `Main.java` application entry point exists in the repository. The documentation correctly describes core as a library JAR with no `main` method — `docs/1.5.0/README.md:11-14`.

The effective entry points are library APIs:

- `CoreBootstrap.builder()...start()` — `core/src/main/java/core/main/CoreBootstrap.java:23-49`
- `new CoreStarter(...).processingWithResult()` or `processing(Environment)` — `core/src/main/java/core/main/CoreStarter.java:46-58`
- optional terminal startup through `ModuleManager.initTerminal()` and `Terminal.start()` — `core/src/main/java/core/main/ModuleManager.java:410-426`, `core/src/main/java/core/terminal/Terminal.java:152-184`
- optional Spring Boot SSL customization through `SslSetter` when component-scanned — `core/src/main/java/core/setters/SslSetter.java:13-17`

#### Runtime architecture and public integration model

`ModuleManager` is the process-wide mutable static registry. It holds runtime environment, configurations, lifecycle state, application version, typed modules, string-keyed modules, secrets, tools, HTTP clients, and terminal state — `core/src/main/java/core/main/ModuleManager.java:21-82`, `core/src/main/java/core/main/ModuleManager.java:144-176`, `core/src/main/java/core/main/ModuleManager.java:329-427`.

The architecture documentation explicitly treats this as an intentional current constraint: one process-wide core context per JVM, not isolated multi-context bootstraps — `docs/1.5.0/architecture/README.md:74-100`.

`ProcessingResult<T>` is the central operational result and logging type. Constructing one emits output through `tryOutPut()` / `tryOutPutWithStackTrace()` — `core/src/main/java/core/tools/debugging/ProcessingResult.java:60-71`, `core/src/main/java/core/tools/debugging/ProcessingResult.java:207-256`.

#### Import and formatting conventions observed

Most production files use the DP-3510 import-section pattern. Observed inconsistencies:

- `CommandSetter` uses `// core` rather than `// own` and has no `// own` section — `core/src/main/java/core/setters/CommandSetter.java:1-8`
- `Output` places `// own` before `// mvn` and then repeats `// own` — `core/src/main/java/core/tools/Output.java:18-24`
- wildcard imports exist in production, for example `core.configs.*` in `ModuleManager` — `core/src/main/java/core/main/ModuleManager.java:10-13` — and several wildcard imports in `ModuleBuilderController` — `core/src/main/java/core/builders/ModuleBuilderController.java:11-13`

Production style is mostly consistent with the DP-3510 rules, but repository-wide inspection found:

- one lambda expression in production: `HttpRequest.newBuilder(request, (name, value) -> true)` — `core/src/main/java/core/tools/other/HttpRequestSender.java:105-110`
- one method reference used as a `Runnable`: `new Thread(this::restoreConsole)` — `core/src/main/java/core/terminal/tools/ConsoleController.java:81-86`
- one enhanced-for loop in production: `for (String key : secrets.keySet())` — `core/src/main/java/core/secrets/SecretManager.java:82-86`
- no `var`, no streams, no records, and no Javadoc comments in production sources
- framework-required `Optional` signatures in `BufferedHttpResponse`, dictated by `HttpResponse` rather than a style choice — `core/src/main/java/core/tools/other/BufferedHttpResponse.java:34-40`

The intake-approved style correction is not yet implemented. Four `// WRITE` occurrences remain in three production files:

- `core/src/main/java/core/tools/Output.java:69`
- `core/src/main/java/core/terminal/tools/ConsoleController.java:126`
- `core/src/main/java/core/terminal/tools/ConsoleController.java:260`
- `core/src/main/java/core/terminal/tools/CommandInputStream.java:122`

No `// IMPL` occurrence exists yet. User clarification: true CRUD write sections may remain `// WRITE`; core's non-CRUD occurrences are the migration candidates.

### 2.3 Documentation and open-source hygiene state

#### Open-source files present

The repository already has the main community/hygiene files:

- `README.md`
- `CHANGELOG.md`
- `LICENSE`
- `NOTICE`
- `CONTRIBUTING.md`
- `CODE_OF_CONDUCT.md`
- `SECURITY.md`
- `.github/workflows/ci.yml`
- `.github/dependabot.yml`
- `.github/PULL_REQUEST_TEMPLATE.md`
- `.github/ISSUE_TEMPLATE/bug_report.yml`
- `.github/ISSUE_TEMPLATE/feature_request.yml`

The license is Apache License 2.0 — `LICENSE:2-4` — and the appendix copyright is `Copyright 2026 Dmytro Pylypenko` — `LICENSE:190-202`.

`NOTICE` names the project and copyright holder — `NOTICE:1-4`.

No production Java source file contains a copyright header, SPDX identifier, or per-file license notice. This is not strictly required by Apache-2.0, but it is a visible difference from many large open-source Java projects.

#### README and versioned documentation state

The README is substantial and explains purpose, compatibility narrative, capabilities, requirements, build commands, dependency coordinates, bootstrap examples, upper-layer integration, security notes, documentation links, and license.

A large `docs/1.5.0/` tree exists. Its index covers getting started, usage, architecture, environment contracts, components, terminal, integration, and known issues — `docs/1.5.0/README.md:30-42`.

The docs correctly state important architectural facts:

- core is a library, not an application server;
- zero-environment basic bootstrap is intended;
- runtime environment editing semantics exist;
- process-wide registry is a limitation;
- trust-all client is dangerous;
- secret-material limitations exist;
- release publication remains incomplete.

The documentation is extensive but demonstrably not fully synchronized with implementation. Concrete contradictions are listed in section 4.

#### Contributing, security, and conduct

`CONTRIBUTING.md` gives requirements, the build command, general style expectations, secret-handling rules, test/documentation expectations, and pre-submission checks — `CONTRIBUTING.md:3-42`.

It does not define the full DP-3510 style. It only says to preserve the existing style — `CONTRIBUTING.md:18-30`. The authoritative style rule currently lives outside the public repository, so public contributors cannot fully discover it from the repository alone.

`SECURITY.md` says only current `main` is supported until the first stable open-source release and asks reporters to use GitHub private vulnerability reporting “when it is enabled” or contact maintainers “through the repository organization”. No concrete email or other direct contact channel is given.

`CODE_OF_CONDUCT.md` is short and aspirationally based on the Contributor Covenant rather than including the full standard text or a concrete contact address.

#### GitHub automation

CI exists and runs on pushes to `main`, pull requests targeting `main`, and manual dispatch — `.github/workflows/ci.yml:1-9`.

It uses Ubuntu only, Temurin Java 21, Maven caching, and the evidenced verify command — `.github/workflows/ci.yml:10-28`.

It uploads the JaCoCo report as a workflow artifact — `.github/workflows/ci.yml:29-34`.

There is no release workflow, no publication workflow, no Windows/macOS matrix, no explicit workflow `permissions` block, and no workflow for purpose branches such as `impr`.

Dependabot is configured weekly for Maven in `/core` and GitHub Actions in `/` — `.github/dependabot.yml:1-13`.

#### Docker template and environment files

A Docker Compose template exists at `docker/java-21/docker-compose.yml`. It uses `eclipse-temurin:21-jdk`, enables `tty` and `stdin_open`, loads several env files, mounts data/TLS/logs, and runs an application JAR — `docker/java-21/docker-compose.yml:1-35`.

The documentation lists these files, including `.env` and `core-env/secrets.env` — `docs/1.5.0/integration/docker-java-21.md:9-25` — and instructs users not to commit real secrets — `docs/1.5.0/integration/docker-java-21.md:40-43`, `docs/1.5.0/integration/docker-java-21.md:69-73`.

The env file contents were not inspected because of the mandate prohibition. Therefore their secret-free/placeholder-only status is unverified.

The Compose file contains a host-specific absolute shared-config path — `docker/java-21/docker-compose.yml:19` — and the documentation says the template mirrors a `DP-3510/docker-images` repository — `docs/1.5.0/integration/docker-java-21.md:3-8`.

`.gitignore` ignores class files, `target`, logs, archives, crash logs, `.vscode`, and `.m2`, but has no `.env` protection pattern — `.gitignore:1-30`. Since the template intentionally uses a real `.env` filename rather than `.env.example`, accidental local secret commits are a risk.

#### Miscellaneous public example hygiene

Some examples use ecosystem/application names such as `market-data-collector` or `infra-plane`; these may be acceptable if the ecosystem is intended to become public, but they currently read as private-project coupling.

A concrete private-environment leakage is the file-logging example path `/srv/docker-fs/conts/nets/infra-net-01/infra-plane/logs` — `docs/1.5.0/components/FileLogging.md:8-12`.

Plan files additionally contain absolute local machine paths and user-level tool paths.

### 2.4 Existing tests and test execution evidence

#### Test inventory and shape

Repository enumeration found 22 test classes and 109 `@Test` annotations.

Representative coverage includes:

- reflection-based compatibility checks for legacy public API signatures — `core/src/test/java/core/BackwardCompatibilityTest.java:29-98`
- bootstrap lifecycle and injected environment behavior — `core/src/test/java/core/CoreBootstrapTest.java:24-51`
- cold-start secret loading and a local Vault stub — `core/src/test/java/core/ColdStartBootstrapTest.java:68-152`
- default configuration values and validation — `core/src/test/java/core/builders/env/configurations/ConfigurationsDefaultsTest.java:18-124`
- Vault fallback behavior with local HTTP server stubs — `core/src/test/java/core/loaders/remote/secrets/NetworkSecretsLoaderTest.java:66-102`
- asynchronous terminal command control using latches — `core/src/test/java/core/terminal/TerminalCommandControllerTest.java:28-161`
- file logging lifecycle, `<run>` folder names, mixed mode, recovery, and indexing — `core/src/test/java/core/tools/debugging/FileLoggingIntegrationTest.java:39-280`
- rebuild behavior for file logging, including partial configuration rebuild failure — `core/src/test/java/core/tools/debugging/FileLoggingRebuildIntegrationTest.java:37-142`
- Maven-filtered core-version loading — `core/src/test/java/core/tools/CoreVersionTest.java:9-14`

Tests use JUnit 5, temporary directories, local `com.sun.net.httpserver` stubs, and in-memory environment injection. They do not require a real Vault server.

No tests were run during this research. There is therefore no current evidence in this artifact that the suite passes.

#### Test-style observations

Only one of the 22 test files uses the DP-style `// java` import header; the positive example is `core/src/test/java/core/tools/OutputTest.java:1-5`. The active style rule says test files should keep the import header sections, so most tests currently diverge from that convention.

Tests otherwise use normal JUnit idioms, assertions, `@AfterEach`, `@TempDir`, anonymous classes, and concurrency latches.

### 2.5 Existing plan files and legacy plans

The canonical plan index contains exactly one indexed initiative: `oss-readiness-core`.

The legacy file-logging plan exists as a standalone file outside an initiative directory — `plan/2026-12-08-file-logging-post-usage-corrections.md:1-5`. It is not indexed in `plan/README.md`.

Much of that legacy plan appears implemented in the checked-out feature branch, but because the initiative base is now strict latest `main`, planners must not assume feature-only file-logging facts apply to the implementation baseline without checking `origin/main`.

Public-hygiene concern: plan files expose local absolute paths and private tool/repository layout, for example `/home/main/Projects/Repositories/own/sdks/core`, downstream local repository paths, and user-level style-rule paths.

### 2.6 External publishing constraints relevant to current facts

- Maven Central coordinates are expected to use a controlled reverse-DNS or hosting-provider namespace; `github.com/yourusername` maps to `io.github.yourusername`, and hyphens are valid in Maven groupIds even when invalid in Java package names.
- Maven Central does not accept versions ending in `-SNAPSHOT` as releases.
- Maven Central requires source and Javadoc artifacts, signatures, checksums, and required POM metadata.
- The Central Publishing Maven plugin does not by itself create all required prerequisites such as source/Javadoc artifacts and signatures.
- Oracle’s Java package naming guidance says widely distributed packages should use unique reverse-domain-derived names; hyphens are illegal in Java package segments.

The exact ownership/verification status of `io.github.dp-3510` cannot be confirmed from this repository.

## 3. Implementation implications for planners

### 3.1 Coordinates and package migration must be decided before public release

The current Maven groupId `DP-3510-frameworks` is not a controlled reverse-DNS or GitHub-mapped Central namespace. The current Java root package `core` is also generic and not unique. Both should be resolved before any first public release, because changing either after publication creates permanent compatibility and consumer-migration costs.

The migration is broad: all 83 production files and all 22 test files currently live under `core.*`, and extensive documentation examples import `core.*`.

### 3.2 The release version story must be resolved before documentation correction

The repository currently speaks simultaneously about:

- current artifact `1.5.0-SNAPSHOT` — `core/pom.xml:10`
- unreleased changelog sections for both `1.5.0` and `1.4.5` — `CHANGELOG.md:6-65`
- README language that treats `1.4.5` as a compatibility line and `1.5.0-SNAPSHOT` as current development — `README.md:10-17`
- docs under `docs/1.5.0` that repeatedly frame behavior as `1.4.5`

Planners must choose whether the first public breaking release is `2.0.0`, another version, or a reset first-public version after confirming no external consumers. Without that decision, package deprecation policy, compatibility claims, documentation paths, changelog structure, and release commands cannot be finalized.

### 3.3 Publication requires more than the existing release profile

The POM has useful preparation: metadata, Central plugin, source/Javadoc artifacts, and GPG signing in a release profile. Missing operational pieces include:

1. verified Central namespace ownership;
2. non-snapshot release version;
3. documented release command and profile activation;
4. credential/signing setup documentation for maintainers;
5. release workflow or documented manual release process;
6. decision whether publication is manual, workflow-dispatched, or tag-driven;
7. validation that the release build actually produces all required artifacts.

### 3.4 Documentation correction is a concrete implementation workstream

The docs are extensive and close in structure, but they contain confirmed behavioral mismatches. A docs-synchronization step should correct at least:

- missing `docs/1.4.0` link;
- `1.4.5` versus `1.5.0` labels;
- network/Vault default values;
- custom HTTP client requirements;
- terminal input-message text;
- component count and version labels;
- missing per-file documentation for file-logging variables;
- nested `core` directory build instructions;
- private/local filesystem examples.

### 3.5 Public repository hygiene requires a decision about plans, env templates, and local paths

Before making the repository public, planners must decide whether `plan/` is intended to be public. If yes, absolute local paths, user-level tool paths, and private repository-boundary details should be sanitized or consciously accepted. If no, plans should not be committed/published, while the pipeline still uses them locally as durable operational state.

The Docker templates should be converted to clearly safe examples, ideally using `.env.example` or documented placeholder files. The current working tree contains `.env` and several `*.env` files whose contents were not inspected. Their tracked status and secret-free state must be verified by an agent allowed to inspect them safely.

### 3.6 Platform support must be explicit

Current implementation has Unix-specific terminal behavior:

- `stty` executed through `sh` and `/dev/tty` — `core/src/main/java/core/terminal/tools/ConsoleController.java:221-245`

File logging uses a literal `<run>` directory — `core/src/main/java/core/tools/debugging/FileLoggingController.java:21`. Angle brackets are not portable filenames on all mainstream platforms, notably Windows. CI currently runs only Ubuntu — `.github/workflows/ci.yml:13`.

Planners must choose one of:

1. declare Linux/Unix-only or Linux-primary support;
2. redesign run-folder names and terminal raw-mode behavior for cross-platform use;
3. keep Unix enhanced behavior but document degraded/simple behavior elsewhere;
4. add a Windows/macOS CI matrix if cross-platform support is claimed.

### 3.7 Public API compatibility policy is a release-defining decision

The repository currently preserves legacy `1.3.x` names and signatures, with many members deprecated for removal. If the first public release happens before publication of `1.3.x`, retaining those compatibility APIs may or may not be desirable.

Options requiring explicit planning:

1. preserve all compatibility members for ecosystem continuity;
2. remove deprecated legacy names in the breaking reverse-DNS migration;
3. keep corrected names but fix additional public typos such as `setBuildInCommands` and package segment `managment`;
4. use a compatibility artifact or adapter layer instead of carrying legacy API in the main artifact.

The current reflection tests prove the intended members exist — `core/src/test/java/core/BackwardCompatibilityTest.java:29-98` — but there is no japicmp/revapi-style comparison against an actual `1.3.x` artifact. README’s binary-compatibility language should therefore either be weakened or backed by a real compatibility verification step.

### 3.8 DP-3510 style cleanup is small in core but must be planned explicitly

The `// WRITE` correction is only four occurrences in three files, so it is mechanically small. However it intersects with user-level persistent rules.

Other style inconsistencies are small but visible:

- malformed/duplicated import sections in `Output`;
- `// core` versus `// own` in `CommandSetter`;
- wildcard imports;
- one production lambda;
- one production method reference;
- one enhanced-for loop;
- missing import sections in most tests.

These should not be mixed randomly into coordinate migration commits; they should be separate focused commits or steps.

### 3.9 Public contributor documentation needs to be self-contained

`CONTRIBUTING.md` points to the DP-3510 style only indirectly. A public repository needs either:

- a repository-local style guide;
- a concise contributor-focused subset of the house style;
- or a deliberate decision that style enforcement is maintainer-led.

Without this, external contributors cannot satisfy the rules consistently.

### 3.10 Examples and consumer verification are currently documentation-only

No `examples/` directory or compilable sample-consuming project exists. The docs contain good snippets, but open-source readiness would benefit from at least one minimal compilable example or integration-test project proving that a consumer can depend on the built JAR and bootstrap it.

This is especially important if packages/groupId are renamed, because docs-only snippets can silently drift.

### 3.11 CI should match the pipeline’s branch model

Current CI triggers only on `main` pushes/PRs — `.github/workflows/ci.yml:3-7`. The initiative expects an `impr` purpose branch. If direct pushes to `impr` should be verified before pull requests, the workflow trigger must include purpose branches or another documented verification path.

### 3.12 Spring integration modularization is an architectural choice

The known-issues document acknowledges that Spring-specific `SslSetter` remains in core and could move to a separate artifact in a future modular release — `docs/1.5.0/known-issues.md:77-81`. Since the dependency is optional, this is not an immediate publication blocker. The planner should decide whether the first public release keeps this shape or uses the reverse-DNS migration as the moment to split integration modules.

## 4. Contradictions, risks, and open questions

### 4.1 Confirmed documentation/implementation contradictions

1. Broken historical documentation link:
   - README links `docs/1.4.0/README.md` — `README.md:180-182`.
   - Repository enumeration found no `docs/1.4.0/` tree; only `docs/1.5.0/` exists.
2. Current-version label mismatch:
   - README labels the `docs/1.5.0/README.md` link as “1.4.5 documentation” — `README.md:171-174`.
   - the linked document identifies itself as version `1.5.0-SNAPSHOT` — `docs/1.5.0/README.md:1-4`.
3. Integration version mismatch:
   - integration guide says it explains version `1.4.5` — `docs/1.5.0/integration/README.md:1-4`;
   - the same page gives dependency version `1.5.0-SNAPSHOT` — `docs/1.5.0/integration/README.md:20-28`.
4. Component-count mismatch:
   - components index says “five immutable configuration POJOs” — `docs/1.5.0/components/README.md:7-12`;
   - the linked component document says six — `docs/1.5.0/components/Configurations.md:1-18`;
   - implementation indeed has six configuration classes.
5. Immutability wording mismatch:
   - architecture says configuration objects are immutable POJOs — `docs/1.5.0/architecture/README.md:102-105`;
   - `MainConfigurations.CORE_AUTO_START` and `IS_APP_ACTIVE` are mutable volatile fields — `core/src/main/java/core/configs/MainConfigurations.java:11-12`.
6. `SSL_CONTEXT_NAME` default/required mismatch:
   - docs say default `not-set` and required when SSL is enabled — `docs/1.5.0/arguments/network/SSL_CONTEXT_NAME.md:15-22`;
   - builder uses default `TLS` — `core/src/main/java/core/builders/env/configurations/NetworkConfigurationsBuilder.java:25-27`, `:65`.
7. Keystore/truststore type default mismatch:
   - docs say `KEY_STORE_TYPE` and `TRUST_STORE_TYPE` default to `JKS`;
   - builder defaults both to `PKCS12` when SSL is enabled — `core/src/main/java/core/builders/env/configurations/NetworkConfigurationsBuilder.java:92-97`.
8. Vault host default mismatch:
   - docs/index say `VAULT_HOST` default `localhost`;
   - builder uses `not-set` when Vault is disabled and requires an explicit host when `VAULT_USE=true` — `core/src/main/java/core/builders/env/configurations/VaultConfigurationsBuilder.java:25-27`, `:52-64`.
9. Custom HTTP client requirement mismatch:
   - docs say the custom mTLS client needs `mTLS_ENABLED`, valid keystore/truststore, and both passwords — `docs/1.5.0/arguments/clients/BUILD_CUSTOM_HTTP_CLIENT.md:15-25`;
   - implementation requires SSL and `TRUST_STORE_PWD`, but requires `KEY_STORE_PWD` only when `mTLS_ENABLED` is true — `core/src/main/java/core/builders/clients/CustomHttpClientBuilder.java:35-45`.
10. Terminal unknown-input message mismatch:
    - terminal docs say unknown non-command input prints `Input is empty or does not contain any existing command.` — `docs/1.5.0/terminal/README.md:106-110`;
    - implementation prints either `Input is empty.` or `Input must start with [$] to invoke a terminal command.` — `core/src/main/java/core/terminal/Terminal.java:277-280`.
11. Environment-contract completeness mismatch:
    - arguments index claims every variable is documented in its own file — `docs/1.5.0/arguments/README.md:1-5`;
    - the file-logging table has ten variables — `docs/1.5.0/arguments/README.md:74-95`;
    - no `docs/1.5.0/arguments/**/FILE_LOGGING*.md` files exist.
12. Boot-phase omission:
    - architecture phase 1 lists debugging/main configuration and basic tools but omits file-logging configuration/startup — `docs/1.5.0/architecture/README.md:50-60`;
    - implementation builds file-logging configuration as part of basic configuration — `core/src/main/java/core/builders/ModuleBuilderController.java:45-68` — and starts file logging before marking basic startup complete — `core/src/main/java/core/main/CoreStarter.java:73-84`.
13. Build-directory confusion:
    - root README correctly says `cd core` from repository root — `README.md:57-62`;
    - getting-started says `cd core/core` — `docs/1.5.0/getting-started.md:39-44`.

### 4.2 Release and publication risks

1. Current version ends in `-SNAPSHOT`, which cannot be a Maven Central release version.
2. Namespace verification for `io.github.dp-3510` is unproven.
3. No release workflow or release runbook exists.
4. The GPG/signing/key-release operational setup is not documented.
5. The release profile exists, but no repository evidence shows it has ever been executed successfully.
6. No artifact validation step confirms that sources, Javadocs, signatures, checksums, and required metadata are all present.
7. The Central plugin is present, but the plugin itself does not guarantee all prerequisites.

### 4.3 Public hygiene and privacy risks

1. Plan files expose local machine paths, downstream private repository locations, and user-level tooling paths.
2. Docker/docs expose host-specific infrastructure paths.
3. `.env` and `*.env` template files exist in the working tree, but their contents were deliberately not inspected. Secret-free status is unknown.
4. `.gitignore` does not protect real `.env` overrides.
5. The Docker Compose template references an external host path that will not exist for ordinary users.
6. References to private ecosystem repositories/applications may be acceptable if those projects will also be public, but that is not decided in this artifact.

### 4.4 Technical readiness risks

1. No explicit JPMS module identity or `Automatic-Module-Name`.
2. No source-level license headers.
3. Binary compatibility claims are not backed by comparison against a real prior artifact.
4. No compileable consumer example exists.
5. CI is Ubuntu-only while key terminal/file-logging behavior is platform-sensitive.
6. JaCoCo generates a report but no coverage threshold is enforced.
7. Workflow permissions are implicit rather than least-privilege explicit.
8. The process-wide mutable `ModuleManager` is an intentional documented design constraint, but it remains a public API usability and test-isolation risk.

### 4.5 Style/consistency risks

1. The `// WRITE` correction is not started.
2. Test files mostly lack the mandated import-header sections.
3. `Output` has malformed duplicated import sections.
4. A small number of forbidden or nonpreferred production idioms remain: one lambda, one method reference, one enhanced-for loop.
5. Public misspellings remain. Some are intentionally preserved as deprecated compatibility APIs, but `setBuildInCommands` and package segment `managment` are not covered by a documented corrected/legacy pair.

### 4.6 Open questions planners must resolve

1. Is the exact verified GitHub namespace `dp-3510` available and owned for Maven Central publication as `io.github.dp-3510`?
2. Is the first public breaking line `2.0.0`, or does the user want a different first-public-version policy after confirming no external `1.x` consumers exist?
3. Should deprecated legacy compatibility APIs survive the reverse-DNS migration?
4. Should `setBuildInCommands` and `managment` be corrected during the breaking migration?
5. What platforms are supported: Linux-only, Unix-like primary, or Windows/macOS/Linux?
6. Should `plan/` remain in the public repository? If yes, what sanitization rule applies?
7. Are the `.env`/`*.env` template files tracked, and are they verifiably secret-free?
8. Should Docker templates remain in this library repository or move to examples/documentation?
9. Should CI run on `impr`/purpose branches, and should it include Windows/macOS?
10. Should Spring Boot integration remain in the core artifact or split into a separate module before first release?
11. What downstream migration order is required for `infra-plane-integration-sdk` and `infra-plane`?
12. Which facts in this artifact are feature-branch-only and absent from strict `origin/main`?

## 5. Sources inspected

### Repository root and governance

- `README.md`
- `CHANGELOG.md`
- `LICENSE`
- `NOTICE`
- `CONTRIBUTING.md`
- `CODE_OF_CONDUCT.md`
- `SECURITY.md`
- `.gitignore`
- `.github/workflows/ci.yml`
- `.github/dependabot.yml`
- `.github/PULL_REQUEST_TEMPLATE.md`
- `.github/ISSUE_TEMPLATE/bug_report.yml`
- `.github/ISSUE_TEMPLATE/feature_request.yml`

### Build and packaging

- `core/pom.xml`
- `core/src/main/resources/core-version.properties`

### Production source inspected directly

Representative and behavior-relevant files:

- `core/src/main/java/core/main/CoreBootstrap.java`
- `core/src/main/java/core/main/CoreStarter.java`
- `core/src/main/java/core/main/ModuleManager.java`
- `core/src/main/java/core/main/CoreRuntimeStatus.java`
- `core/src/main/java/core/builders/ModuleBuilderController.java`
- `core/src/main/java/core/builders/env/configurations/FileLoggingConfigurationsBuilder.java`
- `core/src/main/java/core/builders/env/configurations/NetworkConfigurationsBuilder.java`
- `core/src/main/java/core/builders/env/configurations/VaultConfigurationsBuilder.java`
- `core/src/main/java/core/builders/env/configurations/ClientsConfigurationsBuilder.java`
- `core/src/main/java/core/builders/clients/CustomHttpClientBuilder.java`
- `core/src/main/java/core/builders/clients/TrustEveryOneHttpClientBuilder.java`
- `core/src/main/java/core/configs/MainConfigurations.java`
- `core/src/main/java/core/configs/NetworkConfigurations.java`
- `core/src/main/java/core/interfaces/Processing.java`
- `core/src/main/java/core/interfaces/LxAppStarterInt.java`
- `core/src/main/java/core/interfaces/LxCommandInt.java`
- `core/src/main/java/core/interfaces/LxInterruptibleCommandInt.java`
- `core/src/main/java/core/lifecycle/ShutdownController.java`
- `core/src/main/java/core/loaders/env/secrets/NetworkSecretsEnvLoader.java`
- `core/src/main/java/core/secrets/SecretManager.java`
- `core/src/main/java/core/setters/CommandSetter.java`
- `core/src/main/java/core/setters/Command_Setter.java`
- `core/src/main/java/core/setters/SslSetter.java`
- `core/src/main/java/core/terminal/Terminal.java`
- `core/src/main/java/core/terminal/available_commands/main/HelpCommand.java`
- `core/src/main/java/core/terminal/available_commands/configurations_secrets_managment/EditEnvironmentVariableCommand.java`
- `core/src/main/java/core/terminal/tools/ConsoleController.java`
- `core/src/main/java/core/tools/CoreVersion.java`
- `core/src/main/java/core/tools/Environment.java`
- `core/src/main/java/core/tools/Output.java`
- `core/src/main/java/core/tools/adapters/VaultServerAdapter.java`
- `core/src/main/java/core/tools/adapters/VaultServerAddapter.java`
- `core/src/main/java/core/tools/debugging/ProcessingResult.java`
- `core/src/main/java/core/tools/debugging/FileLoggingController.java`
- `core/src/main/java/core/tools/other/HttpRequestSender.java`
- `core/src/main/java/core/tools/security/Sensitive.java`

### Test source inspected directly

- `core/src/test/java/core/BackwardCompatibilityTest.java`
- `core/src/test/java/core/ColdStartBootstrapTest.java`
- `core/src/test/java/core/CoreBootstrapTest.java`
- `core/src/test/java/core/ModuleManagerRuntimeTest.java`
- `core/src/test/java/core/builders/env/configurations/ConfigurationsDefaultsTest.java`
- `core/src/test/java/core/loaders/remote/secrets/NetworkSecretsLoaderTest.java`
- `core/src/test/java/core/terminal/TerminalCommandControllerTest.java`
- `core/src/test/java/core/tools/CoreVersionTest.java`
- `core/src/test/java/core/tools/OutputTest.java`
- `core/src/test/java/core/tools/debugging/FileLoggingIntegrationTest.java`
- `core/src/test/java/core/tools/debugging/FileLoggingRebuildIntegrationTest.java`

### Documentation inspected directly

- `docs/1.5.0/README.md`
- `docs/1.5.0/getting-started.md`
- `docs/1.5.0/architecture/README.md`
- `docs/1.5.0/arguments/README.md`
- `docs/1.5.0/arguments/network/SSL_CONTEXT_NAME.md`
- `docs/1.5.0/arguments/network/KEY_STORE_TYPE.md`
- `docs/1.5.0/arguments/vault/VAULT_HOST.md`
- `docs/1.5.0/arguments/clients/BUILD_CUSTOM_HTTP_CLIENT.md`
- `docs/1.5.0/arguments/debugging/TOGGLE_TIME_HOURS.md`
- `docs/1.5.0/components/README.md`
- `docs/1.5.0/components/Configurations.md`
- `docs/1.5.0/components/FileLogging.md`
- `docs/1.5.0/integration/README.md`
- `docs/1.5.0/integration/docker-java-21.md`
- `docs/1.5.0/terminal/README.md`
- `docs/1.5.0/usage/configuration.md`
- `docs/1.5.0/known-issues.md`

### Docker and plans

- `docker/java-21/docker-compose.yml`
- `plan/README.md`
- `plan/oss-readiness-core/PLAN.md`
- `plan/oss-readiness-core/STATUS.md`
- `plan/2026-12-08-file-logging-post-usage-corrections.md`

The `.env` and `*.env` files under `docker/java-21/` were enumerated by name only and intentionally not read.

### External sources consulted

- Sonatype Central namespace documentation — https://central.sonatype.org/register/namespace/
- Sonatype Central coordinate requirements — https://central.sonatype.org/publish/requirements/coordinates/
- Sonatype Central publishing requirements — https://central.sonatype.org/publish/requirements/
- Sonatype Central Maven publishing plugin documentation — https://central.sonatype.org/publish/publish-portal-maven/
- Oracle Java package naming tutorial — https://docs.oracle.com/javase/tutorial/java/package/namingpkgs.html
- Java Language Specification identifier/naming documentation — https://docs.oracle.com/javase/specs/jls/se21/html/jls-6.html

### Evidence gaps

1. No Maven command was run because all useful Maven commands write `target/`.
2. `.env`/`*.env` contents were not inspected by design.
3. Git index/tracking status was not inspected.
4. GitHub repository visibility, branch protection, private vulnerability reporting enablement, and Central namespace ownership could not be verified locally.
5. Downstream repositories were not inspected in this mandate.
6. Feature-branch versus strict-`main` deltas were not part of the original research mandate.
