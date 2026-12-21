# Research artifact — `core-bootstrap-versioning`

> Orchestrator persistence note: this artifact is a curated persistence of the read-only research report. One transient researcher environment note claimed that the initiative plan files were absent, but they were present at `/home/main/Projects/Repositories/own/sdks/core/plan/terminal-progress-output/`; that claim is corrected here. Paths are relative to `/home/main/Projects/Repositories/own/sdks/core` unless stated otherwise.

## 1. Mandate and scope

Research core bootstrap, module building, lifecycle, version generation, build/test infrastructure, documentation/changelog/release references, and examples for initiative `terminal-progress-output`.

User-confirmed decisions accounted for:

- core version must become exactly `1.5.1-beta-01-SNAPSHOT`;
- core bootstrap must use the new progress tool so core loading progress is visible;
- existing `$ interrupt` semantics remain unchanged;
- final progress state must be emitted through `ProcessingResult` at normal completion and at interrupted completion;
- infra-plane-integration-sdk is separately in scope and is covered by `sdk-migration-integration.md`.

Authorized read-only root: `/home/main/Projects/Repositories/own/sdks/core`. No files were modified, no secrets were read, and no git action was performed.

## 2. Confirmed facts with evidence

### 2.1 Exact bootstrap phase sequence

`CoreBootstrap.start()` creates `CoreStarter`, delegates real bootstrap to `CoreStarter.processingWithResult()`, and only then optionally initializes/starts the terminal. Evidence: `core/src/main/java/io/github/dp3510/core/main/CoreBootstrap.java:27-44`.

The exact high-level `CoreStarter` sequence is:

| Order | Step | Evidence | Deterministic? |
|---:|---|---|---|
| 1 | Select effective environment and store it in `ModuleManager` | `core/src/main/java/io/github/dp3510/core/main/CoreStarter.java:55-62` | Always |
| 2 | Invoke basic configuration module build | `CoreStarter.java:63-65` | Always |
| 3 | Invoke basic tools build | `CoreStarter.java:66` | Always, even if step 2 failed |
| 4 | Stop with `FAILED` if either basic result failed | `CoreStarter.java:68-71` | Conditional failure gate |
| 5 | Construct and start `FileLoggingController`; store it only on success | `CoreStarter.java:73-80` | Always after basic success |
| 6 | Mark lifecycle `BASIC_STARTED` and emit `<=== L0 CORE STARTED ===>` | `CoreStarter.java:81-83` | After basic success |
| 7 | Inspect `CORE_AUTO_START`; if false return successful basic bootstrap | `CoreStarter.java:85-86` | Branch point |
| 8 | Build additional Vault/network/client configurations | `CoreStarter.java:88-92` | Full bootstrap only |
| 9 | Load environment secrets | `CoreStarter.java:94-99` | Full bootstrap only |
| 10 | Build default HTTP client | `CoreStarter.java:101-105` | Full bootstrap only |
| 11 | Build trust-every-one HTTP client | `CoreStarter.java:107-111` | Full bootstrap only |
| 12 | Conditionally attempt early custom HTTP client | `CoreStarter.java:113-128` | Not deterministic; result intentionally ignored |
| 13 | Load remote secrets | `CoreStarter.java:130-134` | Full bootstrap only |
| 14 | Build all configured HTTP clients | `CoreStarter.java:136-140` | Full bootstrap only |
| 15 | Mark lifecycle `STARTED`, emit layer-end milestone, return final success | `CoreStarter.java:142-144` | Successful full bootstrap only |
| 16 | Optionally initialize/start terminal | `CoreBootstrap.java:35-42` | Facade-only after successful core startup |

Important ordering nuance: `CoreStarter` invokes both `buildBasicConfigModules(...)` and `buildBasicToolsWithResult()` before checking either result. Evidence: `CoreStarter.java:65-70`. Progress instrumentation must not imply tools are built only after configurations succeed.

`ModuleBuilderController.buildBasicConfigModules(Environment)` attempts all three basic builders in order — debugging, file logging, main — even if one fails. Evidence: `core/src/main/java/io/github/dp3510/core/builders/ModuleBuilderController.java:45-73`.

