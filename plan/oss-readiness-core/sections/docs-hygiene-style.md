# Planning section — documentation, open-source hygiene, platform support, style migration, and EXPL

- initiative: `oss-readiness-core`
- planner area: documentation synchronization, public hygiene/privacy, platform-support documentation, `// WRITE` -> `// IMPL` migration, EXPL artifacts, and docs/tests/expl step decomposition
- planning date: 2026-12-09
- status: DRAFT for orchestrator/master-plan integration

This section does not implement anything. It converts the research artifacts and confirmed user decisions into executable planning detail for fresh implementation agents.

## 1. Inputs and controlling decisions

Primary inputs:

- `plan/oss-readiness-core/PLAN.md`
- `plan/oss-readiness-core/STATUS.md`
- `plan/oss-readiness-core/research/core-current-state.md`
- `plan/oss-readiness-core/research/downstream-integration-impact.md`
- `plan/oss-readiness-core/research/external-dependencies.md`
- `plan/oss-readiness-core/research/maven-java-coordinates.md`
- `plan/oss-readiness-core/research/strict-main-baseline-refresh.md`
- `plan/oss-readiness-core/research/style-impl-migration.md`

Confirmed decisions that this section must not reopen:

1. Implementation starts from strict latest `origin/main`; refreshed strict main `eed7931cc889afc706bab2466c0042e1226e16a6` is tree-identical to the former feature tip, so the six former file-logging correction commits are baseline content (`research/strict-main-baseline-refresh.md`).
2. The Maven/project version remains `1.5.0-SNAPSHOT` in this initiative despite breaking package/coordinate and dependency migrations. Documentation must explain the compatibility consequence instead of silently changing the version policy (`PLAN.md` — `## 1. Goal and one-sentence outcome`, item 4; `research/downstream-integration-impact.md:350-357`).
3. Public API cleanup is package rename only. Existing public typos such as `managment` and `setBuildInCommands` stay unchanged in this initiative (`PLAN.md` — `## 2. Confirmed scope and explicit non-goals`, confirmed-scope item 3).
4. Open-source depth is maximum autonomous readiness of the whole core repository, including Maven-Central-ready metadata/build guidance, but no real Central publication, credential use, or secret use.
5. Core is framed as a Java 21 SDK/library for JVM applications. Linux is the evidenced CI platform; platform-sensitive behavior must be documented explicitly rather than silently claiming full Windows/macOS parity.
6. `// WRITE` remains valid only for genuine CRUD write sections. Core's four non-CRUD occurrences become `// IMPL`; downstream true CRUD `// WRITE` sections stay unchanged.
7. Persistent style guidance is updated narrowly and first in `/home/main/.codex/skills/dp3510-java-style/SKILL.md` and `/home/main/.devin/rules/dmitrij-java-style.md`. Generated plugin-cache copies are not edited.

Cross-planner dependencies referenced below:

- `EXT-BASELINE-VALIDATION` — fresh fetch/validation of strict `origin/main`, purpose-branch creation, and baseline build validation as required by `research/strict-main-baseline-refresh.md`.
- `EXT-PACKAGE-COORDINATE-MIGRATION` — the package/coordinate migration owned by another planner: `core.*` -> `io.github.dp3510.core.*` and `DP-3510-frameworks` -> `io.github.dp-3510`.
- `EXT-DEPENDENCY-BUILD-MIGRATION` — external dependency and plugin migration owned by another planner, currently researched as Spring Boot `4.2.0`, Jackson 3, JUnit 6, and updated Maven plugins (`research/external-dependencies.md:291-348`).

The master planner should map those symbolic dependencies to the final initiative-wide step IDs.

## 2. Documentation synchronization plan

### 2.1 Documentation framing under the keep-`1.5.0-SNAPSHOT` decision

All public documentation must adopt one consistent framing:

1. `1.5.0-SNAPSHOT` is the current development artifact.
2. This initiative intentionally keeps that version even though the artifact undergoes breaking coordinate/package and dependency migrations.
3. The breaking change is acceptable only as a pre-first-public-release/product decision. Documentation must not claim semantic-version compatibility for consumers of the old `DP-3510-frameworks:core` + `core.*` line.
4. Maven Central cannot publish a `-SNAPSHOT` release. Therefore this initiative documents release readiness and release-time actions but does not itself change the POM version or publish anything. A real future release requires a separate maintainer decision to set a non-SNAPSHOT version, expected by the current line as `1.5.0` unless the user decides otherwise at that time.
5. The `docs/1.5.0/` tree remains the correct versioned documentation tree because the artifact version remains `1.5.0-SNAPSHOT`.

Recommended README opening replacement direction:

```text
`io.github.dp-3510:core` is a Java 21 library for JVM applications. It provides environment-driven bootstrap, configuration, secrets, HTTP clients, SSL wiring for compatible Spring Boot applications, terminal commands, structured operational output, lifecycle state, and shared modules.

The current development artifact is `1.5.0-SNAPSHOT`. This pre-first-public development line contains breaking coordinate, package, and dependency migrations: consumers must use the new Maven coordinates, imports under `io.github.dp3510.core.*`, compatible Spring Boot/Jackson versions, and must recompile existing consumers.
```

Do not state or imply that `1.5.0-SNAPSHOT` is already available on Maven Central. Until actual publication is approved and performed, installation instructions must continue to distinguish local snapshot installation from future Central consumption.

### 2.2 Exact stale or contradictory documentation inventory

Research identified the following concrete synchronization defects (`research/core-current-state.md:385-418`, `:475-518`). The documentation implementation steps must correct each item against refreshed strict `origin/main`, not against stale pre-refresh research or any unvalidated checkout:

| # | Current evidence | Required correction |
| --- | --- | --- |
| 1 | `README.md` links `docs/1.4.0/README.md`, but no `docs/1.4.0/` tree exists. | Remove the broken historical link or replace it with a truthful note that no separate 1.4.0 document tree is present. Do not reconstruct historical documentation in this initiative. |
| 2 | `README.md` labels `docs/1.5.0/README.md` as “1.4.5 documentation” while the document identifies `1.5.0-SNAPSHOT`. | Label it `1.5.0-SNAPSHOT documentation`. |
| 3 | `docs/1.5.0/integration/README.md` says it explains version `1.4.5` but shows dependency `1.5.0-SNAPSHOT`. | Make the entire page consistently `1.5.0-SNAPSHOT`. |
| 4 | `docs/1.5.0/components/README.md` says five immutable configuration POJOs; `Configurations.md` and implementation have six. | Say six configuration objects and include file-logging configuration in the explanation. |
| 5 | Architecture calls configuration objects immutable, but `MainConfigurations.CORE_AUTO_START` and `IS_APP_ACTIVE` are mutable volatile fields. | Use precise wording: most configuration objects are immutable after construction; named mutable runtime-control fields are exceptions. |
| 6 | `SSL_CONTEXT_NAME` documentation says default `not-set` and required with SSL; implementation default is `TLS` and the value is parsed with that default. | Document default `TLS`; explain it is not required merely because SSL is enabled, although it must be a valid SSL context name when used. |
| 7 | `KEY_STORE_TYPE` and `TRUST_STORE_TYPE` documentation says default `JKS`; implementation defaults both to `PKCS12` when SSL is enabled. | Document `PKCS12`. |
| 8 | Vault docs/index say `VAULT_HOST` default `localhost`; implementation uses `not-set` when Vault is disabled and requires explicit host when `VAULT_USE=true`. | Document no independent host default; `VAULT_HOST` is required when `VAULT_USE=true`. |
| 9 | Custom HTTP client documentation says `mTLS_ENABLED` and both passwords are required; implementation requires SSL plus `TRUST_STORE_PWD`, and requires `KEY_STORE_PWD` only when `mTLS_ENABLED=true` (`core/src/main/java/core/builders/clients/CustomHttpClientBuilder.java:35-45` in strict main). | Correct the requirement matrix and include one-way TLS versus mTLS examples. |
| 10 | Terminal documentation says unknown non-command input prints `Input is empty or does not contain any existing command.`; implementation prints `Input is empty.` or `Input must start with [$] to invoke a terminal command.`. | Document the two actual messages and the `$` command-routing rule. |
| 11 | The arguments index claims every variable has its own file, but ten file-logging variables are table-only. | Either create per-variable files under `docs/1.5.0/arguments/file-logging/` or weaken the claim. Preferred maximum-readiness correction: create the ten files and link them. |
| 12 | Architecture boot phase 1 omits file-logging configuration/startup, while implementation builds it in basic configuration and starts it before `BASIC_STARTED`. | Update boot sequence documentation to include file-logging configuration and startup in the correct order. |
| 13 | `docs/1.5.0/getting-started.md` says `cd core/core`; the correct command from the repository clone root is `cd core`, or from anywhere `mvn -f core/pom.xml ...`. | Correct all nested-directory build instructions. |
| 14 | `docs/1.5.0/components/FileLogging.md` uses the private host path `/srv/docker-fs/conts/nets/infra-net-01/infra-plane/logs`; getting-started uses `/srv/my-application/logs`. | Replace with neutral examples such as `./logs` or `/var/log/example-application`, with a clear permission requirement. |
| 15 | Several docs use private ecosystem application names such as `market-data-collector` or concrete `infra-plane` paths even though core is being prepared as an independently consumable public library. | Prefer neutral names (`example-application`, `my-service`, `your.app`) in core usage docs. Keep infra-plane references only in clearly labeled ecosystem/downstream-expectation documentation. |
| 16 | Version references across README/CHANGELOG/docs still describe the pre-migration compatibility line as current. | Reframe them as historical/pre-migration design notes and write current documentation for the renamed breaking `1.5.0-SNAPSHOT` line. |
| 17 | File-logging rebuild behavior must be revalidated against refreshed strict `origin/main`; the former correction commits are now baseline. Strict main includes `MIXED`, corrected `<run>`/date-index behavior, `FileLoggingRebuildIntegrationTest`, and the partial-rebuild correction. | Document corrected current strict-main behavior after inspecting fresh strict-main sources/tests, using the exact `<run>`/date-index and rebuild semantics present in that baseline. |

