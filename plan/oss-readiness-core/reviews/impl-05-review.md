# impl-05 independent review

- step id: `impl-05`
- stage: `implementation`
- review round: 1
- review date: 2026-12-10
- verdict: `APPROVED`

## Review basis

Reviewed the approved `PLAN.md` step `impl-05`, `sections/migration-architecture.md` section 5.3 and Step MA-02, `sections/verification-publication-steps.md` sections 3.2, 3.5, and 4.1, `STATUS.md`, and the complete local evidence tree under `plan/oss-readiness-core/step-evidence/impl-05/`.

The implementation was not accepted from the implementer report alone. I independently inspected the live worktree and exact git diff, validated the evidence copies/manifests, reran structural static checks, reran the Maven dependency tree, reran the canonical full Maven verification, and inspected the commit/staging boundary.

## Evidence inspected

Primary implementer evidence inspected:

- `step-evidence/impl-05/paths.txt`, `before/`, `after/`, `before-manifest.txt`, `after-manifest.txt`, `before-absent-paths.txt`, `after-absent-paths.txt`, `before-empty-directories.txt`, and `after-empty-directories.txt`.
- `step-evidence/impl-05/pom.diff`, `ssl-setter.diff`, `ssl-setter-test.diff`, `step.diff`, `focused-diff-status.txt`, `step-diff-status.txt`, `step-diff-stderr.txt`, and `step-diff-summary.txt`.
- `step-evidence/impl-05/dependency-tree.log`, `dependency-tree-evidence.md`, `dependency-tree-exit.txt`, `mvn-clean-verify.log`, `build-output-summary.md`, `mvn-clean-verify-exit.txt`, `static-verification.log`, `static-verification-exit.txt`, `final-validation.log`, and `final-validation-exit.txt`.
- `step-evidence/impl-05/git-hygiene.log`, `git-hygiene-exit.txt`, `git-status.txt`, `untracked-files.txt`, `untracked-classification.txt`, `pre-start-verification.txt`, `commands.log`, `acceptance-mapping.md`, `additional-compile-fixes.md`, `evidence-consistency.txt`, `evidence-consistency-exit.txt`, `evidence-files.txt`, `evidence-files-manifest.txt`, `README.md`, and `redaction-notes.md`.

## Independent verification performed and results