`buildBasicToolsWithResult()` sets a new `ObjectMapper` and creates a `Scanner(System.in)` only when scanner is null. Evidence: `ModuleBuilderController.java:137-145`.

`buildAdditionalConfigModules(Environment)` attempts Vault, network, then clients configurations. Evidence: `ModuleBuilderController.java:95-125`.

Skip semantics: some full-bootstrap milestones are deterministic invocations even when actual work is skipped:

- environment network-secret loading may skip when Vault or SSL is disabled: `core/src/main/java/io/github/dp3510/core/loaders/env/secrets/NetworkSecretsEnvLoader.java:35-37,72-77`;
- Vault coordinate loading may skip when Vault or SSL is disabled: `core/src/main/java/io/github/dp3510/core/loaders/env/secrets/VaultSecretsEnvLoader.java:46-54`;
- remote network-secret loading may skip when SSL or Vault is disabled: `core/src/main/java/io/github/dp3510/core/loaders/remote/secrets/NetworkSecretsLoader.java:110-120`;
- default/trust-all/custom client builders return success when not configured: `ModuleBuilderController.java:151-222`;
- final client build invokes all three builders and aggregates: `ModuleBuilderController.java:234-258`.

The early custom-client attempt is conditional and its result is intentionally ignored. Evidence: `CoreStarter.java:113-128`, docs `docs/1.5.0/components/CoreStarter.md:45-49`. It must not be a required deterministic progress milestone.

### 2.2 Deterministic progress milestone candidates

Strong deterministic milestones:

1. Environment selected/stored.
2. Basic configuration modules attempted/completed.
3. Basic tools attempted/completed.
4. File logging start attempted/completed.
5. Basic bootstrap milestone reached / auto-start decision made.
6. Final basic completion when `CORE_AUTO_START=false`.

When `CORE_AUTO_START=true`, additional deterministic controller invocations are:

7. Additional configuration modules attempted/completed.
8. Environment-secret loading attempted/completed.
9. Default HTTP-client build attempted/completed.
10. Trust-every-one HTTP-client build attempted/completed.
11. Remote-secret loading attempted/completed.
12. Final configured HTTP-client build attempted/completed.
13. Full completion / lifecycle `STARTED`.

For the `CoreBootstrap` facade, terminal initialization/startup can be an optional final facade-level step only when `startTerminal=true`; when false it should be outside progress or marked skipped.

Milestones that must not count as required deterministic work: early custom-client attempt; actual secret loading when disabled; actual client construction when disabled; file writes when file logging disabled.

`CORE_AUTO_START` is not known reliably until basic configurations have been built. Planners must choose one of:

1. static superset model with skipped full-bootstrap steps;
2. dynamic total model that extends after reading `CORE_AUTO_START` without visually regressing;
3. two-phase progress model.

The existing `Output.OutputStatus` vocabulary already includes `SKIPPED`: `core/src/main/java/io/github/dp3510/core/tools/Output.java:37-46`.

### 2.3 Terminal/console ordering

Current ordering is strictly after core startup. Evidence: `CoreBootstrap.java:32-42`, `docs/1.5.0/getting-started.md:73-80`.

`startTerminal` defaults to false. Evidence: primitive builder field in `CoreBootstrap.java:51-55`.

`ModuleManager.initTerminal()` is idempotent and constructs one `Terminal`. Evidence: `core/src/main/java/io/github/dp3510/core/main/ModuleManager.java:410-425`.

`Terminal.start()` chooses input, tries to install `ConsoleController`, creates terminal scanner, replaces shared module scanner, and starts `terminal-thread`. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/Terminal.java:152-184`. The terminal thread sleeps 500 ms before printing `Terminal enabled.`: `Terminal.java:214-226`. `Terminal.start()` returns void and does not report whether terminal later became enabled.

`ConsoleController` is installed only from `Terminal.start()` and only when interactive TTY exists. Without a TTY installation warns and terminal uses simple mode. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java:65-90`, `docs/1.5.0/platform-support.md:43-54`.

Behavior-ordering options:

