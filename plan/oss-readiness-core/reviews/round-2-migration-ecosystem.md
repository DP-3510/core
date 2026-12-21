# Critic verdict — round 2, migration/ecosystem lens

- initiative: `oss-readiness-core`
- lens: Maven coordinate/package migration, strict-main baseline, dependency migration realism, API/binary/downstream compatibility, package-rename-only scope, downstream evidence-only boundary
- reviewed plan version: `PLAN.md` dated 2026-12-09, `STATUS: DRAFT`, with the revised `sections/migration-architecture.md`, `sections/docs-hygiene-style.md`, and `sections/verification-publication-steps.md`
- verdict: `APPROVED`

## Summary

The round-1 migration/ecosystem blockers are fixed for this lens. I found no remaining approval-blocking concrete defect in the assigned areas. The master plan now uses stable verification-section references, the authoritative ordering is consistently pure package/coordinate rename before separate Spring, JUnit, and Jackson gates and before general plugin modernization, the old-package sweep avoids the `\bcore\.` false-positive trap, broad style cleanup is explicitly excluded, Jackson verification includes structural POM inspection, dependency/plugin targets are consistent across the plan, and downstream repositories remain evidence-only.

## Findings ordered by severity

### Blocking or approval-blocking findings

None.

### Non-blocking residual defect

1. MINOR, non-blocking — two stale `PLAN.md` line citations remain in the documentation section.
   - Affected location: `sections/docs-hygiene-style.md:26-27`.
   - Evidence: `docs-hygiene-style.md:26` cites `PLAN.md:20` for the keep-version decision, but `PLAN.md:20` is now the `## 2. Confirmed scope and explicit non-goals` heading; the substantive decision is currently stated at `PLAN.md:18`, `PLAN.md:25`, and `PLAN.md:742`. `docs-hygiene-style.md:27` cites `PLAN.md:21` for package-rename-only scope, but line 21 is blank; the substantive decision is currently stated at `PLAN.md:26` and `PLAN.md:743`.
   - Why this does not block approval: these are evidence citations, not executable command-block references. The operative master-plan references into section files are stable headings, and the cited facts are fully spelled out in the section text itself.
   - Precise correction: replace both mutable `PLAN.md:<line>` citations with stable references such as `PLAN.md` — `## 1. Goal and one-sentence outcome`, `## 2. Confirmed scope and explicit non-goals`, or `## 13. Open questions separated from confirmed decisions`.

## Round-1 blocker closure evidence

