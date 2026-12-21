# Verification, publication, and step machine — oss-readiness-core

- initiative: `oss-readiness-core`
- planning section: verification strategy, baseline validation, step machine, publication plan, risk gates, and execution cost
- created: 2026-12-09
- status: PLANNING INPUT — verification/publication-centered model, not yet integrated into the master plan

## 1. Evidence base and fixed planning constraints

This section uses the completed research artifacts as its controlling evidence:

- `plan/oss-readiness-core/research/strict-main-baseline-refresh.md` — refreshed strict `origin/main` baseline `eed7931cc889afc706bab2466c0042e1226e16a6`, tree-identical to former feature tip `e41b8d527ad4e0484263bd65b245affe0763140d`, including the six former file-logging correction commits.
- `plan/oss-readiness-core/research/strict-main-baseline-refresh.md` — refreshed mandatory fetch, branch, audit, baseline-build, inventory, and escalation facts.
- `plan/oss-readiness-core/research/core-current-state.md:105-132` — repository-evidenced build, verify, and install commands.
- `plan/oss-readiness-core/research/strict-main-baseline-refresh.md` — refreshed 22-test-file/109-`@Test` inventory; inspect fresh strict-main tests for current test-style state.
- `plan/oss-readiness-core/research/core-current-state.md:473-570` — documentation contradictions, release risks, public-hygiene risks, and planner questions.
- `plan/oss-readiness-core/research/maven-java-coordinates.md:149-168` — confirmed coordinate/package direction and least-change package mapping.
- `plan/oss-readiness-core/research/maven-java-coordinates.md:98-146` — Maven Central requirements and compatibility/relocation facts.
- `plan/oss-readiness-core/research/external-dependencies.md:293-346` — recommended core dependency/plugin targets and required source migration points.
- `plan/oss-readiness-core/research/external-dependencies.md:414-468` — Jackson CVE timing, publishing-verification gaps, and Maven-floor questions.
- `plan/oss-readiness-core/research/downstream-integration-impact.md:172-257` — downstream public API impact, Spring scan trap, duplicate static-runtime risk, and wire-compatibility inference.
- `plan/oss-readiness-core/research/downstream-integration-impact.md:346-519` — migration ordering, verification gates, relocation guidance, and downstream warnings.
- `plan/oss-readiness-core/research/style-impl-migration.md:212-254` — approved `// WRITE` to `// IMPL` migration order and verification.
- `plan/oss-readiness-core/sections/migration-architecture.md` and `plan/oss-readiness-core/sections/docs-hygiene-style.md` — peer detailed planning inputs that now exist. They are candidate ownership inputs for master-plan integration, not a replacement for the verification gates defined here.

Repository-evidenced commands:

- CI uses `mvn -B -ntp -f core/pom.xml clean verify` from the repository root (`.github/workflows/ci.yml:26-27`).
- Contributor documentation uses `cd core` then `mvn clean verify` (`README.md:57-65`, `CONTRIBUTING.md:8-16`).
- Local installation documentation uses `cd core` then `mvn clean install` (`README.md:67-72`).
- Contributor pre-submission checks include `git diff --check` (`CONTRIBUTING.md:32-37`).

Fixed user-approved constraints honored here:

1. Implementation starts from freshly fetched strict `origin/main`. The refreshed baseline includes the six former file-logging correction commits; they are baseline content, not excluded feature-only work.
2. Work type is `impr`; the expected purpose branch is `impr`, subject to final gate confirmation.
3. Version remains `1.5.0-SNAPSHOT` even though the migration is breaking.
4. API cleanup is a package rename only; deprecated compatibility APIs and existing public typos remain.
5. Open-source depth is maximum autonomous readiness, including Maven-Central-ready metadata/build guidance, but no real publication, credential use, secret use, or secret exposure.
6. Incremental local commits are approved during implementation; push, pull request, merge, and any action targeting `main` remain separately approval-gated and are not authorized by this plan.
7. Downstream repositories remain read-only evidence inputs in this initiative. Downstream breakage after the core rename is expected and is not a core-initiative failure.

## 2. Exact baseline-validation implementation step

This is the first execution step after plan approval. It is an operational gate, not a production-code implementation step. The implementer must record command output in `STATUS.md`; the orchestrator owns that file during execution.

### 2.1 Command block B1 — fresh fetch and merge-boundary confirmation

```bash
cd /home/main/Projects/Repositories/own/sdks/core
git fetch origin
printf 'origin/main '
git rev-parse origin/main
git show --no-patch --format='commit=%H%nparents=%P%nsubject=%s' origin/main
git status --short --branch
git status --porcelain=v1 --untracked-files=no
git merge-base --is-ancestor 2c246531d02e51877102f66188b6bfe70d4d575d origin/main && echo 'MERGE_BOUNDARY_ANCESTOR_OK'
if [ "$(git rev-parse origin/main)" = "eed7931cc889afc706bab2466c0042e1226e16a6" ]; then
    echo 'STRICT_MAIN_MATCHES_RESEARCH'
else
    echo 'STRICT_MAIN_ADVANCED_REANALYSIS_REQUIRED'
fi
git diff --name-status origin/main 2c246531d02e51877102f66188b6bfe70d4d575d
```

Acceptance interpretation:

1. `MERGE_BOUNDARY_ANCESTOR_OK` must appear.
2. If `STRICT_MAIN_MATCHES_RESEARCH` appears, fresh `origin/main` still equals refreshed baseline `eed7931cc889afc706bab2466c0042e1226e16a6`.
3. If `STRICT_MAIN_ADVANCED_REANALYSIS_REQUIRED` appears because fresh `origin/main` differs from `eed7931cc889afc706bab2466c0042e1226e16a6` at retry time, stop before implementation. The orchestrator must repeat the delta analysis for the new `origin/main`; the implementer must not silently assume the refreshed counts, file lists, or baseline conclusions still apply.
4. `git status --porcelain=v1 --untracked-files=no` must produce no output. Tracked user work must never be overwritten or swept into this initiative.
5. Untracked `plan/` files are expected local pipeline state and are not an error.

### 2.2 Command block B2 — strict branch creation or validation

Preferred path when neither local `impr` nor remote `origin/impr` exists:

```bash
cd /home/main/Projects/Repositories/own/sdks/core
git switch -c impr origin/main
git rev-parse HEAD
git rev-parse origin/main
test "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" && echo 'BRANCH_BASE_OK'
printf 'RECORDED_BASE_SHA=%s\n' "$(git rev-parse HEAD)"
git status --short --branch
```

Required preconditions and conflict handling:

```bash
git show-ref --verify --quiet refs/remotes/origin/impr && echo 'ORIGIN_IMPR_EXISTS_ESCALATE'
git show-ref --verify --quiet refs/heads/impr && echo 'LOCAL_IMPR_EXISTS_INSPECT'
```

Rules:

1. If neither branch exists, use the preferred `git switch -c impr origin/main` path above.
2. If local `impr` exists and exactly equals fresh `origin/main`, switching to it is acceptable; record that fact.
3. If local `impr` exists with additional or divergent commits, stop and escalate. Do not reset it without explicit user approval.
4. If `origin/impr` exists, stop and escalate before creating or pushing anything. Reuse, rebasing, or replacement of an existing remote purpose branch is a user decision.
5. Never branch from local `main`; research shows it can be stale (`strict-main-baseline-delta.md:20-26`).
6. Do not cherry-pick or copy feature-branch content manually; the former file-logging correction commits are already part of refreshed strict `origin/main`.

### 2.3 Command block B3 — tracked plan/env metadata audit without reading secret contents

```bash
cd /home/main/Projects/Repositories/own/sdks/core
printf 'TRACKED_PLAN_PATHS\n'
git ls-tree -r --name-only origin/main -- plan
printf 'TRACKED_ENV_PATHS\n'
git ls-tree -r --name-only origin/main | grep -E '(^|/)\.env$|\.env$' || true
printf 'INDEX_PLAN_AND_DOCKER_PATHS\n'
git ls-files -- plan docker/java-21
printf 'UNTRACKED_NONIGNORED_PATHS\n'
git ls-files --others --exclude-standard | sort
```

Expected research-baseline facts:

1. `TRACKED_PLAN_PATHS` contains exactly `plan/2026-12-08-file-logging-post-usage-corrections.md` in the refreshed baseline. That tracked legacy operational plan file is in public-hygiene scope for exact path-specific removal in the hygiene commit.
2. Exactly these nine env-template paths are tracked in the research baseline:

```text
docker/java-21/.env
docker/java-21/add-env/add.env
docker/java-21/add-env/infr.env
docker/java-21/core-env/clients.env
docker/java-21/core-env/debugging.env
docker/java-21/core-env/main.env
docker/java-21/core-env/network.env
docker/java-21/core-env/secrets.env
docker/java-21/core-env/vault.env
```

3. Before `impl-03`, `git ls-files -- plan` is expected to include the tracked legacy plan path above; after the approved path-specific removal is staged in the hygiene commit it must produce no path output. The untracked initiative plan tree must remain outside every local commit because the user confirmed `plan/` artifacts are local-only.
4. `UNTRACKED_NONIGNORED_PATHS` may contain `plan/` operational paths. Any other untracked non-ignored path must be classified as approved initiative output or pre-existing user work before implementation; unexplained user work is an escalation condition and must not be swept into publication.

Any deviation in tracked state is an escalation condition because it changes the public-hygiene remediation surface.

### 2.4 Command block B4 — strict-main inventory and baseline build

```bash
cd /home/main/Projects/Repositories/own/sdks/core
printf 'MAIN_JAVA_FILES '
find core/src/main/java -type f -name '*.java' | wc -l
printf 'TEST_JAVA_FILES '
find core/src/test/java -type f -name '*.java' | wc -l
printf 'TEST_ANNOTATIONS '
grep -R --include='*.java' -o '@Test' core/src/test/java | wc -l
printf 'STRICT_MAIN_WRITE_SECTIONS\n'
git grep -n -E '^[[:space:]]*//[[:space:]]*WRITE[[:space:]]*$' origin/main -- core/src/main/java || true
printf 'CORRECTED_BASELINE_MARKERS\n'
git grep -n -E 'MODE_MIXED|FileLoggingRebuildIntegrationTest' origin/main -- core/src || true
java -version
mvn -version
mvn -B -ntp -f core/pom.xml clean verify
```

Expected research-baseline facts:

1. Production file count is expected to be 83, but the implementer must record the measured count rather than assuming it.
2. Strict-main test count is expected to be 22 files and 109 `@Test` annotations because `FileLoggingRebuildIntegrationTest` is now baseline. Record both measured counts.
3. Exactly four `// WRITE` section comments are expected in strict `main` (`strict-main-baseline-delta.md:126-135`).
4. `MODE_MIXED` and `FileLoggingRebuildIntegrationTest` are expected corrected-baseline markers in refreshed strict `main`; their absence indicates an unreconciled baseline mismatch.
5. Java must satisfy the POM enforcer range `[21,22)`; Maven must satisfy `[3.8,)` (`core/pom.xml:94-116`).
6. `mvn -B -ntp -f core/pom.xml clean verify` must end in `BUILD SUCCESS` before any migration begins.

Escalation conditions:

- fetch/authentication failure;
- `origin/main` advanced without revalidated delta research;
- existing divergent local or remote `impr` branch;
- any tracked pre-existing worktree modification;
- any tracked `plan/` path other than the expected legacy path `plan/2026-12-08-file-logging-post-usage-corrections.md`;
- unexpected env-template path set;
- corrected-baseline markers missing, or unexpected feature/baseline mismatch evidence;
- wrong Java or Maven version;
- any strict-main baseline build failure.

