# Review — sdk-core-test (round 01)

- Step: `sdk-core-test`
- Stage: implementation / Wave 1 (SDK layer)
- Review round: 01
- Date: 2026-12-12
- Verdict: **APPROVED**

## Evidence inspected

- Implementer report (session message) and `STATUS.md` implementation log for `sdk-core-test`.
- Target repo `/home/main/Projects/Repositories/own/sdks/core-test-layer`, branch `impr`, all changes uncommitted (`git status --porcelain`: 1 modified pom + 31 rename-with-modification entries, no untracked files, `target/` ignored via `.gitignore:28`).
- `core-test-layer/pom.xml` — full read.
- `core-test-layer/src/main/java/io/github/dp3510/core_test/Main.java` — full read.
- Greps over `core-test-layer/src`, `pom.xml`, `README.md`, `.gitignore` for legacy roots.
- `git diff -M` spot-checks: `TerminalProcessingTest.java` (large rewrite), `SecretManagerTest.java`, `LoadersAndBuildersTest.java`.
- Cross-checked semantics against new core source (read-only root):
  - `core/src/main/java/io/github/dp3510/core/secrets/SecretManager.java` (full read)
  - `core/src/main/java/io/github/dp3510/core/main/CoreStarter.java`, `ModuleManager.java` (terminal section)
  - `core/src/main/java/io/github/dp3510/core/terminal/Terminal.java` (start/stopAndWait)
  - `core/src/main/java/io/github/dp3510/core/interfaces/LxNonInteractiveCommandInt.java`
  - `core/src/main/java/io/github/dp3510/core/builders/env/configurations/MainConfigurationsBuilder.java`, `configs/MainConfigurations.java`
- Reviewer-produced verification:
  - `cd /home/main/Projects/Repositories/own/sdks/core-test-layer && mvn -B -ntp -f core-test-layer/pom.xml clean verify -Ddependency-check.skip=true` → **BUILD SUCCESS**, `Tests run: 189, Failures: 0, Errors: 0, Skipped: 0` (11.1s). dependency-check skipped as expected (NVD 403/404 is environmental, matches implementer report).
  - `git diff --check` → clean (no output).

## Acceptance criteria verification

1. **No legacy references** — Verified. Grep for `core_test` (unprefixed), `core.`, `infra_plane_integration_sdk`, `own-frameworks`, `DP-3510-frameworks`, `com.fasterxml` over `src/`, `pom.xml`, `README.md` returns zero matches outside the `io.github.dp3510.` prefixed forms. All imports resolve to `io.github.dp3510.core.*`, `io.github.dp3510.infra_plane_integration_sdk.*`, `tools.jackson.databind.*` (Jackson 3), JUnit, JDK, and `org.springframework.boot.tomcat.servlet.*` (Boot 4).
2. **Package layout** — Verified. 31 java files: 1 main (`Main.java`) + 30 test sources (26 `*Test` + 4 `tools/` helpers). All declare `package io.github.dp3510.core_test;` or `...core_test.tools;`. `Main.java` (previously default package) has `package io.github.dp3510.core_test;` at line 1 — matches the approved default-package decision. File/class names preserved including misspellings (`AdditionlRequestsBuilderTest`, `OwnedEntitesRequestsBuilderTest`, `Command_SetterTest`, `checkExistanceById`-style names untouched).
3. **Pom coordinates** — Verified. `groupId=io.github.dp-3510`, `artifactId=core-test`, `version=1.5.1-beta-01-SNAPSHOT`; deps `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT` and `io.github.dp-3510:infra-plane-integration-sdk:1.5.1-beta-01-SNAPSHOT`; test-scoped `tools.jackson.core:jackson-databind:3.1.8` and `spring-boot-tomcat:${spring-boot.version}`; `spring-boot-dependencies` BOM imported at `4.2.0`.
4. **Build + diff hygiene** — Verified by own run: 189 tests pass, `git diff --check` clean.
5. **Behavioral adaptations faithful** — Spot-checked three diffs against new core source:
   - `SecretManagerTest`: `get(null)` → empty `char[0]`, `useAndClear` removes the secret — matches `SecretManager.java:29-67` exactly (null-key returns `new char[0]`; `useAndClear` uses `secrets.remove(key)`). Assertions were tightened (`assertFalse(exist)`, `assertNull(get)`), not weakened.
   - `LoadersAndBuildersTest`: builders now take `Environment` and succeed with defaults (`"not-set"`, `false`, `8080`, `CORE_AUTO_START=false`) — matches `MainConfigurationsBuilder`/`MainConfigurations` defaults in new core; test renamed to `...BuildsDefaultsWithoutEnvVariables` reflecting real semantics.
   - `TerminalProcessingTest`: rewritten around `System.in` injection (`withSystemIn`) and `stopAndWait` — matches `Terminal.start()` reading `System.in`/`consoleController` at `Terminal.java:162-178` and new `LxNonInteractiveCommandInt` interface. Assertions preserved (command counts, activity flags, stop conditions).
   - Jackson 2→3 migration limited to `tools.jackson.databind` API-compatible `readTree`/`ObjectMapper` usage in 4 files; consistent with `sdk-quant` precedent.
6. **spring-boot.version 3.5.11→4.2.0 + spring-boot-tomcat** — Required, not scope creep. `SslSetterTest` imports `org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory`, a Boot 4-only package absent from 3.5.x; the new `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT` is built on Spring Boot 4.2.0, so a 3.5.11 BOM would produce a mixed/misaligned classpath. `4.2.0` is also the already-approved Wave 4 target. Acceptable as a Wave 1 compile-fix; flagged as non-blocking observation only.

## Findings

None blocking.

## Non-blocking observations

- `pom.xml` retains unused legacy properties `tomcat.version=10.1.44`, `logback.version=1.5.19`, `jackson.version=2.17.4` (jackson 2 line). Harmless dead properties; candidate for Wave 4 external-deps cleanup.
- `spring-boot-maven-plugin` remains declared on a non-boot jar module (pre-existing oddity noted in inventory); harmless since no `repackage` goal is configured.
- OWASP dependency-check still bound to `verify`; requires `-Ddependency-check.skip=true` locally due NVD 403/404 — environmental, unchanged by this step.
- Repo `README.md` is a single line with no coordinate/package refs; no update needed (consistent with plan).

## Follow-up review required?

No. Step is approved as implemented; no fix round needed.
