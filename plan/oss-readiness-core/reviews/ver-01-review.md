# ver-01 independent review

- step: `ver-01` — Apply coordinated beta snapshot artifact versions
- stage: implementation
- review round: 1
- date: 2026-12-10
- reviewer: devin-reviewer (independent)

## Verdict

CHANGES REQUESTED

The core beta version itself is correct, the core build and filtered artifact are correct, the public-source delta is narrow, downstream compile results are interpreted honestly as legacy-core compiles, and I found no commit, staging, push, secret use, or publication. Approval is nevertheless blocked by incomplete active SDK version synchronization, incomplete exact deferred dependency-generation disclosure, contradictory downstream `target/` hygiene evidence, and a missing mandatory acceptance mapping. This review made no implementation edit, commit, staging, push, publication, or downstream edit.

## Blocking findings

### 1. Active SDK version references are not fully synchronized

The appended step requires public active docs/examples to be synchronized where they describe artifact identity (`PLAN.md:822-828`). The following public SDK references still present `1.4.5` in active, non-explicitly-historical positions:

- `infra-plane-integration-sdk/docs/1.5.0/components/README.md:3` says `Class-by-class reference for the SDK 1.4.5.` in the current `docs/1.5.0` tree.
- `infra-plane-integration-sdk/.github/ISSUE_TEMPLATE/bug_report.yml:9-10` uses active placeholder `1.4.5`; the analogous core issue-template placeholders were updated in this step.
- `infra-plane-integration-sdk/docs/1.5.0/known-issues.md:3` says `As of SDK 1.4.5.` without clarifying whether this is an intentional historical baseline or a stale current-version label.

Required correction: perform a negative-result-aware SDK version-reference scan, classify every remaining `1.4.5`/`1.5.0-SNAPSHOT` row as active or historical, update active artifact-identity references to `1.5.0-beta-01-SNAPSHOT`, and preserve or explicitly label genuine historical references. Do not mechanically rewrite regression/history entries.

### 2. Exact deferred dependency-generation debt is incomplete for the SDK

The deferral documentation correctly states the old core coordinate and `core.*` package debt, and infra-plane's README explicitly names its Spring-generation debt. However the SDK debt disclosure is not exact about its own dependency-generation state:

- `infra-plane-integration-sdk/pom.xml:48-60` still imports the Spring Boot `3.5.11` BOM.
- `infra-plane-integration-sdk/pom.xml:71-74` still directly depends on Jackson 2 `com.fasterxml.jackson.core:jackson-databind`.
- Seven SDK production files still import Jackson 2 types, including `ResponseHandler.java`, `DocumentsRecover.java`, `InfraPlaneAdapter.java`, and request-builder/secret-loader classes.
- `step-evidence/ver-01/deferred-debt-statement.md:5-14` calls its state exact but does not list those SDK Boot/Jackson facts; the public SDK debt notes mention only core coordinates and Java packages.

Required correction: document the exact deferred SDK dependency-generation debt — Boot `3.5.11` dependency management and Jackson 2 imports/dependency — together with the already documented old-core coordinate/package debt. Keep the infra-plane Spring Boot parent/`core` scan debt explicit. Do not claim that the successful compiles prove compatibility with migrated core.

### 3. The downstream untouched-`target/` evidence claim is contradicted by the live filesystem

`step-evidence/ver-01/deferred-debt-statement.md:18` says the compile probes ran in temporary copied trees “so” the pre-existing real downstream `target/` directories were not touched. The recorded temporary-copy probes did use `/tmp`, and I independently reproduced them, but the real infra-plane target tree was nevertheless mutated during the version-edit window:

- `/home/main/Projects/Repositories/own/apps/infra-plane/infra-plane/src/main/java/infra_plane/Main.java` has mtime `2026-12-10 17:35:27.936 +0100` after the beta edit.
- `/home/main/Projects/Repositories/own/apps/infra-plane/infra-plane/target/classes/infra_plane/Main.class` has mtime `2026-12-10 17:35:28.104 +0100`, about 168 ms later, and contains the string `1.5.0-beta-01-SNAPSHOT`.

That class could not contain the beta string before the version edit. Whether it was written by an undocumented direct Maven compile, a file watcher, or another local process, the final evidence cannot support the blanket statement that the real downstream `target/` directories were not touched. The step evidence neither captures nor discloses this ignored-build-output mutation.

Required correction: in a fix round, correct the hygiene claim and evidence. Either restore the pre-step ignored target state through a safe path-scoped method or explicitly document/classify the real-target mutation and why it occurred. Do not overwrite the original evidence; add immutable fix-round evidence.

### 4. Mandatory acceptance mapping is absent

`sections/verification-publication-steps.md:1147` requires the reviewer to receive an acceptance mapping with the step evidence. The ver-01 evidence directory contains no acceptance-mapping artifact or equivalent criterion-by-criterion mapping; the only `acceptance` matches are inside copied `STATUS.md` files. The static validation and evidence-validation logs are useful checks, but they do not map every appended-plan acceptance clause to evidence and a pass/fail disposition.

Required correction: add a fix-round acceptance mapping covering every `PLAN.md:822-828` acceptance bullet, including active-doc synchronization, historical-reference preservation, downstream compile interpretation, exact deferred debt, unrelated-change scope, evidence consistency, and git boundaries.