If the baseline build fails, stop. Do not import out-of-baseline fixes and do not begin migration on a red baseline.

### 2.5 Baseline step schema

### Step impl-00 — Validate strict-main baseline and create the purpose branch
- id: `impl-00`
- stage: implementation
- title: Validate strict-main baseline and create the purpose branch
- goal: Establish a clean, freshly fetched `impr` worktree exactly at strict `origin/main` and prove the unmodified baseline builds.
- depends_on: []
- touches: [git branch `impr`, repository worktree/index metadata, `core/target` build output]
- inputs: [`plan/oss-readiness-core/research/strict-main-baseline-refresh.md`, user-approved strict-main decision]
- outputs: [checked-out `impr` branch at exact fresh `origin/main`, immutable recorded base SHA, baseline inventory, baseline build evidence in `STATUS.md`]
- acceptance:
  - Command blocks B1, B2, B3, and B4 complete with the acceptance interpretations above.
  - `BRANCH_BASE_OK` appears or an exactly-equal existing local `impr` is explicitly recorded; the exact immutable `RECORDED_BASE_SHA` is copied into `STATUS.md` and step evidence before any rollback could be needed.
  - `mvn -B -ntp -f core/pom.xml clean verify` ends in `BUILD SUCCESS` before production changes.
  - No production file is modified by this step.
- size: one operational gate

## 3. Complete verification strategy

### 3.1 Verification principles

1. Use the repository-root CI form `mvn -B -ntp -f core/pom.xml clean verify` as the canonical automated verification command because it is explicitly present in CI.
2. Treat `cd core && mvn clean verify` as the equivalent contributor-documented shape, not as a separate required command in automation.
3. Use `mvn -B -ntp -f core/pom.xml clean install` as the automated equivalent of the documented `cd core && mvn clean install`; the `-f` form is justified by the repository CI pattern.
4. Every Maven command must run after the strict baseline branch exists. Build output under `core/target/` is ignored build evidence, not publication content.
5. Static verification must use path-limited `grep -R` commands rather than only `git grep`, because newly added files remain untracked until their step-scoped incremental commit and `git grep` does not inspect untracked files.
6. Full `clean verify` remains mandatory even when a targeted test or static check is the primary acceptance criterion.
7. No downstream Maven build may be run in the authorized read-only downstream repositories during this initiative because that would write `target/` output outside the target repository.
8. Verification evidence must be appended to `STATUS.md` with exact command, date, result, and relevant output summary. Raw inspection files under `core/target/verification/` are ephemeral because every Maven `clean` deletes `core/target`; the durable evidence is the `STATUS.md` summary plus any freshly regenerated inspection output at the final gate.

### 3.2 V-BUILD — standard build, test, coverage, and install verification

Canonical full verification:

```bash
cd /home/main/Projects/Repositories/own/sdks/core
mvn -B -ntp -f core/pom.xml clean verify
```

Expected results:

1. `BUILD SUCCESS`.
2. Enforcer, compiler with `-Xlint:all -Werror`, all JUnit tests, and JaCoCo report generation complete.
3. JaCoCo output exists under `core/target/site/jacoco/` as documented in `README.md:64-65`.

Local installation verification after package/coordinate migration:

```bash
cd /home/main/Projects/Repositories/own/sdks/core
mvn -B -ntp -f core/pom.xml clean install
test -f "$HOME/.m2/repository/io/github/dp-3510/core/1.5.0-SNAPSHOT/core-1.5.0-SNAPSHOT.jar" && echo 'RENAMED_CORE_LOCAL_INSTALL_OK'
```

The second command validates the consumer path used by the compilable example. It does not publish anything.

### 3.3 V-DEPS — effective-POM and dependency-tree verification

These commands are implementation-time inspection commands recommended by `external-dependencies.md:447-455`; they are not repository-documented user commands, but they use standard Maven plugins against the repository-evidenced POM path.

```bash
cd /home/main/Projects/Repositories/own/sdks/core
mkdir -p core/target/verification
mvn -B -ntp -f core/pom.xml help:effective-pom -Doutput=/home/main/Projects/Repositories/own/sdks/core/core/target/verification/effective-pom.xml
mvn -B -ntp -f core/pom.xml -Prelease help:effective-pom -Doutput=/home/main/Projects/Repositories/own/sdks/core/core/target/verification/effective-pom-release.xml
mvn -B -ntp -f core/pom.xml dependency:tree -DoutputFile=/home/main/Projects/Repositories/own/sdks/core/core/target/verification/dependency-tree.txt
```

Post-migration acceptance checks:

```bash
grep -q '<groupId>io.github.dp-3510</groupId>' core/target/verification/effective-pom.xml && echo 'GROUP_ID_OK'
grep -q '<spring-boot.version>4.2.0</spring-boot.version>' core/target/verification/effective-pom.xml && echo 'BOOT_BOM_VERSION_OK'
grep -q '<artifactId>spring-boot-starter-webmvc</artifactId>' core/target/verification/effective-pom.xml && echo 'BOOT4_WEBMVC_STARTER_OK'
grep -q 'org.springframework.boot:spring-boot-starter-webmvc' core/target/verification/dependency-tree.txt && echo 'WEBMVC_TREE_OK'
grep -q 'tools.jackson.core:jackson-databind' core/target/verification/dependency-tree.txt && echo 'JACKSON3_TREE_OK'
grep -q 'tools.jackson.core:jackson-databind:jar:3.1.8' core/target/verification/dependency-tree.txt && echo 'JACKSON3_EXACT_RESEARCH_TARGET_OK'
grep -q 'org.junit.jupiter:junit-jupiter' core/target/verification/dependency-tree.txt && echo 'JUNIT_TREE_OK'
grep -q 'org.junit.jupiter:junit-jupiter:jar:6.1.3' core/target/verification/dependency-tree.txt && echo 'JUNIT_EXACT_RESEARCH_TARGET_OK'
if grep -q 'com.fasterxml.jackson.core:jackson-databind' core/target/verification/dependency-tree.txt; then
    echo 'ERROR: old Jackson databind remains'
    exit 1
fi
if grep -q 'org.springframework.boot:spring-boot-starter-web:' core/target/verification/dependency-tree.txt; then
    echo 'ERROR: deprecated web starter remains'
    exit 1
fi
```

The exact `4.2.0`, `3.1.8`, and `6.1.3` grep literals encode the frozen research target. If the Jackson CVE gate or master plan approves a different patch constellation, those literals must be updated in the master step before execution; the implementer must not weaken them into mere presence checks.

Exact target constellation, subject only to the Jackson CVE gate in section 7:

1. Spring Boot BOM `4.2.0`.
2. Optional `org.springframework.boot:spring-boot-starter-webmvc` with no explicit version.
3. `tools.jackson.core:jackson-databind` with no explicit version, resolving to the Boot-managed Jackson 3 LTS line (`3.1.8` in Boot `4.2.0` as researched).
4. `org.junit.jupiter:junit-jupiter` test dependency without the redundant `5.12.2` pin, resolving to Boot-managed `6.1.3`.
5. Plugin versions from `external-dependencies.md:313-325`: enforcer `3.7.0`, resources `3.5.0`, compiler `3.16.0`, surefire `3.6.1`, JaCoCo `0.8.16`, Central `0.12.0`, source `3.4.0`, Javadoc `3.12.0`, GPG `3.2.8`.

Required plugin-version inspection:

```bash
cd /home/main/Projects/Repositories/own/sdks/core
python3 - <<'PY'
import xml.etree.ElementTree as ET

paths = [
    "core/target/verification/effective-pom.xml",
    "core/target/verification/effective-pom-release.xml",
]
roots = [ET.parse(path).getroot() for path in paths]
ns = {"m": "http://maven.apache.org/POM/4.0.0"}
expected = {
    "maven-enforcer-plugin": "3.7.0",
    "maven-resources-plugin": "3.5.0",
    "maven-compiler-plugin": "3.16.0",
    "maven-surefire-plugin": "3.6.1",
    "jacoco-maven-plugin": "0.8.16",
    "central-publishing-maven-plugin": "0.12.0",
    "maven-source-plugin": "3.4.0",
    "maven-javadoc-plugin": "3.12.0",
    "maven-gpg-plugin": "3.2.8",
    "maven-jar-plugin": "3.5.1",
}
found = {}
for root in roots:
    for plugin in root.findall(".//m:plugin", ns):
        artifact = plugin.findtext("m:artifactId", default="", namespaces=ns)
        if artifact in expected and artifact not in found:
            found[artifact] = plugin.findtext("m:version", default="", namespaces=ns)
problems = []
for artifact, version in expected.items():
    actual = found.get(artifact, "")
    if actual != version:
        problems.append(artifact + " expected [" + version + "] but got [" + actual + "]")
if problems:
    raise SystemExit("plugin version validation failed: " + "; ".join(problems))
print("PLUGIN_VERSIONS_OK")
PY
```

`maven-jar-plugin` `3.5.1` is part of the frozen target constellation because it carries the adopted `Automatic-Module-Name` configuration. It remains subject to implementation-time security revalidation; any deviation requires explicit orchestrator/user approval.

Required-POM-metadata inspection for Maven Central readiness:

```bash
cd /home/main/Projects/Repositories/own/sdks/core
python3 - <<'PY'
import xml.etree.ElementTree as ET

path = "core/target/verification/effective-pom.xml"
root = ET.parse(path).getroot()
ns = {"m": "http://maven.apache.org/POM/4.0.0"}

def value(selector):
    node = root.find(selector, ns)
    if node is None or node.text is None:
        return ""
    return node.text.strip()

expected_exact = {
    "m:groupId": "io.github.dp-3510",
    "m:artifactId": "core",
    "m:version": "1.5.0-SNAPSHOT",
    "m:packaging": "jar",
}
required_nonempty = [
    "m:name",
    "m:description",
    "m:url",
    "m:licenses/m:license/m:name",
    "m:licenses/m:license/m:url",
    "m:developers/m:developer/m:name",
    "m:scm/m:connection",
    "m:scm/m:developerConnection",
    "m:scm/m:url",
]
problems = []
for selector, expected in expected_exact.items():
    actual = value(selector)
    if actual != expected:
        problems.append(selector + " expected [" + expected + "] but got [" + actual + "]")
for selector in required_nonempty:
    if not value(selector):
        problems.append(selector + " is missing or empty")

if problems:
    raise SystemExit("central metadata validation failed: " + "; ".join(problems))

print("CENTRAL_POM_METADATA_SHAPE_OK")
print("CENTRAL_RELEASE_VERSION_AUTONOMOUSLY_VERIFIED=false because production version remains snapshot-qualified")
PY
```

This validates required metadata shape only. It does not prove namespace ownership, signatures, or Central Portal acceptance.

### 3.4 V-STATIC-PKG — package and coordinate migration static verification

Run from the repository root after the package rename:

```bash
printf 'OLD_PACKAGE_DECLARATIONS\n'
grep -RInE '^package[[:space:]]+core([.;]|$)' core/src || true
printf 'OLD_CORE_IMPORTS\n'
grep -RInE '^import[[:space:]]+core\.' core/src || true
printf 'OLD_CORE_TYPE_REFERENCES\n'
grep -RInE '(^|[^A-Za-z0-9_.])core\.(main|tools|configs|builders|terminal|secrets|loaders|interfaces|lifecycle|processing|setters)\.' core/src || true
printf 'OLD_MAVEN_GROUP_IN_ACTIVE_BUILD_OR_SOURCE\n'
grep -RInF 'DP-3510-frameworks' core/pom.xml core/src 2>/dev/null || true
```

