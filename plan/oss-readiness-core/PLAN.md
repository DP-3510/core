# oss-readiness-core

- created: 2026-12-09
- last-updated: 2026-12-09
- STATUS: APPROVED

Evidence paths below are relative to `plan/oss-readiness-core/` unless they start with a repository path such as `core/`, `docs/`, or `.github/`. Cross-references into section files use stable section headings such as `### 3.7 V-ENV` rather than mutable line ranges. This master plan intentionally summarizes; detailed executable evidence remains in `sections/migration-architecture.md`, `sections/docs-hygiene-style.md`, and `sections/verification-publication-steps.md`.

## 1. Goal and one-sentence outcome

Prepare `core` as the first of three sequential open-source infrastructure initiatives so it becomes a portfolio-quality Java 21 library with public Maven/Java coordinates, controlled current dependencies, synchronized documentation, safe public hygiene, concrete ecosystem examples, and Maven-Central-ready build guidance — without real publication or secret use.

Initiative framing:

1. `core` is the L0 library used by `infra-plane-integration-sdk` and `infra-plane`; those repositories are evidence only in this initiative and are migrated later in their own initiatives.
2. Work type is `impr`; the expected purpose branch is `impr`, subject to explicit final user-gate confirmation.
3. The initiative performs maximum autonomous open-source readiness, including Central-ready metadata, documentation, and unsigned artifact-shape validation. It does not perform real Maven Central publication, use credentials, or verify signatures.
4. The semantic-versioning tension is explicit: the package/coordinate and dependency migrations are breaking, but the user chose to keep `1.5.0-SNAPSHOT`. The planned rationale is that this is a pre-first-public development line and local documentation says public release publication is incomplete; however, that rationale is not fully proven until the user/external evidence confirms whether old artifacts were ever publicly distributed. Documentation must state the incompatibility and must not claim semantic-version compatibility for old consumers.

## 2. Confirmed scope and explicit non-goals

Confirmed scope:

1. Strict latest `origin/main` is the only implementation base. Refreshed strict main `eed7931cc889afc706bab2466c0042e1226e16a6` is tree-identical to former feature tip `e41b8d527ad4e0484263bd65b245affe0763140d`; the six former file-logging correction commits are now baseline content.
2. Maven coordinates move to `io.github.dp-3510:core:1.5.0-SNAPSHOT`; Java packages move from `core.*` to `io.github.dp3510.core.*`; artifactId and version remain unchanged.
3. Package rename only: no broad public API cleanup, no typo renames, and no deprecated API removal. Preserved examples include `managment`, `setBuildInCommands`, `VaultServerAddapter`, `Command_Setter`, and `builBasicConfigModules`.
4. Latest stable major dependency/plugin migration is in scope in the controlled order defined below: Spring Boot `4.2.0`, BOM-managed JUnit `6.1.3`, Jackson 3 Boot-managed `3.1.8` subject to security recheck, then frozen plugin modernization.
5. Persistent style guidance is narrowly updated before code migration in exactly `/home/main/.codex/skills/dp3510-java-style/SKILL.md` and `/home/main/.devin/rules/dmitrij-java-style.md`. `// WRITE` remains only for genuine CRUD write sections; core's four non-CRUD uses become `// IMPL`. Generated plugin-cache copies are not edited.
6. Public hygiene includes safe env-template handling, local-path removal, contributor/security/community documentation, CI least-privilege hardening subject to the branch-trigger decision, LICENSE/NOTICE verification, and explicit plan-file exclusion controls.
7. Documentation is synchronized to strict-main behavior, package/coordinate migration, dependency-generation requirements, platform limits, migration/compatibility consequences, and manual release readiness.
8. EXPL artifacts provide copyable environment, Vault, Docker, downstream integration, and compilable consumer examples. The canonical consumer location is `expl/consumer-maven`; `examples/basic-consumer` is superseded and must not be created.
9. Verification includes strict-main baseline validation, full Maven tests, static migration sweeps, dependency-tree inspection, consumer-example compilation/execution, and an unsigned no-upload release-shape dry run.

Explicit non-goals:

1. No production-code modification of `infra-plane-integration-sdk` or `infra-plane` in this initiative.
2. No commit, branch, push, pull request, merge, tag, Maven Central deployment, or other publication action unless the user explicitly approves that exact action at the relevant gate; never commit directly to `main`.
3. No real secret, credential, private-key, Central token, or GPG use. No `.env` secret values may be printed or copied into artifacts.
4. No synchronization with `main`, no cherry-picking out-of-baseline corrections, and no silent rebase when `origin/main` advances.
5. No full JPMS `module-info.java`, no split of Spring integration into a separate artifact, no Windows/macOS parity redesign, and no relocation POM unless public distribution of old artifacts is proven.
6. Broad lambda, method-reference, enhanced-for, wildcard-import, malformed import-section, and test import-header remediation is out of scope unless a specific correction is required to compile after an approved dependency/plugin migration. The approved style migration is only the persistent WRITE/IMPL rule plus the four non-CRUD comments.
7. No fake remote-config, remote-report, database, or infra-plane-access-policy artifacts for core; those service concepts are not core-owned.

## 3. Current-state constraints with evidence references

### 3.1 Strict-main baseline

1. Refreshed research-time `origin/main` is `eed7931cc889afc706bab2466c0042e1226e16a6`, with parents `40961ac60efb23ea19f0dd2ff2c47c0b827a7d8e` and `e41b8d527ad4e0484263bd65b245affe0763140d`; it is tree-identical to the former feature tip (`research/strict-main-baseline-refresh.md`).
2. The six former post-merge file-logging correction commits are now baseline. `MIXED`, corrected `<run>`/date-index behavior, the partial-rebuild correction, `FileLoggingRebuildIntegrationTest`, and corrected file-logging documentation are strict-main facts.
3. Strict `main` has 83 production Java files, 22 test Java files, 109 `@Test` annotations, 279 production `import core.*` statements, and 93 test `import core.*` statements.
4. Exactly four non-CRUD `// WRITE` section comments exist in strict `main`: `Output.java:69`, `ConsoleController.java:126`, `ConsoleController.java:260`, and `CommandInputStream.java:122`.
5. Exactly one legacy plan path is tracked in strict `main`: `plan/2026-12-08-file-logging-post-usage-corrections.md`. The current initiative plan tree remains untracked local operational state because the user confirmed `plan/` artifacts are local-only. Nine `.env`/`*.env` template paths are tracked, but their contents were not read.
6. Baseline build health is unproven. Wrong merge/baseline evidence, fresh `origin/main` differing from `eed7931cc889afc706bab2466c0042e1226e16a6` at retry time, tracked pre-existing worktree modification, unexpected env/plan state, wrong Java/Maven version, or baseline build failure are hard escalation gates (`sections/verification-publication-steps.md` — `## 2. Exact baseline-validation implementation step`).

### 3.2 Current architecture and public API constraints

1. Core is a library JAR with no application `main`; effective entry points are `CoreBootstrap`, `CoreStarter`, optional terminal startup, and optional Spring SSL customization.
2. `ModuleManager` is intentional process-wide static mutable state. Old and new core artifacts can coexist after migration as different binary types and create split-brain runtime state.
3. `ProcessingResult<T>` is the central operational result/logging type. Jackson `ObjectMapper` and `JsonNode` are part of public or effectively public API signatures.
4. The current package root `core` is generic; current Maven groupId `DP-3510-frameworks` is not a controlled reverse-DNS/GitHub Central namespace.
5. `CallerUtil` contains three fully qualified class-name string literals that a pure import rewrite will miss.
6. No static core imports exist; eight production wildcard imports exist and are preserved during the mechanical rename unless separately approved.

### 3.3 Dependency, build, and publication constraints

1. Current build: nested Maven project `core/pom.xml`, Java release 21, Spring Boot BOM `3.5.11`, optional `spring-boot-starter-web`, Jackson 2, explicit JUnit `5.12.2`, and older plugin versions.
2. Repository-evidenced commands are `mvn -B -ntp -f core/pom.xml clean verify` from CI and `cd core && mvn clean verify` / `mvn clean install` in contributor docs.
3. The POM already has most Central-required metadata, a Central publishing plugin, and a release profile for sources/Javadoc/GPG, but namespace ownership, non-snapshot release versioning, real signing, and real publication are unverified.
4. Boot `4.2.0`, Jackson 3, and JUnit 6 are the researched controlled target generation. Jackson `3.1.8` is the Boot-aligned initial target, subject to a security-patch recheck immediately before implementation.

### 3.4 Documentation, hygiene, and platform constraints

