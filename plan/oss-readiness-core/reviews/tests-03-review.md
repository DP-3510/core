# Independent review — tests-03

- step id: `tests-03`
- stage: `tests`
- initiative: `oss-readiness-core`
- review round: 1
- date: 2026-12-11
- verdict: `APPROVED`

## Verdict summary

`tests-03` is approved. The unsigned release-shape dry run satisfies the approved acceptance criteria in `plan/oss-readiness-core/PLAN.md` lines 604-621 under the approved beta amendment in lines 812-829. The reviewer independently reparsed the exact Central plugin descriptor, structurally inspected the copied and bundled POMs, inspected the deploy log without running any deploy, validated the live artifact and bundle bytes, validated checksums and manifests, checked production-POM nonmutation against both the recorded pre-step hash and `HEAD`, validated the evidence inventory and reproduced `step.diff` byte-for-byte, and checked the git/secrets/scope boundaries. No blocking finding was found.

The beta adaptation was not weakened: production `core/pom.xml` remains exactly `1.5.0-beta-01-SNAPSHOT`; only the copied dry-run project became non-snapshot `1.5.0`. The reviewer made no implementation artifact edit, did not run a real or repeated deploy, and made no commit, staging, push, tag, or publication action.

## Evidence inspected

Required planning and state inputs:

- `plan/oss-readiness-core/PLAN.md` lines 604-621 (`tests-03`) and lines 812-829 (`ver-01` beta amendment).
- `plan/oss-readiness-core/sections/verification-publication-steps.md` lines 807-1111 (`### 3.11 V-RELEASE`), lines 1113-1131 (`### 3.12 What cannot be verified autonomously`), and lines 1133-1151 (`### 4.1` step evidence).
- `plan/oss-readiness-core/STATUS.md`, including the `tests-03` row and evidence entries.
- Repository/build conventions: `README.md`, `core/pom.xml`, `.gitignore`, and the active DP-3510 rule. No repository `AGENTS.md` exists.

Implementer evidence inspected under `plan/oss-readiness-core/step-evidence/tests-03/`:

- Narrative/boundary evidence: `README.md`, `beta-amendment.md`, `manual-limitations.md`, `evidence-boundary.md`, `redaction-notes.md`, `acceptance-mapping.md`, `commands.log`, `paths.txt`, and `pre-start-verification.txt`.
- Transformation/preflight evidence: `copied-pom-transformation.diff`, `release-dry-run-transformation.log`, `release-dry-run-settings-validation.log`, `release-dry-run-copied-pom-preflight.log`, `release-dry-run-plugin-coordinate.txt`, `release-dry-run-plugin-resolve.log`, and `release-dry-run-plugin-descriptor.log`.
- Deploy/artifact evidence: `release-dry-run-deploy.log`, `deploy-log-validation.txt`, `release-dry-run-artifact-inspection.log`, `release-dry-run-artifact-inventory.txt`, and `release-dry-run-production-pom-proof.txt`.
- Scripts: `transform_copied_pom.py`, `validate_copied_pom.py`, `validate_plugin_descriptor.py`, `validate_plugin_resolution.py`, `validate_deploy_log.py`, `inspect_release_shape.py`, `validate_production_pom_nonmutation.py`, `evidence_consistency.py`, `validate_evidence_inventory.py`, and `final_validation.py`.
- Evidence-chain files: before/after manifests and copies, `step.diff`, step-diff status/stderr/summary, exit files, evidence inventory list/manifest, initial exact-coordinate validator failure, final validation log, git verification files, and untracked-file evidence.

Live artifacts inspected read-only:

- `core/target/release-dry-run-project/pom.xml`;
- `core/target/release-dry-run-settings.xml`;
- `core/target/release-dry-run-project/target/core-1.5.0.jar`;
- `core/target/release-dry-run-project/target/core-1.5.0-sources.jar`;
- `core/target/release-dry-run-project/target/core-1.5.0-javadoc.jar`;
- `core/target/release-dry-run-project/target/central-publishing/central-bundle.zip`;
- the resolved plugin jar `META-INF/maven/plugin.xml` in the local Maven cache. The reviewer inspected only that plugin artifact descriptor because the assignment explicitly required independent descriptor verification.

## Reviewer-produced verification evidence

### 1. Beta amendment, copied POM, copied sources, and empty settings

Independent read-only parsing/diffing produced these results:

- Production `core/pom.xml` SHA-256 is `3afe553ad311d9ab1fdff7f7c08a85d760cd5f197b5b8f02a6f2a77998d78251`; copied dry-run POM SHA-256 is `1ec85b354a404413baabb7183fe0ec8a3699015134bb06c91066186e0d468ebe`.
- Production contains exactly one `<version>1.5.0-beta-01-SNAPSHOT</version>`, zero `<version>1.5.0-SNAPSHOT</version>`, zero `<version>1.5.0</version>`, zero `<skipUpload>`, and zero `<centralBaseUrl>` tokens.
- The copied POM contains zero beta/unamended snapshot tokens, exactly one `<version>1.5.0</version>`, exactly one `<skipUpload>`, and exactly one `<centralBaseUrl>` token.
- Independent unified-diff classification found exactly one removed line, `-    <version>1.5.0-beta-01-SNAPSHOT</version>`, and exactly three added lines: `+    <version>1.5.0</version>`, `+            <centralBaseUrl>https://127.0.0.1:9</centralBaseUrl>`, and `+            <skipUpload>true</skipUpload>`. No other line differed.
- Structural XML parsing of the copied POM found project version `1.5.0`, exactly one `org.sonatype.central:central-publishing-maven-plugin:0.12.0` plugin, and direct Central-plugin configuration children exactly `publishingServerId`, `centralBaseUrl`, and `skipUpload` with values `central`, `https://127.0.0.1:9`, and `true`.
- Live line inspection confirms production beta version at `core/pom.xml` lines 8-10 and unmodified production Central configuration at lines 180-187; copied release version at `core/target/release-dry-run-project/pom.xml` lines 8-10 and copied-only safety elements at lines 180-189.
- Independent source-tree comparison found 108 production `core/src` files, 108 copied source files, identical relative path sets, and zero SHA-256 mismatches.
- Independent settings XML parsing found root element `settings`, zero child elements, and zero server/username/password/token/passphrase/private-key elements. Settings SHA-256 is `07db0bc235c97b3a973df1674e88b1121c58b6d349568761c1d49f6a96ec86a1`.

This independently confirms the beta-amendment interpretation documented in `beta-amendment.md` lines 5-13 and the transformation evidence in `copied-pom-transformation.diff` lines 7-18.

### 2. Exact Central plugin resolution and structural descriptor proof

The exact coordinate file, live copied file, evidence copy, and after-evidence copy all contain exactly `org.sonatype.central:central-publishing-maven-plugin:0.12.0`.

`release-dry-run-plugin-resolve.log` line 8 records Maven's actual artifact serialization, `Resolving org.sonatype.central:central-publishing-maven-plugin:jar:0.12.0 with transitive dependencies`, and line 10 records the only `BUILD SUCCESS` in that log.

The reviewer independently reparsed `META-INF/maven/plugin.xml` from the exact local plugin jar rather than relying on substring evidence:

- plugin jar exists at the expected `org/sonatype/central/central-publishing-maven-plugin/0.12.0` Maven-cache path;
- plugin jar SHA-256 `9b067dab03f3e10de85700806bdd6743af8b8c68309d52cf5299daf9e0f7fc3a`, size 116680 bytes;
- descriptor SHA-256 `da557eb7b51e5d85a91fdfae11b670a148961860a20fae1b775add6244cc7ed3`;
- exactly one `publish` mojo;
- 25 structurally parsed publish parameters;
- `skipUpload` is present with type `boolean` and `required=false`;
- `centralBaseUrl` is present with type `java.lang.String` and `required=false`.

The reviewer additionally inspected the mojo configuration bindings: the `skipUpload` configuration node is backed by `${skipUpload}` with default `false`, and the `centralBaseUrl` configuration node is backed by `${centralBaseUrl}` with default `https://central.sonatype.com`. This is stronger than mere free-form text matching and supports both the copied-POM configuration and command-line safety properties.

### 3. Deploy log and no-upload evidence

The reviewer did not run deploy. The live deploy log and evidence copy are byte-identical with SHA-256 `dfaa0161a63ea41d4f639e891a5e5ebcc1309a8a60be465601f85fe8d0fcf165`. Independent line inspection of the 531-line log found:

- line 6: `Building DP-3510 Core 1.5.0`;
- line 491: `Tests run: 115, Failures: 0, Errors: 0, Skipped: 0`;
- line 510: exactly one `Skipping artifact installation`;
- lines 512-524: Central plugin `0.12.0` staging, checksum generation, and local bundle creation under the copied project's `target/` tree;
- line 525: exactly one `Skipping the upload of the bundle at user's request (skipUpload)` confirmation;
- line 527: exactly one `BUILD SUCCESS`;
- zero case-insensitive `Going to upload` occurrences;
- zero case-insensitive `Uploaded bundle` occurrences;
- zero `Deploying` lines and no other upload line beyond the single skip confirmation.