1. Safest: keep terminal after bootstrap; use pre-terminal progress rendering and finish/clear it before terminal startup.
2. Initialize terminal earlier without starting: not behavior-neutral because process-wide `ModuleManager.getTerminal()` becomes non-null on failure and commands exist before modules are ready.
3. Start terminal before bootstrap: not behavior-neutral; changes command availability, console/input ownership, output ordering, and documented layering.
4. Install a separate `ConsoleController` before bootstrap: currently not composable because `Terminal.start()` creates its own controller and has no public injection setter; risks double redirection/raw-mode ownership.

Integration examples also show valid ordering where core bootstrap runs without terminal, upper-layer setup happens, and only then terminal starts: `docs/1.5.0/integration/interfaces.md:155-170`.

### 2.4 Existing `$ interrupt` semantics and bootstrap interruption gap

`$ interrupt` is a non-interactive terminal command that delegates to `terminal.interruptActiveCommand()`. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/available_commands/main/InterruptCommand.java:10-31`, registration `core/src/main/java/io/github/dp3510/core/setters/CommandSetter.java:28`.

`TerminalCommandController.interruptActiveCommand()`:

1. warns when no active input-consuming command exists;
2. interrupts active command thread;
3. invokes optional `LxInterruptibleCommandInt.interrupt()` hook;
4. reports interruption requested;
5. does not stop application and does not wait for target completion.

Evidence: `core/src/main/java/io/github/dp3510/core/terminal/TerminalCommandController.java:143-173`, `docs/1.5.0/terminal/README.md:193-199`.

Regression tests verify thread/hook interruption and scanner unblocking: `core/src/test/java/io/github/dp3510/core/terminal/TerminalCommandControllerTest.java:99-160`, `core/src/test/java/io/github/dp3510/core/terminal/TerminalTest.java:115-139`.

Bootstrap currently has no interrupted-completion semantics. Lifecycle states are only `NOT_STARTED`, `BASIC_STARTED`, `STARTED`, `FAILED`. Evidence: `core/src/main/java/io/github/dp3510/core/lifecycle/CoreLifecycleState.java:6-10`. `CoreStarter` does not check thread interruption between phases. Because terminal starts after bootstrap, `$ interrupt` cannot currently interrupt bootstrap.

### 2.5 Current bootstrap success/failure logging

Constructing a `ProcessingResult` immediately emits output when corresponding console/file toggles allow it. Evidence: `core/src/main/java/io/github/dp3510/core/tools/debugging/ProcessingResult.java:60-71,207-255`.

Default no-arg debugging configuration has `INFO_OUT_PUT=false`; `MESSAGE`, `SECURITY`, `WARNING`, `ERROR`, and `EXCEPTION` are true. Evidence: `core/src/main/java/io/github/dp3510/core/configs/DebuggingConfigurations.java:21-31`.

Visible normal-bootstrap milestones include file logging start when enabled, `<=== L0 CORE STARTED ===>`, basic completion when auto-start disabled, remote secrets loaded when applicable, `<=== L0 CORE LAYER LOGS ENDS HERE ===>`, and `Core bootstrap completed successfully.`. Evidence: `CoreStarter.java:83-144`, `core/src/main/java/io/github/dp3510/core/tools/debugging/FileLoggingController.java:84`, `core/src/main/java/io/github/dp3510/core/loaders/remote/secrets/NetworkSecretsLoader.java:139-142`.

Failure gates set lifecycle `FAILED` and return/emit higher-level errors. Examples: `CoreStarter.java:68-78,88-99,101-111,130-140`. Lower-level operations often already emitted more specific errors. Progress failure output must avoid a third contradictory explanation.

`CoreBootstrap` intentionally returns original `coreStartResult` instead of constructing another success result. Evidence: `CoreBootstrap.java:44`, docs `docs/1.5.0/components/CoreBootstrap.md:24-27`; changelog explicitly records removal of duplicate bootstrap completion at `CHANGELOG.md:72-73`.

`LogOutput.print` synchronizes complete log writes. Evidence: `core/src/main/java/io/github/dp3510/core/tools/debugging/LogOutput.java:81-95`. `LogOutput.printCommandOutput` uses same lock but writes raw text without newline and bypasses file logging. Evidence: `LogOutput.java:58-63`, docs `docs/1.5.0/components/LogOutput.md:30-32`. This makes individual writes atomic but does not reserve screen across sequences of progress frames.

### 2.6 Version generation chain

Maven artifact version is hardcoded in exactly one production build location: `core/pom.xml:8-11`, currently `1.5.0-beta-01-SNAPSHOT`.

Maven resource filtering is enabled for all main resources: `core/pom.xml:83-89`. The only main resource is `core/src/main/resources/core-version.properties:1` with `core.version=${project.version}`.

`CoreVersion` loads this resource, trims `core.version`, and falls back to `unknown`. Evidence: `core/src/main/java/io/github/dp3510/core/tools/CoreVersion.java:10-37`.

`MainConfigurations.CORE_VERSION` is instance-final and initialized from `CoreVersion.get()`, not hardcoded. Evidence: `core/src/main/java/io/github/dp3510/core/configs/MainConfigurations.java:5-10`.

The version is exposed through `CoreRuntimeStatus`, `$ main-stats`, and `$ runtime-stats`. Evidence: `core/src/main/java/io/github/dp3510/core/main/CoreRuntimeStatus.java:18,51`, `core/src/main/java/io/github/dp3510/core/terminal/available_commands/status/MainStatusCommand.java:18-24`, `core/src/main/java/io/github/dp3510/core/terminal/available_commands/status/RuntimeStatusCommand.java:23-30`.

`CoreVersionTest` asserts only non-null/not-unknown/no unresolved placeholder. Evidence: `core/src/test/java/io/github/dp3510/core/tools/CoreVersionTest.java:9-14`.

### 2.7 Exact current-version occurrences

Research found 49 exact occurrences of `1.5.0-beta-01-SNAPSHOT`:

| File | Lines |
|---|---|
| `core/pom.xml` | 10 |
| `README.md` | 9, 21, 29, 40, 115, 220 |
| `CHANGELOG.md` | 21, 88 |
| `RELEASING.md` | 9, 10, 71, 101, 102, 103 |
| `docs/1.5.0/README.md` | 3, 11, 118, 122 |
| `docs/1.5.0/migration.md` | 1, 4, 8, 13, 18, 30, 141, 193, 202 |
| `docs/1.5.0/terminal/README.md` | 135 |
| `docs/1.5.0/components/Output.md` | 38 |
| `docs/1.5.0/components/README.md` | 3 |
| `docs/1.5.0/usage/README.md` | 3 |
| `docs/1.5.0/integration/README.md` | 3, 27, 36 |
| `docs/1.5.0/getting-started.md` | 3, 35 |
| `docs/1.5.0/platform-support.md` | 1 |
| `expl/README.md` | 3, 197, 233 |
| `expl/downstream/integration-expectations.md` | 4, 25 |
| `expl/downstream/maven-dependency.example.xml` | 4 |
| `expl/consumer-maven/pom.xml` | 27 |
| `.github/ISSUE_TEMPLATE/bug_report.yml` | 20, 44 |
| `.github/ISSUE_TEMPLATE/feature_request.yml` | 16, 40 |

No `1.5.1` or `1.5.1-beta-01-SNAPSHOT` occurrence exists yet.

Related version-policy references: changelog heading `## [1.5.0] - Unreleased` at `CHANGELOG.md:6`; expected first non-SNAPSHOT release remains `1.5.0` at `RELEASING.md:66-77`; current docs tree is `docs/1.5.0/`. Legitimate “since 1.5.0” feature-history references should not be blindly rewritten.