1. Open-source files already exist: README, CHANGELOG, LICENSE, NOTICE, CONTRIBUTING, CODE_OF_CONDUCT, SECURITY, CI, Dependabot, PR template, and issue templates.
2. Docs are extensive but contain concrete contradictions: broken `docs/1.4.0` link, `1.4.5`/`1.5.0` mismatches, wrong defaults, terminal-message mismatch, missing file-logging argument pages, `cd core/core`, private paths, and architecture omissions.
3. Docker/docs contain host-specific `/srv/docker-fs/...` examples, and `.gitignore` does not protect real `.env` files.
4. CI is Ubuntu-only. Enhanced terminal behavior uses Unix `sh`/`stty`/`/dev/tty`; refreshed strict-main file logging uses literal `<run>` active folders and date-index archive/recovered names, and any platform-specific filename constraint must be documented only after fresh strict-main source inspection. macOS behavior is unverified and must not be claimed as supported.

## 4. Conventions that implementation must follow

1. DP-3510 Java style and package/layer naming remain controlling. Production operational methods keep the established `ProcessingResult<T>` error-handling style; no broad modernization or API redesign is introduced.
2. Import-section comments remain `// java`, `// mvn` or `// spring`, `// core`, `// sdk`, `// own`. Inside this repository, core's own packages remain `// own` after they gain the new fully qualified root.
3. `// WRITE` is used only for genuine CRUD write-operation sections. `// IMPL` is used for general implementation or operational sections, including non-CRUD I/O. Downstream true CRUD `// WRITE` sections are not edited.
4. Do not use global bare-word replacement for `core` or `WRITE`. Explicitly preserved non-package uses include artifactId `core`, directory `core/`, resource key `core.version`, file `core-version.properties`, default log filename `core.log`, environment variables such as `CORE_AUTO_START`, Docker `core-env`, GitHub `DP-3510/core`, product prose, terminal command names, module keys, and public typo names.
5. Old-core static sweeps must use line-start/package/import-aware checks or negative-prefix logic such as `(^|[^A-Za-z0-9_.])core\.`. A `\bcore\.` pattern is forbidden because it also matches correct new names such as `io.github.dp3510.core.main.CoreStarter`.
6. Implementers are fresh-context agents and every implemented step requires independent review. The user approved incremental local commits, but the orchestrator must still use the exact step-evidence mechanism in `sections/verification-publication-steps.md` — `### 4.1 Mandatory step-evidence mechanism with incremental local commits`: local `plan/oss-readiness-core/step-evidence/<step-id>/` directories containing before/after path-limited copies, SHA-256 manifests, exact path lists, no-index diffs, untracked-file manifests, command logs, and immutable fix-round evidence. Env-like files are a strict exception: their contents and content diffs are never copied into evidence; only path inventories, metadata, key-only audit output, value lengths/classifications, and redaction statements are stored. If this cannot be preserved, execution stops for a user decision.
7. `STATUS.md` is not edited by this planner. Before execution the orchestrator must populate one row for each of the 21 steps, maintain the STATUS rows/index, and keep evidence/review state synchronized.
8. Rollback of uncommitted failed work is path-scoped only and uses the immutable baseline commit hash recorded as `RECORDED_BASE_SHA` in `impl-00`, never moving `origin/main`. Problems inside an approved incremental local commit stop for explicit corrective instructions; no reset, revert, or rebase is authorized automatically. Never run broad `git reset --hard` or `git clean -fd`.

## 5. Proposed structure

### 5.1 Target architecture and project shape

```text
<core-repository-root>/
├── core/
│   ├── pom.xml
│   └── src/
│       ├── main/java/io/github/dp3510/core/...
│       ├── main/resources/core-version.properties
│       └── test/java/io/github/dp3510/core/...
├── docs/1.5.0/
├── docker/java-21/
├── expl/
├── README.md
├── STYLE_GUIDE.md
├── RELEASING.md
└── .github/
```

Architecture decisions:

1. Keep the nested Maven project `core/`; do not add a root aggregator POM.
2. Keep packaging `jar`, artifactId `core`, Java release 21, resource name `core-version.properties`, and property key `core.version`.
3. Do not add `module-info.java`; add only `Automatic-Module-Name: io.github.dp3510.core` to the JAR manifest in the later plugin-modernization step.
4. Preserve all existing subpackages and simple class/method names under the new prefix, including the misspelled `configurations_secrets_managment` segment.
5. No dual-package compatibility layer is added; it cannot transparently bridge type identity, static methods, or static module state.

### 5.2 Package and coordinate migration

| Item | Current | Target |
| --- | --- | --- |
| Maven groupId | `DP-3510-frameworks` | `io.github.dp-3510` |
| artifactId | `core` | `core` |
| version | `1.5.0-SNAPSHOT` | `1.5.0-SNAPSHOT` |
| Java package root | `core.*` | `io.github.dp3510.core.*` |
| automatic module | absent | `io.github.dp3510.core` |

Transformation rule: `core<optional-subpackage>.<Type>` becomes `io.github.dp3510.core<optional-subpackage>.<Type>`. Update anchored package declarations, anchored imports, and the three `CallerUtil` literals; then manually classify documentation references instead of blind replacement.

Authoritative migration ordering:

1. strict-main baseline validation;
2. persistent style-guidance correction;
3. four non-CRUD WRITE/IMPL comments;
4. env/template hygiene;
5. pure package+coordinate migration on the existing dependency/plugin generation;
6. Spring Boot migration;
7. JUnit migration;
8. Jackson migration;
9. plugin modernization plus `Automatic-Module-Name` metadata;
10. tests, docs, EXPL, and final verification.

This ordering is controlling across this plan and all section files. General plugin modernization does not precede the pure rename. Spring, JUnit, and Jackson remain separate controlled gates; no merge may hide which migration failed.

### 5.3 Dependency and build migration

Target dependency set, subject to the Jackson security recheck gate:

| Area | Target |
| --- | --- |
| Java release | `21` unchanged |
| Spring Boot BOM | `4.2.0` |
| optional Spring web integration | `org.springframework.boot:spring-boot-starter-webmvc` |
| Jackson | `tools.jackson.core:jackson-databind`, Boot-managed Jackson 3 LTS line (`3.1.8` in the researched Boot BOM) |
| JUnit | `org.junit.jupiter:junit-jupiter`, test scope, no redundant pin, Boot-managed `6.1.3` |

Target plugin set after dependency migration: enforcer `3.7.0`, resources `3.5.0`, compiler `3.16.0`, surefire `3.6.1`, JaCoCo `0.8.16`, Central Publishing `0.12.0`, source `3.4.0`, Javadoc `3.12.0`, GPG `3.2.8`, and jar `3.5.1` subject to implementation-time revalidation. Do not use Maven 4 or Maven-4 beta plugin lines. Keep Java `[21,22)` and Maven `[3.8,)` enforcement unless a separate decision changes the public support contract.

### 5.4 Open-source hygiene and public privacy

Planned shape:

1. Add `.env` and `*.env` ignore protection if the env-template `.example` policy is confirmed; `.env.example` and `*.env.example` remain trackable. Add `plan/` ignore protection because the user confirmed plan artifacts are local-only; publication pathspec guards exclude initiative `plan/` artifacts. The one tracked legacy plan file is handled by exact path-specific removal in the hygiene commit.
2. Preferred default, which must be confirmed or explicitly replaced before `impl-03` starts: rename the nine tracked env templates to `.example` forms, keep Docker Compose referencing operator-created real runtime filenames, and document copy/edit instructions. If this rename policy is not confirmed before `impl-03`, the step is blocked for an explicit fallback decision.
3. Perform the controlled key-aware audit in `sections/verification-publication-steps.md` — `### 3.7 V-ENV`. It emits only paths, keys, sensitivity classes, classifications, and value lengths. Password/token/secret/key/credential-like keys are sensitive regardless of value shape; numeric or ordinary values under those keys are `REVIEW-REQUIRED`. Never print values.
4. Git-history/publication privacy is an explicit maintainer gate. Agents must not scan or print historical secret values. Before `impl-03` starts, the maintainer must choose whether existing history may be published as-is after current-file sanitization, whether a fresh public repository is required, or whether history sanitization is required before publication; the exact no-value evidence format is defined in `sections/verification-publication-steps.md` — `#### Required no-value git-history/publication-privacy decision evidence`.
5. Remove active `/srv/docker-fs` and local-machine paths from Docker/docs examples using safe file-type-filtered scans that exclude all env-like files; use neutral paths such as `./logs` or clearly marked placeholders.
6. Add tailored public `STYLE_GUIDE.md`; do not copy private paths or unrelated private ecosystem detail into it.
7. Harden SECURITY, CODE_OF_CONDUCT, issue templates, PR template, CI permissions/triggers subject to explicit decision, and dependency-update guidance without inventing contact details or adding a release workflow.

### 5.5 Documentation structure

Planned documentation outputs:

1. Corrected README framing and documentation links.
2. Truthful CHANGELOG entries that do not falsify pre-migration history.
3. Strict-main behavior/default corrections separated from file-logging page creation and package sweep work.
4. Ten file-logging argument pages or an explicitly approved equivalent correction; the preferred maximum-readiness correction is to create the pages.
5. `docs/1.5.0/migration.md` with compatibility matrix, breaking-change notes, dependency compatibility, downstream checklist, and mixed-artifact warning.
6. `docs/1.5.0/platform-support.md` with Linux verification, Unix terminal behavior, simple-mode fallback, Windows limitations, strict-main file-logging collision behavior, and explicit macOS non-claim.
7. `RELEASING.md` manual-first runbook covering namespace verification, GPG, Central token handling, non-snapshot release decision, unsigned dry-run limits, manual portal review, immutability, and no-secret rules.
8. LICENSE/NOTICE correctness verification as explicit acceptance evidence.

### 5.6 EXPL structure

Canonical layout:

```text
expl/
├── README.md
├── environment/
│   ├── basic-bootstrap.env.example
│   ├── plain-http.env.example
│   ├── file-logging.env.example
│   └── vault-mtls.env.example
├── vault/
│   ├── network-secret.example.json
│   └── vault-expectations.md
├── docker/
│   └── java-21-template-expectations.md
├── downstream/
│   ├── integration-expectations.md
│   ├── maven-dependency.example.xml
│   └── spring-import.example.java
└── consumer-maven/
    ├── pom.xml
    ├── src/main/java/consumer_example/Main.java
    └── src/test/java/consumer_example/CoreBootstrapConsumerTest.java
```

`expl/README.md` must explicitly state that remote-config examples, remote-report examples, database/collections, and infra-plane access policies are not relevant to core as a library.

## 6. Ecosystem integration plan

1. The dependency graph is fan-out: SDK and infra-plane both depend directly on core; infra-plane does not depend on the SDK.
2. This initiative migrates core only. Unmigrated downstream compile failure against renamed core is expected and is not a core-initiative failure. No downstream Maven build may be run because the downstream roots are read-only and builds would write outside the target repository.
3. Later order remains core -> SDK -> infra-plane. SDK and infra-plane strict-main states must be re-researched in their own initiatives because current counts were largely gathered on feature branches.
4. Feature-tree scale evidence shows 101 core imports in the SDK and 164 in infra-plane. Core types are part of downstream public signatures, so downstream users must recompile and migrate imports.
5. The critical runtime trap is infra-plane's string scan `{"infra_plane", "core"}`. After core migration it must eventually scan/import `io.github.dp3510.core`; otherwise SSL/port/mTLS customization can silently disappear. This initiative documents the trap but does not edit infra-plane.
6. Documentation must warn users never to mix `DP-3510-frameworks:core` and `io.github.dp-3510:core` on one application classpath because each copy owns independent static `ModuleManager` state.
7. HTTP JSON compatibility between SDK and infra-plane is inferred but unproven. A downstream cross-process contract test is mandatory in later initiatives before rolling-upgrade claims are made.

## 7. Data contracts

Remote-config and remote-report design is not relevant: core is a library, owns no remote-config document, publishes no remote service report, accesses no database/collection, and requires no infra-plane token permission.

Relevant contracts that must remain explicit:

1. Vault KV-v2 secret extraction expects the response data at `/data/data`; `network-secret.example.json` must mirror that shape.
2. `ProcessingResult` logical fields are ordinary properties (`success`, `createdAt`, `logStatus`, `message`, `log`, `stackTrace`, `data`). The package rename does not intentionally alter them, but Jackson 3 migration makes downstream serialization behavior a verification concern.
3. Environment-variable names, terminal command names, module keys, `core-version.properties`, `core.version`, and default `core.log` remain unchanged.
4. Jackson `ObjectMapper` and `JsonNode` public types change from Jackson 2 to Jackson 3. This is intentional controlled breakage and must be documented as such.

## 8. Deployment plan

Not relevant as a core-owned server deployment: core is a library and has no standalone executable image. The existing `docker/java-21` template is a consuming-application template. It will be sanitized, documented as such, and kept free of host-specific active paths. `tty: true` and `stdin_open: true` are documented only as interactive-terminal support in an attached Linux container.

No automated release workflow is added. Release readiness is documented through `RELEASING.md`; real publication remains a future manual maintainer action after namespace, version, GPG, credential, portal-review, and history-privacy prerequisites are satisfied.

## 9. Control and operational surface

1. Terminal command names, environment-variable names, module keys, lifecycle state names, and command registration APIs remain unchanged except for their new fully qualified package identities.
2. Runtime output can observably change because exception diagnostics, typed-module stats, additional-module stats, and error messages may print new fully qualified class names.
3. Enhanced terminal raw mode remains Unix-specific; simple-mode fallback remains the degraded/non-interactive path. No Windows/macOS parity claim is made.
4. File logging documentation must reflect refreshed strict-main behavior, including `MIXED`, corrected `<run>`/date-index behavior, and the partial-rebuild correction. Implementers must inspect fresh strict-main sources before documenting exact details.
5. Operational logs continue to use `ProcessingResult`/`LogStatus` semantics rather than a logger library.

## 10. Step decomposition

Execution is globally ordered and deliberately serialized in one cumulative worktree while approved incremental local commits are created as stages complete. The local step-evidence mechanism in section 4 is mandatory for every step. Some steps have disjoint touch domains, but parallel execution requires isolated worktrees and the same evidence contract.

Cost estimate: 9 implementation, 6 docs, 3 EXPL, and 3 test/verification steps, 21 total. Expect approximately 21 implementer/operator sessions plus 20-21 independent review sessions plus 2-4 step-evidence capture/curation sessions plus 2 publication operator/review sessions: about 45-48 subagent sessions before rework. A prudent budget including escalation/rework is 50-55 sessions. This excludes already completed research/planning/critique and excludes downstream initiatives.

### Step impl-00 — Validate strict-main baseline and create the purpose branch

- id: impl-00
- stage: implementation
- title: Validate strict-main baseline and create the purpose branch
- goal: After explicit execution-gate approval, establish a clean `impr` worktree exactly at freshly fetched strict `origin/main`, record the immutable baseline hash, and prove the unmodified baseline builds.
- depends_on: []
- touches: [git branch metadata for `impr`, repository worktree/index metadata, `core/target` build output, `STATUS.md` evidence log, local step evidence]
- inputs: [`research/strict-main-baseline-refresh.md`, `sections/verification-publication-steps.md` — `## 2. Exact baseline-validation implementation step`]
- outputs: [`impr` branch at exact fresh `origin/main` or approved exactly-equal existing branch, immutable `RECORDED_BASE_SHA`, baseline inventory, recorded go/no-go evidence]
- acceptance:
  - Command blocks B1-B4 in the baseline-validation section are executed; `MERGE_BOUNDARY_ANCESTOR_OK` and `BRANCH_BASE_OK` appear or an exactly-equal existing local `impr` is explicitly recorded.
  - `RECORDED_BASE_SHA` is captured in `STATUS.md` and step evidence before implementation.
  - `mvn -B -ntp -f core/pom.xml clean verify` ends in `BUILD SUCCESS` before production changes.
  - If fresh `origin/main` differs from refreshed baseline `eed7931cc889afc706bab2466c0042e1226e16a6` at retry time, if either `impr` branch already diverges, if tracked pre-existing worktree modifications exist, or if the baseline build fails, stop and escalate; do not import out-of-baseline fixes.
  - No production file is modified by this step.
- size: one operational baseline gate

### Step impl-01 — Correct persistent WRITE/IMPL style guidance

- id: impl-01
- stage: implementation
- title: Correct persistent WRITE/IMPL style guidance
- goal: Narrowly encode the approved `// WRITE`/`// IMPL` semantics in the two user-approved persistent guidance files before any production comment migration.
- depends_on: [impl-00]
- touches: [`/home/main/.codex/skills/dp3510-java-style/SKILL.md`, `/home/main/.devin/rules/dmitrij-java-style.md`, local step evidence]
- inputs: [`research/style-impl-migration.md`, `sections/docs-hygiene-style.md` — `### 6.1 Exact persistent-guidance edit`]
- outputs: [exactly one edited formatting-rule line in each approved guidance file]
- acceptance:
  - Both files contain exactly one occurrence of the approved sentence ``Use `// WRITE` only for genuine CRUD write-operation sections`` and both define `// IMPL` for general implementation or operational sections.
  - The exact replacement line and verification command in `### 6.1 Exact persistent-guidance edit` are used.
  - No generated plugin-cache file is edited and no unrelated guidance text is synchronized.
  - Before/after evidence for these out-of-repository files is captured in the local step-evidence directory.
- size: one documentation-rule concern in two files

### Step impl-02 — Migrate core non-CRUD WRITE comments before the rename

