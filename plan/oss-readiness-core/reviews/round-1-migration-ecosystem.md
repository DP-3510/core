# Critic verdict — round 1, migration/ecosystem lens

- initiative: `oss-readiness-core`
- lens: Maven coordinate/package migration, strict-main baseline, dependency migration realism, API/binary/downstream compatibility, package-rename-only scope, downstream evidence-only boundary
- reviewed plan version: `PLAN.md` dated 2026-12-09, `STATUS: DRAFT`, with all six research artifacts and the three planning sections as they existed on 2026-12-09
- verdict: `CHANGES`

## Summary

The central technical direction is mostly sound: the Maven/Java coordinate mapping is valid, the strict-main inventory claims I checked are accurate, the selected Spring Boot/Jackson/JUnit/plugin versions exist, the local compile-break inventory is concrete, and the downstream impact analysis correctly identifies binary incompatibility, the Spring scan trap, and the static `ModuleManager` split-brain hazard. The downstream repositories are correctly treated as evidence-only.

The plan is nevertheless not executable as written because critical cross-references point at the wrong verification sections, and the ordering of the package/dependency/plugin migrations contradicts the controlling migration architecture. A stale broader-style-remediation placeholder also leaves the package-rename-only scope boundary ambiguous. These are planning defects, not implementation objections; they must be corrected before approval.

## Findings ordered by severity

### 1. BLOCKING — critical verification references are stale and point to the wrong procedures

Affected plan locations:

- `PLAN.md:378` — `impl-07` says the Jackson CVE/version gate is `sections/verification-publication-steps.md:1276-1286`.
- `PLAN.md:392` — `tests-01` uses `sections/verification-publication-steps.md:549-589` as its input.
- `PLAN.md:493` — `expl-02` uses `sections/verification-publication-steps.md:590-617` for consumer verification input.
- `PLAN.md:527-531` — `tests-02` uses `sections/verification-publication-steps.md:196-617` / `:234-617` as the full non-release verification range.
- `PLAN.md:543-548` — `tests-03` uses `sections/verification-publication-steps.md:618-865`, `:634-724`, and `:728-849` for the release dry run.
- `PLAN.md:591` — verification inspection ranges are given as `:234-392`, env audit `:413-506`, and release dry run `:618-865`.
- `PLAN.md:598` — autonomous-verification limitations cite `sections/verification-publication-steps.md:851-865`.
- `PLAN.md:84-85` — cumulative-review and rollback rules cite `sections/verification-publication-steps.md:1340-1344` and `:1346-1353`.

Evidence:

- `sections/verification-publication-steps.md:1276-1286` is the preferred finer commit sequence, not the Jackson CVE gate. The actual Jackson CVE gate is `sections/verification-publication-steps.md:1348-1357`.
- Migration contract-test design is actually `sections/verification-publication-steps.md:598-637`; `:549-589` is the end of env verification and the start of hygiene verification.
- Consumer verification is actually `sections/verification-publication-steps.md:639-665`; `:590-617` is whitespace hygiene plus the beginning of test-addition design.
- The unsigned release verification is actually `sections/verification-publication-steps.md:667-920`; the copied-project command block is `:684-778`, artifact inspection is `:782-906`, and autonomous limitations are `:922-936`. The master references cut across the preceding consumer section and omit or misidentify important parts of the release procedure.
- The controlled env audit is actually `sections/verification-publication-steps.md:463-555`; `:413-506` starts in Spring/Jackson static verification and does not contain the complete audit.
- The complete non-release verification surface runs through V-CONSUMER at `sections/verification-publication-steps.md:210-665`, not `:196-617` or `:234-617`.
- The cumulative-review gate is actually `sections/verification-publication-steps.md:1412-1416`, and rollback is `:1418-1425`; the master citations currently land in unrelated baseline/Central/Jackson risk text.

Why this blocks approval: the master plan repeatedly instructs fresh implementers to execute command blocks “exactly as written” by line reference. Following the cited Jackson gate reference would not resolve the security gate at all, and following the cited release ranges would execute or inspect the wrong material. This directly affects dependency-upgrade realism and verification correctness.

Required correction: renumber every reference from `PLAN.md` into `sections/verification-publication-steps.md`, preferably by stable section names (`V-ENV`, `V-CONSUMER`, `V-RELEASE`, `section 7.3`) rather than fragile line ranges. At minimum apply these mappings: Jackson CVE gate -> `:1348-1357`; migration tests -> `:598-637`; consumer verification -> `:639-665`; final non-release verification -> `:210-665`; env audit -> `:463-555`; release dry run -> `:667-920`, copied block `:684-778`, artifact inspection `:782-906`; autonomous limitations -> `:922-936`; cumulative review -> `:1412-1416`; rollback -> `:1418-1425`. Re-scan all other line references after the correction rather than fixing only the examples above.

### 2. BLOCKING — plugin/dependency migration ordering and gate decomposition are internally contradictory

Affected plan locations:

- `PLAN.md:316-330` — `impl-04` modernizes all Maven plugins and adds JAR metadata before the package migration.
- `PLAN.md:332-365` — `impl-05` performs the pure package/coordinate migration after `impl-04`, and `impl-06` combines Spring Boot and JUnit migration.
- `sections/migration-architecture.md:244-250` — the architecture explicitly says the general plugin upgrade occurs after the package and external-dependency migrations so new compiler/plugin warnings are isolated.
- `sections/migration-architecture.md:438` — package rename, Maven coordinates, Spring, Jackson, JUnit, and plugin modernization are deliberately separate verification gates; merges are allowed only if intermediate proofs are preserved.
- `sections/migration-architecture.md:592-631` — `MA-06` is a separate JUnit gate and `MA-07` plugin modernization depends on it.
- `sections/verification-publication-steps.md:1004-1017` — the compressed verification input instead agrees with the master's pre-rename plugin ordering, showing that the conflict was never reconciled.

Evidence and reasoning: the master plan chooses pre-rename plugin modernization without saying that it is overriding the migration architecture or why the architecture's isolation rationale no longer applies. The architecture's stated reason is concrete: current compiler/surefire versions are sufficient for the pre-migration baseline and JUnit 6's minimum, so holding plugins fixed reduces confounding variables while the large source and dependency migrations are diagnosed. The compressed verification section takes the opposite position. A fresh implementer cannot determine whether plugin warnings should be absorbed before the rename or isolated after it.

The same unresolved boundary problem applies to dependency gates. `impl-06` combines Boot and JUnit, while the architecture requires separate Spring/JUnit proofs unless a merge preserves them. `impl-05` also merges production rename, test rename, and coordinate metadata into one atomic step without explicitly preserving the architecture's production-only `mvn compile` intermediate proof. The master may be right that these are acceptable mechanical boundaries, but it does not reconcile that decision with the architecture's explicit merge condition.

Required correction: choose one authoritative ordering and update every affected section consistently. The lowest-risk correction consistent with the detailed migration architecture is:

1. Keep the pure coordinate/package migration on the existing dependency and plugin generation.
2. Migrate Spring/JUnit and Jackson in controlled gates.
3. Move general plugin modernization and JAR metadata after those migrations, with warnings-as-errors fallout isolated there.
4. Either split Spring Boot and JUnit back into separate gates or amend `sections/migration-architecture.md:438` and the `MA-*` decomposition with an explicit approved rationale for the combined gate.
5. If `impl-05` remains atomic, add the missing intermediate production-compile proof to its acceptance or amend the architecture to bless the single atomic boundary explicitly.

If the orchestrator instead chooses the master's pre-rename plugin ordering, it must amend `sections/migration-architecture.md:244-250` and `MA-07`, state why earlier plugin isolation is preferable, and keep the same decision in the verification section. The current contradiction cannot remain.

### 3. MAJOR — the package-rename-only boundary is weakened by a stale broader style-remediation placeholder

Affected plan locations:

- `PLAN.md:26` and `PLAN.md:678` — confirmed scope is package rename only; no public typo corrections or deprecated API removal.
- `PLAN.md:41` — test import-header cleanup and broader style modernization are explicit non-goals.
- `PLAN.md:531` — `tests-02` requires V-STYLE to pass.
- `sections/verification-publication-steps.md:461` — V-STYLE still contains `[STYLE-DETAIL-PLACEHOLDER]` and candidate hard checks for the production lambda, method reference, enhanced-for loop, malformed import sections, and wildcard imports.
- `sections/verification-publication-steps.md:972-985` — the superseded compressed step machine still describes an `impl-03` that would correct import sections, remove the lambda/method-reference/enhanced-for cases, and normalize test import headers.

Evidence and reasoning: the master correctly excludes broad style modernization, but the referenced verification evidence still carries an unresolved placeholder that points in the opposite direction. Because `tests-02` invokes V-STYLE, a reviewer could reasonably treat those candidate checks as missing acceptance criteria or ask an implementer to perform precisely the accidental cleanup the user excluded. The fact that the compressed step machine calls itself planner input reduces but does not eliminate the ambiguity because the master plan says the section files are the detailed executable evidence.

Required correction: mark the compressed `impl-03` style-remediation step and the `[STYLE-DETAIL-PLACEHOLDER]` as explicitly superseded/rejected by the master plan, or remove them from executable verification evidence. Narrow V-STYLE acceptance to the approved scope only: zero exact non-CRUD `// WRITE` comments in core, exactly the four approved `// IMPL` migrations immediately after `impl-02`, no downstream edits, and no raw `WRITE` replacement. State that wildcard imports, the production lambda/method reference/enhanced-for cases, malformed import sections, and test import-header cleanup are out of scope for this initiative unless separately approved.

### 4. MINOR — the static Jackson check does not directly detect the old dependency block in `core/pom.xml`

Affected plan locations:

- `PLAN.md:379`
- `sections/verification-publication-steps.md:417-430`