### 2.3 Package, import, coordinate, and Spring-scan documentation updates

After `EXT-PACKAGE-COORDINATE-MIGRATION`, every active usage example must use the new coordinates and package root. The strict-main markdown sweep found 8 `DP-3510-frameworks` references, 24 `import core.` examples, and 99 broader package-like candidate occurrences after the count reconciliation in migration-architecture section 7.3; those counts are migration-sweep inputs, not a promise of one-for-one textual replacement because some references belong in historical/migration context or are non-package literals.

Maven dependency example during snapshot development:

```xml
<dependency>
    <groupId>io.github.dp-3510</groupId>
    <artifactId>core</artifactId>
    <version>1.5.0-SNAPSHOT</version>
</dependency>
```

Java import examples:

```java
import io.github.dp3510.core.main.CoreBootstrap;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
```

Spring integration documentation must stop recommending the old scan string `"core"`. Preferred compile-time-safe example:

```java
import io.github.dp3510.core.setters.SslSetter;
import org.springframework.context.annotation.Import;

@Import(SslSetter.class)
@SpringBootApplication
public class Application {
}
```

If component scanning remains documented as an alternative, the example must be exact:

```java
@SpringBootApplication(scanBasePackages = {"your.app", "io.github.dp3510.core"})
```

The docs must explain why the scan string matters: infra-plane currently scans `{"infra_plane", "core"}` (`research/downstream-integration-impact.md:205-225`), and a stale string can compile while silently losing core's SSL/port customizer. This is downstream evidence, not permission to edit infra-plane in this initiative.

All documentation must warn against mixed old/new core artifacts on one classpath. Because both Maven coordinates and Java binary names change, the artifacts can coexist but create independent static `ModuleManager` runtime state (`research/downstream-integration-impact.md:227-236`, `:512-519`).

### 2.4 Migration and compatibility documentation

Create a dedicated `docs/1.5.0/migration.md` and link it from the README and docs index. Required content:

1. Compatibility matrix:

| Line | Maven coordinate | Java package root | Consumer effect |
| --- | --- | --- | --- |
| Pre-migration development line | `DP-3510-frameworks:core` | `core.*` | Legacy source/binary identity; not migrated automatically. |
| Current renamed development line | `io.github.dp-3510:core` | `io.github.dp3510.core.*` | Requires dependency edit, import rewrite, recompilation, and compatible dependency versions. |

2. Explicit breaking-change notes:
   - package rename is source and binary incompatible (`research/maven-java-coordinates.md:131-145`);
   - artifact relocation metadata cannot preserve Java binary compatibility;
   - no relocation POM is planned if the old coordinates were never publicly distributed; this must remain conditional until the publication-status question is resolved;
   - deprecated legacy names and existing public typos are intentionally preserved as-is under the package rename; this initiative does not fix `managment`, `setBuildInCommands`, or remove deprecated compatibility APIs.
3. Dependency compatibility notes after `EXT-DEPENDENCY-BUILD-MIGRATION`:
   - exact Spring Boot line selected by implementation, currently researched target `4.2.0`;
   - exact Jackson 3 line selected by implementation, currently researched initial target Boot-managed `3.1.8` unless security-patch recheck changes it;
   - consumers using `SslSetter`, `ObjectMapper`, `JsonNode`, or `VaultServerAdapter` must align with those versions.
4. Migration checklist for downstream consumers:
   - update Maven coordinate;
   - rewrite imports;
   - update Spring scan/import;
   - remove mixed old/new artifacts;
   - recompile and run integration smoke tests;
   - for the later SDK/infra-plane initiatives, verify HTTP `ProcessingResult` JSON compatibility separately rather than assuming it.
5. A clear note that downstream repositories are not edited in this core initiative.

### 2.5 Build-command documentation

Use one canonical command shape everywhere. From the repository root, prefer the same command CI uses:

```bash
mvn -B -ntp -f core/pom.xml clean verify
```

For local installation:

```bash
mvn -B -ntp -f core/pom.xml clean install
```

The existing `cd core && mvn clean verify` form is correct when already inside the clone root because the Maven project is the child directory `core/`; however public documentation should prefer the `-f core/pom.xml` form to avoid the recurring `core/core` confusion. Contributor and PR-template commands should use the same canonical form.

Do not document `cd core/core` as a command run from the clone root. If a monorepo/workspace layout is described, explain the exact starting directory instead of relying on ambiguous relative paths.

### 2.6 Release and Maven-Central-readiness documentation

Create root-level `RELEASING.md` and link it from `README.md` and `CONTRIBUTING.md`. It must document a manual-first release process; do not add an automated release workflow in this initiative because real credentials, namespace verification, and publication are outside scope and first-release manual review is safer.

Required content:

1. Current initiative status:
   - repository build is prepared for Central readiness;
   - current version remains `1.5.0-SNAPSHOT`;
   - no snapshot is published to Maven Central;
   - no real publication is part of this initiative.
2. Maintainer prerequisites:
   - verify ownership of lowercase namespace `io.github.dp-3510` in the Central Portal before release (`research/maven-java-coordinates.md:62-78`);
   - create and protect a GPG signing key and distribute the public key to a supported key server;
   - create a Central Portal user token;
   - store credentials only in the maintainer's private Maven `settings.xml` or approved secret store, never in the repository.
3. Credential shape documentation without secrets:

```xml
<settings>
    <servers>
        <server>
            <id>central</id>
            <username><!-- Central Portal token username --></username>
            <password><!-- Central Portal token password --></password>
        </server>
    </servers>
</settings>
```

4. Release-time version decision:
   - this initiative does not perform it;
   - Maven Central requires a non-SNAPSHOT version;
   - if the current line is released without a further product decision, the expected release version is `1.5.0`, after which development should move to a new snapshot according to the maintainer's version policy.
5. Local validation before release:

```bash
mvn -B -ntp -f core/pom.xml clean verify
mvn -B -ntp -f core/pom.xml -Prelease -Dgpg.skip=true clean verify
```

The second command intentionally stays before the `deploy` phase and therefore does not upload to Central. It validates normal compilation/tests plus source and Javadoc artifact production without requiring GPG secrets. It does not validate real signatures or a real upload.

Expected artifact checks for the current snapshot shape:

```bash
test -f core/target/core-1.5.0-SNAPSHOT.jar
test -f core/target/core-1.5.0-SNAPSHOT-sources.jar
test -f core/target/core-1.5.0-SNAPSHOT-javadoc.jar
```

6. Real future publication outline, clearly marked as outside this initiative:
   - update the version to a non-SNAPSHOT release version;
   - update CHANGELOG date/version notes;
   - run full verification with real maintainer-controlled GPG and Central credentials;
   - run `mvn -B -ntp -f core/pom.xml -Prelease clean deploy`;
   - because `autoPublish` is not configured, inspect the validated deployment in the Central Portal and publish manually only after review;
   - remember that Central publication is immutable.
7. Artifact-content checklist: main JAR, sources JAR, Javadoc JAR, signatures in a real signed build, checksums generated by the Central plugin, required POM metadata, license/notice inclusion expectations.
8. Rollback guidance: because Central artifacts are immutable, rollback means publishing a corrective later version, not editing the published artifact.

## 3. Open-source hygiene plan

### 3.1 File-by-file hygiene decisions