### 2.8 Verification commands evidenced by repository

Canonical CI/local verification:

```bash
git diff --check
mvn -B -ntp -f core/pom.xml clean verify
```

Evidence: `.github/workflows/ci.yml:24-50,59-64`, `README.md:89-98`, `CONTRIBUTING.md:15-24,89-96`, `STYLE_GUIDE.md:215-222`.

Local install:

```bash
mvn -B -ntp -f core/pom.xml clean install
```

Evidence: `README.md:100-107`, `docs/1.5.0/integration/README.md:11-19`, `docs/1.5.0/getting-started.md:39-46`, `expl/downstream/integration-expectations.md:10-17`.

Unsigned release-shape validation:

```bash
mvn -B -ntp -f core/pom.xml -Prelease -Dgpg.skip=true clean verify
```

Evidence: `RELEASING.md:79-96`.

Consumer verification order:

```bash
mvn -B -ntp -f core/pom.xml clean install
mvn -B -ntp -f expl/consumer-maven/pom.xml clean verify
```

Evidence: `expl/README.md:220-228`, `expl/downstream/integration-expectations.md:118-127`.

The consumer POM currently depends on the old snapshot at `expl/consumer-maven/pom.xml:23-28`, so it must be updated for the new core version.

Useful focused commands inferred from standard Surefire syntax (not explicitly documented):