- id: impl-02
- stage: implementation
- title: Migrate core non-CRUD WRITE comments before the rename
- goal: Replace exactly the four confirmed non-CRUD core section comments with `// IMPL`, preserving indentation and all behavior, before the mass package move.
- depends_on: [impl-01]
- touches: [`core/src/main/java/core/tools/Output.java`, `core/src/main/java/core/terminal/tools/ConsoleController.java`, `core/src/main/java/core/terminal/tools/CommandInputStream.java`, local step evidence]
- inputs: [`research/style-impl-migration.md`, `research/strict-main-baseline-delta.md`, `sections/docs-hygiene-style.md` — `## 6. WRITE-to-IMPL migration plan`]
- outputs: [four comment-only production-source edits]
- acceptance:
  - `grep -RInE '^[[:space:]]*//[[:space:]]*WRITE[[:space:]]*$' core/src/main/java` produces no output.
  - `grep -RInE '^[[:space:]]*//[[:space:]]*IMPL[[:space:]]*$' core/src/main/java | wc -l` reports `4` immediately after this step.
  - Downstream repositories are not modified, `git diff --check` passes, and `mvn -B -ntp -f core/pom.xml clean verify` ends in `BUILD SUCCESS`.
  - No lambda, enhanced-for, import-header, wildcard-import, or other broader style cleanup is performed.
- size: one comment-only style concern in three files

### Step impl-03 — Audit and remediate env/template public hygiene

- id: impl-03
- stage: implementation
- title: Audit and remediate env/template public hygiene
- goal: Make tracked Docker/env templates demonstrably placeholder-safe, implement the `.example` template layout or approved fallback recorded before this step, protect real local env files, remove active host-specific Docker coupling without exposing secret values, and remove the tracked legacy operational plan file from the public tree.
- depends_on: [impl-02]
- touches: [`.gitignore`, `docker/java-21`, `plan/2026-12-08-file-logging-post-usage-corrections.md`, `core/target/verification` audit evidence, local step evidence]
- inputs: [refreshed strict-main env and legacy-plan path inventory, `sections/docs-hygiene-style.md` — `## 4. Public hygiene and privacy plan`, `sections/verification-publication-steps.md` — `### 3.7 V-ENV`, `#### Required no-value git-history/publication-privacy decision evidence`, and `### 3.8 V-HYGIENE`]
- outputs: [placeholder-only `.example` env templates or an explicitly approved fallback, conditional `.gitignore` protection, sanitized Docker Compose template, key-only audit evidence, exact path-specific legacy-plan removal evidence]
- acceptance:
  - Before any env/template mutation, the exact no-value git-history/publication-privacy decision evidence exists in the decision file or `STATUS.md`, and the env-template layout decision is explicitly recorded; absence of either decision stops the step.
  - The controlled key-aware V-ENV audit exits zero and never prints values; sensitive password/passphrase/token/credential/private-key/key-material/secret keys and terminal `_KEY` keys pass only when empty or explicitly placeholder-shaped. Any `REVIEW-REQUIRED` or real-secret suspicion escalates before further work.
  - If the default `.example` policy is confirmed, the conditional ignore/layout checks print `ENV_IGNORE_RULE_SHAPE_OK` and no real runtime `.env`/`*.env` file remains under `docker/java-21`; otherwise the explicitly approved fallback is recorded before any mutation in this step.
  - Because the user confirmed plan artifacts are local-only, `.gitignore` includes `plan/`; the exactly tracked legacy file `plan/2026-12-08-file-logging-post-usage-corrections.md` is removed from the public tree as operational/internal material using a path-specific deletion. No broad `plan/` deletion, broad cleanup, or content rewrite is performed; exact deletion is the only permitted `plan/` change.
  - Safe file-type-filtered scans excluding all env-like paths show no active `/srv/docker-fs` or local-machine path in public Docker/template files.
  - The git-history/publication privacy evidence contains no secret values, and no historical secret values are scanned or printed.
  - `git diff --check` passes.
- size: one public-template hygiene concern

### Step impl-04 — Perform pure Maven coordinate and Java package migration

- id: impl-04
- stage: implementation
- title: Perform pure Maven coordinate and Java package migration
- goal: Atomically move production and test sources to `io.github.dp3510.core.*`, rewrite anchored package/import forms, update `CallerUtil` literals, and change the Maven groupId while keeping artifactId/version, external dependencies, plugin generation, and all public API names unchanged.
- depends_on: [impl-03]
- touches: [`core/pom.xml`, `core/src/main/java`, `core/src/test/java`, local step evidence]
- inputs: [`sections/migration-architecture.md` — `## 7. Exact migration surfaces and non-mechanical traps` and `### Step MA-01`]
- outputs: [83 moved production files, 22 moved strict-main test files, rewritten package declarations/imports, three updated `CallerUtil` literals, groupId `io.github.dp-3510`]
- acceptance:
  - The command log preserves a production-only intermediate proof: after moving production sources and before accepting the complete test-tree move, `mvn -B -ntp -f core/pom.xml compile` is run and its result is recorded.
  - `find core/src/main/java/io/github/dp3510/core -name '*.java' | wc -l` reports `83` and `find core/src/test/java/io/github/dp3510/core -name '*.java' | wc -l` reports `22` unless an approved baseline reanalysis updated those counts.
  - `test ! -d core/src/main/java/core && test ! -d core/src/test/java/core` succeeds.
  - `grep -RInE '^package[[:space:]]+core([.;]|$)|^import[[:space:]]+core\.' core/src` produces no output.
  - Old type-reference sweeps use negative-prefix logic such as `(^|[^A-Za-z0-9_.])core\.` and produce no output; correct `io.github.dp3510.core.*` references are not false positives.
  - `core/pom.xml` contains `<groupId>io.github.dp-3510</groupId>`, `<artifactId>core</artifactId>`, and `<version>1.5.0-SNAPSHOT</version>`.
  - `mvn -B -ntp -f core/pom.xml clean verify` ends in `BUILD SUCCESS` with the still-old dependency/plugin generation; no deprecated APIs, wildcard imports, or public typo names are removed/renamed.
  - No `Automatic-Module-Name` plugin configuration is added in this step.
- size: one atomic mechanical coordinate/package refactor

### Step impl-05 — Migrate Spring Boot compile surface

- id: impl-05
- stage: implementation
- title: Migrate Spring Boot compile surface
- goal: Move core's optional Spring integration compile surface to Boot `4.2.0`, replace the deprecated web starter, and update Boot 4 Tomcat imports without merging the Jackson gate.
- depends_on: [impl-04]
- touches: [`core/pom.xml`, `core/src/main/java/io/github/dp3510/core/setters/SslSetter.java`, `core/src/test/java/io/github/dp3510/core/setters/SslSetterTest.java`, local step evidence]
- inputs: [`research/external-dependencies.md`, `sections/migration-architecture.md` — `### 5.3 Core source migration required by Spring Boot 4` and `### Step MA-02`]
- outputs: [Boot BOM `4.2.0`, optional `spring-boot-starter-webmvc`, Boot 4 Tomcat factory imports]
- acceptance:
  - `grep -RInF 'org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory' core/src` produces no output and both SSL files import `org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory`.
  - `core/pom.xml` contains `<artifactId>spring-boot-starter-webmvc</artifactId>` as optional and no active `spring-boot-starter-web` dependency.
  - `mvn -B -ntp -f core/pom.xml dependency:tree` shows Boot `4.2.0` artifacts.
  - `mvn -B -ntp -f core/pom.xml clean verify` ends in `BUILD SUCCESS`; this Spring proof is recorded independently of later JUnit/Jackson proofs.
- size: one Spring platform migration

### Step impl-06 — Migrate JUnit to BOM-managed 6.x

- id: impl-06
- stage: implementation
- title: Migrate JUnit to BOM-managed 6.x
- goal: Remove the stale explicit JUnit 5 pin and prove the strict test suite on Boot-managed JUnit `6.1.3` without merging the Jackson gate.
- depends_on: [impl-05]
- touches: [`core/pom.xml`, minimal test fixes only if JUnit 6 requires them, local step evidence]
- inputs: [`research/external-dependencies.md`, `sections/migration-architecture.md` — `### Step MA-03`]
- outputs: [no `junit.version` property/pin, BOM-managed JUnit `6.1.3`]
- acceptance:
  - `core/pom.xml` contains no `junit.version` property or explicit JUnit dependency version.
  - `mvn -B -ntp -f core/pom.xml dependency:tree` shows JUnit Jupiter `6.1.3`.
  - `mvn -B -ntp -f core/pom.xml clean verify` ends in `BUILD SUCCESS`; this JUnit proof is recorded independently of later Jackson proof.
- size: one test dependency migration

### Step impl-07 — Migrate Jackson usage to Jackson 3

