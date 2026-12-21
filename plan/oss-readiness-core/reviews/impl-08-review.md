# impl-08 independent review

- step: `impl-08` — Modernize build plugins and JAR metadata
- stage: implementation
- review round: 1
- date: 2026-12-10
- reviewer: devin-reviewer (independent)

## Verdict

APPROVED

## Acceptance criteria results

| Acceptance item | Result |
| --- | --- |
| Plugin versions match section 5.2 frozen set or approved security correction; no Maven-4 beta plugin line | PASS — all eight upgraded plugins match the frozen targets exactly; no beta line anywhere in `core/pom.xml` |
| `maven-jar-plugin` `3.5.1` revalidated before use; `central-publishing-maven-plugin` remains `0.12.0` | PASS — revalidation evidence sound and independently reproduced; central plugin unchanged at line 183 |
| `mvn -B -ntp -f core/pom.xml clean verify` ends in `BUILD SUCCESS` | PASS — reviewer independently reran with exit 0, 109/109 tests |
| Built JAR manifest contains exactly one `Automatic-Module-Name: io.github.dp3510.core` entry | PASS — verified on freshly reviewer-built JAR, byte-identical to evidence |
| Warning-fallout escalation rule | PASS — no warning correction was needed and none was made; no escalation required |

## Evidence inspected

Implementer evidence under `plan/oss-readiness-core/step-evidence/impl-08/`: `pom.diff`, `pom-git.diff`, `plugin-revalidation.md`, `external/` metadata/POM/OSV artifacts, `mvn-clean-verify.log`, `effective-pom-release.xml`, `effective-pom-validation.md`, `static-validation.log`, `static-validation-initial-effective-pom-groupid-normalization-failure.log`, `jar-manifest.txt`, `manifest-validation.log`, `dependency-evidence.md`, `dependency-list-comparison.txt`, `dependency-tree.log`, `warning-corrections.md`, `git-hygiene.log`, `evidence-consistency.txt`, `final-validation.log`, `step.diff`, `step-diff-summary.txt`, `commands.log`, `pre-start-verification.txt`, `acceptance-mapping.md`, before/after evidence copies and manifests.

## Reviewer-produced verification (independent, not reused)

1. Live `git diff core/pom.xml` is byte-identical to evidence `pom-git.diff` (SHA-256 `41e398485aeafa46e6a860c603ec05e3010280034e9dac38ec79beb614844fbd` for both). Exactly 21 added and 8 removed lines: eight approved plugin-version substitutions plus the thirteen-line jar-plugin block. No other tracked modification exists; zero staged files; zero nonignored untracked files.
2. Reviewer reran `mvn -B -ntp -f core/pom.xml clean verify`: exit 0, `Compiling 83 source files`, `Compiling 22 source files`, `Tests run: 109, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS`, zero `[WARNING]` lines at line start, plugin executions exactly enforcer `3.7.0`, resources `3.5.0`, compiler `3.16.0`, surefire `3.6.1`, jacoco `0.8.16`, jar `3.5.1`.
3. Reviewer extracted `META-INF/MANIFEST.MF` from the freshly built `core/target/core-1.5.0-SNAPSHOT.jar`: exactly one `Automatic-Module-Name: io.github.dp3510.core` entry, exactly five manifest lines, byte-identical to evidence `jar-manifest.txt`, and no `module-info.class` in the JAR.
4. Reviewer independently re-fetched live Maven Central metadata for all ten plugins: every frozen target is the highest non-prerelease version in current metadata (`maven-jar-plugin` `3.5.1` confirmed; `4.0.0-beta-1`/`4.0.0-beta-2` correctly ineligible); the stored jar-plugin metadata is byte-identical to the live document; jacoco `0.8.16` and central-publishing `0.12.0` remain latest/release.
5. Reviewer inspected `effective-pom-release.xml` directly: Maven serialization omits the default `org.apache.maven.plugins` groupId element (only non-default `org.jacoco`/`org.sonatype.central` groupIds appear as elements), so the initial validator failure was a validator bug, not implementation tampering; the corrected normalization is sound. Both `Automatic-Module-Name` occurrences (lines 9962 and 9971) sit inside the single `maven-jar-plugin` block — one plugin-level configuration plus Maven's normal model expansion copy into the `default-jar` execution — confirming exactly one raw-POM configuration.
6. Reviewer verified dependency non-drift: live POM dependency section unchanged (optional `spring-boot-starter-webmvc`, `tools.jackson.core:jackson-databind`, test `junit-jupiter`); reviewer-rerun `dependency:tree` shows webmvc `4.2.0` (optional), databind `3.1.8`, junit `6.1.3`; evidence before/after resolved dependency lists byte-identical at SHA-256 `a622b4a91d27993f00d3312406b8a5c6e9c6131d7ee4d4513fe8fb0215dc24b8`. Java release `21`, enforcer ranges `[21,22)`/`[3.8,)`, and `-Xlint:all`/`-Werror` all retained in the live POM.
7. Reviewer verified no hidden warning correction: `diff -r` of before/after evidence Java trees is empty (all 83 production + 22 test files byte-identical), live tree has no Java modification, and the canonical build emits zero warnings under `-Werror`.
8. Reviewer verified evidence-chain integrity: before-copy POM byte-equals `git show HEAD:core/pom.xml`; after-copy POM byte-equals the live POM; recursive step diff is limited to the POM and STATUS evidence copies.
9. Reviewer verified the publication boundary: HEAD unchanged at `2dfcc89b6edea8e346a6725392ce73f73d3659e9`; zero loose git objects created after the `impl-07` commit window (05:50 local); `.git/index` mtime unchanged since the `impl-07` commit; no reflog entries after the `impl-07` commit; no `origin/impr` ref; exactly six approved incremental commits ahead of `origin/main`; `git diff --check` exit 0. The implementer left the STATUS row `implemented`/`not-reviewed` — no self-approval.
10. Secret-shaped scan of the evidence directory found no private keys, passwords, tokens, or env-like contents; redaction notes are consistent with the evidence content.

## Findings

No blocking findings.

## Non-blocking observations

1. The two noted process corrections are transparently documented and legitimate: the effective-POM groupId-normalization validator fix (preserved failure log plus corrected rerun) and the `set -e` shell misuse during step-diff summary generation (rerun without the misuse, no evidence loss). Neither touched implementation content, and the reviewer independently confirmed the underlying Maven serialization facts.
2. The Maven build log does not echo `-Xlint` arguments in non-verbose output; lint/`-Werror` retention is proven by the raw POM configuration and the warning-free compile, which is sufficient evidence.
3. Release-profile plugins appear twice when iterating the effective POM because the serialized model contains both the merged build plugin list and the profile section; the implementer's count-exactly-once validation correctly scoped to the build plugin list. Normal Maven behavior, no action needed.

## Required changes

None.

## Next review pass

Not required. The step is approved as implemented. The approved publication step for this step's commit remains orchestrator-scheduled per the incremental-commit workflow.
