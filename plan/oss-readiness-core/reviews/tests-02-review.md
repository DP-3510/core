# Independent review — tests-02

- step id: `tests-02`
- stage: `tests`
- initiative: `oss-readiness-core`
- review round: 1
- date: 2026-12-11
- verdict: `APPROVED`

## Verdict summary

`tests-02` is approved. The final non-release verification matrix satisfies the approved step acceptance criteria in `plan/oss-readiness-core/PLAN.md` lines 588-602 under the approved beta amendment in lines 812-829. The reviewer independently reran the canonical core verification and consumer verification, regenerated all four Maven inspection reports byte-identically, reran the stored static/env/hygiene/consumer validators, inspected the reused install evidence and exact local beta artifact, validated the evidence chain and inventory, and verified the git boundary. No blocking finding was found.

No production source, test source, POM, documentation, EXPL source artifact, downstream file, or publication file edit is attributable to this verification step. The reviewer made no implementation artifact edit, commit, staging, push, tag, release, deployment, or downstream write.

## Evidence inspected

Required planning and state inputs:

- `plan/oss-readiness-core/PLAN.md` lines 588-602 (`tests-02`), lines 623-660 (verification constraints), and lines 812-829 (`ver-01` beta amendment).
- `plan/oss-readiness-core/sections/verification-publication-steps.md`: `### 3.2` lines 213-236, `### 3.3` lines 238-376, `### 3.4` lines 378-415, `### 3.5` lines 416-472, `### 3.6` lines 473-492, `### 3.7` lines 493-691, `### 3.8` lines 693-739, `### 3.9` lines 740-779, `### 3.10` lines 781-806, and `### 4.1` lines 1133-1151.
- `plan/oss-readiness-core/STATUS.md`, especially the `tests-02` row and verification evidence entries.
- Repository conventions and build inputs: `README.md`, `core/pom.xml`, and the active DP-3510 style rule. No repository `AGENTS.md` exists.

Implementer evidence inspected:

- `plan/oss-readiness-core/step-evidence/tests-02/README.md`, `evidence-boundary.md`, `redaction-notes.md`, `acceptance-mapping.md`, `commands.log`, `paths.txt`, `pre-start-verification.txt`, all Maven/validator logs and exit files, before/after manifests, `step.diff`, evidence inventory files, and validator scripts.
- Maven evidence: `mvn-core-clean-verify.log`, `mvn-core-clean-install.log`, `mvn-consumer-clean-verify.log`, `mvn-effective-pom*.log`, `mvn-*dependency-tree*.log`, and the corresponding exit files/summaries.
- Durable reports: `durable/core-target-verification/effective-pom.xml`, `effective-pom-release.xml`, `dependency-tree.txt`, `consumer-maven-dependency-tree.txt`, and `durable/consumer-target/consumer_example.CoreBootstrapConsumerTest.txt`.
- V-ENV evidence: `v_env_audit.py`, `v-env-audit.log`, `v-env-audit-initial-strict-plan-literal.log`, `v-env-safe-default-classification.md`, `validate_env_ignore_shape.py`, and `v-env-ignore-shape.log`.
- Prior approved EXPL calibration context: `plan/oss-readiness-core/step-evidence/expl-01/key_only_safety_audit.py` lines 29-59 and `plan/oss-readiness-core/reviews/expl-01-review.md` lines 13 and 89.

## Reviewer-produced verification evidence

### Core build verification — independently rerun

Command:

```bash
mvn -B -ntp -f core/pom.xml clean verify
```

Reviewer result:

- exit `0`;
- `Compiling 83 source files` for main sources and `Compiling 24 source files` for test sources;
- exactly one `Tests run: 115, Failures: 0, Errors: 0, Skipped: 0` summary;
- `BUILD SUCCESS`;
- zero Maven `[WARNING]` lines;
- `core/target/site/jacoco/index.html` present;
- `core/target/core-1.5.0-beta-01-SNAPSHOT.jar` present;
- unamended workspace artifact `core/target/core-1.5.0-SNAPSHOT.jar` absent.