- id: impl-07
- stage: implementation
- title: Migrate Jackson usage to Jackson 3
- goal: Replace the Jackson 2 dependency and all core Jackson usage with the Boot-aligned Jackson 3 LTS line while preserving logical public API roles.
- depends_on: [impl-06]
- touches: [`core/pom.xml`, `core/src/main/java/io/github/dp3510/core/builders/ModuleBuilderController.java`, `core/src/main/java/io/github/dp3510/core/main/ModuleManager.java`, `core/src/main/java/io/github/dp3510/core/loaders/remote/secrets/NetworkSecretsLoader.java`, `core/src/main/java/io/github/dp3510/core/tools/adapters`, `core/src/test/java/io/github/dp3510/core/ColdStartBootstrapTest.java`, `core/src/test/java/io/github/dp3510/core/loaders/remote/secrets/NetworkSecretsLoaderTest.java`, local step evidence]
- inputs: [`research/external-dependencies.md`, `sections/migration-architecture.md` — `### 5.4 Core source migration required by Jackson 3` and `### Step MA-04`, `sections/verification-publication-steps.md` — `### 7.3 Jackson CVE timing` and `### 3.5 V-STATIC-DEPS`]
- outputs: [`tools.jackson.core:jackson-databind` dependency, migrated imports, `asString()` usage, preserved `ObjectMapper`/`JsonNode` public signature roles]
- acceptance:
  - Immediately before implementation, the Jackson CVE/version gate in `### 7.3 Jackson CVE timing` is resolved and recorded; no silent override to `3.1.9` or `3.3.0` occurs.
  - Structural POM inspection prints `JACKSON_POM_STRUCTURE_OK`, proving the old `com.fasterxml.jackson.core` + `jackson-databind` pair is absent and exactly one `tools.jackson.core` + `jackson-databind` pair is present.
  - `grep -RInF 'com.fasterxml.jackson.databind' core/src` and the Jackson 2 method-usage sweep produce no output.
  - `mvn -B -ntp -f core/pom.xml dependency:tree` shows `tools.jackson.core:jackson-databind` and no resolved `com.fasterxml.jackson.core:jackson-databind`.
  - `mvn -B -ntp -f core/pom.xml clean verify` ends in `BUILD SUCCESS`, including Vault stub coverage.
- size: one external public-type migration

### Step impl-08 — Modernize build plugins and JAR metadata

- id: impl-08
- stage: implementation
- title: Modernize build plugins and JAR metadata
- goal: Apply the approved stable Maven plugin set and add `Automatic-Module-Name` configuration after the pure rename and dependency migrations so warnings-as-errors fallout is isolated.
- depends_on: [impl-07]
- touches: [`core/pom.xml`, minimal warning-correction source files only if upgraded compiler makes an existing warning fatal, local step evidence]
- inputs: [`research/external-dependencies.md`, `sections/migration-architecture.md` — `### 5.2 Exact target plugin set for core` and `### Step MA-05`]
- outputs: [updated plugin versions, jar manifest configuration for `Automatic-Module-Name: io.github.dp3510.core`]
- acceptance:
  - Plugin versions match section 5.3 or an explicitly documented implementation-time security correction approved by the orchestrator; no Maven-4 beta plugin line is used.
  - `maven-jar-plugin` `3.5.1` is revalidated before use; `central-publishing-maven-plugin` remains `0.12.0`.
  - `mvn -B -ntp -f core/pom.xml clean verify` ends in `BUILD SUCCESS`.
  - The built JAR manifest contains exactly one `Automatic-Module-Name: io.github.dp3510.core` entry.
  - If a compiler warning requires broad redesign rather than a minimal DP-style correction, stop and escalate.
- size: one build-metadata concern

### Step tests-01 — Add migration contract regression tests

- id: tests-01
- stage: tests
- title: Add migration contract regression tests
- goal: Add focused package/Jackson/Spring migration regression coverage without mixing new tests into mechanical rename edits.
- depends_on: [impl-08]
- touches: [`core/src/test/java/io/github/dp3510/core/PublicCoordinatesTest.java`, `core/src/test/java/io/github/dp3510/core/setters/SslSetterBoot4ContractTest.java`, local step evidence]
- inputs: [`sections/verification-publication-steps.md` — `### 3.9 Test additions required for package/Jackson/Spring migration`]
- outputs: [two new migration-focused test classes]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml -Dtest=PublicCoordinatesTest,SslSetterBoot4ContractTest,SslSetterTest,NetworkSecretsLoaderTest,ExceptionDiagnosticsTest test` ends in `BUILD SUCCESS`.
  - `mvn -B -ntp -f core/pom.xml clean verify` ends in `BUILD SUCCESS`.
  - New tests prove the new package root, Jackson 3 public type generation, Boot 4 factory package, and port/SSL/mTLS application behavior without weakening existing compatibility coverage.
- size: one test-contract concern

### Step docs-01 — Add repository-local style and contributor guidance

- id: docs-01
- stage: docs
- title: Add repository-local style and contributor guidance
- goal: Make core contribution rules discoverable publicly without depending on private user-level style files.
- depends_on: [impl-01, tests-01]
- touches: [`STYLE_GUIDE.md`, `CONTRIBUTING.md`, local step evidence]
- inputs: [`sections/docs-hygiene-style.md` — `### 3.2 Public contributor style-guide content outline`]
- outputs: [new tailored `STYLE_GUIDE.md`, expanded contributor guidance]
- acceptance:
  - Style guide includes `ProcessingResult` conventions, validation, formatting, import sections, class hierarchy, exact `// WRITE`/`// IMPL` semantics, naming, restricted idioms, tests, and canonical command `mvn -B -ntp -f core/pom.xml clean verify`.
  - Safe scans show no `/home/`, `/srv/docker-fs`, or `/Users/` reference in these files.
  - `git diff --check` passes.
- size: one contributor-documentation concern

### Step docs-02 — Harden security, community templates, LICENSE/NOTICE, and CI

- id: docs-02
- stage: docs
- title: Harden security, community templates, LICENSE/NOTICE, and CI
- goal: Bring security reporting, conduct enforcement, issue/PR templates, license/notice verification, and CI hygiene to public open-source state without inventing contact details or adding release automation.
- depends_on: [docs-01, impl-03]
- touches: [`SECURITY.md`, `CODE_OF_CONDUCT.md`, `.github/ISSUE_TEMPLATE`, `.github/PULL_REQUEST_TEMPLATE.md`, `.github/workflows/ci.yml`, `.github/dependabot.yml`, `LICENSE`, `NOTICE`, local step evidence]
- inputs: [`sections/docs-hygiene-style.md` — `### 3.1 File-by-file hygiene decisions`]
- outputs: [rewritten security/conduct documents, updated issue/PR templates, license/notice verification or focused corrections, least-privilege CI workflow, validated or minimally adjusted Dependabot configuration]
- acceptance:
  - Security reporting uses GitHub private vulnerability reporting as the preferred channel while clearly stating that owner enablement is a pre-public-release prerequisite; no unverified email/contact address is invented.
  - Issue templates request core version, Java version, OS/platform, terminal/file-logging context, and configuration keys without secret values.
  - `LICENSE` is verified as Apache License 2.0 text and its copyright appendix/holder remains correct; `NOTICE` is verified as accurate for the public project display name and holder. If either needs correction, the edit is small, focused, and disclosed.
  - CI keeps `mvn -B -ntp -f core/pom.xml clean verify`, adds `permissions: contents: read` and `git diff --check`. Purpose-branch triggers are added only if the maintainer explicitly approves exposing branches such as `impr`; otherwise the existing public trigger model remains and local verification is documented.
  - No secret-using or release-deploy job is added.
  - `git diff --check` passes.
- size: one community/security/automation hygiene concern

### Step docs-03 — Correct strict-main behavior/default documentation

- id: docs-03
- stage: docs
- title: Correct strict-main behavior/default documentation
- goal: Correct confirmed strict-main behavior, default, boot-order, terminal-message, build-command, and neutral-path mismatches without combining them with file-logging page creation or the package sweep.
- depends_on: [docs-02, impl-08]
- touches: [`docs/1.5.0/architecture`, `docs/1.5.0/components`, `docs/1.5.0/terminal`, `docs/1.5.0/usage`, `docs/1.5.0/getting-started.md`, `docs/1.5.0/integration/README.md`, `docs/1.5.0/known-issues.md`, local step evidence]
- inputs: [`sections/docs-hygiene-style.md` — `### 2.2 Exact stale or contradictory documentation inventory`]
- outputs: [synchronized behavior/default documentation]
- acceptance:
  - Inventory rows assigned to behavior/default synchronization are corrected or explicitly escalated; corrected strict-main `MIXED`, `<run>`/date-index, and partial-rebuild behavior is documented only after fresh strict-main source inspection.
  - Safe file-type-filtered scans excluding env-like paths produce no output for `cd core/core` or `docs/1.4.0/README.md`.
  - Private/host-specific examples are replaced by neutral examples.
  - Documentation inspection confirms each touched link target exists.