Hard acceptance: all four sections produce no output. The type-reference pattern deliberately avoids false positives from legitimate non-package values such as the `core.version` resource key and default `core.log` file name. Its leading negative-prefix context also rejects correct new names such as `io.github.dp3510.core.main.CoreStarter`; a pattern based on `\bcore\.` is forbidden because it matches those correct new names.

Count completeness checks:

```bash
main_files=$(find core/src/main/java -type f -name '*.java' | wc -l)
main_packages=$(grep -RIlE '^package[[:space:]]+io\.github\.dp3510\.core([.;]|$)' core/src/main/java | wc -l)
test_files=$(find core/src/test/java -type f -name '*.java' | wc -l)
test_packages=$(grep -RIlE '^package[[:space:]]+io\.github\.dp3510\.core([.;]|$)' core/src/test/java | wc -l)
printf 'main files=%s packages=%s\n' "$main_files" "$main_packages"
printf 'test files=%s packages=%s\n' "$test_files" "$test_packages"
test "$main_files" -eq "$main_packages" && echo 'MAIN_PACKAGE_COUNT_OK'
test "$test_files" -eq "$test_packages" && echo 'TEST_PACKAGE_COUNT_OK'
```

Literal fully qualified class-name checks:

```bash
grep -RInF '"io.github.dp3510.core.tools.debugging.' core/src/main/java
```

Expected: at least the three migration-critical literals in `CallerUtil` are present for `CallerUtil`, `ProcessingResult`, and `ExceptionDiagnostics`. Existing `ExceptionDiagnosticsTest.testCallerUsesStandardLocationFormat` is a behavioral regression test for this trap because unrenamed literals make internal frames leak into caller detection.

### 3.5 V-STATIC-DEPS — Spring/Jackson migration static verification

Run after dependency migration:

```bash
printf 'OLD_JACKSON_IMPORTS\n'
grep -RInF 'com.fasterxml.jackson.databind' core/src 2>/dev/null || true
printf 'OLD_TOMCAT_FACTORY_IMPORTS\n'
grep -RInF 'org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory' core/src || true
printf 'OLD_STARTER_XML\n'
grep -RInF '<artifactId>spring-boot-starter-web</artifactId>' core/pom.xml || true
printf 'OLD_JACKSON_METHOD_USAGE\n'
grep -RInE '\.asText\(|\.isTextual\(|\.isContainerNode\(|\.elements\(' core/src/main/java core/src/test/java || true
```

Structural POM inspection for the exact old/new Jackson dependency pairs:

```bash
python3 - <<'PY'
import xml.etree.ElementTree as ET

ns = {"m": "http://maven.apache.org/POM/4.0.0"}
root = ET.parse("core/pom.xml").getroot()
old_pair = 0
new_pair = 0
for dep in root.findall(".//m:dependency", ns):
    group = dep.findtext("m:groupId", default="", namespaces=ns)
    artifact = dep.findtext("m:artifactId", default="", namespaces=ns)
    if group == "com.fasterxml.jackson.core" and artifact == "jackson-databind":
        old_pair += 1
    if group == "tools.jackson.core" and artifact == "jackson-databind":
        new_pair += 1
if old_pair:
    raise SystemExit("old com.fasterxml.jackson.core:jackson-databind dependency remains in core/pom.xml")
if new_pair != 1:
    raise SystemExit("expected exactly one tools.jackson.core:jackson-databind dependency in core/pom.xml")
print("JACKSON_POM_STRUCTURE_OK")
PY
```

Hard acceptance for the current codebase:

1. No `com.fasterxml.jackson.databind` imports remain in Java source. The old-import grep is intentionally a Java-source sweep; it is not treated as a POM-structure check because the old Maven coordinate does not contain that package string.
2. `JACKSON_POM_STRUCTURE_OK` appears, proving the exact old `com.fasterxml.jackson.core` + `jackson-databind` pair is absent and exactly one `tools.jackson.core` + `jackson-databind` pair is present.
3. No resolved old `com.fasterxml.jackson.core:jackson-databind` artifact remains in the dependency tree. Do not apply a blanket ban to every `com.fasterxml.jackson.core` string/artifact because the Jackson 3 annotations compatibility exception must be classified rather than blindly rejected.
4. No old embedded-Tomcat factory package remains.
5. `spring-boot-starter-web` is replaced by optional `spring-boot-starter-webmvc`.
6. No Jackson 2 method usage listed above remains in core source or tests. If future unrelated APIs introduce an `.elements()` name collision, the reviewer must classify it explicitly rather than weakening the check.

Positive checks:

```bash
grep -RInF 'tools.jackson.databind' core/src
grep -RInF 'org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory' core/src
grep -RInF '<artifactId>spring-boot-starter-webmvc</artifactId>' core/pom.xml
```

### 3.6 V-STYLE — `// IMPL` and DP-3510 style verification

Exact section-comment checks:

```bash
printf 'WRITE_SECTIONS_IN_CORE\n'
grep -RInE '^[[:space:]]*//[[:space:]]*WRITE[[:space:]]*$' core/src/main/java || true
printf 'IMPL_SECTIONS_IN_CORE\n'
grep -RInE '^[[:space:]]*//[[:space:]]*IMPL[[:space:]]*$' core/src/main/java || true
```

Expected result after the style migration:

1. `WRITE_SECTIONS_IN_CORE` is empty because core has no true CRUD write sections.
2. `IMPL_SECTIONS_IN_CORE` contains at least the four migrated operational sections originally documented in `style-impl-migration.md:56-75`.
3. No downstream file is edited in this initiative.
4. No raw replacement of the word `WRITE` is performed; downstream `Permissions_Model.WRITE` is not in scope and must remain untouched.

Approved style scope is deliberately narrow. V-STYLE verifies only the persistent WRITE/IMPL rule and the four approved non-CRUD comment migrations. Broad lambda, method-reference, enhanced-for, malformed import-section, wildcard-import, and test import-header remediation is out of scope for this initiative unless a compiler/plugin upgrade makes a specific correction necessary to compile; any such compile-required correction must be minimal, separately justified in the step evidence, and independently reviewed. The earlier `[STYLE-DETAIL-PLACEHOLDER]` and compressed `impl-03` style-remediation concept are superseded and must not be treated as executable scope.

### 3.7 V-ENV — secret-safe env-template audit

Do not open `.env` or `*.env` files in an editor or print their values. Use a local audit that emits only paths, line numbers, keys, classifications, and value lengths. This command dynamically inspects tracked plus untracked non-ignored `.env` and `.env.example` files, so it remains usable if the hygiene step renames templates before final staging. The planner has not read these files; because even this no-value audit reads file bytes locally, execute it only as the approved controlled implementation audit or treat manual maintainer review as a non-autonomous prerequisite.

The classifier is deliberately key-aware. Secret-value keys include password, passphrase, token, credential, private-key, key-material, and terminal key-material names. Sensitive-key placeholder detection uses exact allowlisted values or full-match allowlisted shapes, never substring matching. `_FILE` and other path-like suffixes never override sensitive-material classification. The only deliberate coordinate exception is the exact key `NTW_VAULT_SECRET_PATH`; there is no blanket `SECRET_PATH` substring exception, so composite sensitive keys fail closed. Forbidden `/srv/docker-fs`, `/home`, and `/Users` host paths are detected in values, comments, and malformed/non-assignment lines using redacted line/key/path-category metadata only; values are never printed.

```bash
cd /home/main/Projects/Repositories/own/sdks/core
python3 - <<'PY'
import re
import subprocess
from pathlib import Path

candidate_paths = subprocess.check_output(["git", "ls-files", "--cached", "--others", "--exclude-standard"], text=True).splitlines()
paths = [p for p in candidate_paths if p.endswith(".env") or p.endswith(".env.example")]
safe_exact = {
    "not-set", "localhost", "127.0.0.1", "true", "false",
    "tls", "tlsv1.2", "tlsv1.3", "jks", "pkcs12",
    "all_in_one", "per_type", "./logs", "logs"
}
placeholder_exact_values = {
    "placeholder", "example", "replace_me", "replace-me", "change_me", "change-me",
    "changeme", "not-set", "...", "<placeholder>", "<example>", "<replace-me>",
    "<change-me>", "<token>", "<password>", "<secret>", "<key>", "<credential>", "<value>"
}
placeholder_fullmatch_patterns = tuple(
    re.compile(pattern)
    for pattern in (
        r"<[a-z0-9][a-z0-9_.-]*>",
        r"(?:replace_me|replace-me|change_me|change-me)(?:[_-][a-z0-9]+)+",
        r"your(?:-|_)[a-z0-9_-]+",
    )
)
reserved_example_host_pattern = re.compile(r"[a-z0-9](?:[a-z0-9.-]*[a-z0-9])?\.invalid")
deliberate_non_secret_coordinate_keys = {"NTW_VAULT_SECRET_PATH"}
issues = 0

def secret_value_key(key):
    upper = key.upper()
    if upper in deliberate_non_secret_coordinate_keys:
        return False
    sensitive_material = (
        "PWD" in upper
        or "PASSWORD" in upper
        or "PASSPHRASE" in upper
        or "TOKEN" in upper
        or "CREDENTIAL" in upper
        or "PRIVATE_KEY" in upper
        or "KEY_MATERIAL" in upper
        or "KEYMATERIAL" in upper
        or upper.endswith("_KEY")
        or "SECRET" in upper
    )
    return sensitive_material

def obvious_placeholder(normalized):
    lower = normalized.lower()
    if not normalized:
        return True
    if lower in placeholder_exact_values:
        return True
    return any(pattern.fullmatch(lower) for pattern in placeholder_fullmatch_patterns)

host_path_patterns = (
    ("srv-docker-fs", re.compile(r"(?<![A-Za-z0-9_.-])/srv/docker-fs(?:/|\b)")),
    ("home", re.compile(r"(?<![A-Za-z0-9_.-])/home(?:/|\b)")),
    ("users", re.compile(r"(?<![A-Za-z0-9_.-])/Users(?:/|\b)")),
)

def forbidden_host_path_category(text):
    for category, pattern in host_path_patterns:
        if pattern.search(text):
            return category
    return ""

def env_key_metadata(key):
    if forbidden_host_path_category(key):
        return "<redacted-key-prefix>"
    if not re.fullmatch(r"[A-Za-z_][A-Za-z0-9_]*", key):
        return "<malformed-key>"
    return key

def safe_nonsecret_value(normalized):
    lower = normalized.lower()
    return (
        not normalized
        or normalized.isdigit()
        or lower in safe_exact
        or obvious_placeholder(normalized)
        or bool(reserved_example_host_pattern.fullmatch(lower))
    )

if not paths:
    print("ENV_AUDIT_NO_TRACKED_TEMPLATE_PATHS")

for name in paths:
    path = Path(name)
    if not path.is_file():
        print(f"{name}:MISSING-IN-WORKTREE")
        continue
    for lineno, raw in enumerate(path.read_text().splitlines(), 1):
        line = raw.strip()
        line_path_category = forbidden_host_path_category(raw)
        if not line or line.startswith("#") or "=" not in line:
            if line_path_category:
                issues += 1
                if line.startswith("#"):
                    line_kind = "comment"
                elif not line:
                    line_kind = "empty-line"
                else:
                    line_kind = "malformed-non-assignment"
                print(f"{name}:{lineno}:<{line_kind}>:not-applicable:FORBIDDEN-HOST-PATH:path-category={line_path_category}:value-length=redacted")
            continue
        key, value = line.split("=", 1)
        key = key.strip()
        normalized = value.strip().strip('"').strip("'")
        sensitive = secret_value_key(key)
        path_category = line_path_category or forbidden_host_path_category(normalized)
        if path_category:
            safe = False
            state = "FORBIDDEN-HOST-PATH"
        elif sensitive:
            safe = obvious_placeholder(normalized)
            state = "placeholder-or-safe-default" if safe else "REVIEW-REQUIRED"
        else:
            safe = safe_nonsecret_value(normalized)
            state = "placeholder-or-safe-default" if safe else "REVIEW-REQUIRED"
        if not safe:
            issues += 1
        sensitivity = "sensitive-key" if sensitive else "non-sensitive-key"
        key_metadata = env_key_metadata(key)
        print(f"{name}:{lineno}:{key_metadata}:{sensitivity}:{state}:path-category={path_category or 'none'}:value-length={len(normalized)}")

print(f"ENV_AUDIT_ISSUES={issues}")
raise SystemExit(1 if issues else 0)
PY
```