This is fresh reviewer evidence, not reused implementer output.

### Maven inspection report regeneration — independently rerun

After the reviewer-run clean verification removed `core/target`, the reviewer regenerated the four verification reports using the approved Maven commands:

```bash
mvn -B -ntp -f core/pom.xml help:effective-pom -Doutput=/home/main/Projects/Repositories/own/sdks/core/core/target/verification/effective-pom.xml
mvn -B -ntp -f core/pom.xml -Prelease help:effective-pom -Doutput=/home/main/Projects/Repositories/own/sdks/core/core/target/verification/effective-pom-release.xml
mvn -B -ntp -f core/pom.xml dependency:tree -DoutputFile=/home/main/Projects/Repositories/own/sdks/core/core/target/verification/dependency-tree.txt
mvn -B -ntp -f expl/consumer-maven/pom.xml dependency:tree -DoutputFile=/home/main/Projects/Repositories/own/sdks/core/core/target/verification/consumer-maven-dependency-tree.txt
```

Each command exited `0` with `BUILD SUCCESS` and zero Maven warning lines. The regenerated reports were byte-identical to the implementer's durable copies:

- `effective-pom.xml` SHA-256 `33dcacd348a8210c36213f4cd4b0906e27bd6a70e04728fd454e604e4a6cf8e9`;
- `effective-pom-release.xml` SHA-256 `d22c9154cbed6c07bb6aedff7940d95859d01e35fac90a84331331ca0e7b59ab`;
- `dependency-tree.txt` SHA-256 `1410301bf55e10041a928bd1ba905a33d9c00d527153acd4a0b7c5bde3b68ba4`;
- `consumer-maven-dependency-tree.txt` SHA-256 `aad69d124b5f537c82e2294cb99e8e39e7b7e3583465c149d3c7f3a5e17ef212`.

The reviewer also ran `mvn -B -ntp -f core/pom.xml help:evaluate -Dexpression=project.packaging -Dq -DforceStdout`; it exited `0` and evaluated `project.packaging` as `jar`. Raw `core/pom.xml` line 11 explicitly declares `<packaging>jar</packaging>`.

### Consumer verification — independently rerun

Command:

```bash
mvn -B -ntp -f expl/consumer-maven/pom.xml clean verify
```

Reviewer result:

- exit `0`;
- `Core basic bootstrap completed. Full bootstrap is disabled.` appeared once;
- `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0`;
- `BUILD SUCCESS`;
- zero Maven `[WARNING]` lines;
- 12 generated files existed under ignored `expl/consumer-maven/target` after the run;
- the reviewer removed only that ignored generated target directory afterward, matching the implementer's recorded final state; `expl/consumer-maven/target` is absent now.

This is fresh reviewer evidence. The consumer test itself uses `Environment.of(Collections.emptyMap())`, `.startTerminal(false)`, and asserts `ProcessingResult.getSuccess()` in `expl/consumer-maven/src/test/java/consumer_example/CoreBootstrapConsumerTest.java` lines 18-25.

### Core install evidence — reused after independent artifact inspection

The reviewer did not rerun `mvn -B -ntp -f core/pom.xml clean install`, because the implementer's exact install evidence was strong and rerunning install would overwrite the very local artifact whose hash is part of the evidence. This install result is therefore reused evidence, clearly distinguished from the reviewer-rerun commands above.

Reused implementer evidence:

- `mvn-core-clean-install-exit.txt` is `0`;
- `mvn-core-clean-install.log` contains `Tests run: 115, Failures: 0, Errors: 0, Skipped: 0`, exact installation lines for the beta POM/JAR, and `BUILD SUCCESS`;
- `core-clean-install-summary.txt` records local beta jar SHA-256 `dd43a7e3764386006bb5b53c40ca1059c5ead0d11565ee248cba0673cb5c50ba` and one exact `Automatic-Module-Name: io.github.dp3510.core` manifest entry.

