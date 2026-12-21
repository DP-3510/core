# PLAN — pom-latest-stable-refresh

- slug: `pom-latest-stable-refresh`
- created: 2026-12-11
- last-updated: 2026-12-11
- STATUS: DRAFT
- work type: `opt`
- purpose branch: `impr` (both repos)

## 1. Goal and outcome

Update every Maven dependency/plugin version in `core/core/pom.xml` and `infra-plane-integration-sdk/infra-plane-integration-sdk/pom.xml` to the latest stable published versions, allow required major/minor upgrade fixes, verify both builds, and report every major or pre-release decision in chat.

## 2. Confirmed scope and non-goals

Confirmed:

- Both repositories: core and infra-plane-integration-sdk.
- All pom entries: Spring Boot BOM property, direct dependencies, and explicit Maven plugin versions.
- Newest published versions may include milestones/RCs when they are the latest on the line, but the default proposal below uses latest GA for stability; pre-release candidates are reported for explicit approval.
- Major-version upgrades are allowed; required code/build fixes are in scope.
- Every major or pre-release version decision must be reported in chat.

Non-goals:

- No Java version change (`maven.compiler.release` stays `21`).
- No new Maven plugins added where a repo does not already use them.
- No commit/push/PR unless the user explicitly requests publication later.
- No changes to `main`.

## 3. Current-state constraints

- Core pom: `core/core/pom.xml:10` version `1.5.1-beta-01-SNAPSHOT`; `spring-boot.version=4.2.0` at `core/core/pom.xml:49`; plugins already mostly latest GA.
- SDK pom: `infra-plane-integration-sdk/infra-plane-integration-sdk/pom.xml:9` version `1.5.1-beta-01-SNAPSHOT`; `spring-boot.version=4.2.0` at line 48; explicit plugins are older (`enforcer 3.4.1`, `resources 3.3.1`, `compiler 3.11.0`, `jacoco 0.8.12`).
- Both poms import `spring-boot-dependencies` BOM and depend on `tools.jackson.core:jackson-databind` and `org.junit.jupiter:junit-jupiter` without explicit versions.
- Spring Boot `4.2.0` manages Jackson `3.1.8` and JUnit `6.1.3` (evidence: `research/maven-latest-versions.md`).

## 4. Conventions

- Match existing pom style: 4-space XML, properties for BOM version, no comments added unless needed.
- Keep DP-3510 build rules: Java 21, Maven `[3.8,)`, `-Werror` compiler lint.
- Do not rename artifacts or change packaging.
- Preserve unrelated user changes; both repos are currently clean on `impr`.

## 5. Proposed structure

- `core/core/pom.xml`
  - keep `spring-boot.version=4.2.0` (latest GA)
  - add `tools.jackson.core:jackson-bom:3.3.0` import after the Spring Boot BOM so Jackson 3 modules align at latest GA `3.3.0`
  - verify explicit plugins remain latest GA (`enforcer 3.7.0`, `resources 3.5.0`, `compiler 3.16.0`, `surefire 3.6.1`, `jar 3.5.1`, `jacoco 0.8.16`, `central-publishing 0.12.0`, release profile `source 3.4.0`, `javadoc 3.12.0`, `gpg 3.2.8`)
- `infra-plane-integration-sdk/infra-plane-integration-sdk/pom.xml`
  - keep `spring-boot.version=4.2.0`
  - add `tools.jackson.core:jackson-bom:3.3.0` import after the Spring Boot BOM
  - bump explicit plugins to latest GA: `enforcer 3.7.0`, `resources 3.5.0`, `compiler 3.16.0`, `surefire 3.6.1` (unchanged), `jacoco 0.8.16`
- Possible code fixes only if Jackson `3.3.0` or plugin upgrades break compilation/tests.

## 6. Ecosystem integration

- Core is consumed by SDK (`io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT`) and by `expl/consumer-maven`; core must be `mvn install`ed before SDK/expl verification.
- SDK depends on core snapshot; SDK pom changes must keep that coordinate unchanged.
- No infra-plane or other sibling repos are modified.

## 7. Data contracts

Not relevant — no API/data contract changes are planned; only build dependency versions.

## 8. Deployment plan

Not relevant — no deployable image changes; Maven build only.

## 9. Control and operational surface