The machine-local fake release path `$HOME/.m2/repository/io/github/dp-3510/core/1.5.0` is absent. This independently supports `deploy-log-validation.txt` lines 3-13.

### 4. Artifact, package, manifest, bundle, checksum, and embedded-POM shape

The reviewer independently opened the live jars and bundle with Python `zipfile`, ran ZIP integrity checks, inspected package entries and metadata, and recomputed every checksum. Results:

Main artifact:

- `core-1.5.0.jar` exists; SHA-256 `1d3d6178abb38e6d4152763e4138570ad8bd5406618b065b7147bfaaac49377d`, size 186685 bytes;
- ZIP integrity check returned no bad entry;
- 100 `io/github/dp3510/core/` class entries;
- zero old top-level `core/` class entries;
- raw manifest is `Manifest-Version: 1.0`, `Created-By: Maven JAR Plugin 3.5.1`, `Java-Version: 21`, `Build-Jdk-Spec: 21`, and exactly one module line `Automatic-Module-Name: io.github.dp3510.core`;
- embedded Maven POM coordinates parse structurally as `io.github.dp-3510:core:1.5.0`;
- embedded POM has one `skipUpload` and one loopback `centralBaseUrl`, as expected for this copied dry-run project;
- filtered `core-version.properties` is exactly `core.version=1.5.0` and contains no beta token.

Sources and Javadoc artifacts:

- `core-1.5.0-sources.jar` exists; SHA-256 `8945ebad69f51c81119504a475e568158fa3b53a83daec0036084438bcbf4a4f`, size 96142 bytes;
- sources ZIP integrity check passed, with 83 new-package source entries, zero old top-level source entries, and zero `.asc` entries;
- `core-1.5.0-javadoc.jar` exists; SHA-256 `a72a648d1184a4a3a11cf0137fbfff4625ec365034e3a8130f9811f6c761d75f`, size 638837 bytes;
- Javadoc ZIP integrity check passed, with 337 entries, 255 HTML entries, and zero `.asc` entries.

Bundle:

- `central-bundle.zip` exists; SHA-256 `7dbd46dbd9906ee92f8f34497ee2a0b809385274ae394f03bd1af3bd11463269`, size 818412 bytes;
- ZIP integrity check passed;
- exactly 20 unique entries, exactly the required 20 entries, zero missing entries, zero unexpected entries, and zero duplicates;
- the entries are the expected `core-1.5.0.pom`, main jar, sources jar, Javadoc jar, and `.md5`/`.sha1`/`.sha256`/`.sha512` checksum for each under `io/github/dp-3510/core/1.5.0/`;
- zero `.asc` entries in the bundle and zero `.asc` files anywhere under `core/target/release-dry-run-project`;
- all 16 checksum files contain exactly the recomputed hex digest of their corresponding artifact bytes; checksum mismatch count zero;
- bundled main/sources/Javadoc bytes are byte-identical to the outer target artifacts;
- bundled POM SHA-256 is `1ec85b354a404413baabb7183fe0ec8a3699015134bb06c91066186e0d468ebe`, byte-identical to the copied dry-run POM;
- structural bundled-POM parse confirms exact coordinates `io.github.dp-3510:core:1.5.0`, packaging `jar`, all required nonempty name/description/url/license/developer/SCM fields, exactly one `skipUpload=true`, exactly one loopback `centralBaseUrl=https://127.0.0.1:9`, and zero beta-version tokens.

These independent results match the implementer markers `BUNDLED_POM_METADATA_SHAPE_OK` and `UNSIGNED_RELEASE_SHAPE_OK` in `release-dry-run-artifact-inspection.log` lines 48 and 53.

### 5. Production-POM nonmutation and limitations

Independent production-POM verification found:

- live production `core/pom.xml` SHA-256 `3afe553ad311d9ab1fdff7f7c08a85d760cd5f197b5b8f02a6f2a77998d78251`;
- `git show HEAD:core/pom.xml` has the same SHA-256 and is byte-identical to the live file;
- exactly one beta project-version token remains;
- zero non-snapshot release-version, `skipUpload`, and `centralBaseUrl` tokens are present;
- `git diff -- core/pom.xml` and `git diff --cached -- core/pom.xml` are empty.

