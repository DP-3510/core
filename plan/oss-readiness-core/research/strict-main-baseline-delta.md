# Strict `main` baseline delta — oss-readiness-core

- initiative: `oss-readiness-core`
- research date: 2026-12-09
- target repository: `/home/main/Projects/Repositories/own/sdks/core`
- authorized downstream evidence repositories:
  - `/home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk`
  - `/home/main/Projects/Repositories/own/apps/infra-plane`

## 1. Mandate and scope

Compare the user-approved strict latest-`main` implementation baseline with the currently checked-out feature branches that earlier researchers inspected. Earlier artifacts are architecturally useful but branch-sensitive facts must be discounted or revalidated before implementation.

No `.env` or secret-file contents were read. No repository state was changed. The first researcher pass could inspect only plaintext git metadata; the orchestrator subsequently ran the required read-only git validation commands in core, and those results are recorded here.

## 2. Core strict-main facts confirmed by command-capable validation

### 2.1 Branch and merge boundary

Current core checkout:

- branch: `feature/core-1.5.0-runtime-logging-output`
- feature tip: `e41b8d527ad4e0484263bd65b245affe0763140d`
- local `origin/main`: `40961ac60efb23ea19f0dd2ff2c47c0b827a7d8e`
- local `main`: `775e5773a1f647ff980b3c7fbd73e681db157db1` and is stale relative to `origin/main`

Command evidence:

```text
git show --no-patch --format='commit=%H%nparents=%P%nsubject=%s' origin/main
commit=40961ac60efb23ea19f0dd2ff2c47c0b827a7d8e
parents=1170bd318bc55325224397ef1bc40b10d82f127d 2c246531d02e51877102f66188b6bfe70d4d575d
subject=Merge pull request #15 from DP-3510/feature/core-1.5.0-runtime-logging-output
```

```text
git merge-base origin/main feature/core-1.5.0-runtime-logging-output
2c246531d02e51877102f66188b6bfe70d4d575d
```

```text
git diff --name-status origin/main 2c246531d02e51877102f66188b6bfe70d4d575d
# no output
```

Conclusion: strict `origin/main` already contains the core runtime-output/file-logging work exactly through commit `2c246531d02e51877102f66188b6bfe70d4d575d`. The strict-main/feature delta is limited to the six post-merge file-logging correction commits:

1. `f0edafae3a137fff82285e8484bb44393e03e672` — Fixed file logging update after partial configuration rebuild.
2. `18966c1eb552dda26ed620d3692a840358077034` — Simplified file logging run folder naming.
3. `46cde32dff609831ac61b57f8261d78d7b260b7b` — Added MIXED file logging mode.
4. `bb04b686897f8a9be92cbfda9881a3cbfcc43bcc` — Covered file logging corrections with tests.
5. `ee50ccafdad6859dd40ff32f278b11aa4d69c576` — Documented file logging corrections.
6. `e41b8d527ad4e0484263bd65b245affe0763140d` — Updated file logging configuration template.

### 2.2 Exact core direct diff

Command:

```bash
git diff --name-status origin/main HEAD
```

Output:

```text
M   CHANGELOG.md
M   core/src/main/java/core/builders/env/configurations/FileLoggingConfigurationsBuilder.java
M   core/src/main/java/core/configs/FileLoggingConfigurations.java
M   core/src/main/java/core/terminal/available_commands/configurations_secrets_managment/BuildConfigurationsModulesCommand.java
M   core/src/main/java/core/tools/debugging/FileLogSink.java
M   core/src/main/java/core/tools/debugging/FileLoggingController.java
M   core/src/test/java/core/builders/env/configurations/ConfigurationsDefaultsTest.java
M   core/src/test/java/core/tools/debugging/FileLoggingIntegrationTest.java
A   core/src/test/java/core/tools/debugging/FileLoggingRebuildIntegrationTest.java
M   docker/java-21/core-env/debugging.env
M   docs/1.5.0/arguments/README.md
M   docs/1.5.0/components/FileLogging.md
M   docs/1.5.0/getting-started.md
M   docs/1.5.0/usage/logging-and-diagnostics.md
A   plan/2026-12-08-file-logging-post-usage-corrections.md
```

Therefore these research facts are feature-only and must not be assumed in the strict-main implementation baseline:

- `MIXED` file-logging mode;
- literal `<run>` active folder plus date/index archive naming;
- rebuild behavior fixed after partial configuration failure;
- `FileLoggingRebuildIntegrationTest` and correction-specific test expectations;
- correction-specific documentation in the listed docs/CHANGELOG files;
- updated `docker/java-21/core-env/debugging.env` file-logging template content;
- legacy plan file `plan/2026-12-08-file-logging-post-usage-corrections.md` as a tracked feature-branch addition.