Acceptance:

1. The command exits zero.
2. No secret value or raw env line is printed in the audit output; only path, line number, key or redacted line-kind metadata, sensitivity class or `not-applicable`, classification, path category, and value length/`redacted` metadata are emitted.
3. For sensitive keys, numeric values, realistic opaque values, ordinary non-secret defaults, and every uncertain value are `REVIEW-REQUIRED`; only empty values, exact allowlisted placeholder values, or full-match allowlisted placeholder shapes may pass autonomously. Substring matching such as “contains `example`” is forbidden for sensitive keys.
4. Sensitive material detection includes password, passphrase, token, credential, private-key, `KEY_MATERIAL`/`KEYMATERIAL`, terminal `_KEY`, and secret names. `_FILE`/path-like suffixes never override that classification. The only deliberate non-secret coordinate exception is exact `NTW_VAULT_SECRET_PATH`; there is no blanket `SECRET_PATH` substring exception, so composite sensitive keys fail closed.
5. Any `/srv/docker-fs`, `/home`, or `/Users` host path is classified as `FORBIDDEN-HOST-PATH` regardless of key sensitivity. Detection applies to assignment values, raw assignment key/prefix portions, comments, malformed lines, and non-assignment lines; assignment-line detection unions the raw full line with the right-hand value. Malformed keys/prefixes are emitted only as `<malformed-key>` or `<redacted-key-prefix>`, raw values are never printed, and the audit fails.
6. Any `MISSING-IN-WORKTREE` cached path is acceptable only when the approved hygiene layout intentionally deletes or renames that file; the conditional layout verification must prove the replacement shape. Such a missing cached path is not treated as an audit failure by itself, but the evidence must correlate it with the approved deletion/rename and the eventual hygiene commit must show that exact intentional change.
7. Any `REVIEW-REQUIRED` or `FORBIDDEN-HOST-PATH` line stops the public-readiness gate until the hygiene owner replaces the value with an exact allowlisted placeholder or the user explicitly accepts a safe non-secret default.
8. This audit cannot prove that a realistic-looking random placeholder is not an actual secret. If there is any doubt, treat the value as sensitive, do not print it, fail closed, and escalate for rotation/history remediation.
9. Git-history/publication privacy is an explicit maintainer gate before `impl-03`: the maintainer must decide whether existing history may be published as-is after current-file sanitization or whether a fresh public repository/history-sanitization strategy is required. Agents must not scan or print historical secret values. If real secrets are suspected in tracked history, working-tree replacement is insufficient and rotation/history remediation escalates immediately.

#### Required no-value git-history/publication-privacy decision evidence

The maintainer decision must exist before `impl-03` starts because that step applies the env-template layout and current-file sanitization, and because the history strategy can change the publication target. The decision is not deferred to `impl-04` or final publication. Evidence may be either a local publication-excluded decision file at `plan/oss-readiness-core/decisions/git-history-publication-privacy.md` or a `STATUS.md` publication-evidence block. Either form must use exactly these field names and must contain no secret values:

```text
decision-id: GIT-HISTORY-PUBLICATION-PRIVACY
decision-date: <YYYY-MM-DD>
decided-by: <maintainer identifier; not a credential>
chosen-strategy: <exactly one of publish-existing-history-after-current-file-sanitization, fresh-public-repository, sanitize-history-before-publication>
current-file-sanitization-required: yes
secret-values-included: no
notes: <one sentence; key names or file paths only when needed, never values>
```

The actual entry must replace `<...>` placeholders and must use exactly one literal `chosen-strategy` value from the allowed list. If the maintainer cannot choose one of those strategies, `impl-03` and publication remain blocked. Independently, the env-template layout decision (`env-example-rename` or an explicitly approved fallback label) must be recorded in `STATUS.md` or local publication-excluded decision evidence before `impl-03`; uncertainty is a stop condition, not permission to choose silently.

Python 3 is used only as a local inspection helper here; it is not a project runtime/build requirement.

Conditional ignore-rule verification if the master plan adopts the recommended real-`.env` ignored / `.env.example` tracked layout:

```bash
cd /home/main/Projects/Repositories/own/sdks/core
if ! git check-ignore -q --no-index docker/java-21/.env; then
    echo 'ERROR: real docker/java-21/.env path is not ignored'
    exit 1
fi
if ! git check-ignore -q --no-index docker/java-21/core-env/secrets.env; then
    echo 'ERROR: real docker/java-21/core-env/secrets.env path is not ignored'
    exit 1
fi
if git check-ignore -q --no-index docker/java-21/.env.example; then
    echo 'ERROR: docker/java-21/.env.example is ignored but must remain trackable'
    exit 1
fi
if git check-ignore -q --no-index docker/java-21/core-env/secrets.env.example; then
    echo 'ERROR: docker/java-21/core-env/secrets.env.example is ignored but must remain trackable'
    exit 1
fi
if find docker/java-21 -type f \( -name '.env' -o -name '*.env' \) -print | grep -q .; then
    echo 'ERROR: real runtime env files remain in docker/java-21 after the approved rename'
    exit 1
fi
if [ ! -f docker/java-21/.env.example ] || [ ! -f docker/java-21/core-env/secrets.env.example ]; then
    echo 'ERROR: expected .env.example templates are missing'
    exit 1
fi
printf 'ENV_IGNORE_RULE_SHAPE_OK\n'
```

### 3.8 V-HYGIENE — public documentation and local-path static verification

Hard checks after docs/hygiene remediation. These scans deliberately enumerate safe public text file types and exclude every env-like path so recursive greps cannot print secret values:

```bash
root_public_docs=".gitignore README.md CHANGELOG.md CONTRIBUTING.md SECURITY.md CODE_OF_CONDUCT.md NOTICE LICENSE RELEASING.md STYLE_GUIDE.md"
safe_public_files() {
    printf '%s\n' $root_public_docs
    find docs expl docker .github -type f \( -name '*.md' -o -name '*.yml' -o -name '*.yaml' -o -name 'Dockerfile' -o -name '*.xml' -o -name '*.java' -o -name '*.json' \) \
        ! -name '.env' ! -name '.env.*' ! -name '*.env' ! -name '*.env.*' -print 2>/dev/null
}
printf 'HOST_SPECIFIC_SERVICE_PATHS\n'
safe_public_files | xargs grep -nF '/srv/docker-fs' 2>/dev/null || true
printf 'LOCAL_HOME_OR_USER_PATHS_IN_PUBLIC_FILES\n'
safe_public_files | xargs grep -nE '/home/|/Users/' 2>/dev/null || true
printf 'WRONG_NESTED_BUILD_INSTRUCTIONS\n'
safe_public_files | xargs grep -nF 'cd core/core' 2>/dev/null || true
printf 'BROKEN_HISTORICAL_DOC_LINKS\n'
safe_public_files | xargs grep -nF 'docs/1.4.0/README.md' 2>/dev/null || true
printf 'OLD_IMPORTS_IN_ACTIVE_DOCS\n'
safe_public_files | xargs grep -nF 'import core.' 2>/dev/null || true
printf 'OLD_FQCN_IN_ACTIVE_DOCS\n'
safe_public_files | xargs grep -nE '(^|[^A-Za-z0-9_.])core\.(main|tools|configs|builders|terminal|secrets|loaders|interfaces|lifecycle|processing|setters)\.' 2>/dev/null || true
printf 'OLD_MAVEN_GROUP_IN_ACTIVE_DOCS\n'
safe_public_files | xargs grep -nF 'DP-3510-frameworks' 2>/dev/null || true
```

Interpretation:

1. The host-path, local-path, wrong-build-directory, and broken-historical-link sections must be empty.
2. Old imports and old Maven coordinates may remain only in clearly labeled migration/compatibility notes. The docs reviewer must classify every remaining match; active copy-paste examples must use `io.github.dp-3510` and `io.github.dp3510.core.*`.
3. The old-FQCN pattern intentionally uses negative-prefix logic. A `\bcore\.` pattern is forbidden because it also matches correct new names such as `io.github.dp3510.core.main.CoreBootstrap`.
4. Env-like files are never scanned by these value-printing greps. They are inspected only through V-ENV's key-only audit.
5. Public plan files must not be included accidentally. Because `plan/` is local operational state in the baseline, these greps intentionally target public product documentation/build paths, not the local plan tree.

Whitespace and patch hygiene:

```bash
git diff --check
```

During publication staging, also run:

```bash
git diff --cached --check
```

### 3.9 Test additions required for package/Jackson/Spring migration

Existing tests already provide important regression coverage:

- `NetworkSecretsLoaderTest` exercises Vault JSON parsing through a local HTTP stub and will catch broken Jackson `JsonNode` extraction after migration.
- `ColdStartBootstrapTest` exercises bootstrap and Vault fallback behavior with local stubs.
- `SslSetterTest` compiles directly against `TomcatServletWebServerFactory` and currently verifies mTLS client authentication.
- `ExceptionDiagnosticsTest.testCallerUsesStandardLocationFormat` behaviorally catches failure to update `CallerUtil` package literals.
- `CoreVersionTest` catches broken Maven resource filtering.

Required new test coverage, in new files so publication can keep test additions path-separate from mechanical migration edits:

1. `core/src/test/java/io/github/dp3510/core/PublicCoordinatesTest.java`
   - Assert core public classes are in the `io.github.dp3510.core.*` package tree.
   - Assert the Jackson `ObjectMapper` type used by the public API belongs to `tools.jackson.databind`.
   - Assert the migrated Tomcat factory type belongs to `org.springframework.boot.tomcat.servlet`.
   - Purpose: fail if a future dependency or import regression silently returns to Jackson 2 or the Boot 3 factory package.
2. `core/src/test/java/io/github/dp3510/core/setters/SslSetterBoot4ContractTest.java`
   - Configure dummy non-secret keystore/truststore values and passwords through the existing test pattern.
   - Assert `factory.getPort()` receives `APP_PORT`.
   - Assert SSL enabled state, key store path/type/alias, trust store path/type, enabled protocol, and mTLS client-auth behavior are applied by `SslSetter` under Boot 4.
   - Purpose: verify behavior of the Boot 4 relocated factory rather than compilation alone.

Existing tests must be mechanically migrated to new imports/package declarations in the dependency/rename steps; those mechanical edits are not counted as new coverage.

Pre-addition targeted migration command after `impl-08` and before the new contract test classes exist:

```bash
cd /home/main/Projects/Repositories/own/sdks/core
mvn -B -ntp -f core/pom.xml -Dtest=SslSetterTest,NetworkSecretsLoaderTest,ExceptionDiagnosticsTest test
```