`manual-limitations.md` lines 7-12 explicitly records missing namespace ownership verification, real GPG/key/signature verification, real upload/Portal/publication validation, and the fact that the dry-run bundle is not uploadable because it intentionally embeds copied-only safety configuration. This satisfies the unsigned/signing/real-publication limitation requirement rather than hiding it.

### 6. Exact-coordinate validator correction

The one validator correction is sound and is an evidence-validator correction only.

The preserved initial failure shows exactly one failure, `exact plugin resolution/BUILD SUCCESS proof missing`, in `final-validation-initial-exact-coordinate-failure.log` lines 68-69. The cause is visible in the real resolution log: Maven serializes the artifact row as `org.sonatype.central:central-publishing-maven-plugin:jar:0.12.0`, including the `:jar:` type segment, rather than the three-part coordinate string.

The correction did not weaken the check:

- `validate_plugin_resolution.py` lines 15-28 requires the coordinate file to equal exactly `org.sonatype.central:central-publishing-maven-plugin:0.12.0`, requires the exact Maven `:jar:` resolution row, and requires exactly one `BUILD SUCCESS` before printing `EXACT_CENTRAL_PLUGIN_RESOLUTION_OK`.
- `validate_plugin_descriptor.py` lines 20-22 independently hard-fails unless the coordinate tuple is exactly group `org.sonatype.central`, artifact `central-publishing-maven-plugin`, version `0.12.0`; lines 52-72 then structurally require both publish parameters.
- `final_validation.py` lines 74-85 now requires the exact resolution row, dedicated resolution-validation proof, exact descriptor coordinate, parameter types, and descriptor marker. Lines 133-135 require the initial failure evidence to remain preserved.

No plugin version, safety, copied-POM, deploy, artifact-shape, or production-nonmutation check was relaxed. The change is therefore accepted.

### 7. Evidence inventory, consistency, secret scan, and frozen-validator behavior after review start

Independent evidence-chain validation produced:

- 86 files listed in `evidence-files.txt`, 86 actual evidence files excluding the self-referential manifest, 86 manifest rows, exact path-set equality, and zero hash mismatches;
- `git diff --no-index -- before after` reproduced `step.diff` byte-for-byte with exit 1 as expected for differences, empty stderr, SHA-256 `21162cea2a0c0ea2b4472df4b04147fb53a775da25c83ecd53001f47009c7373`, and exactly 11 scoped headers: ten dry-run output additions plus the STATUS operational transition;
- all 11 after-manifest entries match their evidence-copy hashes;
- 10/10 non-STATUS after-evidence files still match live target files byte-for-byte. The only live mismatch at the time of inspection was `STATUS.md`, and the exact live/after diff was limited to the mandatory review-start row transition plus the review-start log entry; the final approval update is written only after this verdict file;
- independent scan of 87 text evidence files found zero env-like evidence files, zero private-key/AWS high-confidence shapes, zero sensitive assignment values, and zero Central token/password assignment shapes.

The reviewer reran the frozen implementer validators without altering them:

- `evidence_consistency.py` exited 1 only because of the two expected reviewer-owned STATUS facts: live STATUS no longer equals implementer-after evidence and the row is now `reviewing` rather than `not-reviewed`; every other consistency, path, diff, env, secret, and zero-exit check passed;
- `final_validation.py` exited 1 only with `STATUS tests-03 row is not implemented/not-reviewed`; every substantive preflight, deploy, artifact, limitation, evidence, inventory, branch, HEAD, clean-diff, untracked, and no-`origin/impr` check passed.

These failures are expected consequences of the mandatory review-start STATUS update, not implementation defects.

### 8. Git, scope, and downstream boundary

Current target-repository boundary evidence independently produced:

- branch `impr`;
- HEAD `98778863c1f533afbd4aec70a6615cfbce31e9e7`, unchanged from `pre-start-verification.txt` line 4;
- `origin/main...HEAD` left/right count `0 12`;
- empty tracked diff;
- empty cached diff;
- empty nonignored untracked set;
- `git diff --check` exit 0 with empty output;
- no `origin/impr` ref;
- zero git tags;
- latest HEAD reflog entries are prior approved incremental commits, with no tests-03 commit;
- `.gitignore` lines 29 and 37 ignore `target/` and `plan/`, so the dry-run outputs and evidence remain local-only;
- no `examples/` tree exists;
- tracked production, documentation, EXPL, `.github`, `core/src`, and `core/pom.xml` diffs are empty.

