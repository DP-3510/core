# Review — ctl-rename-tests (round 1)

- Step id: ctl-rename-tests
- Stage: tests
- Review round: r1
- Date: 2026-12-12
- Verdict: **APPROVED**

## Evidence inspected

- `git status` / `git diff` in `/home/main/Projects/Repositories/own/sdks/core-test-layer` (branch `dev`): only the two declared test files modified, uncommitted, no other changes:
  - `core-test-layer/src/test/java/io/github/dp3510/core_test/Command_SetterTest.java`
  - `core-test-layer/src/test/java/io/github/dp3510/core_test/L1CommandSetterTest.java`
- `core/core/src/main/java/io/github/dp3510/core/setters/CommandSetter.java:24-75` — 31 `placeCommand` calls (30 − 2 removed + 3 new primaries), matching naming-spec §3.1.
- `infra-plane-integration-sdk/.../setters/L1CommandSetter.java:44-57` — `$ help`/`$ all-stats` `replaceCommand` unchanged; `$ infrastructure-stats` + hidden `$ infr-stats`; `$ load-infrastructure-secrets` + hidden `$ load-infr-secrets`, matching naming-spec §3.2.
- `core/plan/unified-command-surface/sections/naming-spec.md` §3.1/§3.2/§4.
- `core-test-layer/core-test-layer/pom.xml:110-126` — `dependency-check-maven` 13.0.0 bound to `verify`; no `nvdApiKey` configuration.
- `git show eaee36f` — commit "Upgraded to Spring Boot 4.2, Jackson 3 and newer Maven plugins" bumped `dependency-check-maven` 9.0.9 → 13.0.0 **before** this step's work (pre-existing).
- Grep for `NVD_API_KEY`/`nvdApiKey` across the repo and `~/.m2/settings.xml` → zero configuration anywhere.

## Independent verification (evidence produced by reviewer)

- `mvn -B -ntp -f core-test-layer/pom.xml clean verify -Ddependency-check.skip=true` → **BUILD SUCCESS**, `Tests run: 189, Failures: 0, Errors: 0, Skipped: 0` (surefire aggregate across all test classes).
- `mvn -B -ntp -f core-test-layer/pom.xml verify -DskipTests` → **BUILD FAILURE** at `dependency-check:13.0.0:check` with `NvdApiException: Invalid API Key, length of 0 too short to provided a masked partial key` — reproduced independently, confirms the implementer's claim. This failure is independent of the test changes (it fails identically with tests skipped) and is caused by the plugin bump in eaee36f requiring an NVD API key that is configured nowhere.

## Findings

### Blocking — none.

### Acceptance criteria check

- `Command_SetterTest.testAllBuiltInCommandsAreRegistered` asserts exactly the **20 canonical** names from naming-spec §3.1 (6 main + 8 status + 6 management), including previously-missing `$ interrupt`, `$ runtime-stats`, `$ edit-env-var`, `$ rebuild-config`, `$ modules-stats`, `$ load-network-secrets`. Verified name-by-name against `CommandSetter.java`.
- New `hiddenAliases` array asserts all **11** hidden aliases (`stats`, `dbg-stats`, `ntw-stats`, `vlt-stats`, `clnts-stats`, `clnt-stats`, `all-secrets-stats`, `edit-env`, `rebuild-conf`, `add-modules-stats`, `load-ntw-secrets`) resolve — verified against the 31 `placeCommand` calls.
- `assertNull` on `$ run-stats` and `$ src-stats` — correct per OQ-5 hard removals (no aliases).
- `L1CommandSetterTest` asserts canonical `$ infrastructure-stats`/`$ load-infrastructure-secrets` + hidden aliases `$ infr-stats`/`$ load-infr-secrets` registered, `replaceCommand` targets still `L1HelpCommand`/`L1AllCommandStatus`, and help output contains canonical `[$ ...]` keys with `assertFalse` on both hidden spellings — matches sdk source and naming-spec §3.2/§4.
- No scope creep: diff touches only the two declared files; no commits made.

## Non-blocking observations

1. **OWASP dependency-check failure is environmental/pre-existing, not caused by this step.** `dependency-check-maven` 13.0.0 (bumped in eaee36f, before this step) requires an NVD API key; none is configured in pom, `~/.m2/settings.xml`, or environment. `mvn clean verify` is red on this repo for everyone until `NVD_API_KEY` is supplied or the plugin is reconfigured. This does not block acceptance of a test-assertion step whose tests are green; it SHOULD be flagged to the orchestrator/user as a repo-health issue (add `NVD_API_KEY` env or `<nvdApiKey>` config, or pin/skip the plugin) — ideally before the final `dev`→`main` merge.
2. Test files retain pre-existing naming quirks (`Command_SetterTest` underscore class name, `new String[]` style) consistent with the repo's established test conventions; no style violations introduced.

## Another review pass required?

No — unless the OWASP environmental issue is escalated as a required fix, in which case that is a separate work item, not a change to this step.