Post-addition targeted migration regression command after `tests-01`:

```bash
cd /home/main/Projects/Repositories/own/sdks/core
mvn -B -ntp -f core/pom.xml -Dtest=PublicCoordinatesTest,SslSetterBoot4ContractTest,SslSetterTest,NetworkSecretsLoaderTest,ExceptionDiagnosticsTest test
```

These `-Dtest` narrowings are not separately documented in the repository; they are standard Maven Surefire uses of the evidenced Maven build infrastructure. They are supplementary. The required authoritative command remains full `mvn -B -ntp -f core/pom.xml clean verify`.

### 3.10 V-CONSUMER — consumer-example verification

The canonical compilable consumer location is `expl/consumer-maven`. `examples/basic-consumer` is superseded and must not be created. Research found no compilable consumer example (`core-current-state.md:459-463`), so this is a new binary-consumption proof with its own small Maven project because the repository has no aggregator POM.

Required verification shape after core has been installed locally:

```bash
cd /home/main/Projects/Repositories/own/sdks/core
mvn -B -ntp -f core/pom.xml clean install
mkdir -p core/target/verification
mvn -B -ntp -f expl/consumer-maven/pom.xml clean verify
mvn -B -ntp -f expl/consumer-maven/pom.xml dependency:tree -DoutputFile=/home/main/Projects/Repositories/own/sdks/core/core/target/verification/consumer-maven-dependency-tree.txt
```

The second and third consumer commands are proposed new-example commands rather than existing repository evidence, because the example does not yet exist. They use the same Maven lifecycle pattern already evidenced for the core project.

Consumer acceptance:

1. The example depends on `io.github.dp-3510:core:1.5.0-SNAPSHOT`.
2. Its dependency tree contains exactly that new core coordinate and no `DP-3510-frameworks:core`.
3. Its Java example imports `io.github.dp3510.core.*`, not old unqualified `core.*` package names.
4. `consumer-maven/src/test/java/consumer_example/CoreBootstrapConsumerTest.java` performs the minimal zero-environment bootstrap through an injected in-memory environment and asserts `ProcessingResult.getSuccess()`.
5. The consumer Maven project uses the researched JUnit `6.1.3`/Surefire `3.6.1` test shape so `clean verify` executes the test.
6. It does not require Vault, Spring, MongoDB, real secrets, or a host-specific path.
7. The example's verification output demonstrates that the built artifact is consumable as a binary dependency, not merely as source in the same reactor.

### 3.11 V-RELEASE — unsigned artifact/release-shape dry run without secrets

Real publication is prohibited. The purpose of this dry run is to validate that the release profile can produce the required artifact shape and that the Central plugin can create a local bundle without uploading it. It deliberately uses a temporary copied POM inside ignored `core/target/`; the production POM and production version remain unchanged.

Safety properties:

1. The production `core/pom.xml` is copied before modification; the real POM is never edited by the dry run.
2. The copied POM changes `1.5.0-SNAPSHOT` to `1.5.0` only to exercise release, not snapshot, behavior.
3. `<skipUpload>true</skipUpload>` is injected only into the copied POM's Central plugin configuration.
4. An empty temporary Maven settings file contains no `central` server credentials.
5. `-Dgpg.skip=true` avoids all secret/key use. Signatures are therefore intentionally absent and remain an unverified manual requirement.
6. `-Dmaven.install.skip=true` prevents the fake non-snapshot dry-run artifact from polluting the local Maven repository.
7. `deploy` is used only because the Central Publishing plugin's bundle creation hooks into the deploy phase. The copied `skipUpload` configuration and empty settings are layered controls against real upload.
8. The copied POM also points `centralBaseUrl` at a non-service loopback endpoint as defense in depth. If `skipUpload` ever regressed or was ignored, the plugin must not be able to reach the real Central endpoint using this copied configuration.
9. Before the copied-project deploy, the plugin descriptor must prove that the configured plugin version actually exposes `skipUpload`. If the preflight does not prove it, the deploy command must not run.
10. Because the safety controls are inside the copied POM, the dry-run bundle is not byte-identical to a future real release bundle: its bundled POM will contain dry-run-only `skipUpload` and loopback `centralBaseUrl` plugin configuration. The dry run validates artifact layout, metadata shape, and bundle construction only; it is not an uploadable release artifact.

Command block:

```bash
cd /home/main/Projects/Repositories/own/sdks/core
rm -rf core/target/release-dry-run-project core/target/release-dry-run-settings.xml
mkdir -p core/target/release-dry-run-project
cp core/pom.xml core/target/release-dry-run-project/pom.xml
cp -R core/src core/target/release-dry-run-project/src
cat > core/target/release-dry-run-settings.xml <<'EOF'
<settings xmlns="http://maven.apache.org/SETTINGS/1.0.0"
          xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
          xsi:schemaLocation="http://maven.apache.org/SETTINGS/1.0.0 https://maven.apache.org/xsd/settings-1.0.0.xsd">
</settings>
EOF
python3 - <<'PY'
from pathlib import Path
import xml.etree.ElementTree as ET

pom = Path("core/target/release-dry-run-project/pom.xml")
text = pom.read_text()
old_version = "<version>1.5.0-SNAPSHOT</version>"
if text.count(old_version) != 1:
    raise SystemExit("copied POM does not contain exactly one expected project version")
text = text.replace(old_version, "<version>1.5.0</version>", 1)
needle = "<publishingServerId>central</publishingServerId>"
if needle not in text:
    raise SystemExit("copied POM does not contain the Central publishing server id")
if "<skipUpload>" in text:
    raise SystemExit("copied POM already contains skipUpload; inspect and adapt the dry run explicitly")
text = text.replace(needle, needle + "\n            <skipUpload>true</skipUpload>", 1)
if "<centralBaseUrl>" in text:
    raise SystemExit("copied POM already contains centralBaseUrl; inspect and adapt the dry run explicitly")
text = text.replace(needle, needle + "\n            <centralBaseUrl>https://127.0.0.1:9</centralBaseUrl>", 1)
pom.write_text(text)

root = ET.fromstring(text)
ns = {"m": "http://maven.apache.org/POM/4.0.0"}
coordinate = ""
for plugin in root.findall(".//m:plugin", ns):
    artifact = plugin.findtext("m:artifactId", default="", namespaces=ns)
    if artifact != "central-publishing-maven-plugin":
        continue
    group = plugin.findtext("m:groupId", default="", namespaces=ns)
    version = plugin.findtext("m:version", default="", namespaces=ns)
    if group and version:
        coordinate = group + ":" + artifact + ":" + version
        break
if not coordinate:
    raise SystemExit("copied POM does not declare a versioned central-publishing-maven-plugin")
Path("core/target/release-dry-run-plugin-coordinate.txt").write_text(coordinate + "\n")
PY
central_plugin_coordinate=$(cat core/target/release-dry-run-plugin-coordinate.txt)
mvn -B -ntp \
    -s core/target/release-dry-run-settings.xml \
    dependency:get \
    -Dartifact="$central_plugin_coordinate" 2>&1 | tee core/target/release-dry-run-plugin-resolve.log
resolve_status=${PIPESTATUS[0]}
if [ "$resolve_status" -ne 0 ]; then
    echo 'ERROR: Central plugin resolution failed; deploy is forbidden'
    exit 1
fi
python3 - "$central_plugin_coordinate" <<'PY'
from pathlib import Path
import sys
import zipfile
import xml.etree.ElementTree as ET

coordinate = sys.argv[1]
parts = coordinate.split(":")
if len(parts) < 3:
    raise SystemExit("cannot parse Central plugin coordinate")
group, artifact, version = parts[0], parts[1], parts[2]
jar = Path.home() / ".m2" / "repository" / Path(group.replace(".", "/")) / artifact / version / (artifact + "-" + version + ".jar")
if not jar.is_file():
    raise SystemExit("resolved Central plugin jar is missing: " + str(jar))
with zipfile.ZipFile(jar) as zf:
    descriptor = zf.read("META-INF/maven/plugin.xml")
root = ET.fromstring(descriptor)
publish_mojo = None
for mojo in root.findall(".//mojo"):
    if mojo.findtext("goal") == "publish":
        publish_mojo = mojo
        break
if publish_mojo is None:
    raise SystemExit("Central plugin descriptor has no publish mojo")
parameter_names = set()
for parameter in publish_mojo.findall("./parameters/parameter"):
    name = parameter.findtext("name")
    if name:
        parameter_names.add(name)
missing = sorted({"skipUpload", "centralBaseUrl"} - parameter_names)
if missing:
    raise SystemExit("Central plugin publish mojo misses required structural parameters: " + ", ".join(missing))
print("CENTRAL_PLUGIN_DESCRIPTOR_PARAMETERS_OK")
PY
descriptor_status=$?
if [ "$descriptor_status" -ne 0 ]; then
    echo 'ERROR: structural Central plugin descriptor preflight failed; deploy is forbidden'
    exit 1
fi
python3 - <<'PY'
import xml.etree.ElementTree as ET

ns = {"m": "http://maven.apache.org/POM/4.0.0"}
root = ET.parse("core/target/release-dry-run-project/pom.xml").getroot()
found = False
for plugin in root.findall(".//m:plugin", ns):
    if plugin.findtext("m:artifactId", default="", namespaces=ns) != "central-publishing-maven-plugin":
        continue
    skip = plugin.findtext(".//m:skipUpload", default="", namespaces=ns)
    base = plugin.findtext(".//m:centralBaseUrl", default="", namespaces=ns)
    if skip == "true" and base == "https://127.0.0.1:9":
        found = True
        break
if not found:
    raise SystemExit("copied POM lacks structural skipUpload=true and loopback centralBaseUrl configuration")
print("COPIED_POM_SAFETY_CONFIG_OK")
PY
copied_pom_status=$?
if [ "$copied_pom_status" -ne 0 ]; then
    echo 'ERROR: copied POM safety configuration preflight failed; deploy is forbidden'
    exit 1
fi
mvn -B -ntp \
    -s core/target/release-dry-run-settings.xml \
    -f core/target/release-dry-run-project/pom.xml \
    -Prelease \
    -Dgpg.skip=true \
    -Dmaven.install.skip=true \
    -DskipUpload=true \
    -DcentralBaseUrl=https://127.0.0.1:9 \
    clean deploy 2>&1 | tee core/target/release-dry-run-deploy.log
deploy_status=${PIPESTATUS[0]}
if [ "$deploy_status" -ne 0 ]; then
    echo 'ERROR: copied-project release dry run failed'
    exit 1
fi
if grep -Eiq 'Uploaded bundle|Going to upload' core/target/release-dry-run-deploy.log; then
    echo 'ERROR: dry-run log indicates an upload attempt'
    exit 1
fi
if grep -q '<skipUpload>' core/pom.xml || grep -q '<centralBaseUrl>' core/pom.xml || grep -q '<version>1.5.0</version>' core/pom.xml; then
    echo 'ERROR: production POM contains dry-run-only release mutation'
    exit 1
fi
```

The preflight extracts the exact versioned Central plugin coordinate from the copied POM rather than assuming a hard-coded plugin version. It resolves that exact plugin, parses `META-INF/maven/plugin.xml` structurally, and requires the `publish` mojo to declare parameters named `skipUpload` and `centralBaseUrl`; plain substring matches in free-form help output are not sufficient. It also parses the copied POM and requires the Central plugin configuration to contain `skipUpload=true` and the loopback `centralBaseUrl` before deploy. If this structural evidence cannot be produced, the dry-run deploy is an escalation gate and must not run.