| File/area | Current state and gap | Planned action |
| --- | --- | --- |
| `README.md` | Substantial but framed around the pre-migration compatibility line; contains old coordinate/import examples and a broken historical-docs link. | Rewrite current framing, requirements, build/install, bootstrap/import examples, documentation links, security/platform notes, migration link, and release-readiness link. |
| `CHANGELOG.md` | Uses Keep a Changelog but has adjacent unreleased `1.5.0` and `1.4.5` sections and pre-migration compatibility claims. | Keep history, but mark `1.4.5` text as the pre-migration compatibility design rather than current behavior. Add a `Breaking`/`Changed` entry to `1.5.0` for coordinate/package/dependency migration after implementation. Do not hide the user's keep-version decision. |
| `LICENSE` | Apache-2.0 text present. | No rewrite expected. Verify it remains exact and that the copyright appendix remains `Copyright 2026 Dmytro Pylypenko`. Do not add per-file license headers; they are not required by Apache-2.0 and would create broad noise. |
| `NOTICE` | Present and minimal. | Keep unless implementation renames the public project display name. Coordinate/name change does not require changing the copyright holder. Verification is assigned explicitly to the community/security documentation step. |
| `CONTRIBUTING.md` | Correct basic build command but only says “preserve the DP-3510 coding style”; external contributors cannot discover the full style. | Expand and link a repository-local style guide. Keep secret-handling, documentation, tests, small-commit, and verification expectations. Correct the build command to canonical `-f core/pom.xml` form. |
| repository-local style guidance | Needed. The authoritative DP-3510 style currently lives in user-level private tooling, so a public contributor cannot autonomously comply (`research/core-current-state.md:449-458`). | Create root-level `STYLE_GUIDE.md`, linked from `CONTRIBUTING.md`. Tailor it to core and public contributors; do not copy private paths, private repo layouts, or unrelated ecosystem details. Include error handling, validation, import sections, class-section hierarchy, `// WRITE`/`// IMPL` semantics, naming, formatting, banned idioms, test conventions, and examples. |
| `SECURITY.md` | Exists but reporting channel is conditional/vague: “when it is enabled” and “through the repository organization”. | Rewrite around one concrete channel. Preferred channel: GitHub private vulnerability reporting for `DP-3510/core`, with a pre-public-release requirement that the owner enable it. State supported-version reality precisely: before the first stable public release, security fixes are applied only to the current `main`/active development line; do not imply multiple supported release lines. Keep instructions not to include secrets and add response-scope expectations. Contact-channel verification remains an open question because repository settings are not locally visible. |
| `CODE_OF_CONDUCT.md` | Short custom text “in the spirit” of Contributor Covenant and no concrete contact. | Replace or expand into a complete public-facing conduct policy. Preferred: Contributor Covenant-style text adapted only where necessary, with enforcement contact routed through the same private security/contact channel decided for `SECURITY.md`. |
| `.github/ISSUE_TEMPLATE/bug_report.yml` | Exists, but version placeholder is `1.4.5` and it lacks explicit platform/terminal/file-logging context. | Update version placeholder to `1.5.0-SNAPSHOT`, add operating system/platform, terminal mode, file-logging enablement, core coordinate/package line, and never-secrets reminders. |
| `.github/ISSUE_TEMPLATE/feature_request.yml` | Exists. | Update compatibility prompt to mention package/coordinate/dependency/platform compatibility. |
| `.github/ISSUE_TEMPLATE/config.yml` | Missing. | Add if the security contact decision is confirmed: disable blank issues only if maintainers want that, and link to documentation/security policy. Do not invent contact details. |
| `.github/PULL_REQUEST_TEMPLATE.md` | Exists with correct old command shape but minimal checks. | Update canonical command, migration/docs/expl checks, platform-sensitive behavior checkbox, secret/local-path checkbox, and compatibility impact prompt. |
| `.github/dependabot.yml` | Maven directory `/core` and GitHub Actions directory `/` are correct for this repository. | No required structural correction. Keep weekly updates. Document in contributor/release guidance that Spring Boot/Jackson/JUnit alignment must be reviewed as one coordinated dependency migration rather than merged blindly. |
| `.github/workflows/ci.yml` | Ubuntu/Java 21 verify exists; no explicit permissions, only main push/PR triggers, no purpose-branch coverage, no static whitespace check, no release-artifact dry run. | Add `permissions: contents: read`; keep Ubuntu-only platform scope consistent with the platform decision; add `git diff --check`. Whether public CI triggers expose internal purpose branches such as `impr` is an explicit maintainer decision: if confirmed, add the approved purpose-branch trigger set; otherwise keep the existing public trigger model and document local verification. Add a release-artifact dry-run step only after release-profile validation is implemented and never with secrets. |
| release workflow | Missing. | Deliberately do not add one in this initiative. `RELEASING.md` manual-first instructions satisfy readiness without risking accidental real publication or secret misuse. |

### 3.2 Public contributor style-guide content outline

`STYLE_GUIDE.md` should be concise but sufficient. Required sections:

1. Scope: applies to production code in this repository; tests may use normal JUnit idioms but keep import-section headers.
2. Error handling: `ProcessingResult<T>`, no cross-boundary exceptions for operational failures, caller checks, log statuses, message punctuation.
3. Validation: `validateInputArgs`, concrete failure logging, caller-level `"Wrong input args."` or equivalent.
4. Formatting: four spaces, LF, same-line opening brace, `catch`/`else` on the next line, one parameter per line in multi-line signatures, no wildcard imports in new code.
5. Import sections: `// java`, `// mvn` or `// spring`, `// core`, `// sdk`, `// own` in order. In this repository, imports of core's own packages belong under `// own`; in downstream consumer examples, imports of the core library belong under `// core`.
6. Class sections: fixed hierarchy `// VARIABLES` -> `// CONSTRUCTORS` -> `// GETTERS & SETTERS` -> `// VALIDATORS` -> functional sections.
7. Exact `// WRITE`/`// IMPL` semantics from section 5 below.
8. Naming conventions and intentional preservation of existing public misspellings.
9. Banned or restricted production idioms: Javadoc, Lombok, records, `var`, streams, lambdas, `Optional` unless required by a fixed framework signature, enhanced-for where indexed access is the established pattern, checked `throws` in operational module boundaries.
10. Test expectations and the canonical verify command.
11. A short example class skeleton. The example must compile conceptually after the package rename and must not use private ecosystem references.

## 4. Public hygiene and privacy plan

### 4.1 Tracked env-template audit and redesign

Strict `origin/main` tracks nine env-like template paths (`research/strict-main-baseline-delta.md:148-156`):

- `docker/java-21/.env`
- `docker/java-21/add-env/add.env`
- `docker/java-21/add-env/infr.env`
- `docker/java-21/core-env/clients.env`
- `docker/java-21/core-env/debugging.env`
- `docker/java-21/core-env/main.env`
- `docker/java-21/core-env/network.env`
- `docker/java-21/core-env/secrets.env`
- `docker/java-21/core-env/vault.env`

Their contents were not read during planning. The implementation plan must treat this as a controlled secret-hygiene task:

1. A designated implementer may inspect only these tracked template files after plan approval, solely to classify placeholder status. The implementer must not copy values into plans, logs, reviews, diffs, commit messages, or chat output.
2. Acceptable template values are empty values, documented non-secret defaults, exact allowlisted placeholders such as `REPLACE_ME`, full-match angle-bracket placeholder shapes, ellipses, or explicit example values that cannot be real credentials. Sensitive-key placeholder detection must use exact values or full-match allowlisted shapes, never substring matching.
3. Secret-like keys including `KEY_STORE_PWD`, `TRUST_STORE_PWD`, `NTW_VAULT_SECRET_TOKEN`, tokens, passwords, private keys, credentials, and key-material fields must never contain real values. The audit must be key-aware and fail closed: for such keys, numeric values, ordinary non-secret defaults, and uncertain values are `REVIEW-REQUIRED`; only empty values or exact/full-match allowlisted placeholder forms may pass autonomously. `_FILE` and other path-like suffixes never override password/token/credential/private-key/secret/key-material classification; the deliberate coordinate exception is a Vault secret path because it names where secret material is stored rather than containing that material. Values equal to or below `/srv/docker-fs`, `/home`, or `/Users` are forbidden host-path classifications regardless of key sensitivity. If a plausible real secret is found, stop public exposure work, sanitize without printing it, and escalate for rotation/owner confirmation.
4. Preferred final shape: convert templates to example files so real deployment files can be ignored safely:
   - `docker/java-21/.env.example`
   - `docker/java-21/add-env/add.env.example`
   - `docker/java-21/add-env/infr.env.example`
   - `docker/java-21/core-env/clients.env.example`
   - `docker/java-21/core-env/debugging.env.example`
   - `docker/java-21/core-env/main.env.example`
   - `docker/java-21/core-env/network.env.example`
   - `docker/java-21/core-env/secrets.env.example`
   - `docker/java-21/core-env/vault.env.example`
5. Keep `docker-compose.yml` referencing the real runtime filenames (`*.env` and `.env`) that an operator creates by copying the examples. Update `docs/1.5.0/integration/docker-java-21.md` with exact copy/edit instructions. Do not commit real runtime files.
6. If the implementer finds that renaming templates would break an established downstream copy workflow, the fallback is to keep tracked real-named templates but add explicit local-override ignore rules and document that edits to tracked templates must remain placeholders. This fallback is less safe and requires orchestrator approval as a deviation.

### 4.2 `.gitignore` protection

Add real-local-environment protection while allowing `.example` files:

```gitignore
# Local environment and secrets
.env
*.env
```

Because `.env.example` and `*.env.example` do not match those exact suffix patterns, no negation patterns should be necessary. Verify with `git check-ignore -v` using non-secret temporary path names during implementation, for example:

```bash
git check-ignore -v --no-index docker/java-21/.env || true
git check-ignore -v --no-index docker/java-21/core-env/secrets.env || true
git check-ignore -v --no-index docker/java-21/.env.example || true
git check-ignore -v --no-index docker/java-21/core-env/secrets.env.example || true
```