```bash
mvn -B -ntp -f core/pom.xml -Dtest=CoreVersionTest,CoreBootstrapTest,ColdStartBootstrapTest,BackwardCompatibilityTest test
mvn -B -ntp -f core/pom.xml -Dtest=TerminalTest,TerminalCommandControllerTest,CommandInputStreamTest test
```

### 2.9 Public API/backward compatibility constraints

`CoreBootstrap` exposes fluent `appVersion`, `environment`, `property`, `startTerminal`, `build`; `start()` returns `ProcessingResult<Boolean>`. Evidence: `core/src/main/java/io/github/dp3510/core/main/CoreBootstrap.java:51-90`, docs `docs/1.5.0/components/CoreBootstrap.md:14-27`.

Changing the existing payload type or return contract would be source-incompatible for consumers expecting `ProcessingResult<Boolean>`. Progress support should be additive.

Legacy no-arg `CoreStarter.processing()` remains `void` and deprecated; result-returning APIs are `processingWithResult()` and `processing(Environment)`. Evidence: `core/src/main/java/io/github/dp3510/core/main/CoreStarter.java:46-57`. Reflection tests require both legacy and result-returning signatures: `core/src/test/java/io/github/dp3510/core/BackwardCompatibilityTest.java:29-42,73-90`.

`LxCommandInt.processing()` is fixed as void. `Terminal.invokeCommand(...)` is asynchronous and returns command acceptance/start, not completion. Evidence: `core/src/main/java/io/github/dp3510/core/interfaces/LxCommandInt.java:6-8`, `core/src/main/java/io/github/dp3510/core/terminal/Terminal.java:119-137`, `docs/1.5.0/terminal/README.md:201-210`.

`ModuleManager` is static process-wide state; one process should have one bootstrap owner. Evidence: `expl/downstream/integration-expectations.md:59-67`, `docs/1.5.0/architecture/README.md:106-111`.

## 3. Implementation implications for planners

### 3.1 Version implementation implications

1. Set `core/pom.xml:10` exactly to `<version>1.5.1-beta-01-SNAPSHOT</version>`.
2. Do not hardcode a second copy in `MainConfigurations`; preserve Maven-filtered generation.
3. Update exact `1.5.0-beta-01-SNAPSHOT` occurrences where they represent current-version text, examples, templates, and issue templates. Do not blindly rewrite legitimate historical “since 1.5.0” statements.
4. Update release artifact filename checks in `RELEASING.md:101-103` to `core-1.5.1-beta-01-SNAPSHOT*.jar`.
5. Update `expl/consumer-maven/pom.xml:27`; otherwise consumer verification cannot resolve the newly installed artifact.
6. Strengthen exact-version verification: either assert exact `1.5.1-beta-01-SNAPSHOT` in `CoreVersionTest` or add a build-level comparison between filtered resource and POM model.

### 3.2 Documentation-version decision required

Planners must decide whether `1.5.1-beta-01-SNAPSHOT` is a patch-level continuation documented inside existing `docs/1.5.0/`, or whether a new `docs/1.5.1/` tree is required. Repository evidence does not define a patch-beta docs-tree rule. Mechanical replacement without a narrative decision will create contradictions in changelog, migration language, and release expectations.

### 3.3 Progress milestone implementation implications

Use deterministic controller-level milestones rather than every internal builder/loader log. Represent feature-disabled work as skipped, do not count early custom-client attempt as authoritative, treat remote secrets as one potentially long invocation, avoid visual regression when `CORE_AUTO_START` is discovered, and define terminal startup as optional facade-level progress or outside core-start progress.