Artifact-shape inspection:

```bash
cd /home/main/Projects/Repositories/own/sdks/core
python3 - <<'PY'
from pathlib import Path
import zipfile
import xml.etree.ElementTree as ET

root = Path("core/target/release-dry-run-project/target")
required_files = [
    root / "core-1.5.0.jar",
    root / "core-1.5.0-sources.jar",
    root / "core-1.5.0-javadoc.jar",
]
missing_files = [str(p) for p in required_files if not p.is_file()]
if missing_files:
    raise SystemExit("missing release artifacts: " + ", ".join(missing_files))

with zipfile.ZipFile(root / "core-1.5.0.jar") as jar:
    names = jar.namelist()
    old_package_entries = [n for n in names if n.startswith("core/") and n.endswith(".class")]
    new_package_entries = [n for n in names if n.startswith("io/github/dp3510/core/") and n.endswith(".class")]
    if old_package_entries:
        raise SystemExit("old core/ package class entries remain in jar")
    if not new_package_entries:
        raise SystemExit("new io/github/dp3510/core package class entries missing from jar")
    manifest = jar.read("META-INF/MANIFEST.MF").decode("utf-8", "replace")
    module_lines = [line for line in manifest.splitlines() if line.startswith("Automatic-Module-Name:")]
    print("MANIFEST_MODULE_LINES=" + str(len(module_lines)))
    if len(module_lines) != 1:
        raise SystemExit("expected exactly one Automatic-Module-Name manifest entry")
    if module_lines[0].strip() != "Automatic-Module-Name: io.github.dp3510.core":
        raise SystemExit("wrong Automatic-Module-Name manifest value: " + module_lines[0].strip())

with zipfile.ZipFile(root / "core-1.5.0-sources.jar") as sources_jar:
    source_names = sources_jar.namelist()
    old_source_entries = [n for n in source_names if n.startswith("core/") and n.endswith(".java")]
    new_source_entries = [n for n in source_names if n.startswith("io/github/dp3510/core/") and n.endswith(".java")]
    if old_source_entries:
        raise SystemExit("old core/ package source entries remain in sources jar")
    if not new_source_entries:
        raise SystemExit("new io/github/dp3510/core package source entries missing from sources jar")

bundle = root / "central-publishing" / "central-bundle.zip"
if not bundle.is_file():
    raise SystemExit("central bundle was not created")

base = "io/github/dp-3510/core/1.5.0/core-1.5.0"
artifact_names = [
    base + ".pom",
    base + ".jar",
    base + "-sources.jar",
    base + "-javadoc.jar",
]
required_names = []
for artifact in artifact_names:
    required_names.append(artifact)
    for checksum in (".md5", ".sha1", ".sha256", ".sha512"):
        required_names.append(artifact + checksum)

with zipfile.ZipFile(bundle) as zf:
    bundle_names = set(zf.namelist())
    missing = [name for name in required_names if name not in bundle_names]
    asc = sorted(name for name in bundle_names if name.endswith(".asc"))
    bundled_pom = zf.read(base + ".pom") if base + ".pom" in bundle_names else b""
    print(f"BUNDLE_FILE_COUNT={len(bundle_names)}")
    print(f"UNSIGNED_DRY_RUN_ASC_COUNT={len(asc)}")

if missing:
    raise SystemExit("central bundle is missing required unsigned artifact/checksum entries: " + ", ".join(missing))
if not bundled_pom:
    raise SystemExit("central bundle POM could not be read")

pom_root = ET.fromstring(bundled_pom)
ns = {"m": "http://maven.apache.org/POM/4.0.0"}

def pom_value(selector):
    node = pom_root.find(selector, ns)
    if node is None or node.text is None:
        return ""
    return node.text.strip()

expected_exact = {
    "m:groupId": "io.github.dp-3510",
    "m:artifactId": "core",
    "m:version": "1.5.0",
    "m:packaging": "jar",
}
required_nonempty = [
    "m:name",
    "m:description",
    "m:url",
    "m:licenses/m:license/m:name",
    "m:licenses/m:license/m:url",
    "m:developers/m:developer/m:name",
    "m:scm/m:connection",
    "m:scm/m:developerConnection",
    "m:scm/m:url",
]
problems = []
for selector, expected in expected_exact.items():
    actual = pom_value(selector)
    if actual != expected:
        problems.append(selector + " expected [" + expected + "] but got [" + actual + "]")
for selector in required_nonempty:
    if not pom_value(selector):
        problems.append(selector + " is missing or empty")
safety_exact = {
    ".//m:skipUpload": "true",
    ".//m:centralBaseUrl": "https://127.0.0.1:9",
}
for selector, expected in safety_exact.items():
    actual = pom_value(selector)
    if actual != expected:
        problems.append(selector + " expected [" + expected + "] but got [" + actual + "]")
if problems:
    raise SystemExit("bundled POM metadata validation failed: " + "; ".join(problems))
print("BUNDLED_POM_METADATA_SHAPE_OK")
if asc:
    raise SystemExit("unexpected signatures found in a dry run that was supposed to skip GPG")

print("UNSIGNED_RELEASE_SHAPE_OK")
PY
```

Acceptance:

1. The plugin-descriptor preflight proves `skipUpload` and `centralBaseUrl` support before deploy and prints `CENTRAL_PLUGIN_DESCRIPTOR_PARAMETERS_OK` plus `COPIED_POM_SAFETY_CONFIG_OK`.
2. The copied-project deploy ends in `BUILD SUCCESS` without uploading, and the captured deploy log contains no `Going to upload` or `Uploaded bundle` line.
3. `UNSIGNED_RELEASE_SHAPE_OK` appears.
4. Main, sources, and Javadoc JARs exist.
5. The bundle contains the expected POM/JAR/sources/Javadoc entries plus `.md5`, `.sha1`, `.sha256`, and `.sha512` checksums.
6. `BUNDLED_POM_METADATA_SHAPE_OK` appears, proving the bundled non-snapshot POM has the expected coordinates and required metadata shape.
7. The main JAR contains `io/github/dp3510/core/` class entries and no top-level `core/` package class entries.
8. `.asc` files are absent only because this is an unsigned dry run; this absence is recorded as a known limitation, not as release readiness.
9. The manifest inspection must show exactly one `Automatic-Module-Name: io.github.dp3510.core` entry; absence is a failure because the master plan adopts it.

The Central plugin design/documentation for `skipUpload` is that it creates the bundle and stops before upload, leaving `target/central-publishing/central-bundle.zip` by default. A planning-time web re-check found the `0.12.0` release notes explicitly listing `feat: add skipUpload property to build the bundle without uploading it` (`https://github.com/sonatype-nexus-community/central-publishing-maven-plugin/releases`) and the Sonatype publishing guide documenting bundle checksum generation (`https://central.sonatype.org/publish/publish-portal-maven/`). The exact-version descriptor preflight, temporary explicit XML configuration, loopback `centralBaseUrl`, empty settings, and log inspection remain layered controls rather than reliance only on documentation or the command-line property.

### 3.12 What cannot be verified autonomously

These items must be documented as manual prerequisites or residual risks rather than falsely claimed as verified:

1. Central Portal ownership/verification of `io.github.dp-3510`.
2. Real GPG key availability, key correctness, key-server distribution, passphrase handling, and production `.asc` signatures.
3. Real Central upload validation, Portal acceptance, immutability behavior, and publication of a non-snapshot release.
4. GitHub repository visibility, branch protection, private vulnerability reporting enablement, and organization/account settings.
5. Windows/macOS terminal raw-mode and file-path behavior if CI remains Ubuntu-only.
6. Downstream SDK/infra-plane successful migration. Their source trees are read-only here, and their breakage is expected until their own initiatives.
7. The Spring component-scan runtime trap in infra-plane. It can be documented and statically checked later, but not fixed or runtime-verified in this core initiative.
8. HTTP wire compatibility between old/new SDK and infra-plane generations. Research infers schema compatibility, but no end-to-end cross-version test exists.
9. Whether every placeholder-looking value in env templates is definitively non-secret. Automated audit can avoid exposure and classify obvious values, but cannot prove a negative.
10. Whether external `1.x` consumers exist. This affects relocation/compatibility communication and cannot be proven locally.
11. Javadoc artifact existence can be verified; the usefulness of sparse generated Javadoc cannot be objectively verified by Maven.

## 4. Verification-centered step machine

The earlier compressed step machine in this planning input is superseded. The authoritative master-plan step order is the integrated 21-step sequence below. This section does not create a competing schedule; it maps each step to the stable verification anchors above and defines the evidence mechanism that keeps independent review step-scoped even though the user approved incremental local commits.

### 4.1 Mandatory step-evidence mechanism with incremental local commits

The orchestrator must create and maintain local-only evidence under `plan/oss-readiness-core/step-evidence/<step-id>/`. This tree is operational state, is excluded from publication with the rest of `plan/`, and must not contain secret values. The planner does not create it now.

For every step:

1. Before implementation, the orchestrator writes `paths.txt` containing the exact before/after path set expected from the approved step `touches` list, including paths that will be created or deleted.
2. Immediately before implementation, the orchestrator captures `before/` path-limited copies of every existing touched path and `before-manifest.txt` with path, type, and SHA-256 for files. Empty directories and absent paths are recorded explicitly.
3. The implementer performs only that step and records exact commands/results in `commands.log` or a copied terminal transcript. Secret values must never be copied into the log.
4. Immediately after acceptance, the orchestrator captures `after/` and `after-manifest.txt` using the same path set, plus `git-status.txt` and `untracked-files.txt`.
5. The orchestrator generates `step.diff` with a no-index recursive diff such as `git diff --no-index -- before after` or `diff -ruN before after`. A diff exit status of `1` means differences exist and is not itself a failure; other statuses are evidence-tool failures.
6. For the user-level files in `impl-01`, the same before/after copy mechanism is used, but copies live only inside the step evidence directory with encoded filenames. Generated plugin-cache files are not captured or edited.
7. Env-like files are a strict exception: never copy `.env`, `*.env`, `.env.example`, or `*.env.example` contents into step evidence and never generate content diffs that could expose values. Their evidence consists of exact path inventories, existence/type metadata, key-only controlled-audit output, value lengths/classifications, redaction statements, and reviewer inspection of the final placeholder-safe worktree state. If before-state content cannot be evidenced without exposure, that limitation is recorded rather than copying the value.
8. Fix rounds never overwrite prior evidence. Each fix gets `fix-NN/before`, `fix-NN/after`, `fix-NN/step.diff`, and its own command log, with the fix baseline being the previously reviewed state.
9. Reviewers receive the step ID, exact evidence directory, before/after manifests, `step.diff`, command log, and acceptance mapping. They must be able to review without reconstructing state from the cumulative worktree.
10. `STATUS.md` must later contain one row for every master-plan step, linking the step evidence and review state; the orchestrator maintains the STATUS rows/index. The planner must not edit `STATUS.md` during this revision.
11. If this mechanism cannot be preserved, execution stops for a user decision. The user approved incremental local commits, but those commits supplement rather than replace step-scoped evidence.

Because the package rename moves many files, path-limited before/after copies may be large but are still acceptable local evidence. They are confined to ignored/local `plan/` state and are never publication content.

### 4.2 Authoritative integrated order and verification mapping