- size: one behavior-documentation concern

### Step docs-04 — Write strict-main file-logging documentation

- id: docs-04
- stage: docs
- title: Write strict-main file-logging documentation
- goal: Create the preferred ten missing file-logging argument pages and document exact strict-main rebuild, lifecycle, and unique-collision behavior.
- depends_on: [docs-03]
- touches: [`docs/1.5.0/arguments/file-logging`, `docs/1.5.0/arguments/README.md`, `docs/1.5.0/components/FileLogging.md`, local step evidence]
- inputs: [`sections/docs-hygiene-style.md` — `## 5. Platform-support documentation plan` and strict-main `BuildConfigurationsModulesCommand`/`FileLoggingController` evidence]
- outputs: [ten linked argument pages or explicitly approved equivalent, exact strict-main lifecycle/rebuild documentation]
- acceptance:
  - Docs state that refreshed strict-main `BuildConfigurationsModulesCommand` invokes both builders, installs successful modules immediately, invokes `restartFileLoggingIfNeeded` before reporting aggregate success/failure, and therefore preserves the partial-rebuild file-logging correction; exact details must be checked against fresh strict-main sources before writing.
  - Docs distinguish the in-place update branch, lifecycle restart branch, disabled-file-logging replacement behavior, and failed-replacement state exactly as found in refreshed strict-main sources.
  - Docs document baseline `MIXED` plus `ALL_IN_ONE`/`PER_TYPE`, literal `<run>` active-folder behavior, date-index archive/recovered naming, and `FileLoggingRebuildIntegrationTest` as current strict-main facts.
  - Docs state the corrected strict-main collision/index behavior only after inspecting fresh strict-main `FileLoggingController`, including literal `<run>` active-folder names and date-index archive/recovered names.
  - All index links resolve.
- size: one file-logging documentation concern

### Step docs-05 — Sweep active coordinate/package/Spring documentation

- id: docs-05
- stage: docs
- title: Sweep active coordinate/package/Spring documentation
- goal: Classify and correct the 99-candidate markdown package/coordinate inventory, Spring scan examples, and Docker integration instructions without blind replacement.
- depends_on: [docs-04, impl-04]
- touches: [`README.md`, `docs/1.5.0/README.md`, `docs/1.5.0/getting-started.md`, `docs/1.5.0/integration/README.md`, `docs/1.5.0/integration/docker-java-21.md`, `docs/1.5.0/integration/interfaces.md`, `docs/1.5.0/architecture`, `docs/1.5.0/components`, `docs/1.5.0/terminal`, `docs/1.5.0/usage`, local step evidence]
- inputs: [`sections/docs-hygiene-style.md` — `### 2.3 Package, import, coordinate, and Spring-scan documentation updates`, `sections/migration-architecture.md` — `### 7.3 Documentation/build metadata surface`]
- outputs: [classified active documentation sweep and Docker copy/edit instructions]
- acceptance:
  - Active copy-paste examples use `io.github.dp-3510` and `io.github.dp3510.core.*`; remaining old references are clearly historical/migration context or preserved non-package literals.
  - Spring examples prefer `@Import(SslSetter.class)` and any scan alternative uses exactly `io.github.dp3510.core`.
  - Docker integration documentation explains copying `.example` templates to operator-created real env files or documents the explicitly approved fallback, and no active `/srv/docker-fs` path remains.
  - Corrected old-reference sweeps use negative-prefix logic that does not match correct `io.github.dp3510.core.*` names.
- size: one migration-sweep documentation concern

### Step docs-06 — Write migration, platform, and release framing

- id: docs-06
- stage: docs
- title: Write migration, platform, and release framing
- goal: Make the breaking migration, version tension, platform limits, compatibility expectations, and Maven-Central manual release process explicit and consistent.
- depends_on: [docs-05]
- touches: [`README.md`, `CHANGELOG.md`, `RELEASING.md`, `docs/1.5.0/migration.md`, `docs/1.5.0/platform-support.md`, `docs/1.5.0/README.md`, local step evidence]
- inputs: [`sections/docs-hygiene-style.md` — `### 2.1 Documentation framing`, `### 2.4 Migration and compatibility documentation`, `### 2.6 Release and Maven-Central-readiness documentation`, and `## 5. Platform-support documentation plan`]
- outputs: [rewritten README framing, changelog breaking entries, migration guide, platform-support guide, release runbook]
- acceptance:
  - Docs state that `1.5.0-SNAPSHOT` remains a development snapshot, is breaking for old coordinate/package consumers, and cannot be a Central release version; they do not hide the semantic-versioning tension.
  - Before any unconditional “no external consumers” rationale is written, the orchestrator/user must confirm the old-artifact distribution question and the implementer must inspect non-secret public evidence such as Maven Central/project documentation; otherwise the migration guide uses explicitly conditional wording.
  - Compatibility matrix, downstream checklist, mixed old/new artifact warning, Boot 4/Jackson 3 constraints, and public-typo preservation note are present.
  - Linux is the evidenced CI platform, macOS is explicitly unverified/non-claimed, enhanced terminal Unix behavior and refreshed strict-main file-logging `<run>`/date-index behavior are documented after source inspection.
  - `RELEASING.md` distinguishes unsigned dry-run evidence from future signed/portal validation and contains no real credentials.
- size: one migration/platform/release documentation concern

### Step expl-01 — Create environment and Vault ecosystem examples

- id: expl-01
- stage: expl
- title: Create environment and Vault ecosystem examples
- goal: Provide copyable concrete examples for core's real environment and optional Vault expectations.
- depends_on: [docs-06]
- touches: [`expl/environment`, `expl/vault`, local step evidence]
- inputs: [`sections/docs-hygiene-style.md` — `## 7. EXPL stage plan for a library`]
- outputs: [`basic-bootstrap.env.example`, `plain-http.env.example`, `file-logging.env.example`, `vault-mtls.env.example`, `network-secret.example.json`, `vault-expectations.md`]
- acceptance:
  - Every value is a placeholder or safe documented default; `network-secret.example.json` matches the `/data/data` KV-v2 shape consumed by `VaultServerAdapter`.
  - Safe file-type-filtered scans show no `/home/`, `/srv/docker-fs`, or `/Users/` path in these artifacts.
  - Trust-all fallback is documented as insecure and opt-in only; no real host, token, password, private key, or local path appears.
- size: one EXPL artifact group

### Step expl-02 — Create downstream integration examples and consumer skeleton

- id: expl-02
- stage: expl
- title: Create downstream integration examples and consumer skeleton
- goal: Document exact Maven/import/Spring integration expectations and provide the canonical minimal compilable consumer under `expl/consumer-maven`.
- depends_on: [expl-01]
- touches: [`expl/downstream`, `expl/docker`, `expl/consumer-maven`, local step evidence]
- inputs: [`sections/docs-hygiene-style.md` — `## 7. EXPL stage plan for a library`, `sections/verification-publication-steps.md` — `### 3.10 V-CONSUMER`]
- outputs: [`integration-expectations.md`, `maven-dependency.example.xml`, `spring-import.example.java`, `java-21-template-expectations.md`, `consumer-maven/pom.xml`, `consumer-maven/src/main/java/consumer_example/Main.java`, `consumer-maven/src/test/java/consumer_example/CoreBootstrapConsumerTest.java`]
- acceptance:
  - Examples use `io.github.dp-3510:core:1.5.0-SNAPSHOT` and `io.github.dp3510.core.*`; `@Import(SslSetter.class)` is preferred and any scan alternative uses exactly `io.github.dp3510.core`.
  - `examples/basic-consumer` is not created; `expl/consumer-maven` is the only canonical consumer location.
  - Consumer skeleton contains no secrets, Vault, MongoDB, Spring scan requirement, host-specific path, or terminal startup; its Maven project uses the researched JUnit `6.1.3`/Surefire `3.6.1` test shape.
  - `CoreBootstrapConsumerTest` performs the minimal zero-environment bootstrap through an injected in-memory environment and asserts `ProcessingResult.getSuccess()`.
  - `mvn -B -ntp -f core/pom.xml clean install` ends in `BUILD SUCCESS` and `mvn -B -ntp -f expl/consumer-maven/pom.xml clean verify` ends in `BUILD SUCCESS`.
  - Consumer dependency inspection shows the new core coordinate and no `DP-3510-frameworks:core`.
- size: one downstream-example artifact group

### Step expl-03 — Write EXPL operator guide