Do not create real secret files for this check; checking a path does not require the file to exist.

### 4.3 Docker host-specific paths

`docker/java-21/docker-compose.yml` currently contains active host-specific `/srv/docker-fs/conts/shared-data/configs/shared.env` (`docker-compose.yml:19` in strict main). Planned correction:

1. Remove that active host-specific entry.
2. Document optional shared env-file composition as a commented example using a relative or clearly placeholder path.
3. Keep variable-driven volume paths such as `${APP_ROOT_PATH}` because those are operator-configured, but document them in `.env.example` with neutral example values.
4. Document external `docker_subnet` expectations and make it clear the template is for a consuming application JAR, not for core itself.

### 4.4 Local paths and ecosystem-private references

Tracked strict-main documentation contains the following concrete leaks or host-specific examples:

- `docker/java-21/docker-compose.yml:19` — `/srv/docker-fs/conts/shared-data/configs/shared.env`
- `docs/1.5.0/components/FileLogging.md:10` — `/srv/docker-fs/conts/nets/infra-net-01/infra-plane/logs`
- `docs/1.5.0/getting-started.md:208` — `/srv/my-application/logs`

Replace them with neutral examples. Scan before publication only over explicitly safe public text file types and never recursively over env files, because raw recursive greps can print secret values:

```bash
root_public_docs=".gitignore README.md CHANGELOG.md CONTRIBUTING.md SECURITY.md CODE_OF_CONDUCT.md NOTICE LICENSE RELEASING.md STYLE_GUIDE.md"
grep -nE '/home/|/srv/docker-fs|/Users/' $root_public_docs 2>/dev/null || true
find docs expl docker .github -type f \( -name '*.md' -o -name '*.yml' -o -name '*.yaml' -o -name 'Dockerfile' -o -name '*.xml' -o -name '*.java' -o -name '*.json' \) \
    ! -name '.env' ! -name '.env.*' ! -name '*.env' ! -name '*.env.*' -print0 2>/dev/null |
    xargs -0 grep -nE '/home/|/srv/docker-fs|/Users/' 2>/dev/null || true
```

Every `.env`, `*.env`, `.env.example`, and `*.env.example` path is excluded from these value-printing sweeps. Env-like files are inspected only through the controlled key-only audit in the verification section.

Ecosystem names such as `market-data-collector` and `infra-plane` are not automatically secret, but core documentation should use neutral examples unless a page intentionally documents ecosystem integration. This keeps core independently presentable even before the downstream repositories are public.

### 4.5 Plan-artifact public/private decision

Confirmed decision: pipeline `plan/` artifacts are local-only operational state and must not become public initiative content.

Facts:

- refreshed strict `origin/main` tracks exactly one legacy plan path: `plan/2026-12-08-file-logging-post-usage-corrections.md`;
- the current initiative plan/research artifacts are untracked local-only state and contain many absolute local paths, downstream repository paths, and user-level tooling paths;
- broad `git add .` would risk publishing them accidentally.

Required treatment:

1. Keep the current initiative `plan/` tree local-only, add `plan/` ignore protection in `impl-03`, and enforce explicit path-based staging during publication.
2. Remove the tracked legacy file `plan/2026-12-08-file-logging-post-usage-corrections.md` from the public tree because it is operational/internal material. Use an exact path-specific deletion and evidence entry; do not broadly delete `plan/`, inspect unrelated local plan files, or sweep additional paths.
3. Sanitizing that legacy file instead of removing it is allowed only as an explicit maintainer-approved deviation before `impl-03`; otherwise removal is the default.
4. No `.env` or secret values are involved in this decision evidence.

Git-history/publication privacy remains a separate explicit maintainer evidence gate: the blocked execution evidence records the user's current decision that existing Git history may be published as-is after current-file sanitization. That decision still must be captured in the exact no-value evidence format defined in `sections/verification-publication-steps.md` — `#### Required no-value git-history/publication-privacy decision evidence` before `impl-03`/`DHS-DOCS-01` starts, and it is rechecked before push. Agents must not scan or print historical secret values.

## 5. Platform-support documentation plan

Create `docs/1.5.0/platform-support.md` and link it from the README, docs index, terminal docs, file-logging docs, and known issues.

Required framing:

1. Core is a Java 21 library for JVM applications, not a standalone application server.
2. Linux is the verified CI platform because the repository CI runs `ubuntu-latest` with Temurin Java 21 (`.github/workflows/ci.yml:10-28` in strict main).
3. No full Windows/macOS parity claim is made in this initiative.
4. Enhanced terminal mode is Unix-specific in current implementation:
   - `ConsoleController` runs `sh -c "stty ... < /dev/tty"` (`core/src/main/java/core/terminal/tools/ConsoleController.java:221-245` in strict main);
   - when there is no interactive TTY or raw-mode setup fails, `Terminal.start()` falls back to simple mode using plain input/output rather than failing startup (`Terminal.java:152-184` in strict main);
   - simple mode does not provide protected line editing or erase/redraw isolation around concurrent output.
5. macOS and other Unix-like systems may support the same `stty`/`/dev/tty` mechanism, but they are not CI-verified in this repository; document them as unverified rather than supported.
6. Windows support documentation:
   - basic library use may work when the interactive terminal is not started;
   - enhanced terminal raw mode is not supported by the current `sh`/`stty`/`/dev/tty` implementation;
   - refreshed strict-main file logging uses literal `<run>` active folders plus date/index archive names. Implementers must inspect fresh strict-main `FileLoggingController` before making any Windows filename claim and must document only the corrected current filename behavior.
7. Refreshed strict-main file-logging lifecycle to document exactly after source inspection:
   - active literal `<run>` folder, with collision forms such as `<run>-2` when needed;
   - finished date-index archive names derived from the run date and formatted two-digit run index;
   - interrupted/recovered archive names use the `!` prefix form implemented by refreshed strict-main `FileLoggingController`;
   - baseline modes are `ALL_IN_ONE`, `PER_TYPE`, and `MIXED`;
   - strict-main `FileLoggingController.fetchUniquePath` resolves collisions by appending `-2`, `-3`, and so on to the complete candidate directory name until no path exists;
   - strict-main `BuildConfigurationsModulesCommand` invokes both builders, successful modules install into `ModuleManager` immediately, and `restartFileLoggingIfNeeded` runs before aggregate success/failure is reported. This is the corrected partial-rebuild baseline behavior and is covered by `FileLoggingRebuildIntegrationTest`;
   - document the in-place update branch, lifecycle restart branch, disabled-file-logging replacement behavior, and failed-replacement state exactly as found in fresh strict-main sources;
   - rebuild documentation states the source- and integration-test-verified corrected behavior exactly, including file-logging update before aggregate result reporting.
8. `FileLoggingRebuildIntegrationTest` is a current strict-main baseline test. Documentation may cite corrected expectations only after the implementer inspects the fresh strict-main test and source behavior.
9. Terminology precision note: refreshed strict-main evidence does use a literal `<run>` active directory name. Documentation must use the exact corrected `<run>`/date-index behavior and must not describe it as a feature-only correction.
10. Docker documentation must state that `tty: true` and `stdin_open: true` exist to support the interactive terminal in an attached Linux container, but detached operation uses simple/no-terminal behavior depending on host usage.
11. Do not add Windows/macOS CI in this initiative merely to imply parity. A future platform initiative may either redesign filenames/terminal behavior or add a platform matrix.

## 6. WRITE-to-IMPL migration plan

### 6.1 Exact persistent-guidance edit

Perform this first, before production comment migration. Edit exactly one formatting-rule line in each approved file:

- `/home/main/.codex/skills/dp3510-java-style/SKILL.md`
- `/home/main/.devin/rules/dmitrij-java-style.md`

Current line evidence: `research/style-impl-migration.md:188-203`; both files contain the same target sentence at line 42.

Replace the sentence/line with exactly:

```text
- UPPER CASE section comments inside classes. Class member hierarchy is fixed: `// VARIABLES` -> `// CONSTRUCTORS` -> `// GETTERS & SETTERS` -> `// VALIDATORS` -> the rest of the functions (`// READ`, `// WRITE`, `// DELETE`, `// IMPL`, `// OTHER`, `// TOOLS`). Use `// WRITE` only for genuine CRUD write-operation sections in a read/write/delete structure; use `// IMPL` for general implementation or operational sections, including non-CRUD I/O. Validator functions must be placed immediately after getters/setters and before all other functions. Short lower-case step comments inside methods (`// data load`, `// data parse into models`).
```

Constraints:

1. Do not synchronize unrelated differences between the two files.
2. Do not edit generated plugin-cache copies.
3. Do not rewrite any other rule.
4. After the edit, implementation prompts should still state the approved semantics until the user/tooling owner refreshes plugin-cache state.

Verification command:

```bash
for file in /home/main/.codex/skills/dp3510-java-style/SKILL.md /home/main/.devin/rules/dmitrij-java-style.md; do
    test "$(grep -cF 'Use `// WRITE` only for genuine CRUD write-operation sections' "$file")" -eq 1 || exit 1