| Order | Step | Stable verification/evidence anchor |
| ---: | --- | --- |
| 1 | `impl-00` strict-main baseline + `impr` | `## 2. Exact baseline-validation implementation step` |
| 2 | `impl-01` persistent WRITE/IMPL guidance | `### 3.6 V-STYLE` plus step evidence |
| 3 | `impl-02` four non-CRUD comments | `### 3.6 V-STYLE` |
| 4 | `impl-03` env/template hygiene | `### 3.7 V-ENV` no-value decision evidence, key-only audit, and safe-scan rules in `### 3.8 V-HYGIENE` |
| 5 | `impl-04` pure package+coordinate migration | `### 3.4 V-STATIC-PKG`, production-compile intermediate proof, full verify |
| 6 | `impl-05` Spring Boot migration | `### 3.5 V-STATIC-DEPS`, Boot dependency-tree proof, full verify |
| 7 | `impl-06` JUnit migration | `### 3.3 V-DEPS`, JUnit dependency-tree proof, full verify |
| 8 | `impl-07` Jackson migration | `### 7.3 Jackson CVE timing`, `### 3.5 V-STATIC-DEPS`, full verify |
| 9 | `impl-08` plugin modernization + JAR metadata | `### 3.3 V-DEPS`, manifest proof, full verify |
| 10 | `tests-01` migration contract tests | `### 3.9 Test additions required for package/Jackson/Spring migration` |
| 11 | `docs-01` contributor/style guidance | safe-scan rules in `### 3.8 V-HYGIENE` |
| 12 | `docs-02` security/community/CI + LICENSE/NOTICE verification | safe-scan rules, explicit CI gate decision |
| 13 | `docs-03` strict-main behavior/default docs | documentation review plus `### 3.8 V-HYGIENE` |
| 14 | `docs-04` strict-main file-logging docs | documentation review of exact source-verified matrix |
| 15 | `docs-05` coordinate/package/Spring docs sweep | `### 3.8 V-HYGIENE` corrected regexes |
| 16 | `docs-06` migration/platform/release framing | `### 3.12 What cannot be verified autonomously` |
| 17 | `expl-01` environment/Vault examples | `### 3.7 V-ENV` principles and safe-scan rules |
| 18 | `expl-02` downstream examples + canonical consumer | `### 3.10 V-CONSUMER` |
| 19 | `expl-03` EXPL operator guide | documentation review plus safe-scan rules |
| 20 | `tests-02` final non-release verification | `### 3.2 V-BUILD` through `### 3.10 V-CONSUMER` |
| 21 | `tests-03` unsigned release-shape dry run | `### 3.11 V-RELEASE` |

Dependency edges follow this order exactly. Work remains serialized in one cumulative worktree unless the orchestrator provides isolated worktrees and still preserves the evidence contract above.

## 5. Parallelizability and conflict domains

The authoritative execution default is serial. Logical disjointness does not override the step-evidence and independent-review requirements.

1. `impl-01`, `impl-03`, and CI/community documentation touch partly disjoint domains, but they may run in parallel only if the orchestrator uses isolated worktrees and preserves independent step evidence.
2. `impl-02` must wait for `impl-01`; both are complete before the package migration.
3. The pure package+coordinate migration must complete before Spring, JUnit, Jackson, and plugin modernization. Spring, JUnit, and Jackson proofs remain separate; plugin modernization is last so warnings-as-errors fallout is isolated.
4. Docs/EXPL steps are editorially separable after implementation facts are fixed, but shared documentation files and consistent coordinate/version facts make serial execution safer.
5. `tests-02` and `tests-03` are strictly serial final gates.

Even logically parallel steps should therefore be serialized unless isolated patch/worktree management is explicitly available. Parallelization is an optimization, not a requirement.

## 6. Publication plan

### 6.1 Publication constraints

1. Remote publication is the final pipeline stage only after explicit user approval; approved incremental local commits are part of execution, not remote publication.
2. Branch: `impr`, created strictly from fresh `origin/main` as described in section 2.
3. Incremental local commits are approved during implementation as logically separated stages complete. Commit creation remains local and does not authorize push, pull request, merge, tag, or deployment.
4. No synchronization with `main`, no merge into `main`, no pull request, and no Maven Central publication.
5. Push happens once at the very end, only after final verification, dry-run evidence, independent reviews, and explicit publication approval.
6. If `origin/main` advances during implementation, stop at the publication gate. Do not rebase/merge automatically; synchronization is a separate explicit user decision.
7. If `origin/impr` appears before push, stop and escalate. Do not force-push.
8. User-level persistent style-guide edits from `impl-01` are outside the repository and outside every local commit. Their before/after evidence must be recorded in `STATUS.md`; the publication operator must not attempt to commit or push those paths.

### 6.2 Plan-file exclusion controls

Refreshed baseline `origin/main` tracks exactly one legacy plan path: `plan/2026-12-08-file-logging-post-usage-corrections.md`. The current initiative plan tree is untracked local-only operational state. Publication must not use broad staging commands.

Mandatory policy:

1. The only permitted `plan/` change in any local commit is the exact deletion of `plan/2026-12-08-file-logging-post-usage-corrections.md` in the hygiene commit.
2. No initiative plan artifact, including `plan/oss-readiness-core/**` and step evidence, may be staged or committed.
3. No other `plan/` addition, modification, rename, or deletion is permitted.
4. If baseline or worktree evidence shows any other tracked `plan/` path, stop and reanalyze before publication work continues.

Forbidden staging commands:

```bash
git add .
git add -A
git commit -a
```

Required pre-staging inspection:

```bash
cd /home/main/Projects/Repositories/own/sdks/core
git status --short --branch
git ls-files --others --exclude-standard | sort
git diff --name-only
```

For every non-hygiene commit, the staged `plan/` surface must be empty:

```bash
if git diff --cached --name-status -- plan | grep -q .; then
    echo 'ERROR: a plan path is staged outside the hygiene commit'
    exit 1
fi
```

For the hygiene commit only, the staged `plan/` surface must be exactly the approved legacy-file deletion:

```bash
plan_entries="$(git diff --cached --name-status -- plan || true)"
expected_legacy_plan_entry="$(printf 'D\t%s' 'plan/2026-12-08-file-logging-post-usage-corrections.md')"
if [ "$plan_entries" != "$expected_legacy_plan_entry" ]; then
    echo 'ERROR: hygiene commit must stage exactly the approved legacy plan deletion and no other plan path'
    exit 1
fi
```

Required additional staged-file check before every commit:

```bash
if git diff --cached --name-only | grep -E '(^|/)target/'; then
    echo 'ERROR: build output is staged'
    exit 1
fi
if git diff --cached --name-status | grep -E '^A[[:space:]].*\.env$'; then
    echo 'ERROR: a newly added real .env file is staged; only .env.example templates may be added'
    exit 1
fi
git diff --cached --check
```

### 6.3 Executable incremental commit sequence

This is the single canonical commit table. It supersedes every older compressed ordering in this section and must match the master plan exactly. The user approved incremental local commits during execution; therefore responsible operators may create logically separated local commits on `impr` as approved stages complete. Each commit still requires the exact pathspec controls in section 6.2, step evidence, independent review, and separate final push approval.

Canonical order and messages:

1. `Corrected implementation section comments.`
   - paths: the three files containing exactly the four approved non-CRUD comment corrections.
2. `Hardened environment templates and repository hygiene.`
   - paths: `.gitignore`, `docker/java-21` hygiene outputs, and exactly the deletion of `plan/2026-12-08-file-logging-post-usage-corrections.md`.
   - excludes CI/Dependabot and documentation-only `.github` template edits.
3. `Renamed core Maven and Java coordinates.`
   - paths: the pure coordinate/package migration surface in `core/pom.xml`, `core/src/main/java`, and existing `core/src/test/java` files.
4. `Migrated Spring Boot integration.`
5. `Migrated JUnit dependency generation.`
6. `Migrated Jackson dependency generation.`
7. `Modernized Maven build plugins.`
8. `Added migration contract tests.`
   - paths: `core/src/test/java/io/github/dp3510/core/PublicCoordinatesTest.java`, `core/src/test/java/io/github/dp3510/core/setters/SslSetterBoot4ContractTest.java`.
9. `Added consumer and ecosystem examples.`
   - paths: `expl/` only. `examples/` is not part of the canonical output and must not be created or staged.
10. `Synchronized open-source documentation.`
    - paths: `README.md`, `CHANGELOG.md`, `docs/1.5.0`, `STYLE_GUIDE.md`, `CONTRIBUTING.md`, `SECURITY.md`, `CODE_OF_CONDUCT.md`, conditional small focused LICENSE and NOTICE corrections only when docs-02 verification proves one is needed, `RELEASING.md`, and documentation-only issue/PR template changes. If verification proves no correction is needed, neither LICENSE nor NOTICE is staged.
11. `Hardened continuous integration workflow.`
    - paths: `.github/workflows/ci.yml` and Dependabot-only changes if present.

Operators must inspect the cached file list before every commit and adjust explicit pathspecs to the final master-plan outputs. No commit may include `plan/oss-readiness-core` or other local-only initiative plan artifacts. The only permitted `plan/` change in any local commit is the exact tracked legacy-file deletion listed in the hygiene commit.

### 6.4 Fallback commit split if incremental sequencing fails

If an implementation step cannot be committed incrementally because the user-approved ordering was violated or work became mixed, stop and escalate. Any corrective commit restructuring requires explicit orchestrator/user approval. Operators must not silently reconstruct history, and every corrective path must still exclude all local-only initiative plan artifacts.

### 6.5 Push point and evidence recording

Before push:

```bash
cd /home/main/Projects/Repositories/own/sdks/core
git fetch origin
printf 'current-branch '
git branch --show-current
printf 'origin/main '
git rev-parse origin/main
git merge-base --is-ancestor origin/main HEAD && echo 'PUSH_BASE_ANCESTOR_OK'
git status --short --branch
git log --oneline origin/main..HEAD
git diff --check
python3 - <<'PY'
from pathlib import Path
import re

sources = []
decision_file = Path("plan/oss-readiness-core/decisions/git-history-publication-privacy.md")
if decision_file.is_file():
    sources.append((str(decision_file), decision_file.read_text()))
status_file = Path("plan/oss-readiness-core/STATUS.md")
if status_file.is_file():
    sources.append((str(status_file), status_file.read_text()))

patterns = [
    r"^decision-id:\s*GIT-HISTORY-PUBLICATION-PRIVACY\s*$",
    r"^decision-date:\s*\d{4}-\d{2}-\d{2}\s*$",
    r"^decided-by:\s*\S+.*$",
    r"^chosen-strategy:\s*(publish-existing-history-after-current-file-sanitization|fresh-public-repository|sanitize-history-before-publication)\s*$",
    r"^current-file-sanitization-required:\s*yes\s*$",
    r"^secret-values-included:\s*no\s*$",
]
for source, content in sources:
    if all(re.search(pattern, content, re.MULTILINE) for pattern in patterns):
        print("GIT_HISTORY_PRIVACY_DECISION_EVIDENCE_OK")
        break
else:
    raise SystemExit("missing valid no-value git-history/publication-privacy decision evidence")
PY
```

Gate checks:

1. Current branch is `impr`.
2. No tracked modification or unintended untracked publication candidate remains after the intended commits. Untracked `plan/` operational files may remain locally, but the publication operator must list them in the final evidence and confirm that none are staged; ignored build output is not publication content.
3. `PUSH_BASE_ANCESTOR_OK` appears. If `origin/main` advanced, the user must explicitly approve the synchronization/rebase decision before push; the implementer must not silently synchronize.
4. `origin/impr` did not already exist unless its use was explicitly approved.
5. Final verification and release dry-run evidence is present in `STATUS.md`.
6. Every implemented step has independent review approval.
7. `GIT_HISTORY_PRIVACY_DECISION_EVIDENCE_OK` appears, proving that the required no-value maintainer decision evidence exists in the decision file or `STATUS.md`; absence or an unrecognized strategy stops the push.