Confirmed strict-main file-logging baseline includes only `ALL_IN_ONE` and `PER_TYPE`:

```text
git show origin/main:core/src/main/java/core/configs/FileLoggingConfigurations.java | grep 'MODE_'
public static final String MODE_ALL_IN_ONE = "ALL_IN_ONE";
public static final String MODE_PER_TYPE = "PER_TYPE";
this.FILE_LOGGING_MODE = MODE_ALL_IN_ONE;
```

### 2.3 Baseline-valid core facts

The following checked-out-tree facts are valid for strict `origin/main` because the merge boundary includes the pre-correction runtime-output work:

- nested Maven project at `core/pom.xml`;
- Maven coordinates `DP-3510-frameworks:core:1.5.0-SNAPSHOT` as visible in the working tree, subject to final baseline POM inspection after checkout;
- Java 21, Spring Boot BOM `3.5.11`, JUnit `5.12.2`, and the plugin inventory described in `external-dependencies.md`;
- package root `core.*` and the broad migration scale of 83 production files plus test files;
- runtime environment diagnostics, basic file logging, asynchronous terminal command control, strict output formatting, and core 1.5.0 documentation/deployment updates through `2c246531`;
- open-source hygiene files already exist in strict `main`.

Command evidence for hygiene presence in `origin/main`:

```text
present README.md
present CHANGELOG.md
present LICENSE
present NOTICE
present CONTRIBUTING.md
present CODE_OF_CONDUCT.md
present SECURITY.md
present .github/workflows/ci.yml
```

Confirmed exact `// WRITE` occurrences in `origin/main`:

```text
origin/main:core/src/main/java/core/terminal/tools/CommandInputStream.java:122:    // WRITE
origin/main:core/src/main/java/core/terminal/tools/ConsoleController.java:126:    // WRITE
origin/main:core/src/main/java/core/terminal/tools/ConsoleController.java:260:        // WRITE
origin/main:core/src/main/java/core/tools/Output.java:69:    // WRITE
```

Thus the style migration inventory remains accurate for strict `main`.

### 2.4 Plan and env tracking state

Command evidence:

```text
git ls-tree -r --name-only origin/main -- plan | wc -l
0
```

No `plan/` tree is tracked in core `origin/main`. The current initiative plan tree is local operational state and must not be swept into publication commits unless the user explicitly decides plans belong in the public repository.

Command evidence:

```text
git ls-tree -r --name-only origin/main | grep -E '(^|/)\.env$|\.env$' | wc -l
9
```

Nine `.env`/`*.env` paths are tracked in core `origin/main`. Their contents were not read. They correspond to the Docker env-template paths already enumerated in research. Because they are tracked, open-source readiness must include a secret-aware placeholder audit by an authorized implementer/reviewer. `.gitignore` does not protect real `.env` overrides.

## 3. SDK strict-main delta

The SDK feature branch was created exactly from current `origin/main` `0a7ec466a0f7fd635b1be4377c096e2f65f9039d`; therefore all six checked-out feature commits are definitely feature-only:

1. `9d579131df3178d3d8855362b532aae470988677` — Fixed infrastructure requests to fall back through available http clients.
2. `9aa5724ebc58adf27f8f7c0b02f96fd0473620ea` — Added http clients fallback regression tests.
3. `b509cf1375663048c4efaec475b54d3ebe5bc185` — Integrated the core runtime environment.
4. `bb5365250b8997ebe09c80c9d64c11dbd82983e2` — Improved SDK operational output formatting.
5. `e1cc10ea4fd405be79b7126a2d19a24441f1eb26` — Updated SDK 1.5.0 documentation and version.
6. `ab48d25bbe64c131a1b856cbbf6d96c9e4748024` — Expanded SDK usage documentation.

Consequences for core planning:

- SDK current `1.5.0-SNAPSHOT` version, core `1.5.0-SNAPSHOT` dependency, HTTP-client fallback implementation/tests, runtime-environment integration, strict-output adaptation, and `docs/1.5.0` content are feature-only evidence, not strict-main facts.
- Strict SDK baseline is likely the 1.4.5-era state and must be re-researched in the later SDK initiative.
- SDK hygiene files are nevertheless very likely already in strict `main` because the merged `feature/sdk-1.4.5` branch introduced project metadata, licensing files, and versioned documentation before the feature branch was created.
- The exact five CRUD endpoint `// WRITE` comments in `EndPointConfigurations.java` are expected baseline-valid but must be rechecked in the later initiative.

## 4. infra-plane strict-main delta

Evidence strongly suggests strict infra-plane `origin/main` `b2741394f7ce3d429b0c940bab0f94e8b4fcfb27` already includes the first six modernization commits through `a7906295ce916bd5583cc40487dcae4783e282f8`, while only the last two commits are feature-only:

1. `0d7f62db0d9ef2cefde00296f7419169734b2dd5` — Transferred on 1.5.0 core version.
2. `5f88d44b29dbe0a0f82a7259f77eca752fa08f8c` — Adapted terminal commands to core 1.5.0.

This parentage was not command-verified in the core initiative because infra-plane is a later target repository. It must be verified at the start of the infra-plane initiative.

Consequences for core planning:

- infra-plane current dependency on `core:1.5.0-SNAPSHOT` is likely feature-only; strict baseline likely uses core `1.4.5-SNAPSHOT`.
- terminal adaptation to core `1.5.0` is feature-only.
- most modernization facts may still be baseline-valid, but exact import counts are approximate scale evidence, not strict-main measurements.
- infra-plane lacks open-source hygiene files even in the feature branch: no LICENSE, NOTICE, CONTRIBUTING, CODE_OF_CONDUCT, SECURITY, CHANGELOG, docs tree, workflow, Docker template, or env template was found. That is a major later-initiative readiness gap independent of branch choice.

## 5. Implementation implications for planners

1. Treat strict core `origin/main` as the only implementation base. It already includes most runtime-output work; do not re-plan that work as new.
2. The six final file-logging corrections are excluded by the user's strict-main decision. Do not cherry-pick or copy them unless the user later explicitly approves synchronization.
3. Core open-source readiness should correct/synchronize existing hygiene files rather than create them from scratch.
4. The exact strict-main test count may differ from the feature-tree count of 22 classes/109 tests because correction tests are excluded. Validate after checkout.
5. The style migration inventory is confirmed exact for strict core `main`: four non-CRUD `// WRITE` comments in three files.
6. The tracked env templates require a placeholder/secrets audit before the repository is considered public-ready.
7. The initiative plan tree itself is not tracked in `origin/main`; publication commits must not use broad `git add .` and must decide explicitly whether any plan artifacts belong in the public repository.
8. Downstream strict-main states differ substantially from the feature branches. Later SDK and infra-plane initiatives must re-run baseline research from freshly fetched `origin/main`.

## 6. Mandatory baseline-validation steps before implementation

After plan approval and before production migration, the implementer must run and record:

```bash
cd /home/main/Projects/Repositories/own/sdks/core
git fetch origin
git rev-parse origin/main
git show --no-patch --format='commit=%H%nparents=%P%nsubject=%s' origin/main
```

If `origin/main` has advanced beyond `40961ac60efb23ea19f0dd2ff2c47c0b827a7d8e`, repeat the delta analysis before implementation.

Create or reset the purpose branch only as approved in the publication plan, strictly from the fresh `origin/main`:

```bash
git switch -c impr origin/main
git rev-parse HEAD
git rev-parse origin/main
git status --short --branch
```

Validate tracked path metadata without reading secrets:

```bash
git ls-tree -r --name-only origin/main -- plan
git ls-tree -r --name-only origin/main | grep -E '(^|/)\.env$|\.env$' || true
git ls-files -- plan docker/java-21
```

Validate baseline build before migration:

```bash
java -version
mvn -version
mvn -B -ntp -f core/pom.xml clean verify
```

If strict-main baseline fails, stop and escalate. Do not silently import feature-branch fixes.

## 7. Risks and open questions

1. Local remote-tracking refs may be stale; strict latest main requires a fresh fetch at execution time.
2. Nine env-template paths are tracked, but their contents remain unaudited.
3. Strict-main baseline build health is unknown until the validation command runs.
4. Exact strict-main test counts and file lists must be measured after checkout.
5. Later downstream initiatives must verify their own merge boundaries; do not reuse feature-branch counts as exact strict-main measurements.
6. The user must eventually decide whether operational `plan/` artifacts belong in the public repository or remain local-only pipeline state.

## 8. Sources and commands

Researcher evidence:

- plaintext `.git` refs/reflogs/FETCH_HEAD in all three authorized repositories;
- current working-tree files and prior research artifacts listed in this plan tree;
- no `.env` contents.

Orchestrator command-capable validation in core:

- `git show --no-patch --format='commit=%H%nparents=%P%nsubject=%s' origin/main`
- `git merge-base origin/main feature/core-1.5.0-runtime-logging-output`
- `git diff --name-status origin/main 2c246531d02e51877102f66188b6bfe70d4d575d`
- `git diff --name-status origin/main HEAD`
- `git ls-tree -r --name-only origin/main -- plan`
- `git ls-tree -r --name-only origin/main | grep -E '(^|/)\.env$|\.env$'`
- `git cat-file -e origin/main:<hygiene-path>`
- `git grep -n -E '^[[:space:]]*//[[:space:]]*WRITE[[:space:]]*$' origin/main -- core/src/main/java`
- `git show origin/main:core/src/main/java/core/configs/FileLoggingConfigurations.java`