done
```

### 6.2 Exact core occurrences

Strict `origin/main` confirms exactly four non-CRUD occurrences (`research/strict-main-baseline-delta.md:126-135`, `research/style-impl-migration.md:56-75`):

| Strict-main location | Semantic reason |
| --- | --- |
| `core/src/main/java/core/tools/Output.java:69` | output/printing methods, not CRUD persistence |
| `core/src/main/java/core/terminal/tools/ConsoleController.java:126` | console/stream writing, not CRUD persistence |
| `core/src/main/java/core/terminal/tools/ConsoleController.java:260` | `OutputStream.write` implementations, not CRUD persistence |
| `core/src/main/java/core/terminal/tools/CommandInputStream.java:122` | queues input bytes, not CRUD persistence |

Replace only those comment lines with `// IMPL`, preserving indentation. If the package migration has already moved the files when this step runs, apply the same logical edit at the corresponding paths under `core/src/main/java/io/github/dp3510/core/...`; do not use that as permission for broader section restructuring.

Do not perform a global replacement of `WRITE`. Downstream evidence shows true CRUD usage must remain:

- five SDK endpoint grouping sections in `EndPointConfigurations.java` (`research/style-impl-migration.md:76-102`);
- 25 infra-plane endpoint/controller/service/repository sections (`research/style-impl-migration.md:103-154`);
- `Permissions_Model.WRITE` is a semantic permission enum value and must never be rewritten.

### 6.3 Migration verification

Run from the core repository root after the edit:

```bash
test "$(git grep -E '^[[:space:]]*//[[:space:]]*WRITE[[:space:]]*$' -- core/src/main/java | wc -l)" -eq 0
test "$(git grep -E '^[[:space:]]*//[[:space:]]*IMPL[[:space:]]*$' -- core/src/main/java | wc -l)" -eq 4
git diff --check
mvn -B -ntp -f core/pom.xml clean verify
```

The `IMPL` count expectation is exact for this migration step. If a later independently approved change adds legitimate `// IMPL` sections, update the verification expectation deliberately rather than weakening it.

## 7. EXPL stage plan for a library

Core is not a service with its own database, remote-config document, remote-report document, or infra-plane access policy. The EXPL stage must say that explicitly instead of inventing service artifacts. It must still provide concrete operator/copyable examples for the ecosystem expectations core does have.

### 7.1 Artifact relevance matrix

| Artifact category | Relevance for core | Planned treatment |
| --- | --- | --- |
| Remote-config example | Not relevant. Core is a library and has no remote-config fetch/ownership contract. Upper layers own such documents. | State explicitly in `expl/README.md`; do not create fake JSON. |
| Remote-report example | Not relevant. `CoreRuntimeStatus` can be embedded by upper layers, but core does not define or publish a remote service report schema. | State explicitly in `expl/README.md`; do not create fake JSON. |
| Databases and collections | Not relevant. Core does not access MongoDB or define collections. | State explicitly in `expl/README.md`. |
| infra-plane access policy | Not relevant. Core does not call infra-plane and requires no token permissions. | State explicitly in `expl/README.md`; downstream integration expectations are documented separately. |
| Environment variables | Relevant. Core is environment-driven. | Create concrete `.env.example` files. |
| Vault expectations | Relevant when `VAULT_USE=true` and SSL network secrets are remote-loaded. | Create Vault KV-v2 shape example and expectations note. |
| Docker/template expectations | Relevant as a consuming-application deployment template, not a core server image. | Create operator note; synchronize with `docker/java-21/`. |
| Downstream scanning/integration expectations | Relevant because consumers must import/scan/register correctly and avoid mixed old/new artifacts. | Create concrete integration examples and a compilable consumer skeleton. |
| Network/ports/TLS/volume paths | Relevant as configuration expectations, not as a core-owned port allocation. | Document in Docker/environment examples. |

### 7.2 Planned `expl/` layout

Create:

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

### 7.3 Required content by artifact

The `.xml` and `.java` artifacts above are intentional additional compile-oriented examples, not substitutes for the required concrete `.env`, `.json`, and `.md` expectation artifacts. They exist because core is a library and the highest-value downstream proof is that the documented coordinate/import shape compiles.

`expl/README.md`:

- explain every file and how to copy/adapt it;
- state the non-relevant artifact categories explicitly;
- state that all values are placeholders and no real secrets may be committed;
- link back to `docs/1.5.0/arguments/README.md`, `docs/1.5.0/integration/README.md`, platform-support documentation, and migration documentation.

`environment/basic-bootstrap.env.example`:

- zero/low-configuration bootstrap example with `CORE_AUTO_START=false`, `IS_APP_ACTIVE=false`, `APP_NAME=example-application`;
- safe debugging defaults;
- file logging disabled.

`environment/plain-http.env.example`:

- `CORE_AUTO_START=true`, `APP_PORT=8080`, `SSL_ENABLED=false`, `VAULT_USE=false`;
- default client enabled, custom/trust-all clients disabled;
- no secrets.

`environment/file-logging.env.example`:

- file logging enabled with neutral `./logs` or another documented writable path;
- `ALL_IN_ONE`, `PER_TYPE`, and `MIXED` alternatives explained in comments;
- platform note derived from the refreshed strict-main `<run>`/date-index implementation, with exact details checked against fresh strict-main sources.

`environment/vault-mtls.env.example`:

- `CORE_AUTO_START=true`, `SSL_ENABLED=true`, `mTLS_ENABLED=true`, `VAULT_USE=true`;
- `VAULT_PROTOCOL=https`, `VAULT_HOST=vault.example.invalid`, `VAULT_PORT=8200`;
- placeholder keystore/truststore paths, types, alias;
- placeholder `NTW_VAULT_SECRET_PATH=secret/data/example-application/network` and `NTW_VAULT_SECRET_TOKEN=REPLACE_ME`;
- comments explaining that `KEY_STORE_PWD` and `TRUST_STORE_PWD` come from Vault in this mode.

`vault/network-secret.example.json` must show the exact KV-v2 response shape the adapter reads at `/data/data`:

```json
{
  "data": {
    "data": {
      "KEY_STORE_PWD": "REPLACE_ME_KEYSTORE_PASSWORD",
      "TRUST_STORE_PWD": "REPLACE_ME_TRUSTSTORE_PASSWORD"
    },
    "metadata": {
      "created_time": "2026-01-01T00:00:00Z",
      "version": 1
    }
  }
}
```

`vault/vault-expectations.md`:

- Vault is optional and used only when `VAULT_USE=true`;
- HTTP/HTTPS protocol support, default port `8200`, explicit host requirement;
- `X-Vault-Token` header expectation;
- secure custom/default clients are tried before the explicitly enabled insecure trust-all fallback;
- Vault coordinate secrets are removed after successful network-secret loading;
- placeholders only; real Vault tokens are never repository content.

`docker/java-21-template-expectations.md`:

- core has no standalone executable image;
- template is for a consuming application JAR;
- copy `.example` env files to real local env files, edit them, and never commit the real files;
- external `docker_subnet`, variable-driven paths, `tty`/`stdin_open`, Java 21 image, and JAR placement expectations.

`downstream/integration-expectations.md`:

- core is a library JAR with no `main` method;
- local snapshot installation order before publication: core first, then downstream SDK/application;
- exact Maven coordinate and imports after rename;
- Spring `@Import(SslSetter.class)` preferred, scan-string alternative documented exactly;
- optional Spring dependency means consumers provide the compatible Spring Boot line;
- Jackson public types (`ObjectMapper`, `JsonNode`) require dependency alignment;
- do not mix old/new core artifacts because static `ModuleManager` state would split;
- terminal ownership/lifecycle expectations;
- downstream SDK and infra-plane migrations are later initiatives and are not performed here.

`downstream/maven-dependency.example.xml`:

```xml
<dependency>
    <groupId>io.github.dp-3510</groupId>
    <artifactId>core</artifactId>
    <version>1.5.0-SNAPSHOT</version>
</dependency>
```

`downstream/spring-import.example.java`:

- a short compilable snippet/shape showing `@Import(SslSetter.class)` with the new package.

`consumer-maven/`:

- minimal Java 21 Maven consumer that depends on the locally installed snapshot and calls `CoreBootstrap.builder().appVersion("example").startTerminal(false).build().start()`;
- includes `src/test/java/consumer_example/CoreBootstrapConsumerTest.java`, which performs the minimal zero-environment bootstrap through an injected in-memory environment and asserts `ProcessingResult.getSuccess()`;
- uses the researched JUnit `6.1.3` and Surefire `3.6.1` test shape so `clean verify` executes the test rather than merely compiling `Main.java`;
- no secrets, no terminal ownership, no file logging, no Spring dependency;
- exists to prove that documentation coordinates/imports compile and run against the built artifact;
- must be simple example code, not a second production module.

## 8. Proposed step decomposition for this planning area

Master-plan reconciliation note: the DHS identifiers and dependency edges below are planner-local input, not the executable schedule. The authoritative integrated schedule is the 21-step table in `PLAN.md`; use this section for content ownership and acceptance detail. Mapping: `DHS-IMPL-01/02` -> `impl-01/02`; `DHS-DOCS-01` -> `impl-03`; `DHS-DOCS-02/03/08` -> `docs-01/02`; `DHS-DOCS-04/04A/04B/05/06/07` -> `docs-03` through `docs-06`; `DHS-EXPL-01/02/03` -> `expl-01/02/03`; `DHS-TEST-01/02/03` -> final verification inputs. Where the local ordering below differs, the master ordering controls.