### 3.4 Progress rendering integration implications

Because terminal starts after bootstrap, bootstrap progress cannot depend on `Terminal`, `TerminalInputStream`, or terminal-owned `ConsoleController` without behavior change.

A behavior-preserving design should:

- render progress independently before terminal startup;
- complete/clear progress before `ModuleManager.initTerminal()`/`Terminal.start()`;
- avoid reading or buffering `System.in`;
- support non-TTY/simple output;
- coordinate transient frames with a clearly owned output boundary;
- decide whether transient frames are console-only and final state is the only persistent/file-logged progress event.

Given output-environment variability, a polymorphic progress-rendering contract with interchangeable interactive/simple/non-interactive implementations is architecturally appropriate.

### 3.5 Final `ProcessingResult` implications

The least confusing normal-completion design is to make final progress output semantically distinct, not another generic bootstrap completion line. Existing return type must remain `ProcessingResult<Boolean>` unless an additive API is introduced.

Planners must decide whether “emitted through ProcessingResult” means:

1. separate `ProcessingResult<TerminalProgressState>` event;
2. final log message containing concise progress summary while returned result remains `ProcessingResult<Boolean>`;
3. data-output event carrying progress state;
4. additive API returning progress state in addition to Boolean.

### 3.6 Interrupted-completion implications

Current core has no bootstrap interruption mechanism. Existing `$ interrupt` only targets active terminal command threads and cannot interrupt bootstrap because terminal starts later. Any progress interruption in bootstrap must therefore be limited to externally interrupted task/progress sessions or explicitly designed thread-interruption behavior; it must not reinterpret `$ interrupt` semantics.

### 3.7 Interrupt regression implications

Implementation must preserve existing `$ interrupt` registration, active-command thread interruption plus hook invocation, scanner unblocking, non-interactive command behavior, and `$` input routing. The progress tool must not consume `$` input or command input lines.

## 4. Contradictions, risks, and open questions

1. “Interrupted completion” is undefined for bootstrap: who interrupts it, whether lifecycle changes, and whether result is error/warning/success are unresolved.
2. Terminal ordering conflict: dynamic enhanced progress exists only after terminal startup today. Behavior-preserving bootstrap rendering must be independent/pre-terminal.
3. Progress/log interleaving risk: `LogOutput` atomicity is per write, not screen-layout ownership.
4. Output-toggle conflict: users can mute `MESSAGE`; decide whether final progress honors output toggles or has independent configuration.
5. File-logging boundary: transient progress frames should not be file-logged; final progress can be file-logged only after file logging starts.
6. Normal final-progress duplication risk: existing bootstrap already emits completion milestones; progress final output must be distinct.
7. Failure final state is unspecified. Planners should decide whether failure finalizes progress as failed/red, incomplete/yellow, or only emits normal error results.
8. Early custom-client failure noise must not be interpreted as bootstrap failure.
9. Remote-secret phases can dominate time; equal step counts do not imply equal duration.
10. Static global state and test isolation require explicit lifecycle/reset semantics for any progress module.
11. `Terminal.start()` is asynchronous and void; bootstrap can honestly report only start requested/invoked unless timing behavior changes.
12. Version narrative risk: repository frames `1.5.0-beta-01-SNAPSHOT` as current coordinated pre-release and `1.5.0` as expected first release. Moving to `1.5.1-beta-01-SNAPSHOT` requires coherent changelog/release/docs decisions.
13. `docs/1.5.0` path decision is unresolved: update in place or create `docs/1.5.1` tree.
14. `MainConfigurations.CORE_VERSION` must not become a competing hardcoded literal.
15. Existing unrelated documentation drift exists in `docs/1.5.0/known-issues.md` and is outside this initiative unless touched by version updates.

## 5. Sources inspected

### Governance/build

