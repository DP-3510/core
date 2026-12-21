# Review — app-infra-plane (round 01)

- Step: `app-infra-plane` (Wave 2, apps/consumers)
- Stage: implementation review
- Review round: 01
- Date: 2026-12-12
- Repo: `/home/main/Projects/Repositories/own/apps/infra-plane`, branch `impr` (uncommitted; untracked `plan/` is pre-existing user work, ignored)

## Verdict: APPROVED

## Evidence inspected

Reviewer-produced evidence (independent of implementer report):

- `git status --short`: 66 `RM` entries (staged renames `infra_plane/**` → `io/github/dp3510/infra_plane/**` + worktree modifications), 1 `M` (`infra-plane/pom.xml`), 1 `??` (`plan/`, pre-existing). No other stray changes.
- Package declarations: `grep -rh '^package ' infra-plane/src/main/java | sort -u` → 21 distinct packages, all `io.github.dp3510.infra_plane.*`; all 66 `.java` files declare the new root; zero package decls outside `io.github.dp3510.infra_plane`.
- Subpackage set matches `research/apps-other-inventory.md` §5 exactly (root + `additional_modules{,.command.additional.entities.{list,purge,reload},.command.main,.configs,.loaders.{env,remote},.setters}`, `controllers`, `models.{config,service,service_report,token}`, `repositories.{implementations,interfaces}`, `security`, `services`, `tools{,.saved_entities}`).
- Legacy-ref greps over `infra-plane/src` + `infra-plane/pom.xml` + repo root: zero `com.fasterxml`/`fasterxml`, zero `import core.`/`import static core.`, zero unprefixed `infra_plane` package refs, zero `DP-3510-frameworks`/`own-frameworks`, zero stale `1.x-SNAPSHOT` versions.
- `infra-plane/pom.xml` read in full: `groupId=io.github.dp-3510`, `artifactId=infra-plane`, `version=1.5.1-beta-01-SNAPSHOT`; dep `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT`; explicit `tools.jackson.core:jackson-databind:3.1.8`; Spring Boot parent kept `3.5.11`; `spring-boot-starter-web` + `spring-boot-starter-data-mongodb` unchanged.
- `Main.java`: `@ComponentScan(basePackages = {"io.github.dp3510.infra_plane", "io.github.dp3510.core"})`, `APP_VERSION = "1.5.1-beta-01-SNAPSHOT"`, core imports → `io.github.dp3510.core.*`.
- `AdditionalSecrets_Loader.java`: sole Jackson-coupled file; old `origin/main` version imported only `com.fasterxml.jackson.databind.JsonNode` (verified via `git show`); new file uses `tools.jackson.databind.JsonNode`. Cross-checked core source: `sdks/core/.../tools/adapters/VaultServerAdapter.java:22` returns `ProcessingResult<tools.jackson.databind.JsonNode>` — migration is required and faithful; `asText()/isMissingNode()/isNull()/get()` usage is API-compatible.
- Build: reviewer ran `cd /home/main/Projects/Repositories/own/apps/infra-plane && mvn -B -ntp -f infra-plane/pom.xml clean verify` → **BUILD SUCCESS** (66 sources compiled, no tests — repo has none; jar `infra-plane-1.5.1-beta-01-SNAPSHOT.jar` repackaged by spring-boot plugin).
- Jar audit: all `.class` entries under `io/github/dp3510/infra_plane/`; zero `com/fasterxml` entries in jar.
- `git diff --check` → clean (exit 0); `git diff --cached --check` → clean (exit 0).
- Class names/misspellings preserved in rename list (`MongoDBConfgurations`, `AdditionalVautlSecrets_EnvLoader`, `Permittion`, `Base_Controller`, `Entity_Suffix`-style names, etc.).

## Findings

None blocking.

## Non-blocking observations

1. **Jackson2/Jackson3 coexistence (Wave 4 handoff).** Spring Boot parent `3.5.11` keeps `spring-boot-starter-web` on Jackson 2 (`com.fasterxml`) for Spring MVC serialization, while `AdditionalSecrets_Loader` now uses Jackson 3 (`tools.jackson`) for the Vault `JsonNode`. The two generations occupy disjoint packages so there is no classpath clash and the build is green, but two Jackson stacks coexist until Wave 4. This is already owned: PLAN.md §10 Wave 4 (`ext-app-infra-plane`) assigns Boot `4.2.0` + Jackson 3 migration and the resolved open question 4 folds the repo's untracked `plan/core-alignment` Boot4/Jackson3 plan into this initiative. Recommend the Wave 4 step explicitly verify Jackson 2 (`com.fasterxml`) removal and re-run this repo's `clean verify`.
2. **Empty leftover directory.** `infra-plane/src/main/java/io/github/dp3510/infra_plane/additional_modules/command/status/` exists as an empty untracked dir (pre-existing on disk since Sep 7, not a git-tracked package — the inventory lists no `status` package). Harmless; cosmetic cleanup optional.
3. **Compile warning.** javac emitted a `-Xlint:deprecation` note for `AdditionalSecrets_Loader.java` (likely a deprecated `JsonNode` accessor under Jackson 3). Non-blocking; Wave 4 Jackson work can revisit.
4. **Staged renames.** The 66 files are staged (`git add` for clean rename detection, same pattern as `sdk-hyperliquid`) plus unstaged modifications; `pom.xml` modification is unstaged. All uncommitted on `impr` — consistent with "no commits" constraint.

## Acceptance criteria check (PLAN.md §10 `app-infra-plane`)

- Packages → `io.github.dp3510.infra_plane.*`: PASS (66/66 files, all subpackages preserved).
- `@ComponentScan` updated to new roots incl. `io.github.dp3510.core`: PASS.
- core dep → `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT`, groupId/version aligned: PASS.
- "Fix compile against beta core API": PASS — `mvn clean verify` BUILD SUCCESS with zero source changes beyond package/coordinate/Jackson-import migration (no API drift found; report's "no API drift fixes needed" confirmed by green build).
- Boot4/Jackson3 `plan/core-alignment` folded/superseded, not executed: PASS — Boot parent remains `3.5.11`, Jackson 3 dep added only where required by core's `tools.jackson` signature.
- Verify command `mvn -B -ntp -f infra-plane/pom.xml clean verify`: PASS (reviewer re-ran).

## Another review pass required?

No. Step may proceed to Wave 5 ecosystem verification; carry observation 1 into the `ext-app-infra-plane` step assignment.
