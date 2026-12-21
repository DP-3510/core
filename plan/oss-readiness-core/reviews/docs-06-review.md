# docs-06 independent review

- step: `docs-06` — Write migration, platform, and release framing
- stage: docs
- review round: 1
- date: 2026-12-10
- reviewer: devin-reviewer (independent)

## Verdict

CHANGES REQUESTED

The substantive migration, platform, changelog, and release-runbook content is accurate, conservative, and well evidenced. I independently reproduced the important build, dependency, link, scan, evidence, public-artifact, and git-hygiene results. Approval is nevertheless blocked by one explicit documentation-structure requirement: the approved platform-support input requires the new platform page to be linked from the terminal docs, file-logging docs, and known-issues page, not only from the root README and versioned docs index. Those backlinks are absent. The implementer's preservation rationale is transparent, but it does not satisfy or formally waive that input. This review made no implementation edit, commit, staging, publication, or approval on behalf of the implementer.

## Blocking finding

### 1. Required platform-support backlinks are missing

`plan/oss-readiness-core/sections/docs-hygiene-style.md:383-385` requires `docs/1.5.0/platform-support.md` to be linked from the README, docs index, terminal docs, file-logging docs, and known issues. The first two links exist (`README.md:178-180`, `README.md:220-222`, `docs/1.5.0/README.md:46-48`), but:

- `docs/1.5.0/terminal/README.md` discusses the Unix/TTY/simple-mode behavior at lines 44-62 without any `platform-support.md` link;
- `docs/1.5.0/components/FileLogging.md` discusses the literal `<run>` names, collision behavior, date-index archives, and recovery behavior at lines 55-125 without any `platform-support.md` link;
- `docs/1.5.0/usage/terminal.md` also has terminal behavior/output-isolation guidance without any `platform-support.md` link;
- `docs/1.5.0/known-issues.md` has terminal, logging, Spring, and release constraints without any `platform-support.md` link.

The acceptance matrix discloses this at `step-evidence/docs-06/acceptance-matrix.md:48-50`, saying the backlinks were not added because approved docs-01..05 files outside the owned overlap had to be preserved. I do not accept that as a sufficient resolution. Iterative documentation steps may correct or cross-link earlier approved docs when the approved input requires it; byte-preservation evidence exists to prove that unrelated content was not rewritten. The same input-driven reasoning was used to justify the otherwise extra `CONTRIBUTING.md` release link, so excluding these backlinks solely as out-of-overlap is internally inconsistent.

Required correction: either add the required platform backlinks in a fix round with expanded path-limited evidence, using minimal edits and reconciling any immediately affected current/historical framing carefully, or record an explicit orchestrator-approved deviation that narrows the platform-backlink requirement. A silent omission is not acceptable.

## Independent acceptance verification

### README/library/snapshot/no-Central/breaking framing — PASS

- `README.md:3-7` correctly frames core as a Java 21 library JAR for JVM applications, not a standalone server/framework. I verified `<packaging>jar</packaging>` in `core/pom.xml:11` and zero production `public static void main` methods.
- `README.md:9-17` honestly says `1.5.0-SNAPSHOT` is not a Maven Central release, must be built/installed locally during development, and contains breaking coordinate/package/dependency migrations. I also probed the current release-repository metadata/directory paths for `io/github/dp-3510/core`; both returned HTTP 404 at review time.
- `README.md:21-36` states the new/old coordinates and package roots, source/binary incompatibility, Boot/Jackson alignment, preserved public misspellings, and the deliberate semantic-versioning exception without calling the change compatible.
- `README.md:38-40` properly confines the old `1.4.x` compatibility design to historical context.

### Migration matrix, relocation wording, and public evidence — PASS

- `docs/1.5.0/migration.md:20-28` contains the required old/new coordinate/package compatibility matrix and correctly states that artifactId/version stayed fixed while group ID and Java binary names changed.
- `migration.md:32-48` accurately explains Maven coordinate identity, source/binary incompatibility, reflection/string references, and the absence of a dual-package compatibility layer.
- `migration.md:72-90` correctly says relocation metadata cannot preserve Java binary compatibility and uses conditional wording: no relocation POM is planned **if** old coordinates were never publicly distributed; contrary evidence requires reconsideration. It does not claim proof about private/local/direct/other channels.
- The stored public evidence is non-vacuous: old-coordinate Central Portal search returned HTTP 200 with zero components, direct old metadata/directory probes returned HTTP 404, positive Wicket controls returned real search/metadata results, and the legacy search timeout is correctly treated as no evidence. Hashes match the stored response bodies. I independently re-probed the direct old metadata and directory URLs at review time; both returned HTTP 404, while the positive Wicket metadata control returned HTTP 200.