Narrow read-only downstream inspection found that both downstream repositories already have modified tracked files from work predating this step. Every modified path visible in their `git status` output has an ordinary filesystem mtime on 2026-12-10 between 17:35 and 18:20 +01:00, hours before the tests-03 pre-start timestamp `2026-12-11T02:40:03Z` (03:40 +01:00). The tests-03 command/evidence set contains no downstream write command. Therefore those dirty downstream worktrees are pre-existing context, not evidence of a tests-03 downstream edit.

## Acceptance assessment

### 1. Exact Central plugin and structural descriptor parameters

Pass. The exact plugin `org.sonatype.central:central-publishing-maven-plugin:0.12.0` was resolved with `BUILD SUCCESS`; the reviewer independently reparsed the exact plugin jar descriptor and structurally confirmed one `publish` mojo declaring `skipUpload` and `centralBaseUrl`. Implementer evidence contains `CENTRAL_PLUGIN_DESCRIPTOR_PARAMETERS_OK` in `release-dry-run-plugin-descriptor.log` line 11.

### 2. Copied-POM structural safety configuration only in copied project

Pass. The copied POM structurally has direct Central-plugin configuration `skipUpload=true` and loopback `centralBaseUrl=https://127.0.0.1:9`; production has neither element. Implementer evidence contains `COPIED_POM_SAFETY_CONFIG_OK` in `release-dry-run-copied-pom-preflight.log` line 13. The beta transformation is exact and limited to the copied project.

### 3. Deploy log build success with no upload attempt

Pass. The copied-project deploy log has one `BUILD SUCCESS`, one skipUpload confirmation, one install-skip confirmation, zero `Going to upload` markers, and zero `Uploaded bundle` markers. No real deploy was run by the reviewer.

### 4. Artifact, bundle, checksum, signature-absence, and metadata shape

Pass. Main, sources, and Javadoc jars exist. The bundle has exactly the expected 20 artifact/checksum entries, all 16 checksum contents recompute correctly, artifact bytes match the outer artifacts, no `.asc` exists in the bundle or copied project tree, bundled POM metadata parses correctly, and implementer evidence prints both `UNSIGNED_RELEASE_SHAPE_OK` and `BUNDLED_POM_METADATA_SHAPE_OK`.

### 5. Exactly one correct automatic module entry

Pass. The raw main-jar manifest contains exactly one `Automatic-Module-Name` line, exactly `Automatic-Module-Name: io.github.dp3510.core`.

### 6. Production POM nonmutation

Pass. Production `core/pom.xml` remains byte-identical to the pre-step hash and `HEAD`, still uses `1.5.0-beta-01-SNAPSHOT`, and has no dry-run release version or safety-element mutation.

### 7. Manual limitations

Pass. Unsigned signatures, missing real GPG/key validation, namespace verification, real upload/Portal acceptance/publication, and the non-uploadable nature of this dry-run bundle are explicitly recorded in `manual-limitations.md`.

### 8. Scope, secrets, and git boundary

Pass. No production, documentation, EXPL example, downstream, or publication-file edit is attributable to this step. Evidence contains no env-like files or high-confidence secret shapes. There was no commit, staging, push, tag, or publication. The target branch/HEAD are unchanged and tracked/cached diffs are empty.

## Findings ordered by severity

Blocking findings: none.

Non-blocking observations:

1. The evidence intentionally does not copy the complete copied source/build tree or bundle bytes wholesale into before/after evidence; it preserves the copied POM, small validation outputs, logs, structural reports, hashes, and artifact inventory. This is a declared evidence-boundary trade-off in `evidence-boundary.md` lines 14-27. It did not weaken this review because the live copied project and all release artifacts remained present and were independently byte-inspected. If long-term post-`clean` byte-level auditability is desired, that is a forward-looking evidence-policy decision, not a tests-03 acceptance failure.
2. Both downstream repositories are dirty from pre-existing work. The dirtiness predates tests-03 and is outside this verification step; it is recorded here only to avoid misinterpreting downstream status as clean-tree evidence.
3. The two injected XML lines in the copied POM have shallower indentation than surrounding POM lines. They are structurally correct direct children of the Central plugin configuration, the copied POM is temporary dry-run output rather than production source, and the formatting has no semantic or acceptance impact.

## Review-pass requirement

No further review pass is required. The step is approved as implemented.

## Recommended next action

The orchestrator may record `tests-03` as approved and proceed to the initiative's final readiness/publication gate review. This approval does not authorize any push, pull request, merge, tag, Maven Central upload, real signing, or publication; those remain separately approval-gated.