Not relevant — no commands/endpoints/logs change. Build output may change only if dependency upgrades alter logs.

## 10. Step decomposition

### Step dep-01 — Refresh core pom
- id: dep-01
- stage: implementation
- title: Refresh core pom to latest stable
- goal: Update `core/core/pom.xml` to latest GA dependency/plugin set including Jackson BOM `3.3.0`.
- depends_on: []
- touches: [`core/core/pom.xml`]
- inputs: [`research/maven-latest-versions.md`, `PLAN.md`]
- outputs: [`core/core/pom.xml`]
- acceptance:
  - `spring-boot.version` is `4.2.0`.
  - `jackson-bom` `3.3.0` is imported after `spring-boot-dependencies`.
  - explicit plugin versions match latest GA in research file.
  - `git diff --check` clean for core.
- size: one pom file

### Step dep-02 — Refresh SDK pom
- id: dep-02
- stage: implementation
- title: Refresh SDK pom to latest stable
- goal: Update `infra-plane-integration-sdk/infra-plane-integration-sdk/pom.xml` to latest GA dependency/plugin set including Jackson BOM `3.3.0`.
- depends_on: []
- touches: [`infra-plane-integration-sdk/infra-plane-integration-sdk/pom.xml`]
- inputs: [`research/maven-latest-versions.md`, `PLAN.md`]
- outputs: [`infra-plane-integration-sdk/infra-plane-integration-sdk/pom.xml`]
- acceptance:
  - `spring-boot.version` is `4.2.0`.
  - `jackson-bom` `3.3.0` is imported after `spring-boot-dependencies`.
  - explicit plugin versions match latest GA in research file.
  - `git diff --check` clean for SDK.
- size: one pom file

### Step dep-03 — Verify and fix builds
- id: dep-03
- stage: tests
- title: Verify core, SDK, and consumer builds
- goal: Run exact build commands and fix any breakage caused by dependency/plugin upgrades.
- depends_on: [dep-01, dep-02]
- touches: [`core/**`, `infra-plane-integration-sdk/**`, `expl/consumer-maven/**`]
- inputs: [updated poms, `research/maven-latest-versions.md`]
- outputs: [build evidence; possible minimal code fixes]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean install` passes.
  - `mvn -B -ntp -f infra-plane-integration-sdk/pom.xml clean verify` passes.
  - `mvn -B -ntp -f expl/consumer-maven/pom.xml clean verify` passes.
  - any code fix is minimal and reviewed.
- size: verification plus minimal fixes

### Step dep-04 — Documentation check
- id: dep-04
- stage: docs
- title: Confirm no documentation updates required
- goal: Verify no docs hard-code the old plugin/dependency versions that changed.
- depends_on: [dep-03]
- touches: [`core/docs/**`, `core/README.md`, `core/CHANGELOG.md`, `infra-plane-integration-sdk/docs/**`, `infra-plane-integration-sdk/README.md`, `infra-plane-integration-sdk/CHANGELOG.md`]
- inputs: [git diff of poms]
- outputs: [docs update only if required]
- acceptance:
  - grep shows no stale explicit old versions in user-facing docs, or docs are updated.
- size: one documentation check

## 11. Verification plan

Exact commands:

```bash
cd /home/main/Projects/Repositories/own/sdks/core
mvn -B -ntp -f core/pom.xml clean install
mvn -B -ntp -f expl/consumer-maven/pom.xml clean verify
cd /home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk
mvn -B -ntp -f infra-plane-integration-sdk/pom.xml clean verify
```

Also run `git diff --check` in both repos. Effective versions can be checked with `mvn -f core/pom.xml dependency:list` and `mvn -f infra-plane-integration-sdk/pom.xml dependency:list` if needed.

## 12. Publication plan

- No commit/push/PR is approved yet.
- If the user later requests publication, commit separately in each repo on `impr` as configuration commits (e.g., `Updated core Maven dependencies.` / `Updated SDK Maven dependencies.`), ordered after successful verification.
- Do not touch `main`.

## 13. Open questions

- Confirm GA proposal versus newest non-snapshot including Maven plugin `4.0.0-beta-*` and JUnit `6.2.0-M1`. Default proposal uses latest GA; pre-releases are reported but not applied unless explicitly approved.