1. Live implementation scope: `git diff --name-status` shows exactly three modified tracked implementation files: `core/pom.xml`, `core/src/main/java/io/github/dp3510/core/setters/SslSetter.java`, and `core/src/test/java/io/github/dp3510/core/setters/SslSetterTest.java`. The complete live git diff contains exactly four one-line substitutions and no other implementation change.
2. Exact diff content: `core/pom.xml` changes only `<spring-boot.version>3.5.11</spring-boot.version>` to `<spring-boot.version>4.2.0</spring-boot.version>` and `<artifactId>spring-boot-starter-web</artifactId>` to `<artifactId>spring-boot-starter-webmvc</artifactId>`. Each SSL file changes only its Tomcat factory import to `org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory`.
3. Structural POM check: live `core/pom.xml:49` is `<spring-boot.version>4.2.0</spring-boot.version>`; `core/pom.xml:55-60` imports `org.springframework.boot:spring-boot-dependencies` as a BOM using `${spring-boot.version}`; `core/pom.xml:66-70` has exactly one `org.springframework.boot:spring-boot-starter-webmvc` dependency with `<optional>true</optional>` and no explicit version. There is no active `spring-boot-starter-web` dependency.
4. Tomcat import check: my grep over `core/src` found zero `org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory` matches and exactly two `org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory` imports: `core/src/main/java/io/github/dp3510/core/setters/SslSetter.java:5` and `core/src/test/java/io/github/dp3510/core/setters/SslSetterTest.java:7`.
5. Deferred migration scope: my XML/source audit found the direct `com.fasterxml.jackson.core:jackson-databind` dependency still present, zero direct `tools.jackson.core:jackson-databind` dependency, eight remaining Jackson 2 source-import references, zero `tools.jackson.databind` source imports, `junit.version` still `5.12.2`, and the JUnit dependency still explicitly `${junit.version}`. The plugin generation remains the pre-existing generation, and no `Automatic-Module-Name` was added. JUnit and Jackson migration work therefore remains correctly deferred to `impl-06` and `impl-07`; transitive Boot-managed Jackson 3/JUnit 6 artifacts are the planned transitional BOM side effect, not implementer scope creep.
6. Dependency tree rerun by reviewer: `mvn -B -ntp -f core/pom.xml dependency:tree` exited 0 with `BUILD SUCCESS`. It showed `org.springframework.boot:spring-boot-starter-webmvc:jar:4.2.0:compile (optional)`, Boot `4.2.0` artifacts including `spring-boot-starter-tomcat`, `spring-boot-tomcat`, `spring-boot-web-server`, `spring-boot`, and `spring-boot-webmvc`, and 14 total `org.springframework.boot:*:jar:4.2.0` artifact lines. The exact old artifact line `org.springframework.boot:spring-boot-starter-web:jar:` occurred zero times. The tree also showed the expected deferred direct `com.fasterxml.jackson.core:jackson-databind:jar:2.21.8:compile` and direct `org.junit.jupiter:junit-jupiter:jar:5.12.2:test` while transitional managed internals appear from the Boot 4 BOM.
7. Canonical verification rerun by reviewer: `mvn -B -ntp -f core/pom.xml clean verify` exited 0, compiled 83 production source files and 22 test source files, completed with `Tests run: 109, Failures: 0, Errors: 0, Skipped: 0`, and ended in `BUILD SUCCESS` at 2026-12-10T04:16:48+01:00. This is independent reviewer evidence, not only reused implementer evidence.
8. Evidence-chain integrity: the three live implementation files byte-match their `after/` evidence copies with SHA-256 `91cb7f8ff532955d9d76c4adfb0540384fd9afb6b398ed1dbccbe4b65f98a834` for `core/pom.xml`, `d60f8d02c707f003d034a1feb6fcf55af1cef241663e99d906d12cfe1c9c8963` for `SslSetter.java`, and `6bd05186e7a0b8e065b5300d739e4f524f45559bac594cd35a5aa8020b963093` for `SslSetterTest.java`. The three `before/` implementation evidence files byte-match their `HEAD` blobs. The evidence manifest contains 48 file entries with zero hash mismatches, zero missing files, and zero extra files.
9. Step-evidence sufficiency: `paths.txt` exactly matches the approved touch domain plus mandatory `STATUS.md`; before/after copies, absent/empty-directory records, focused diffs, recursive `step.diff`, command log, exit markers, untracked-file list, acceptance mapping, redaction notes, and final validation all exist. `step.diff` is exactly 70 lines and contains only the approved POM/Java substitutions plus the expected `STATUS.md` operational update. `git diff --check` currently exits 0.
10. Git/publication boundary: current branch is `impr`, HEAD remains the pre-step package-migration commit `2844a5227b0fe123b02d663549b3f29bcfe9686f`, and the branch is still exactly three approved pre-existing commits ahead of `origin/main`. Staged entry count is zero, nonignored untracked count is zero, `origin/impr` is absent, and the latest branch/HEAD reflog entries are the pre-step `impl-04` commit. Zero `.git/objects` files have mtimes after 2026-12-10 04:02 +0100, covering the implementation window after the pre-step commit, and `.git/index` retains the 03:57:44 pre-step commit timestamp. The pre-review `STATUS.md` row was `implemented`/`not-reviewed`, so there was no implementer self-approval. I found no evidence of a step commit, staging, push, branch mutation, tag, merge, or publication action.
11. Secret/evidence hygiene: the evidence is limited to the approved POM, two Java source files, and pipeline STATUS state. I did not read or copy secret values, env-file contents, foreign mailboxes, controller state, or downstream file contents.

## Findings ordered by severity

Blocking findings: none.

Non-blocking observations:

1. `untracked-classification.txt` labels a section `IGNORED_LOCAL_ARTIFACTS` but includes the three tracked modified implementation files in the pasted status output before the actual ignored `.vscode/`, `core/.m2/`, `core/.vscode/`, `core/target/`, and `plan/` entries. The separate machine-readable counts and git hygiene evidence are correct (`NONIGNORED_UNTRACKED_COUNT=0`, staged count zero, exactly three tracked modifications), so this is only a cosmetic evidence-label imprecision.

## Acceptance conclusion

All `impl-05` acceptance criteria are satisfied:

- exactly the three approved implementation files changed;
- Spring Boot BOM generation is `4.2.0` through the existing imported `spring-boot-dependencies` BOM;
- optional `spring-boot-starter-webmvc` replaced the old web starter, with no active old starter;
- both SSL compile-surface files use the Boot 4 Tomcat factory import, with exactly two such imports and zero old imports;
- no extra compile fix, API redesign, direct dependency-generation change, JUnit migration, Jackson migration, or plugin modernization was introduced;
- dependency-tree evidence and reviewer rerun prove Boot `4.2.0` artifacts and no old web starter artifact line;
- canonical `mvn -B -ntp -f core/pom.xml clean verify` passes with 109 tests;
- the step evidence is sufficient, internally consistent, and independently validated;
- no commit, staging, push, publication action, or implementer self-approval occurred.

## Required changes

None.

## Re-review requirement

No fix round or additional review pass is required for `impl-05`. The orchestrator may proceed to the next pipeline-controlled action for this approved step; any incremental commit remains subject to separate applicable approval and the normal pathspec controls. This review itself does not perform or authorize any commit, push, or other publication action.