1. Stable references: fixed. `PLAN.md:7` and `PLAN.md:653` make stable section names operative and forbid line-numbered executable instructions. The formerly wrong references now point to existing stable anchors: Jackson CVE timing and static dependency verification at `PLAN.md:387`, migration test additions at `PLAN.md:423`, consumer verification at `PLAN.md:561`, final non-release verification at `PLAN.md:596`, release dry-run verification at `PLAN.md:612`, and the step-evidence mechanism at `PLAN.md:85`. The corresponding targets exist in `sections/verification-publication-steps.md` as `### 3.5`, `### 3.9`, `### 3.10`, `### 3.11`, `### 4.1`, and `### 7.3`.
2. Authoritative ordering: fixed. `PLAN.md:130-143`, `sections/migration-architecture.md:439-452`, and `sections/verification-publication-steps.md:1071-1097` all require baseline/style/env hygiene, then the pure package+coordinate migration, then Spring Boot, then JUnit, then Jackson, then general plugin modernization/JAR metadata. The master steps implement that order as `impl-04` through `impl-08` at `PLAN.md:325-413`, with production-compile intermediate proof preserved at `PLAN.md:336` and `sections/migration-architecture.md:484`.
3. Old-package regex correctness: fixed for the round-1 defect. The executable Java-source sweep uses anchored package/import checks plus the negative-prefix type-reference pattern at `sections/verification-publication-steps.md:380-391`; the documentation sweep uses equivalent logic at `sections/verification-publication-steps.md:630-642`. I verified the pattern does not match correct names such as `io.github.dp3510.core.main.CoreStarter` while still matching root-level old references such as `core.main.CoreStarter` and quoted `core.tools...` literals. The detailed executable pattern is narrowed to known core subpackages, so preserved non-package values such as `core.version` and `core.log` are not false positives.
4. Out-of-scope broad style cleanup: fixed. `PLAN.md:41`, `PLAN.md:303`, `sections/verification-publication-steps.md:489`, `sections/docs-hygiene-style.md:1014`, and `sections/verification-publication-steps.md:1410` consistently limit approval to the persistent WRITE/IMPL rule plus the four non-CRUD comment migrations. Lambda, method-reference, enhanced-for, malformed import-section, wildcard-import, and test import-header remediation are not executable scope unless a specific compile-required correction is separately justified.
5. Structural Jackson checks: fixed. `sections/verification-publication-steps.md:429-461` now parses `core/pom.xml` as XML and requires the old `com.fasterxml.jackson.core` + `jackson-databind` pair to be absent and exactly one `tools.jackson.core` + `jackson-databind` pair to be present. The Java-import grep is correctly labeled as a source sweep rather than a POM-structure check, and dependency-tree verification remains a separate resolved-artifact control. The same acceptance is reflected at `PLAN.md:390-394` and `sections/migration-architecture.md:539-544`.
6. Dependency/plugin targets: consistent. The master target set at `PLAN.md:147-157` matches `sections/migration-architecture.md:212-250` and `sections/verification-publication-steps.md:271-321`: Java 21, Spring Boot BOM `4.2.0`, optional `spring-boot-starter-webmvc`, Boot-managed `tools.jackson.core:jackson-databind` initially `3.1.8` subject to the explicit security recheck, BOM-managed JUnit `6.1.3`, enforcer `3.7.0`, resources `3.5.0`, compiler `3.16.0`, surefire `3.6.1`, JaCoCo `0.8.16`, Central Publishing `0.12.0`, source `3.4.0`, Javadoc `3.12.0`, GPG `3.2.8`, and jar `3.5.1` subject to revalidation. The Jackson patch-override mechanism and prohibition on silent `3.1.9`/`3.3.0` drift are explicit at `sections/migration-architecture.md:227` and `sections/verification-publication-steps.md:1270-1279`.
7. Downstream evidence-only constraints: fixed and preserved. `PLAN.md:36`, `PLAN.md:216-221`, and `PLAN.md:658` prohibit downstream modification/builds and treat unmodified downstream breakage as expected. `sections/migration-architecture.md:338-346` and `sections/verification-publication-steps.md:1310-1314` repeat that boundary. Read-only evidence still supports the Spring-scan warning: `infra-plane/src/main/java/infra_plane/Main.java:20` scans `{"infra_plane", "core"}`, and the checked evidence trees still contain 101 SDK and 164 infra-plane `import core.` statements. Those counts are correctly treated as feature-tree scale evidence rather than strict-main migration inventories.

## Additional verification performed for this round

Read-only git inspection of the target repository confirmed the strict-main baseline facts relevant to this lens: `origin/main` is `40961ac60efb23ea19f0dd2ff2c47c0b827a7d8e`, with 83 production Java files, 21 test Java files, 279 production `import core.` statements, 86 test `import core.` statements, exactly four strict-main `// WRITE` section comments, and no tracked `plan/` tree. No Maven build or downstream build was run, and no downstream or production file was modified.

## Open questions and unverified assumptions

1. The Jackson CVE/fixed-version situation remains an execution-time gate, not a planning defect. It must still be rechecked immediately before `impl-07` as required by `sections/verification-publication-steps.md` — `### 7.3 Jackson CVE timing`.
2. I did not rerun external Maven Central availability checks in this round; target consistency was checked against the frozen research and the round-1 verification record. This is acceptable because the plan already requires implementation-time revalidation for security-relevant drift, especially `maven-jar-plugin` `3.5.1`.
3. Baseline build health remains correctly gated on `impl-00`; this critique did not create build output.

## Re-review requirement

No further migration/ecosystem critique round is required. The two stale evidence citations listed above are a non-blocking hygiene correction and do not invalidate the approved migration/ecosystem structure.