- id: expl-03
- stage: expl
- title: Write EXPL operator guide
- goal: Explain every EXPL artifact and explicitly document non-relevant service-artifact categories.
- depends_on: [expl-02]
- touches: [`expl/README.md`, local step evidence]
- inputs: [artifacts produced by expl-01 and expl-02, `sections/docs-hygiene-style.md` — `## 7. EXPL stage plan for a library`]
- outputs: [`expl/README.md`]
- acceptance:
  - Every file under `expl/` is named and explained, with concrete copy/adapt instructions.
  - Remote-config, remote-report, database/collection, and infra-plane-access-policy non-relevance is explicit.
  - Links to arguments, integration, migration, platform, Docker, and release documentation are present.
- size: one EXPL guide concern

### Step tests-02 — Execute final static/build/consumer verification matrix

- id: tests-02
- stage: tests
- title: Execute final static/build/consumer verification matrix
- goal: Run and record all non-release verification after implementation, tests, docs, and EXPL artifacts are complete.
- depends_on: [tests-01, docs-06, expl-03]
- touches: [`core/target/verification`, `expl/consumer-maven/target`, `STATUS.md` evidence log, local step evidence]
- inputs: [`sections/verification-publication-steps.md` — `### 3.2 V-BUILD` through `### 3.10 V-CONSUMER`]
- outputs: [final verification evidence log]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify`, `mvn -B -ntp -f core/pom.xml clean install`, and `mvn -B -ntp -f expl/consumer-maven/pom.xml clean verify` all end in `BUILD SUCCESS`.
  - V-DEPS, V-STATIC-PKG, V-STATIC-DEPS, V-STYLE, V-ENV, V-HYGIENE, and V-CONSUMER inspections pass using the stable verification sections named above.
  - `git diff --check` passes; every failure is fixed by the responsible implementer or escalated.
- size: one final non-release verification gate

### Step tests-03 — Execute unsigned release-shape dry run

- id: tests-03
- stage: tests
- title: Execute unsigned release-shape dry run
- goal: Validate Maven-Central-shaped artifacts and local bundle creation without credentials, keys, upload, or production-POM mutation.
- depends_on: [tests-02]
- touches: [`core/target/release-dry-run-project`, `core/target/release-dry-run-settings.xml`, `STATUS.md` evidence log, local step evidence]
- inputs: [`sections/verification-publication-steps.md` — `### 3.11 V-RELEASE`]
- outputs: [unsigned local Central bundle and inspection evidence]
- acceptance:
  - The exact configured Central plugin is resolved and `META-INF/maven/plugin.xml` is parsed structurally; the `publish` mojo must declare parameters named `skipUpload` and `centralBaseUrl`, producing `CENTRAL_PLUGIN_DESCRIPTOR_PARAMETERS_OK`. Plain substring grep is insufficient, and if structural evidence cannot be produced the deploy probe is forbidden and escalated.
  - The copied POM is parsed structurally before deploy and must contain `skipUpload=true` plus loopback `centralBaseUrl` only in the copied project, producing `COPIED_POM_SAFETY_CONFIG_OK`.
  - Artifact inspection prints `UNSIGNED_RELEASE_SHAPE_OK` and `BUNDLED_POM_METADATA_SHAPE_OK`.
  - Main, sources, and Javadoc JARs exist; the bundle contains expected checksums; no `.asc` files exist in this unsigned dry run; the deploy log contains no upload attempt.
  - The main JAR manifest contains exactly one `Automatic-Module-Name: io.github.dp3510.core` entry.
  - Production `core/pom.xml` has no dry-run version or injected `skipUpload` change, and missing real signatures/publication are explicitly recorded as manual limitations.
- size: one release-verification gate

## 11. Verification plan

Canonical repository-root commands:

```bash
git fetch origin
git rev-parse origin/main
git status --short --branch
java -version
mvn -version
mvn -B -ntp -f core/pom.xml clean verify
```

Local install and consumer verification:

```bash
mvn -B -ntp -f core/pom.xml clean install
mvn -B -ntp -f expl/consumer-maven/pom.xml clean verify
```

Static hygiene must use the safe file-type-filtered scans in `sections/verification-publication-steps.md` — `### 3.8 V-HYGIENE`. Raw recursive greps over `docker`, `docs`, `expl`, or any env-like path are forbidden because they can print secret values. Env-like files are inspected only through the key-aware no-value audit in `### 3.7 V-ENV`.

Dependency and package verification:

```bash
mkdir -p core/target/verification
mvn -B -ntp -f core/pom.xml help:effective-pom -Doutput=/home/main/Projects/Repositories/own/sdks/core/core/target/verification/effective-pom.xml
mvn -B -ntp -f core/pom.xml dependency:tree -DoutputFile=/home/main/Projects/Repositories/own/sdks/core/core/target/verification/dependency-tree.txt
```

Use the stable inspections in `sections/verification-publication-steps.md` — `### 3.3 V-DEPS`, `### 3.4 V-STATIC-PKG`, `### 3.5 V-STATIC-DEPS`, `### 3.6 V-STYLE`, `### 3.7 V-ENV`, `### 3.8 V-HYGIENE`, `### 3.10 V-CONSUMER`, and `### 3.11 V-RELEASE`. These stable section names are the operative references; line-numbered references must not be used as executable instructions.

Verification constraints:

1. Verification evidence is appended to `STATUS.md` by the responsible execution agents/orchestrator; this planning step does not update it.
2. No downstream Maven build is run in this initiative.
3. `grep` commands using `|| true` are inspection sweeps; acceptance is defined by the step, not by exit status alone.
4. GPG signatures, real Central upload/acceptance, namespace ownership, GitHub repository settings, private vulnerability reporting enablement, Windows/macOS behavior, downstream migration success, external-consumer existence, and git-history publication acceptability cannot be autonomously verified and must remain documented limitations (`### 3.12 What cannot be verified autonomously`).

Risks and escalation gates:

1. Wrong baseline evidence or baseline build failure: stop before implementation and escalate; never import out-of-baseline fixes silently.
2. Advanced `origin/main`: repeat delta research before implementation or publication synchronization.
3. Jackson CVE timing: recheck immediately before `impl-07`; default remains Boot-aligned `3.1.8` unless the orchestrator/user approves a documented patch target.
4. Env-template audit: any real-secret suspicion stops readiness work and escalates rotation/history remediation.
5. Package migration incomplete: return to the responsible implementer, especially for `CallerUtil` literals and fully qualified strings.
6. Dependency regression: because `-Werror` is enabled, warnings are build-blocking; do not suppress without explicit approval.
7. Plugin-modernization regression is isolated to `impl-08`; do not move plugin upgrades earlier to mask migration failures.
8. Downstream breakage is expected and not a failure of core; the later Spring scan migration is a downstream hard requirement.
9. Mixed old/new core artifacts in the consumer example fail verification.
10. Snapshot version cannot be represented as a Central release.
11. Central dry-run deploy is forbidden unless structural plugin-descriptor evidence proves `skipUpload` and `centralBaseUrl`; empty settings and loopback endpoint remain mandatory layered controls.
12. If step-scoped independent review evidence cannot be preserved even with approved incremental local commits, stop and escalate rather than weakening review.
13. Rollback is path-scoped and immutable-baseline-scoped only; broad reset/clean and moving `origin/main` rollback sources are forbidden.

## 12. Publication plan

Remote publication is proposed, not pre-authorized. The user already approved execution-time creation/validation of `impr` and incremental local commits; those local actions do not authorize pushing, opening a pull request, merging, tagging, or deploying. At the final publication gate the user must explicitly approve the exact local commits and one push. No action ever targets `main` directly.

Canonical execution default with approved incremental local commits:

1. The user approved incremental local commits during execution. Responsible operators may create logically separated local commits on `impr` as approved work stages complete, using explicit pathspecs and the canonical sequence in `sections/verification-publication-steps.md` — `### 6.3 Executable incremental commit sequence`.
2. Commit creation remains local and stage-scoped; it is not permission to push. Final push remains separately approval-gated, and no pull request is opened by default.
3. Canonical commit order/messages:
   - `Corrected implementation section comments.`
   - `Hardened environment templates and repository hygiene.` — includes `.gitignore`, `docker/java-21` hygiene outputs, and exactly the deletion of `plan/2026-12-08-file-logging-post-usage-corrections.md`.
   - `Renamed core Maven and Java coordinates.`
   - `Migrated Spring Boot integration.`
   - `Migrated JUnit dependency generation.`
   - `Migrated Jackson dependency generation.`
   - `Modernized Maven build plugins.`
   - `Added migration contract tests.`
   - `Added consumer and ecosystem examples.` — `expl/` only; no `examples/` tree.
   - `Synchronized open-source documentation.` — README, CHANGELOG, docs, STYLE_GUIDE, CONTRIBUTING, SECURITY, CODE_OF_CONDUCT, conditional small focused LICENSE and NOTICE corrections only when docs-02 verification proves one is needed, RELEASING, and documentation-only issue/PR template changes. If verification proves no correction is needed, neither LICENSE nor NOTICE is staged.
   - `Hardened continuous integration workflow.`