### Step DHS-IMPL-01 — Update persistent style guidance first

- id: `DHS-IMPL-01`
- stage: implementation
- title: Update persistent style guidance first
- goal: Encode the approved `// WRITE`/`// IMPL` semantics in the canonical skill and active user-level Devin rule before any production comment migration.
- depends_on: []
- touches: [`/home/main/.codex/skills/dp3510-java-style/SKILL.md`, `/home/main/.devin/rules/dmitrij-java-style.md`]
- inputs: [`research/style-impl-migration.md`, section 6.1 of this document]
- outputs: [exactly one edited formatting-rule line in each approved guidance file]
- acceptance:
  - both files contain exactly one occurrence of the approved sentence “Use `// WRITE` only for genuine CRUD write-operation sections”;
  - no generated plugin-cache file is edited;
  - no unrelated guidance text is intentionally synchronized or rewritten;
  - verification command in section 6.1 passes.
- size: one documentation-rule concern in two files

### Step DHS-IMPL-02 — Migrate core non-CRUD WRITE comments

- id: `DHS-IMPL-02`
- stage: implementation
- title: Migrate core non-CRUD WRITE comments before the rename
- goal: Replace exactly the four non-CRUD `// WRITE` section comments in core with `// IMPL` while preserving downstream true CRUD `// WRITE` sections.
- depends_on: [`DHS-IMPL-01`, `EXT-BASELINE-VALIDATION`]
- touches: [`core/src/main/java/core/tools/Output.java`, `core/src/main/java/core/terminal/tools/ConsoleController.java`, `core/src/main/java/core/terminal/tools/CommandInputStream.java`]
- inputs: [`research/style-impl-migration.md`, `research/strict-main-baseline-delta.md`, section 6 of this document]
- outputs: [four comment-only production-source edits]
- acceptance:
  - exact `// WRITE` section-comment count in `core/src/main/java` is zero;
  - exact `// IMPL` section-comment count is four immediately after this step;
  - downstream repositories are not modified;
  - `git diff --check` passes;
  - `mvn -B -ntp -f core/pom.xml clean verify` passes.
- size: one comment-only style concern in three files

### Step DHS-DOCS-01 — Sanitize env templates, gitignore, and Docker public hygiene

- id: `DHS-DOCS-01`
- stage: docs
- title: Sanitize env templates, gitignore, and Docker public hygiene
- goal: Make the Docker/env template tree safe for public exposure without exposing or committing secrets.
- depends_on: [`EXT-BASELINE-VALIDATION`]
- touches: [`.gitignore`, `docker/java-21/`, `plan/2026-12-08-file-logging-post-usage-corrections.md`, `docs/1.5.0/integration/docker-java-21.md`, `docs/1.5.0/components/FileLogging.md`, `docs/1.5.0/getting-started.md`]
- inputs: [section 4 of this document, refreshed strict-main env/plan path inventory, Docker compose template]
- outputs: [placeholder-only `.example` env templates or approved fallback, `.gitignore` env/plan protection, host-path-free Docker/docs examples, exact legacy-plan removal evidence]
- acceptance:
  - before this step starts, the exact no-value git-history/publication-privacy decision evidence and the explicit env-template layout decision are recorded; absence of either stops the step;
  - no secret value is printed or copied into any artifact;
  - active `/srv/docker-fs/...` and `/home/...` examples are removed from tracked public docs/templates;
  - `.env` and `*.env` are ignored while `.env.example` and `*.env.example` remain trackable; `plan/` is ignored because the user confirmed plan artifacts are local-only;
  - exactly `plan/2026-12-08-file-logging-post-usage-corrections.md` is removed from the public tree as operational/internal material; evidence proves the deletion is path-specific, no broad `plan/` deletion occurred, and no other `plan/` path is changed;
  - Docker docs explain copy/edit/run order and external network expectations;
  - the safe file-type-filtered public-path scan in section 4.4 produces no unintended matches; no recursive grep is run over env paths.
- size: one public-hygiene/template concern

### Step DHS-DOCS-02 — Add repository-local contributor style guidance

- id: `DHS-DOCS-02`
- stage: docs
- title: Add repository-local contributor style guidance
- goal: Make core contribution style discoverable without relying on private user-level rules.
- depends_on: [`DHS-IMPL-01`]
- touches: [`STYLE_GUIDE.md`, `CONTRIBUTING.md`]
- inputs: [section 3.2 of this document, updated persistent style wording]
- outputs: [new public tailored `STYLE_GUIDE.md`, expanded `CONTRIBUTING.md` link and rules]
- acceptance:
  - style guide includes the exact `// WRITE`/`// IMPL` semantics;
  - no private local paths or unrelated private ecosystem details are present;
  - canonical verification command is `mvn -B -ntp -f core/pom.xml clean verify`;
  - `git diff --check` passes.
- size: one contributor-documentation concern

### Step DHS-DOCS-03 — Harden community, security, issue, and PR documentation

- id: `DHS-DOCS-03`
- stage: docs
- title: Harden community, security, issue, and PR documentation
- goal: Bring security reporting, conduct enforcement, issue templates, and PR checks to portfolio-quality open-source state.
- depends_on: [`EXT-BASELINE-VALIDATION`]
- touches: [`SECURITY.md`, `CODE_OF_CONDUCT.md`, `.github/ISSUE_TEMPLATE/`, `.github/PULL_REQUEST_TEMPLATE.md`, `LICENSE`, `NOTICE`]
- inputs: [section 3.1 of this document]
- outputs: [rewritten security/conduct documents and updated templates, LICENSE/NOTICE verification evidence plus conditional small focused corrections]
- acceptance:
  - security reporting uses the confirmed concrete channel or the remaining contact decision is explicitly escalated rather than vague;
  - issue templates request core version, Java version, OS/platform, terminal/file-logging context, and configuration keys without secret values;
  - PR template uses canonical verify command and migration/platform/hygiene checkboxes;
  - no invented email/contact address is present;
  - `LICENSE` is verified as Apache License 2.0 text and its copyright appendix/holder remains correct, with only a small focused correction if verification proves one is needed;
  - `NOTICE` is verified as accurate for the public project display name and holder after the coordinate migration, with only a small focused correction if verification proves one is needed;
  - `git diff --check` passes.
- size: one community/security documentation concern

### Step DHS-EXPL-01 — Create environment and Vault ecosystem examples

- id: `DHS-EXPL-01`
- stage: expl
- title: Create environment and Vault ecosystem examples
- goal: Provide copyable concrete examples for core's real environment and Vault expectations.
- depends_on: [`EXT-BASELINE-VALIDATION`]
- touches: [`expl/environment/`, `expl/vault/`]
- inputs: [section 7 of this document, strict-main builder/loader evidence]
- outputs: [`basic-bootstrap.env.example`, `plain-http.env.example`, `file-logging.env.example`, `vault-mtls.env.example`, `network-secret.example.json`, `vault-expectations.md`]
- acceptance:
  - every value is a placeholder or safe documented default;
  - Vault example matches the `/data/data` KV-v2 shape consumed by `VaultServerAdapter`;
  - trust-all fallback is documented as insecure and opt-in only;
  - no real hosts, tokens, passwords, private keys, or local paths appear.
- size: one EXPL artifact group

### Step DHS-EXPL-02 — Create downstream integration examples and consumer skeleton

- id: `DHS-EXPL-02`
- stage: expl
- title: Create downstream integration examples and consumer skeleton
- goal: Document exact downstream Maven/import/Spring-scanning expectations and provide a minimal compilable consumer.
- depends_on: [`EXT-PACKAGE-COORDINATE-MIGRATION`, `EXT-DEPENDENCY-BUILD-MIGRATION`]
- touches: [`expl/downstream/`, `expl/docker/`, `expl/consumer-maven/`]
- inputs: [section 7.3 of this document, `research/downstream-integration-impact.md`, `research/external-dependencies.md`]
- outputs: [`integration-expectations.md`, `maven-dependency.example.xml`, `spring-import.example.java`, `java-21-template-expectations.md`, `consumer-maven/pom.xml`, `consumer-maven/src/main/java/consumer_example/Main.java`, `consumer-maven/src/test/java/consumer_example/CoreBootstrapConsumerTest.java`]
- acceptance:
  - examples use `io.github.dp-3510:core:1.5.0-SNAPSHOT` and `io.github.dp3510.core.*`;
  - `@Import(SslSetter.class)` is preferred and the exact scan-string alternative is documented;
  - mixed old/new core artifact warning is explicit;
  - `java-21-template-expectations.md` explains that core has no standalone executable image, the template is for a consuming application, `.example` files are copied to operator-created real env files, and real env files are never committed;
  - consumer skeleton contains no secrets and does not start the terminal;
  - `CoreBootstrapConsumerTest.java` performs the minimal zero-environment bootstrap through an injected in-memory environment, asserts `ProcessingResult.getSuccess()`, and uses the researched JUnit `6.1.3`/Surefire `3.6.1` shape so `clean verify` executes it;
  - downstream repositories are not modified.