Evidence: the current old POM dependency uses `<groupId>com.fasterxml.jackson.core</groupId>` with `<artifactId>jackson-databind</artifactId>` (`core/pom.xml:72-75` in `origin/main`). The prescribed static grep searches only for the string `com.fasterxml.jackson.databind`; that string appears in Java imports but not in the old Maven dependency block. The dependency-tree check at `PLAN.md:380` should still catch a leftover resolved old databind artifact, so this is not a blocking verification hole, but the static check as written does not do what its label implies for `core/pom.xml`.

Required correction: keep the dependency-tree check and add an exact POM-structure inspection for the old `com.fasterxml.jackson.core` + `jackson-databind` dependency pair, or adjust the wording so the grep is understood as a Java-import sweep only. Do not use a blanket ban on all `com.fasterxml.jackson.core` text without classifying the Jackson-annotations compatibility exception.

## Claims verified as sound for this lens

1. Maven coordinate/package direction: `io.github.dp-3510` is the correct lowercase GitHub-mapped Maven groupId direction; `io.github.dp3510.core.*` is valid Java even though it is a deliberate lossy normalization of `dp-3510`. Keeping artifactId `core` and version `1.5.0-SNAPSHOT` is consistently represented as a user-approved development-line decision, not hidden as semantic-versioning correctness.
2. Strict-main baseline: read-only git inspection confirmed `origin/main` `40961ac60efb23ea19f0dd2ff2c47c0b827a7d8e`, merge boundary `2c246531d02e51877102f66188b6bfe70d4d575d`, 83 production Java files, 21 test Java files, 83/21 package declarations, 279/86 `import core.*` statements, 97 `@Test` annotations, exactly four `// WRITE` occurrences, no tracked `plan/` tree, and nine tracked env-template paths. `MODE_MIXED` and `FileLoggingRebuildIntegrationTest` are absent from strict `origin/main`, confirming the feature-only exclusion.
3. Mechanical rename surface: strict-main Java sources contain no static core imports, eight production wildcard core imports, and only the three `CallerUtil` fully qualified string literals outside package declarations/imports. The do-not-rename list correctly protects artifactId `core`, `core.version`, `core-version.properties`, `core.log`, env names, Docker names, GitHub repository names, terminal names, module keys, and public typo names.
4. Dependency targets: read-only Maven Central checks returned HTTP 200 for Spring Boot `4.2.0`, `tools.jackson.core:jackson-databind:3.1.8`, JUnit Jupiter `6.1.3`, and every proposed plugin version including `maven-jar-plugin:3.5.1`. Boot `4.2.0` BOM metadata does manage Jackson BOM `3.1.8` and JUnit Jupiter `6.1.3`, and `spring-boot-starter-webmvc:4.2.0` exists.
5. Compile-break inventory: the Boot 4 jar contains `org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory` and not the old embedded-Tomcat class; `org.springframework.boot.web.server.Ssl` and `WebServerFactoryCustomizer` still exist with the methods used by `SslSetter`. Jackson `3.1.8` contains `tools.jackson.databind.ObjectMapper`/`JsonNode`; `asText()` is a deprecated alias of `asString()`, so replacing it is necessary under `-Xlint:all -Werror`. Strict core Jackson usage is limited to the five production files and two test files identified by the plan.
6. API/binary compatibility: the plan correctly states that renamed packages and changed coordinates are source/binary incompatible, that relocation cannot preserve Java type identity, that Jackson public types are intentional controlled breakage, and that mixed old/new artifacts can create independent static `ModuleManager` runtimes.
7. Downstream evidence: the checked-out SDK and infra-plane evidence matches the research scale (`101` and `164` feature-tree core imports respectively), and infra-plane does contain `@ComponentScan(basePackages = {"infra_plane", "core"})` at `infra-plane/src/main/java/infra_plane/Main.java:20`. The plan appropriately discounts strict-main downstream exactness and requires re-research in later initiatives. No implementation step touches or builds either downstream repository.

## Open questions and unverified assumptions

1. I did not run Maven builds or tests because this critique was restricted to writing exactly one verdict file and builds would create additional files. Baseline build health remains correctly gated on `impl-00`.
2. Central Portal ownership of `io.github.dp-3510`, the final GitHub account/repository shape, external distribution of old artifacts, and security-contact enablement remain external/user verification questions; the plan correctly avoids claiming them as solved.
3. The Jackson fixed-release situation must still be rechecked at execution time. Current public evidence confirms the CVE itself is real, but the exact fixed GA availability and applicability to core's simple `readTree`/`JsonNode` use remain time-sensitive.
4. The downstream strict-main states are not exact migration inventories. The plan already treats them as scale evidence only; this is acceptable because downstream repositories are evidence-only in this initiative.

## Required re-review

Another critique round is required after planner revision because findings 1 and 2 change executable acceptance criteria and step ordering. Once those are corrected, the underlying migration/ecosystem approach appears sound and should not require redesign.