Independent reviewer inspection of the exact artifact path confirmed, without rerunning install:

- `$HOME/.m2/repository/io/github/dp-3510/core/1.5.0-beta-01-SNAPSHOT/core-1.5.0-beta-01-SNAPSHOT.jar` exists;
- size is 186698 bytes and SHA-256 is exactly `dd43a7e3764386006bb5b53c40ca1059c5ead0d11565ee248cba0673cb5c50ba`, matching the implementer evidence;
- the manifest contains exactly one `Automatic-Module-Name` line and it is exactly `Automatic-Module-Name: io.github.dp3510.core`;
- the embedded POM contains `<version>1.5.0-beta-01-SNAPSHOT</version>`;
- the filtered `core-version.properties` resource contains `core.version=1.5.0-beta-01-SNAPSHOT`.

### Validator reruns — independently executed

The reviewer reran these stored validators from the repository root. All exited `0` with empty stderr:

- `validate_v_deps.py` — `V_DEPS_OK`;
- `validate_static_pkg.py` — `V_STATIC_PKG_OK`;
- `validate_static_deps.py` — `V_STATIC_DEPS_OK`;
- `validate_style.py` — `V_STYLE_OK`;
- `validate_consumer.py` — `V_CONSUMER_OK`;
- `validate_env_ignore_shape.py` — `ENV_IGNORE_RULE_SHAPE_OK`;
- `validate_hygiene.py` — `V_HYGIENE_OK`;
- `v_env_audit.py` — exit `0`, 202 output lines, `ENV_AUDIT_PATHS=13`, `ENV_AUDIT_ASSIGNMENTS=194`, `ENV_AUDIT_SENSITIVE_ASSIGNMENTS=8`, `ENV_AUDIT_ISSUES=0`, `ENV_AUDIT_OUTPUT_SHAPE_OK`, and `ENV_AUDIT_KEY_AWARE_NO_VALUE_OK`.

After report regeneration, `validate_v_deps.py`, `validate_static_deps.py`, and `validate_consumer.py` were rerun again and still exited `0` with `V_DEPS_OK`, `V_STATIC_DEPS_OK`, and `V_CONSUMER_OK`.

The reviewer also executed direct grep-shaped static scans rather than relying only on validator abstractions. The exact V-STATIC-PKG sections for old package declarations, old core imports, old type references, and old Maven group references were empty across `core/pom.xml` and all of `core/src`. The exact V-STATIC-DEPS sections for old Jackson imports, old Tomcat factory imports, old starter XML, and old Jackson 2 method usages were empty. The exact V-STYLE scan had an empty WRITE section and exactly the four approved IMPL rows. Positive file-level grep controls found eight files containing `tools.jackson.databind` and four files containing the Boot 4 Tomcat factory type; the validator's occurrence-level counts are 13 and six respectively.

## Acceptance assessment

### 1. Required Maven lifecycle results

Pass. The canonical core clean verify was independently rerun and passed. The consumer clean verify was independently rerun and passed. The core install result is supported by the implementer's exact log/exit evidence plus independent inspection of the exact local beta artifact, its hash, embedded POM version, filtered version resource, and module-name manifest entry.

### 2. Beta amendment handling

Pass. The operative artifact identity is exactly `io.github.dp-3510:core:1.5.0-beta-01-SNAPSHOT`, not unamended `1.5.0-SNAPSHOT`:

- raw `core/pom.xml` lines 8-11 declare group `io.github.dp-3510`, artifact `core`, version `1.5.0-beta-01-SNAPSHOT`, and packaging `jar`;
- both regenerated effective POMs contain exactly one beta version tag, exactly one new group tag, and zero unamended `1.5.0-SNAPSHOT` version tags;
- the dependency-tree root is exactly `io.github.dp-3510:core:jar:1.5.0-beta-01-SNAPSHOT`;
- the consumer POM dependency at `expl/consumer-maven/pom.xml` lines 24-28 is exactly the beta coordinate;
- the consumer dependency tree contains exactly one `io.github.dp-3510:core:jar:1.5.0-beta-01-SNAPSHOT:compile` row and zero old or unamended core rows;
- the local install evidence and inspected jar path use the exact beta artifact path;
- an independent safe-public-file scan found zero bare `1.5.0-SNAPSHOT` rows and 48 beta-version rows.

The reviewer did observe that a historical unamended artifact path exists in the machine-local Maven cache. That cache entry is outside the repository and was not used by the validated consumer tree; it is not a verification failure.

### 3. V-DEPS

Pass. Independent parsing of both effective models confirmed identity `io.github.dp-3510:core:1.5.0-beta-01-SNAPSHOT`, no missing required Central metadata fields, and all ten frozen plugin versions matching in both normal and release effective models: enforcer `3.7.0`, resources `3.5.0`, compiler `3.16.0`, surefire `3.6.1`, JaCoCo `0.8.16`, Central Publishing `0.12.0`, source `3.4.0`, Javadoc `3.12.0`, GPG `3.2.8`, and jar `3.5.1`.

The regenerated dependency tree confirms Boot artifacts uniformly at `4.2.0`, optional `spring-boot-starter-webmvc:4.2.0`, `tools.jackson.core:jackson-databind:3.1.8`, `org.junit.jupiter:junit-jupiter:6.1.3`, zero old `com.fasterxml.jackson.core:jackson-databind`, and zero deprecated `spring-boot-starter-web`. The single old-group `com.fasterxml.jackson.core:jackson-annotations:jar:2.21:compile` row is the explicitly classified Jackson 3 annotations compatibility exception, not Jackson 2 databind usage.

The Maven Help Plugin serialization omits the default `jar` packaging element from the generated effective-POM XML. The implementer did not weaken the check into absence-by-default alone: raw POM packaging is explicitly `jar`, Maven evaluates `project.packaging` as `jar`, and the effective-model coordinate comment is beta-exact. The reviewer accepts that semantic packaging proof.

### 4. V-STATIC-PKG

Pass. The reviewer-rerun validator reported zero old package declarations, zero old core imports, zero old type references, and zero old Maven group references in active build/source. Counts are exactly 83/83 main files with new package declarations and 24/24 test files with new package declarations. Old source roots are absent. The three migration-critical `CallerUtil` literals are each present exactly once, and the negative-prefix regex control is non-vacuous.

### 5. V-STATIC-DEPS

Pass. The reviewer-rerun validator reported zero old Jackson databind imports, zero old Tomcat factory imports, zero old starter XML rows, and zero Jackson 2 method usages. It found 13 positive `tools.jackson.databind` source references and six positive Boot 4 Tomcat factory references. The raw POM structure has zero old databind dependency pairs and exactly one `tools.jackson.core:jackson-databind` pair; the resolved-tree interpretation matches V-DEPS.

### 6. Narrow V-STYLE

Pass. The reviewer-rerun validator found zero `// WRITE` section comments in production sources and exactly the four approved `// IMPL` sections:

- `core/src/main/java/io/github/dp3510/core/terminal/tools/CommandInputStream.java:122`;
- `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java:126`;
- `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java:260`;
- `core/src/main/java/io/github/dp3510/core/tools/Output.java:69`.

The verification remained within the approved narrow WRITE/IMPL scope and did not attempt broad style remediation.

### 7. V-ENV key-aware no-value audit and ignore shape

Pass. This area received focused scrutiny.

The initial strict-plan-literal audit is preserved in `v-env-audit-initial-strict-plan-literal.log` and exited `1` with `ENV_AUDIT_ISSUES=12`. Independent row-by-row comparison against the final audit showed:

- identical 194 row keys in both outputs;
- exactly 12 rows changed classification;
- all 12 changed rows were `non-sensitive-key` rows;
- zero sensitive-key rows were `REVIEW-REQUIRED` in the initial strict output;
- zero sensitive-key rows changed classification;
- the changed rows are only these non-sensitive documented example/default groups: `APP_NAME` in four EXPL files, `FILE_LOGGING_ALL_IN_ONE_FILE_NAME` in four EXPL files, `VAULT_PROTOCOL` in two EXPL files, one example keystore alias row, and one `NTW_VAULT_SECRET_PATH` coordinate row;
- final output has zero `REVIEW-REQUIRED` rows, zero `FORBIDDEN-HOST-PATH` rows, eight sensitive-key rows, and every sensitive-key row is `placeholder-or-safe-default`.

This calibration is consistent with the plan's key-aware requirement. `v_env_audit.py` lines 50-65 implement the sensitive-key classifier, including the exact-only `NTW_VAULT_SECRET_PATH` coordinate exception; lines 138-140 show that sensitive keys pass only through `obvious_placeholder`, not through the expanded non-sensitive safe-literal set. Therefore ordinary, numeric, realistic, or uncertain sensitive values still fail closed. `_FILE`/path-like suffixes do not override sensitivity, and composite secret names other than the exact coordinate exception remain sensitive.

The expanded non-sensitive literals are not arbitrary weakening. They correspond to the already approved EXPL environment examples: the prior `expl-01` audit at `step-evidence/expl-01/key_only_safety_audit.py` lines 29-54 contains the same categories of safe documented example/default literals, and independent `expl-01` review approved the artifacts as placeholder-or-safe documented defaults. The final tests-02 audit applies that approved calibration only to non-sensitive keys. No env artifact was edited to make the audit pass: HEAD remained unchanged, the tracked tree is clean, there was no tests-02 commit, and the only changed audit artifact was the local validator/evidence logic.

The reviewer reran `v_env_audit.py` directly: exit `0`, 13 paths, 194 assignments, 8 sensitive assignments, zero issues, and no review/host-path rows. Independent evidence scanning found no env-like evidence files, no high-confidence private-key/AWS shapes, no sensitive assignment lines, and no env-like raw assignment lines in tests-02 evidence. The audit output itself contains only path, line number, key/redacted metadata, sensitivity, classification, path category, and value length. Classifier constants in the local script are approved safe-default literals or placeholder shapes, not raw env assignment lines or secret values.

The ignore-shape validator was independently rerun and passed: real runtime env paths are ignored, `.env.example` templates remain trackable, no real runtime env files exist under `docker/java-21`, and the required example templates are present (`ENV_IGNORE_RULE_SHAPE_OK`).

### 8. V-HYGIENE safe scan and old-reference classification

Pass. The reviewer independently reconstructed the safe public scan input shape and compared it with the validator semantics:

- 120 safe public files are in scope;
- 13 env-like files are excluded;
- zero generated target files are in scan input;
- zero current filenames expose the theoretical validator/shell `*.env.*` middle-name mismatch;
- host-specific service paths: zero;
- local `/home/` or `/Users/` paths in public files: zero;
- wrong `cd core/core` instructions: zero;
- broken `docs/1.4.0/README.md` references: zero;
- active `import core.` rows: zero;
- old FQCN rows: exactly one;
- old Maven-group rows: exactly 16;
- unamended new-coordinate rows: zero.

The single old FQCN row is `docs/1.5.0/migration.md:43`, an explicit old/new type comparison in the migration guide. All 16 old Maven-group rows were individually inspected. They are historical changelog entries, migration-guide identity/compatibility context, migration pointers, mixed-artifact warnings, old-artifact removal instructions, or historical warnings in EXPL documentation. None is an active copy-paste dependency example. Active examples use the beta coordinate and new package root.

### 9. V-CONSUMER