- `.github/workflows/ci.yml`
- `.github/PULL_REQUEST_TEMPLATE.md`
- `.github/ISSUE_TEMPLATE/config.yml`
- `.github/ISSUE_TEMPLATE/bug_report.yml`
- `.github/ISSUE_TEMPLATE/feature_request.yml`
- `README.md`
- `CONTRIBUTING.md`
- `STYLE_GUIDE.md`
- `CHANGELOG.md`
- `RELEASING.md`
- `core/pom.xml`

### Bootstrap/module/lifecycle/loading

- `core/src/main/java/io/github/dp3510/core/main/CoreBootstrap.java`
- `core/src/main/java/io/github/dp3510/core/main/CoreStarter.java`
- `core/src/main/java/io/github/dp3510/core/main/ModuleManager.java`
- `core/src/main/java/io/github/dp3510/core/main/CoreRuntimeStatus.java`
- `core/src/main/java/io/github/dp3510/core/builders/ModuleBuilderController.java`
- `core/src/main/java/io/github/dp3510/core/builders/env/configurations/*.java`
- `core/src/main/java/io/github/dp3510/core/builders/clients/*.java`
- `core/src/main/java/io/github/dp3510/core/loaders/DataLoadController.java`
- `core/src/main/java/io/github/dp3510/core/loaders/env/secrets/*.java`
- `core/src/main/java/io/github/dp3510/core/loaders/remote/secrets/NetworkSecretsLoader.java`
- `core/src/main/java/io/github/dp3510/core/lifecycle/*.java`

### Terminal/output/version

- `core/src/main/java/io/github/dp3510/core/terminal/**/*.java`
- `core/src/main/java/io/github/dp3510/core/interfaces/*.java`
- `core/src/main/java/io/github/dp3510/core/setters/CommandSetter.java`
- `core/src/main/java/io/github/dp3510/core/tools/Output.java`
- `core/src/main/java/io/github/dp3510/core/tools/debugging/*.java`
- `core/src/main/java/io/github/dp3510/core/tools/other/HttpRequestSender.java`
- `core/src/main/java/io/github/dp3510/core/tools/adapters/VaultServerAdapter.java`
- `core/src/main/resources/core-version.properties`
- `core/src/main/java/io/github/dp3510/core/tools/CoreVersion.java`
- `core/src/main/java/io/github/dp3510/core/configs/MainConfigurations.java`

### Tests/docs/examples

- `core/src/test/java/io/github/dp3510/core/CoreBootstrapTest.java`
- `core/src/test/java/io/github/dp3510/core/ColdStartBootstrapTest.java`
- `core/src/test/java/io/github/dp3510/core/BackwardCompatibilityTest.java`
- `core/src/test/java/io/github/dp3510/core/PublicCoordinatesTest.java`
- `core/src/test/java/io/github/dp3510/core/RuntimeEnvironmentTest.java`
- `core/src/test/java/io/github/dp3510/core/tools/CoreVersionTest.java`
- `core/src/test/java/io/github/dp3510/core/terminal/*.java`
- `core/src/test/java/io/github/dp3510/core/terminal/tools/CommandInputStreamTest.java`
- `core/src/test/java/io/github/dp3510/core/tools/debugging/FileLoggingRebuildIntegrationTest.java`
- `docs/1.5.0/**`
- `expl/**`

## 6. Bottom-line findings for planners

1. Bootstrap sequence is well-defined and offers deterministic controller-level milestones, but early custom-client attempt must not be treated as authoritative.
2. Terminal currently starts only after successful core startup. Behavior-preserving bootstrap progress must render independently of interactive terminal and finish before terminal startup.
3. `$ interrupt` currently has no relationship to bootstrap; it interrupts active terminal command threads only.
4. Version bump is mechanically simple in `core/pom.xml`, and runtime version loading follows automatically through filtering, but many exact documentation/example/template occurrences plus release artifact checks must be handled coherently.
5. Canonical verification is `git diff --check` and `mvn -B -ntp -f core/pom.xml clean verify`; consumer verification additionally requires `clean install` and `mvn -B -ntp -f expl/consumer-maven/pom.xml clean verify`.
6. Largest unresolved design issues are exact progress API, interrupted-completion semantics outside terminal commands, progress/log interleaving before terminal startup, and documentation-tree/versioning narrative for `1.5.1-beta-01-SNAPSHOT`.