### Boot/Jackson/JUnit constraints — PASS

- `core/pom.xml:49`, `:64-80` show Spring Boot `4.2.0`, optional `spring-boot-starter-webmvc`, compile `tools.jackson.core:jackson-databind`, and test-scoped JUnit without an explicit pin.
- I reran `mvn -B -ntp -f core/pom.xml dependency:tree`; exit 0. It shows webmvc `4.2.0` optional, Jackson databind `3.1.8`, JUnit Jupiter `6.1.3`, and no `com.fasterxml.jackson.core:jackson-databind`.
- `migration.md:49-70` states those exact versions/scopes and correctly scopes the Boot constraint to the `SslSetter` integration surface and the Jackson constraint to Jackson-bearing APIs. The JUnit row correctly says this is not core runtime API; “consumer test alignment” is advisory wording rather than a runtime requirement.
- I verified `SslSetter` imports Boot 4 `org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory`, and `ModuleManager`/Vault APIs expose `tools.jackson.databind.ObjectMapper`/`JsonNode`.

### Mixed-artifact warning and downstream checklist — PASS

`migration.md:108-127` accurately warns that old and new artifacts can coexist because both coordinates and package names differ, while independent static `ModuleManager` state can split environment, configurations, secrets, terminal ownership, modules, lifecycle state, and Spring customization. I verified the static process-wide fields in `core/src/main/java/io/github/dp3510/core/main/ModuleManager.java:20-67` and following. The checklist at `migration.md:128-185` covers coordinate update, local snapshot install, import/string rewrites, exact Spring `@Import`/scan guidance, Boot/Jackson alignment, old-artifact removal, recompilation, smoke tests, downstream non-editing, and appropriately cautious HTTP `ProcessingResult` JSON verification.

### Public typo/deprecated preservation — PASS

The documented preservation claim is accurate. I verified `VaultServerAddapter`, `Command_Setter`, `builBasicConfigModules`, `setBuildInCommands`, the `configurations_secrets_managment` package segment, deprecated legacy `void` methods, and plural additional-module methods in current source. Corrected names also exist beside them. `migration.md:92-106` does not overclaim cleanup.

### Platform claims — PASS on content, apart from the missing backlinks above

- `.github/workflows/ci.yml:16`, `:42-50` verify only Ubuntu `ubuntu-latest` with Temurin Java 21. `platform-support.md:7-18` correctly limits “verified” to that evidence.
- macOS is explicitly unverified/not claimed (`platform-support.md:12`, `:56-57`); Windows receives only the basic-library caveat and no enhanced-terminal claim (`:13`, `:59-63`, `:87-90`).
- I inspected `ConsoleController` and `Terminal`: the documented `System.console()` check, `sh -c "stty ... < /dev/tty"` raw-mode mechanism, terminal-width read, restore path, and fallback to plain `System.in` simple mode match current source exactly.
- I inspected `FileLoggingController`: literal `<run>`, ordered file/directory-neutral collision probing, `yyyy.MM.dd-NN` normal archives, `!yyyy.MM.dd-NN` recovered archives, at-least-two-digit indexes, shared normal/abnormal sequence, start-date archiving, and `ALL_IN_ONE`/`PER_TYPE`/`MIXED` modes match the documentation.
- `docker/java-21/docker-compose.yml:10-11` does contain `tty: true` and `stdin_open: true`, and the platform guide correctly frames them only as attached interactive-terminal support.

### RELEASING manual/no-secrets/no-automation and unsigned boundary — PASS

- `RELEASING.md` is manual-first, contains only placeholder credential shapes, requires namespace/GPG/token setup outside the repository, makes the non-SNAPSHOT version decision explicit, forbids committed secrets, adds no automation, and explains immutable Central publication/rollback correctly.
- I verified `.github/workflows/` contains only `ci.yml` and no release/deploy/secret-using job.
- The `central` server ID matches `core/pom.xml:186`. I inspected the resolved Central Publishing plugin `0.12.0`; `AUTO_PUBLISH_DEFAULT_VALUE` is `"false"`, so the manual portal-review outcome documented for the unconfigured `autoPublish` setting is accurate for this plugin version.
- The unsigned-boundary wording is exact: `verify` rather than `deploy`, no upload, source/Javadoc shape only, no real signature/authentication/namespace/upload/portal validation.