4. If incremental sequencing fails or work becomes mixed, stop and escalate. Any corrective commit restructuring requires explicit orchestrator/user approval; operators must not silently reconstruct history.
5. User-level persistent style-guide edits are outside the repository and outside every commit.

Plan-file exclusion controls are mandatory. Forbidden staging commands are `git add .`, `git add -A`, and `git commit -a`. Before every commit run:

```bash
git status --short --branch
git ls-files --others --exclude-standard | sort
git diff --name-only
```

For every non-hygiene commit, no `plan/` path may be staged:

```bash
if git diff --cached --name-status -- plan | grep -q .; then
    echo 'ERROR: a plan path is staged outside the hygiene commit'
    exit 1
fi
```

For the hygiene commit only, the staged `plan/` surface must be exactly the approved legacy-file deletion:

```bash
plan_entries="$(git diff --cached --name-status -- plan || true)"
expected_legacy_plan_entry="$(printf 'D\t%s' 'plan/2026-12-08-file-logging-post-usage-corrections.md')"
if [ "$plan_entries" != "$expected_legacy_plan_entry" ]; then
    echo 'ERROR: hygiene commit must stage exactly the approved legacy plan deletion and no other plan path'
    exit 1
fi
```

Before every commit also run:

```bash
if git diff --cached --name-only | grep -E '(^|/)target/'; then
    echo 'ERROR: build output is staged'
    exit 1
fi
if git diff --cached --name-status | grep -E '^A[[:space:]].*\.env$'; then
    echo 'ERROR: a newly added real .env file is staged; only .env.example templates may be added'
    exit 1
fi
git diff --cached --check
```

Because the user confirmed `plan/` artifacts are local-only, no initiative `plan/` artifact may appear in any commit. Exactly one legacy plan path is tracked in the baseline, and the only permitted `plan/` change in any local commit is its exact deletion `plan/2026-12-08-file-logging-post-usage-corrections.md` in the hygiene commit. Step evidence under `plan/oss-readiness-core/step-evidence/` is always excluded.

Pre-push gate, only after explicit final approval:

```bash
git fetch origin
git branch --show-current
git rev-parse origin/main
git merge-base --is-ancestor origin/main HEAD && echo 'PUSH_BASE_ANCESTOR_OK'
git status --short --branch
git log --oneline origin/main..HEAD
git diff --check
```

If `origin/main` advanced, `origin/impr` already exists unexpectedly, reviews are incomplete, the exact no-value git-history/publication privacy decision evidence is missing or does not produce `GIT_HISTORY_PRIVACY_DECISION_EVIDENCE_OK`, or verification evidence is missing, stop. Only after the user explicitly approves the push may the operator run `git push -u origin impr`. No pull request is opened by default. After any approved push, record branch, commit hashes, push output, verification evidence, and the explicit fact that no Maven Central deployment occurred.

## 13. Open questions separated from confirmed decisions

Confirmed decisions, not to be reopened by implementers:

1. Core is first; SDK and infra-plane are later separate initiatives and read-only evidence here.
2. Strict fresh `origin/main` is the base; refreshed baseline `eed7931cc889afc706bab2466c0042e1226e16a6` includes the six former file-logging correction commits.
3. Work type is `impr`; expected branch is `impr` subject to gate confirmation.
4. Maven groupId is `io.github.dp-3510`; Java root is `io.github.dp3510.core.*`; artifactId `core` and version `1.5.0-SNAPSHOT` remain.
5. Package rename only; no public typo corrections or deprecated API removal.
6. Latest stable major dependency/plugin migration is in scope using the controlled targets and authoritative ordering above.
7. `// WRITE` is CRUD-only; core's four non-CRUD uses become `// IMPL`; persistent guidance is updated before code migration. Broader style cleanup is out of scope unless required to compile.
8. Maximum autonomous readiness excludes real publication, credential use, and secret use.
9. Linux is the evidenced platform; macOS support is explicitly unverified/non-claimed and Windows/macOS parity redesign is out of scope.
10. `expl/consumer-maven` is the single canonical compilable consumer location.
11. `Automatic-Module-Name: io.github.dp3510.core` is adopted and required in final artifact inspection.
12. `plan/` artifacts are local-only; the single tracked legacy plan file is removed from the public tree using exact path-specific evidence.
13. Incremental local commits are approved during execution; final push remains separately approval-gated.

Unresolved user/external dependencies:

1. Central namespace ownership: is lowercase `io.github.dp-3510` verified in the Central Portal? Documentation must not claim verification until confirmed.
2. GitHub public location and account type: is `DP-3510` a user or organization, and are `github.com/DP-3510/core`, `github.com/DP-3510/infra-plane-integration-sdk`, and `github.com/DP-3510/infra-plane` the final public locations?
3. Old artifact distribution: were `DP-3510-frameworks` artifacts ever publicly distributed outside local development? This determines whether relocation/migration notices are operationally required and whether the keep-version rationale is safe.
4. Security contact channel: will GitHub private vulnerability reporting be enabled for `DP-3510/core`, or what concrete alternative channel should SECURITY/conduct use?
5. Generated plugin-cache refresh: who refreshes or regenerates cached style-rule copies after the two approved guidance files are edited, and when?
6. Env-template rename policy: confirmed before `impl-03` — use the recommended `.env`/`*.env` -> `.example` conversion, ignore real `.env` files, and update docs to copy templates before use.
7. Plan-tree privacy: confirmed at the planning gate — local-only `plan/` is correct. Public plans would require a separate future sanitization decision and scope expansion.
8. Git-history/publication privacy: the user confirmed the recommended default at the planning gate — keep `plan/` local-only and publish existing git history as-is after current-file sanitization, without scanning or printing historical secret values. This decision must still be recorded before `impl-03` using the exact no-value decision evidence in `sections/verification-publication-steps.md` — `#### Required no-value git-history/publication-privacy decision evidence`; agents must not scan or print historical secret values.
9. CI purpose-branch exposure: should public CI trigger on `impr` or other internal purpose branches, or keep the existing public trigger model while local verification remains authoritative?
10. Future release version/process: what exact non-SNAPSHOT version and maintainer-controlled release timing will be approved later? This plan does not choose it.
11. Jackson security-patch state at execution time: has fixed GA `3.1.10+` or a Boot patch superseded the researched target, and does the orchestrator approve any target adjustment?
12. Maven support contract: keep the enforcer floor `[3.8,)` while testing/recommending Maven `3.10.2`, or raise the documented/enforced floor later?
13. Maintainer preference for `.github/ISSUE_TEMPLATE/config.yml` blank-issue behavior remains open; do not invent it.
14. Whether a later optimization should replace the optional webmvc starter with a narrower Boot Tomcat module or split Spring integration out of core remains outside this initiative.

## Repository access boundary

Target repository with write access for this initiative:

- `/home/main/Projects/Repositories/own/sdks/core`

Authorized read-only evidence roots:

- `/home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk`
- `/home/main/Projects/Repositories/own/apps/infra-plane`

User-approved style-guide write exception, only when scheduled by the approved plan:

- `/home/main/.codex/skills/dp3510-java-style/SKILL.md`
- `/home/main/.devin/rules/dmitrij-java-style.md`

Planning prohibition remains active for this planner: do not implement production code, do not edit downstream repositories, do not edit `STATUS.md`, do not read `.env` contents or secrets during planning, and do not commit/push. Execution-time controlled env auditing may occur only as specified after explicit plan approval.

### Step ver-01 — Apply coordinated beta snapshot artifact versions

- id: ver-01
- stage: implementation
- title: Apply coordinated beta snapshot artifact versions
- goal: Apply user-directed coordinated development version `1.5.0-beta-01-SNAPSHOT` to the core, SDK, and infra-plane artifact identities and synchronized public version references.
- depends_on: [docs-06]
- touches: [`core` Maven/docs version references, `infra-plane-integration-sdk` Maven/docs version references, `infra-plane` Maven version references, local step evidence]
- inputs: [user directive on 2026-12-10: “update core version, core-1.5.0-beta-01-SNAPSHOT.jar same for sdk, and infra-plane” and explicit “All three now” scope answer]
- outputs: [coordinated artifact versions and version-reference synchronization]
- acceptance:
  - core artifact file shape becomes `core-1.5.0-beta-01-SNAPSHOT.jar`;
  - SDK artifact version becomes `1.5.0-beta-01-SNAPSHOT`;
  - infra-plane artifact version becomes `1.5.0-beta-01-SNAPSHOT` despite prior `1.3.0-SNAPSHOT`, because the user explicitly said same for all three;
  - public active docs/examples synchronized where they describe artifact identity;
  - no secrets, push, or publication;
  - builds/tests run where feasible and any downstream dependency migration that remains outside this narrow version amendment is explicitly documented rather than silently hidden.
- size: one coordinated version-metadata concern