- size: one downstream-example artifact group

### Step DHS-EXPL-03 — Write EXPL operator guide

- id: `DHS-EXPL-03`
- stage: expl
- title: Write EXPL operator guide
- goal: Explain every EXPL artifact and explicitly document non-relevant service-artifact categories.
- depends_on: [`DHS-EXPL-01`, `DHS-EXPL-02`]
- touches: [`expl/README.md`]
- inputs: [artifacts produced by `DHS-EXPL-01` and `DHS-EXPL-02`, artifacts-format contract]
- outputs: [`expl/README.md`]
- acceptance:
  - every file under `expl/` is named and explained;
  - remote-config, remote-report, database/collection, and infra-plane-access-policy non-relevance is explicit;
  - operator copy/adapt instructions are concrete;
  - links to arguments, integration, migration, and platform docs are present.
- size: one EXPL guide concern

### Step DHS-DOCS-04 — Correct strict-main behavior/default documentation

- id: `DHS-DOCS-04`
- stage: docs
- title: Correct strict-main behavior/default documentation
- goal: Correct confirmed behavior, default, boot-order, terminal-message, build-command, and neutral-path mismatches without combining them with file-logging page creation or the package sweep.
- depends_on: [`DHS-DOCS-01`, `EXT-PACKAGE-COORDINATE-MIGRATION`, `EXT-DEPENDENCY-BUILD-MIGRATION`]
- touches: [`docs/1.5.0/architecture/`, `docs/1.5.0/components/`, `docs/1.5.0/terminal/`, `docs/1.5.0/usage/`, `docs/1.5.0/getting-started.md`, `docs/1.5.0/integration/README.md`, `docs/1.5.0/known-issues.md`]
- inputs: [section 2.2 inventory rows 1-10 and 12-15, strict-main source evidence]
- outputs: [synchronized behavior/default documentation]
- acceptance:
  - every assigned inventory row is corrected or explicitly escalated;
  - corrected baseline file-logging behavior is documented as strict-main behavior only after fresh strict-main source inspection;
  - no `cd core/core` instruction remains;
  - private/host-specific examples are replaced with neutral examples;
  - documentation inspection confirms each touched link target exists.
- size: one behavior-documentation concern

### Step DHS-DOCS-04A — Write strict-main file-logging documentation

- id: `DHS-DOCS-04A`
- stage: docs
- title: Write strict-main file-logging documentation
- goal: Create the preferred ten missing file-logging argument pages and document exact strict-main rebuild, lifecycle, and unique-collision behavior.
- depends_on: [`DHS-DOCS-04`]
- touches: [`docs/1.5.0/arguments/file-logging/`, `docs/1.5.0/arguments/README.md`, `docs/1.5.0/components/FileLogging.md`]
- inputs: [section 2.2 row 11/17, section 5 strict-main file-logging matrix, strict-main `BuildConfigurationsModulesCommand` and `FileLoggingController` evidence]
- outputs: [ten linked argument pages or explicitly approved equivalent, exact strict-main lifecycle/rebuild documentation]
- acceptance:
  - refreshed strict-main rebuild ordering, immediate successful-module installation, pre-report `restartFileLoggingIfNeeded` invocation, partial-rebuild correction behavior, in-place-update versus replacement branches, disabled replacement behavior, and failed-replacement state are documented exactly after fresh strict-main source inspection;
  - baseline `MIXED`, literal `<run>` active-folder behavior, date-index archive/recovered naming, and `FileLoggingRebuildIntegrationTest` are documented as current strict-main facts;
  - file-logging lifecycle, collision, archive, and recovered-folder names are stated exactly as corrected strict-main `<run>`/date-index behavior;
  - all index links resolve.
- size: one file-logging documentation concern

### Step DHS-DOCS-04B — Sweep active coordinate/package/Spring documentation

- id: `DHS-DOCS-04B`
- stage: docs
- title: Sweep active coordinate/package/Spring documentation
- goal: Classify and correct the 99-candidate markdown package/coordinate inventory, Spring scan examples, and Docker integration instructions without blind replacement.
- depends_on: [`DHS-DOCS-04A`, `EXT-PACKAGE-COORDINATE-MIGRATION`]
- touches: [`README.md`, `docs/1.5.0/README.md`, `docs/1.5.0/getting-started.md`, `docs/1.5.0/integration/README.md`, `docs/1.5.0/integration/docker-java-21.md`, `docs/1.5.0/integration/interfaces.md`, `docs/1.5.0/architecture/`, `docs/1.5.0/components/`, `docs/1.5.0/terminal/`, `docs/1.5.0/usage/`]
- inputs: [section 2.3 of this document, migration-architecture section 7.3 inventory]
- outputs: [classified active documentation sweep and Docker copy/edit instructions]
- acceptance:
  - active copy-paste examples use `io.github.dp-3510` and `io.github.dp3510.core.*`;
  - remaining old references are clearly historical/migration context or preserved non-package literals;
  - Spring examples prefer `@Import(SslSetter.class)` and any scan alternative uses exactly `io.github.dp3510.core`;
  - Docker integration documentation explains copying `.example` templates to operator-created real env files or documents the explicitly approved fallback;
  - corrected old-reference sweeps use negative-prefix logic that does not match correct `io.github.dp3510.core.*` names.
- size: one migration-sweep documentation concern

### Step DHS-DOCS-05 — Write migration framing in README, CHANGELOG, and migration guide

- id: `DHS-DOCS-05`
- stage: docs
- title: Write migration framing in README, CHANGELOG, and migration guide
- goal: Make the breaking coordinate/package/dependency migration understandable and consistent with the user's keep-version decision.
- depends_on: [`DHS-DOCS-04B`, `EXT-PACKAGE-COORDINATE-MIGRATION`, `EXT-DEPENDENCY-BUILD-MIGRATION`]
- touches: [`README.md`, `CHANGELOG.md`, `docs/1.5.0/migration.md`, `docs/1.5.0/README.md`]
- inputs: [sections 2.1, 2.3, and 2.4 of this document]
- outputs: [rewritten README framing, changelog breaking entries, new migration guide]
- acceptance:
  - current docs never claim old `core.*`/old-coordinate compatibility for the migrated artifact;
  - `1.5.0-SNAPSHOT` remains the documented development version;
  - compatibility matrix and downstream checklist are present;
  - existing public typo preservation is documented accurately;
  - intentional old-coordinate references are confined to historical or migration context.
- size: one migration-documentation concern

### Step DHS-DOCS-06 — Document platform support explicitly

- id: `DHS-DOCS-06`
- stage: docs
- title: Document platform support explicitly
- goal: State Linux verification, Unix-specific terminal behavior, simple-mode fallback, and strict-main file-logging filename limits without claiming unverified platform parity.
- depends_on: [`DHS-DOCS-04A`, `DHS-DOCS-05`]
- touches: [`docs/1.5.0/platform-support.md`, `docs/1.5.0/README.md`, `docs/1.5.0/terminal/README.md`, `docs/1.5.0/components/ConsoleController.md`, `docs/1.5.0/components/FileLogging.md`, `docs/1.5.0/known-issues.md`, `README.md`]
- inputs: [section 5 of this document, strict-main `ConsoleController`/`FileLoggingController` evidence]
- outputs: [new platform-support document and cross-links]
- acceptance:
  - Linux is identified as the evidenced CI platform;
  - Windows/macOS parity is not claimed;
  - `stty`, `sh`, `/dev/tty`, and simple-mode fallback are documented;
  - docs document literal `<run>`, date-index archive/recovered names, and `MIXED` as refreshed strict-main behavior after source inspection;
  - file-logging filename documentation matches fresh strict-main sources exactly.
- size: one platform-documentation concern

### Step DHS-DOCS-07 — Write release and publication runbook

- id: `DHS-DOCS-07`
- stage: docs
- title: Write release and publication runbook
- goal: Provide Maven-Central-ready maintainer instructions without performing publication or using secrets.
- depends_on: [`EXT-PACKAGE-COORDINATE-MIGRATION`, `EXT-DEPENDENCY-BUILD-MIGRATION`, `DHS-DOCS-02`, `DHS-DOCS-05`, `DHS-DOCS-06`]
- touches: [`RELEASING.md`, `README.md`, `CONTRIBUTING.md`]
- inputs: [section 2.6 of this document, `research/maven-java-coordinates.md`]
- outputs: [new `RELEASING.md` and links]
- acceptance:
  - runbook distinguishes initiative-time snapshot readiness from future non-SNAPSHOT release action;
  - namespace, GPG, Central token, manual portal review, immutability, and no-secret rules are explicit;
  - dry-run and real future publication commands match section 2.6;
  - no real credential or secret value is present.
- size: one release-documentation concern

### Step DHS-DOCS-08 — Harden CI and dependabot configuration