Only then:

```bash
git push -u origin impr
```

After push, record in `STATUS.md`:

1. Branch name.
2. Commit hashes and subjects in order.
3. Push result/output summary.
4. Final verification evidence references.
5. Explicit statement that no pull request was opened and no Maven Central deployment/upload occurred.
6. If the approved workflow triggers on `impr`, the post-push workflow run URL/status when available; if it does not trigger on `impr`, record that remote CI execution is intentionally not part of the evidence.

## 7. Risk gates and rollback/escalation strategy

### 7.1 Baseline build failure

Gate: B4 must pass before migration.

Response: stop and escalate. Do not copy or cherry-pick feature-branch corrections. Do not start package or dependency migration on a red baseline.

### 7.2 Unresolved Central namespace

Gate: `io.github.dp-3510` cannot be autonomously verified as owned in the Central Portal.

Response: implementation may use the confirmed coordinate direction because no real publication occurs, but documentation must not claim the namespace is verified. Before any future real release, a human maintainer must verify the namespace in the Portal. If the Portal shows a different namespace, stop and escalate because coordinates/docs must change before release guidance can be considered ready.

### 7.3 Jackson CVE timing

Gate: immediately before `impl-07`, recheck whether a fixed GA Jackson `3.1.10+`, `3.3.1+`, or a Spring Boot patch release has superseded the research recommendation. Record the checked sources, check date, available fixed versions, and chosen target in `STATUS.md` before editing the dependency POM.

Response:

1. Default remains Boot `4.2.0`-managed Jackson `3.1.8` for controlled alignment if no fixed GA exists.
2. Do not silently override to `3.1.9` or `3.3.0`.
3. If a patched GA or Boot patch is available, the orchestrator must decide whether the approved plan target changes and record the decision before implementation.
4. If vulnerability applicability to the simple `readTree`/`JsonNode` usage remains unclear, document the residual risk rather than overstating safety.

### 7.4 Tracked env templates

Gate: V-ENV must exit zero without exposing values.

Response:

1. `REVIEW-REQUIRED` entries stop the readiness gate.
2. Real-secret suspicion requires immediate escalation and no printing/copying of the value.
3. If real secrets exist in tracked history, working-tree replacement does not make publication safe; rotation/history remediation is a user decision.
4. The `.env` versus `.env.example` remediation layout decision and the exact no-value git-history/publication-privacy decision evidence must both be recorded before `impl-03`, not deferred to `impl-04` or final publication.

### 7.5 Wrong merge boundary

Gate: B1/B2 must prove strict fresh `origin/main` ancestry and branch equality.

Response: stop on advanced `origin/main`, existing divergent `impr`, or unexpected feature markers. Re-run delta research or ask the user; do not silently synchronize.

### 7.6 Package rename incomplete

Gate: V-STATIC-PKG hard checks and package-count checks must pass before dependency migration.

Response: return the step to the responsible implementer. Pay special attention to `CallerUtil` literals, moved test packages, and fully qualified strings because ordinary import rewrites do not catch them.

### 7.7 Dependency migration regression

Gate: V-STATIC-DEPS, V-DEPS, targeted tests, and full verify must pass.

Response: failures return to the dependency implementer. Because `-Werror` is enabled, warnings are build-blocking and must be fixed rather than suppressed unless the user explicitly approves a suppression.

### 7.8 Downstream breakage expected

Gate: downstream repositories are not modified or built in this initiative.

Response: document expected breakage and migration inventory. Do not treat unmodified downstream compile failure as a core failure, and do not use it as a reason to weaken the core rename. The later SDK/infra-plane initiatives own downstream migration verification, especially the Spring scan string.

### 7.9 Mixed old/new core runtime risk

Gate: docs and consumer examples must warn against putting `DP-3510-frameworks:core` and `io.github.dp-3510:core` on the same classpath.

Response: if dependency inspection ever shows both artifacts in the consumer example, fail verification. Because packages differ, the copies can coexist and create separate static `ModuleManager` runtimes rather than a harmless duplicate-class error.

### 7.10 Snapshot version cannot be a Central release

Gate: production version remains `1.5.0-SNAPSHOT` by user decision.

Response: never represent the repository as release-published. The unsigned release-shape dry run uses only a temporary copied POM. A future real release requires an explicit maintainer decision to use a non-snapshot version, real signing material, Central credentials, and a real publication command.

### 7.11 Central plugin dry-run feature availability

Gate: the exact configured `central-publishing-maven-plugin` version must expose `skipUpload` and `centralBaseUrl` in the descriptor preflight before any copied-project `deploy` command runs.

Response: if either parameter is absent or the descriptor command fails, stop. Do not run the deploy probe, because an ignored `skipUpload` parameter could otherwise turn the dry run into an upload attempt. The master plan must either re-verify and approve a plugin version that supports local bundle creation without upload or replace this release-shape verification with an explicitly non-Central local artifact inspection. The loopback endpoint and empty settings remain mandatory layered controls even when the descriptor supports the parameters.

### 7.12 Step-scoped review evidence with incremental local commits

Gate: every implemented step must have independent review evidence tied to the concrete step-evidence mechanism in section 4.1. A final cumulative diff, a commit list, or commit contents alone are not sufficient evidence for accepting individual steps.

Response: if the orchestrator cannot preserve step-scoped before/after snapshots, manifests, patches, untracked-file lists, command logs, and fix-round diffs even with the approved incremental-local-commit workflow, stop and escalate. The user must explicitly approve any alternative patch/evidence mechanism. Do not weaken the independent-review invariant and do not improvise partial staging merely to reconstruct history.

### 7.13 Rollback before a step is committed

When the failed work is still uncommitted, rollback must be path-scoped and immutable-baseline-scoped:

1. `impl-00` must record the exact immutable baseline commit hash as `RECORDED_BASE_SHA` in `STATUS.md` and step evidence.
2. For tracked files, use `git restore --source=<recorded-base-sha> --worktree -- <explicit paths>` only after confirming those paths belong to the failed initiative step.
3. Never use moving `origin/main` as the rollback source. If `origin/main` advanced, rollback still targets the recorded immutable baseline, not the newer unresearched state.
4. For initiative-created untracked files/directories, remove only explicit approved paths after reviewer/orchestrator confirmation.
5. Never run broad `git reset --hard` or `git clean -fd`; either could destroy the untracked `plan/` tree, step evidence, or unrelated user work.
6. If the failed work overlaps earlier committed steps or rollback complexity is high, stop and use the escalation rule in section 7.14 rather than improvising.

### 7.14 Rollback after any approved incremental local commit but before push

Approved incremental local commits may exist during implementation. No reset, revert, rebase, or branch mutation is authorized merely by this plan. If a problem is discovered in any local commit before push, stop and ask the user/orchestrator for an exact corrective action. Never force-push.

### 7.15 Rollback after push

No branch mutation, revert, reset, or PR is authorized unless the user explicitly requests that exact action. Escalate with evidence and proposed options.

## 8. Cost estimation

This estimate covers post-approval execution, independent review, verification, evidence management, and publication operation. It excludes already performed research/planning/critique sessions, user waiting time, and downstream-repository initiatives.

The authoritative master plan now has 21 steps:

- 9 implementation/baseline steps: `impl-00` through `impl-08`;
- 6 documentation steps: `docs-01` through `docs-06`;
- 3 EXPL steps: `expl-01` through `expl-03`;
- 3 test/verification steps: `tests-01` through `tests-03`.

Approximate subagent session cost under the pipeline invariant that implemented steps receive independent review:

| Session type | Approximate count | Notes |
| --- | ---: | --- |
| Step implementer/operator sessions | 21 | One per authoritative step, including final verification gates. |
| Independent review sessions | 20-21 | One per implementation/docs/expl/test step; final gates may combine review only if the orchestrator explicitly preserves independence. |
| Step-evidence capture/curation sessions | 2-4 | Before/after path snapshots, manifests, no-index diffs, untracked-file lists, command logs, and fix-round evidence. |
| Publication operator/review sessions | 2 | Commit split, staged-file checks, push operation, and independent publication evidence review after explicit approval. |
| **Total estimated subagent sessions before rework** | **45-48** | Serial execution with approved incremental local commits. |

A prudent budget including escalation, failed-review rework, env-history decisions, dependency surprises, and evidence repair is **50-55 subagent sessions**. The earlier compressed 16-step estimate and any 28-32 session estimate are superseded. Wall-clock parallelism is possible only with isolated worktrees and does not remove independent-review or evidence-capture cost.

Additional cost risks:

1. Env-template remediation may escalate if real secrets or host-specific operational values are found.
2. Dependency migration may expand if Boot 4/Jackson 3 compilation exposes undocumented behavioral differences.
3. Any `origin/main` advancement requires fresh delta research and invalidates part of the baseline cost.
4. The file-logging documentation step may expand if strict-main source behavior and existing docs diverge more than expected.
5. Plugin modernization may require minimal warning corrections under `-Werror`.

## 9. Open questions and assumptions for master-plan integration

Open questions that remain user/external gates:

1. `plan/` remains local-only operational state by confirmed user decision. The tracked legacy file `plan/2026-12-08-file-logging-post-usage-corrections.md` is removed from the public tree, and that exact deletion is the only permitted `plan/` publication change.
2. May existing Git history be published as-is after current-file sanitization, or does the maintainer require a fresh public repository/history-sanitization strategy? The answer must be recorded before `impl-03` using the exact no-value decision evidence in section 3.7; agents must not scan or print historical secret values.
3. Exact approved `.env` versus `.env.example` template layout and ignore-rule design.
4. Whether CI should trigger on internal purpose branches such as `impr`, or whether local verification plus the existing public trigger model is the desired public contract.
5. Who refreshes or regenerates plugin-cache style-rule copies after the two approved persistent guidance files are edited, and when?
6. Exact platform-support claim beyond Linux-verified CI; macOS remains unverified/non-claimed.
7. Whether Central namespace ownership can be confirmed by the user before docs use verified language.
8. Whether old artifacts were ever publicly distributed, determining whether relocation guidance is merely explanatory or operationally required.
9. Whether the Maven support contract remains floor `[3.8,)` with newer Maven merely tested, or whether documentation/enforcement should move toward the researched Maven `3.10.2` line.
10. Jackson security-patch state at execution time and whether any target adjustment is approved.
11. Incremental local commits are approved and are the canonical execution shape; final push remains separately approval-gated. Any corrective commit restructuring requires explicit orchestrator/user approval.

Resolved master-plan integration decisions, no longer open here:

1. `Automatic-Module-Name: io.github.dp3510.core` is adopted and required in artifact inspection.
2. `expl/consumer-maven` is the single canonical consumer location; `examples/basic-consumer` is superseded and must not be created.
3. Broad lambda/enhanced-for/import-header/style remediation is out of scope unless needed to compile. The approved style migration is only the persistent WRITE/IMPL rule plus the four non-CRUD comments.
4. The pure package+coordinate migration precedes Spring/JUnit/Jackson migration, and general plugin modernization/JAR metadata comes after those dependency gates.

Assumptions made only for verification:

1. ArtifactId remains `core`.
2. Package mapping is exactly `core.*` -> `io.github.dp3510.core.*`.
3. The initial dependency target is Spring Boot `4.2.0` with Boot-managed Jackson `3.1.8`, subject only to the Jackson CVE gate.
4. No real publication, tag, pull request, or merge is part of this initiative.