### Release-profile verification with 115 tests — PASS

I independently reran:

```bash
mvn -B -ntp -f core/pom.xml -Prelease -Dgpg.skip=true clean verify
```

Result: exit 0, `Tests run: 115, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS`. The main, sources, and Javadoc JARs existed afterward; zero top-level `core/target/*.asc` files existed; the reviewer log had zero upload/deploy lines. This independently confirms the evidence claim without weakening the documented unsigned boundary.

### Changelog and semantic-version tension — PASS

`CHANGELOG.md:6-24` uses `Unreleased`, records the coordinate/package/Spring/Jackson/JUnit breaking migration, states the deliberate keep-snapshot tension, and expressly records no non-SNAPSHOT release date or Maven Central publication. I found no invented release date or false availability claim. The semantic-version tension is explicit in README, CHANGELOG, migration guide, docs index, and RELEASING.

### Links, safe scans, scope, preservation, and prior docs — PASS with the backlink exception

- I reran the evidence link checker: exit 0, 100 markdown files, 201 relative targets, zero failures. This proves target existence but does not prove the missing required backlinks, which is why the blocking finding remains.
- I reran the safe scanner: exit 0, 110 safe public files, zero host-path matches, zero high-confidence secret-shape matches, zero false compatibility/availability matches, conditional relocation wording present, and no unconditional old-distribution claim.
- Preservation evidence shows 216 before public paths, 219 after paths, exactly three expected additions (`RELEASING.md`, `migration.md`, `platform-support.md`), exactly four expected public content changes (`README.md`, `CHANGELOG.md`, `CONTRIBUTING.md`, `docs/1.5.0/README.md`), zero removals, zero unexpected changes, and zero source/build/CI/docker hits. Prior docs-01..05 files outside those owned paths are byte-preserved; they were not regressed by this step.
- `docs/1.5.0/known-issues.md` remains pre-existing approved content and was not a docs-06 regression. Its `1.4.5` framing is explicitly tied to the historical compatibility line, but if it is touched for the required backlink fix, the implementer should keep that historical/current distinction precise rather than mechanically inserting a link in a misleading section.

### Extra `CONTRIBUTING.md` touch judgment — ACCEPTED

`CONTRIBUTING.md` was not listed in the master step `touches` bracket, but `sections/docs-hygiene-style.md:179-182` explicitly requires `RELEASING.md` to be linked from README and CONTRIBUTING, and the orchestrator initialized `paths.txt` with `CONTRIBUTING.md` before implementation. The actual change is only the six-line release-process section at `CONTRIBUTING.md:77-81`, with no broader contributor rewrite. I accept it as a narrow, input-required reconciliation rather than scope creep.

### Evidence consistency and git hygiene — PASS

- Before this review's required STATUS update, all eight live touched files hash-matched their evidence `after/` copies. I reproduced `step.diff` read-only from the before/after copies: byte-identical, 838 lines, SHA-256 `376c97a7569b07dcf646ad836a0c3c8ca86da35f79bf538576038a89262bbb3d`.
- `sha256sum -c evidence-files-manifest.sha256` validated all 85/85 entries with zero failures.
- Branch remains `impr`; HEAD remains `c582cb1ffcea7b93abc83d92195cf5f7668a33a5` (`Added migration contract tests.`); `origin/main...HEAD` is `0 8`; no `origin/impr` ref exists; cached diff is empty; `git diff --check` exits 0. The newest reflog entry is still the tests-01 commit. No docs-06 commit, staging, push, publication, downstream edit, source/POM/test/CI/env/docker edit, credential use, or implementer self-approval occurred.

## Required changes

1. Resolve the missing platform-support backlinks as described in blocking finding 1, either by a minimal evidenced fix round or by an explicit orchestrator-approved documented deviation.

## Non-blocking observations

1. The RELEASING manual-portal statement would be even clearer if it said explicitly that Central Publishing plugin `0.12.0` defaults `autoPublish` to false; I verified that fact independently, so the current outcome is correct but under-explained.
2. The evidence `live-after-hash-check` is a copy-consistency check rather than proof that live files were unchanged since implementation. The byte-reproducible diff, preservation inventory, command log, serialized worktree, and git evidence together still provide adequate step evidence for this review.

## Next review pass

Required after the narrow backlink fix or documented deviation. The next reviewer can focus on the fix-round delta and reconfirm that the already verified factual content, 115-test release validation, evidence chain, preservation, and git hygiene were not regressed.