- id: `DHS-DOCS-08`
- stage: docs
- title: Harden CI and dependabot configuration
- goal: Align repository automation with least-privilege OSS practice and the initiative purpose-branch model while preserving Linux-only platform scope.
- depends_on: [`DHS-DOCS-07`, `DHS-EXPL-02`]
- touches: [`.github/workflows/ci.yml`, `.github/dependabot.yml`, `CONTRIBUTING.md`]
- inputs: [section 3.1 of this document, existing CI evidence]
- outputs: [hardened CI workflow, validated or minimally adjusted dependabot config, contributor note about coordinated dependency updates]
- acceptance:
  - workflow has `permissions: contents: read`;
  - Ubuntu/Java 21 verification remains the evidenced platform;
  - if the maintainer explicitly approves purpose-branch exposure, push triggers cover exactly the approved purpose-branch model; otherwise the existing public trigger model remains and local verification is documented. The step must not silently decide this question;
  - `git diff --check` is executed or deliberately documented as local-only with rationale;
  - if the consumer example is included in CI, it runs only after core install in the same job/workflow;
  - no release deployment or secret-using job is added.
- size: one CI/automation hygiene concern

### Step DHS-TEST-01 — Run static documentation and migration sweep

- id: `DHS-TEST-01`
- stage: tests
- title: Run static documentation and migration sweep
- goal: Prove that active documentation/examples no longer contain stale coordinates, imports, broken links, private paths, or incorrect section comments.
- depends_on: [`DHS-DOCS-03`, `DHS-DOCS-04`, `DHS-DOCS-04A`, `DHS-DOCS-04B`, `DHS-DOCS-05`, `DHS-DOCS-06`, `DHS-DOCS-07`, `DHS-DOCS-08`, `DHS-EXPL-03`]
- touches: [verification evidence only; no production/docs edit except fixing failures]
- inputs: [all docs/expl outputs]
- outputs: [recorded verification evidence]
- acceptance:
  - `git diff --check` passes;
  - the safe file-type-filtered scan produces no `cd core/core` matches;
  - the safe file-type-filtered public-path scan in section 4.4 produces no unintended matches and env paths are never recursively greped;
  - the safe file-type-filtered scan produces no `docs/1.4.0/README.md` matches;
  - old coordinate/package references occur only in approved historical/migration contexts;
  - exact WRITE/IMPL verification in section 6.3 still passes.
- size: one static-verification concern

### Step DHS-TEST-02 — Build core and compilable consumer example

- id: `DHS-TEST-02`
- stage: tests
- title: Build core and compilable consumer example
- goal: Prove that the documented Maven coordinate and package imports work in a real downstream-style compile.
- depends_on: [`DHS-EXPL-02`, `EXT-PACKAGE-COORDINATE-MIGRATION`, `EXT-DEPENDENCY-BUILD-MIGRATION`]
- touches: [verification evidence only; no production/docs edit except fixing failures]
- inputs: [`expl/consumer-maven/`, migrated core artifact]
- outputs: [local core installation and consumer-example build evidence]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` passes;
  - `mvn -B -ntp -f core/pom.xml clean install` passes;
  - `mvn -B -ntp -f expl/consumer-maven/pom.xml clean verify` passes;
  - evidence is recorded in `STATUS.md` by the responsible implementer/orchestrator.
- size: one consumer-integration verification concern

### Step DHS-TEST-03 — Validate release-artifact dry run

- id: `DHS-TEST-03`
- stage: tests
- title: Validate release-artifact dry run
- goal: Prove that the Maven-Central-ready release profile can produce normal, source, and Javadoc artifacts without uploading or using secrets.
- depends_on: [`DHS-DOCS-07`, `DHS-TEST-02`]
- touches: [verification evidence only; no production/docs edit except fixing failures]
- inputs: [`RELEASING.md`, migrated POM/release profile]
- outputs: [release dry-run evidence]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml -Prelease -Dgpg.skip=true clean verify` passes;
  - `core/target/core-1.5.0-SNAPSHOT.jar` exists;
  - `core/target/core-1.5.0-SNAPSHOT-sources.jar` exists;
  - `core/target/core-1.5.0-SNAPSHOT-javadoc.jar` exists;
  - no Central upload is attempted and no credential/secret is used;
  - any missing artifact is fixed before documentation is accepted.
- size: one release-build verification concern

## 9. Consolidated exact verification commands

Baseline and normal verification, from repository root:

```bash
git fetch origin
git rev-parse origin/main
git status --short --branch
java -version
mvn -version
mvn -B -ntp -f core/pom.xml clean verify
```

Local installation and consumer example:

```bash
mvn -B -ntp -f core/pom.xml clean install
mvn -B -ntp -f expl/consumer-maven/pom.xml clean verify
```

Release dry run without secrets/upload:

```bash
mvn -B -ntp -f core/pom.xml -Prelease -Dgpg.skip=true clean verify
test -f core/target/core-1.5.0-SNAPSHOT.jar
test -f core/target/core-1.5.0-SNAPSHOT-sources.jar
test -f core/target/core-1.5.0-SNAPSHOT-javadoc.jar
```

Static hygiene sweeps:

```bash
git diff --check
root_public_docs=".gitignore README.md CHANGELOG.md CONTRIBUTING.md SECURITY.md CODE_OF_CONDUCT.md NOTICE LICENSE RELEASING.md STYLE_GUIDE.md"
safe_public_files() {
    printf '%s\n' $root_public_docs
    find docs expl docker .github -type f \( -name '*.md' -o -name '*.yml' -o -name '*.yaml' -o -name 'Dockerfile' -o -name '*.xml' -o -name '*.java' -o -name '*.json' \) \
        ! -name '.env' ! -name '.env.*' ! -name '*.env' ! -name '*.env.*' -print 2>/dev/null
}
safe_public_files | xargs grep -nF 'cd core/core' 2>/dev/null || true
safe_public_files | xargs grep -nF 'docs/1.4.0/README.md' 2>/dev/null || true
safe_public_files | xargs grep -nE '/home/|/srv/docker-fs|/Users/' 2>/dev/null || true
git grep -n -E '^[[:space:]]*//[[:space:]]*WRITE[[:space:]]*$' -- core/src/main/java || true
git grep -n -E '^[[:space:]]*//[[:space:]]*IMPL[[:space:]]*$' -- core/src/main/java || true
```

The grep commands are inspection sweeps; expected results are defined in the relevant steps because some commands intentionally use `|| true` to avoid failing before inspection.

## 10. Open questions and assumptions

Open questions that must remain visible rather than being silently guessed:

1. Is `io.github.dp-3510` verified in the Central Portal, and were old `DP-3510-frameworks` artifacts ever publicly distributed? This affects relocation guidance, not the package mapping itself.
2. Pipeline `plan/` artifacts are confirmed local-only. The tracked legacy plan file is removed from the public tree, and that exact deletion is the only permitted `plan/` publication change.
3. What exact private vulnerability/contact channel will the owner enable or provide for `SECURITY.md` and conduct enforcement? GitHub private vulnerability reporting is the preferred channel, but repository settings are not locally verifiable.
4. Who refreshes or regenerates plugin-cache style-rule copies after the two approved persistent guidance files are edited?
5. Should tracked env templates be renamed to `.example` files as recommended, or is there an established downstream copy workflow that requires the fallback real-named-template approach?
6. Exact release-time non-SNAPSHOT version remains a future maintainer decision. This plan uses `1.5.0` only as the natural release counterpart of the user-approved current `1.5.0-SNAPSHOT` line.
7. Whether macOS terminal behavior works in practice is unverified; documentation must say so rather than infer support.
8. Whether the owner wants blank GitHub issues disabled through `.github/ISSUE_TEMPLATE/config.yml` is a maintainer-preference question.
9. Should public CI trigger on internal purpose branches such as `impr`, or should it keep the existing public trigger model while local verification remains authoritative? This must be a maintainer decision before workflow editing.
10. May existing Git history be published as-is after current-file sanitization, or does the maintainer require a fresh public repository/history-sanitization strategy? Agents must not scan or print historical secret values; this is a human publication-privacy gate.
11. Broad lambda/enhanced-for/import-header remediation is out of scope for this initiative unless required to compile. The approved style migration is only the persistent WRITE/IMPL rule plus the four non-CRUD comments; test import-header cleanup, wildcard-import normalization, and the known production lambda/method-reference/enhanced-for cases are not authorized here.
12. Should unrelated stale groupId/Spring-Boot-era build facts in the persistent style guides be corrected later? This plan intentionally does not broaden the approved narrow `// WRITE`/`// IMPL` edit into general guide synchronization.

Assumptions explicitly made for planning:

1. ArtifactId remains `core`.
2. The package mapping is exactly `core.*` -> `io.github.dp3510.core.*`.
3. The old typo surface is preserved, including package segment `managment` and method `setBuildInCommands`.
4. No release workflow is added in this initiative; manual-first documentation is the safer readiness artifact.
5. Windows/macOS CI expansion is out of scope because the approved platform framing is Linux-verified plus explicit platform documentation.
6. Downstream repositories remain read-only evidence sources in this initiative; their migrations are planned but not executed here.

## 11. Planner non-action statement

No production code, tests, build files, documentation, EXPL artifacts, style-guide files, or repository files were implemented or modified by this planning section. This document is a plan only; execution requires the approved implementation stage and independent review.