Pass. The reviewer independently ran the consumer build and validated the consumer structure. The consumer POM uses exactly the beta core coordinate, JUnit `6.1.3`, and Surefire `3.6.1`. The regenerated consumer dependency tree contains exactly the beta core artifact, no `DP-3510-frameworks:core`, no unamended new-coordinate snapshot, and no Spring/Vault/MongoDB dependency. The Java sources use six `io.github.dp3510.core.*` imports and zero old `core.*` imports. The test performs the minimal zero-environment in-memory bootstrap and asserts success. The reviewer-rerun test output proves binary consumption of the locally installed artifact rather than source-reactor compilation.

### 10. Evidence consistency, inventory, and diff reproduction

Pass. Independent read-only validation produced:

- before manifest: 1/1 rows valid, exactly the pre-step `STATUS.md` copy;
- after manifest: 5/5 rows valid, exactly `STATUS.md` plus the four generated verification reports;
- after-evidence versus live files: all non-STATUS files byte-identical; the only live mismatch is `STATUS.md`, caused by the mandatory review-start update;
- recursive `git diff --no-index -- before after`: exit `1` as expected for differences, zero stderr bytes, byte-identical to stored `step.diff`, SHA-256 `e5b098a0ff52337a3685219e9a980aff7b4a0cbfaf20093e285eaf6782885d13`;
- exactly five diff headers: four generated-report additions plus the STATUS operational transition;
- evidence inventory: `evidence-files.txt` 98 rows, actual file set 98 rows, manifest 98 rows, exact path-set match, zero hash mismatches.

As expected after the mandatory review-start STATUS update, rerunning `final_validation.py` now exits `1` with exactly one failure: `STATUS tests-02 row is not implemented/not-reviewed`. Rerunning `evidence_consistency.py` now exits `1` with exactly two failures: live STATUS differs from after-evidence STATUS and the row is no longer `not-reviewed`. No substantive evidence failure appeared in either rerun. The reviewer verified the live/evidence STATUS delta is exactly the review-state row change plus the review-start log entry.

### 11. Git and modification boundary

Pass. Current independent git checks show:

- branch `impr`;
- HEAD `98778863c1f533afbd4aec70a6615cfbce31e9e7`, unchanged from pre-start evidence;
- `origin/main...HEAD` ahead/behind `0 12`;
- zero tracked diff paths;
- zero cached diff paths;
- zero nonignored untracked files;
- `git diff --check` exit `0` with empty output;
- `git diff --cached --check` exit `0` with empty output;
- no `origin/impr` ref;
- latest reflog entries show no tests-02 commit or publication action.

No production/docs/example artifact is modified in the tracked worktree. No commit, staging, push, pull request, merge, tag, Maven Central deployment, or downstream write occurred during implementation or review.

## Findings ordered by severity

No blocking findings.

No non-blocking correctness findings that require implementation rework.

## Non-blocking observations

1. The recursive before/after evidence mechanism intentionally covers `STATUS.md` plus the four generated verification reports rather than wholesale ephemeral `core/target` or `expl/consumer-maven/target` trees. This is a documented narrowing in `step-evidence/tests-02/evidence-boundary.md` lines 15-28. It is acceptable here because the exact Maven logs, report copies, consumer pre-clean inventory, durable Surefire report, hash inventory, and removal record provide sufficient verification without copying machine-local build residue; it should not be generalized silently to source artifacts.
2. The hygiene validator's `env_like` helper is theoretically narrower than the shell `*.env.*` shape for filenames with additional text after `.env.`, but an independent current-tree check found zero such files, so there is no current-scan impact.
3. Some local-only generated evidence reports necessarily contain machine-local `/home/` paths, especially effective-POM and Surefire XML output. They are local verification evidence, not public documentation scan input; the public V-HYGIENE scan itself is clean.

## Re-review requirement

No further review pass is required for `tests-02` after fixes because no fixes are required. The step is approved as implemented.