## Independent verification that passed

### Core version, artifact, resource filtering, and docs

- `core/pom.xml:10` is exactly `<version>1.5.0-beta-01-SNAPSHOT</version>` with groupId `io.github.dp-3510` and artifactId `core`; there is no self-dependency.
- I reran `mvn -B -ntp -f core/pom.xml clean verify`: exit 0, `Tests run: 115, Failures: 0, Errors: 0, Skipped: 0`, and `BUILD SUCCESS`.
- The rebuilt artifact is exactly `core/target/core-1.5.0-beta-01-SNAPSHOT.jar`; no `core/target/core-1.5.0-SNAPSHOT.jar` exists after the clean build.
- Filtered `core/target/classes/core-version.properties` and the same resource inside the jar both contain exactly `core.version=1.5.0-beta-01-SNAPSHOT`.
- The embedded jar POM contains `io.github.dp-3510:core:1.5.0-beta-01-SNAPSHOT`, and the manifest still has exactly `Automatic-Module-Name: io.github.dp3510.core`.
- My scan outside `.git`, `plan`, `target`, `.m2`, and env-like files found zero remaining core `1.5.0-SNAPSHOT` references. The changed core references are active current-version references; historical `1.4.x`/`1.4.5` references remain present and were not mechanically rewritten.

### SDK and infra-plane versions and compile interpretation

- SDK project identity is exactly `DP-3510-frameworks:infra-plane-integration-sdk:1.5.0-beta-01-SNAPSHOT`; its core dependency deliberately remains `DP-3510-frameworks:core:1.5.0-SNAPSHOT`.
- infra-plane project identity is exactly `DP-3510-frameworks:infra-plane:1.5.0-beta-01-SNAPSHOT`; the diff shows the explicit jump from `1.3.0-SNAPSHOT`, and `Main.java:24` has `APP_VERSION = "1.5.0-beta-01-SNAPSHOT"`. Its core dependency also deliberately remains `DP-3510-frameworks:core:1.5.0-SNAPSHOT`.
- I independently copied both downstream trees to a fresh temporary root excluding `.git` and `target/`, then reran `-DskipTests compile`: SDK exit 0 with 22 sources and `BUILD SUCCESS`; infra-plane exit 0 with 66 sources and `BUILD SUCCESS` plus the pre-existing unchecked-operation note.
- Focused dependency trees in those temporary copies both resolved `DP-3510-frameworks:core:jar:1.5.0-SNAPSHOT:compile`, not migrated core. The implementer's interpretation is correct: these are legacy-core compile probes only and do not prove resolution or compatibility with `io.github.dp-3510:core:1.5.0-beta-01-SNAPSHOT`.
- The old local core artifact exists in this machine's Maven repository; the new beta core artifact is not installed by `mvn verify`, which further supports the cautious interpretation.

### Public-source scope and evidence chain

- The stored after-tree hashes match the live trees exactly: core 222/222 paths, SDK 75/75, infra-plane 69/69, with identical before/after membership.
- The public-source before/after hash delta is exactly 15 core files, 6 SDK files, and 3 infra-plane files, with zero additions, removals, or unexpected hash changes. The 24 public files are version/debt-documentation files only.
- All 25 exact before/after evidence copies exist, match their manifests, and the after copies still match live files at review time. The 98-row evidence hash inventory validates with zero mismatches; as in earlier steps, the inventory does not include itself.
- Running `git diff --no-index -- before after` from the evidence directory reproduces `step.diff` byte-for-byte at SHA-256 `51ab3f8fb1c497534c7b8e972cebd3677a82e272ba14bbee8a3f899b6d5daa22`.
- The version-change content I inspected is limited to version substitutions, coordinated-version explanations, and deferred-debt wording; I found no unrelated public-source rewrite in those 24 files.
- No env-like file was copied into evidence, and a high-confidence secret-shape scan of the ver-01 evidence directory produced no matches.

### Git boundary

- Core remains on `impr` at HEAD `c582cb1ffcea7b93abc83d92195cf5f7668a33a5`; SDK remains at `ab48d25bbe64c131a1b856cbbf6d96c9e4748024`; infra-plane remains at `5f88d44b29dbe0a0f82a7259f77eca752fa08f8c`.
- Cached diffs are empty in all three repositories. `git diff --check` exits 0 in all three repositories.
- No `origin/impr` ref exists. Reflogs show no ver-01 commit. I found no staging, commit, push, tag, deployment, or publication action.

## Required changes summary

1. Synchronize or explicitly classify the remaining active SDK `1.4.5` version references without corrupting genuine history.
2. Make SDK deferred Boot/Jackson dependency-generation debt exact and explicit alongside the existing core coordinate/package debt.
3. Correct and evidence the real downstream `target/` hygiene state without overwriting original evidence.
4. Add the mandatory criterion-by-criterion acceptance mapping in immutable fix-round evidence.

## Next review pass

Required. Re-review must verify the corrected active/historical version classification, exact deferred-debt disclosure, target-hygiene correction, acceptance mapping, and preservation of the already passing core artifact/build/git-boundary results.
