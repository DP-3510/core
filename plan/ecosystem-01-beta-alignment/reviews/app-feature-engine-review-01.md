# Review — app-feature-engine (round 01)

- Step: `app-feature-engine` (Wave 2, apps/consumers)
- Stage: implementation → review
- Review round: 01
- Date: 2026-12-12
- Repo: `/home/main/Projects/Repositories/own/apps/feature-engine-eco-impr` (git worktree, branch `impr`, changes uncommitted)
- Verdict: **APPROVED**

## Evidence inspected

- `git status --porcelain`: 30 entries — `M feature-engine/pom.xml` + 29 `RM` renames `feature-engine/src/main/java/feature_engine/**` → `feature-engine/src/main/java/io/github/dp3510/feature_engine/**`. No commits made; branch `impr` at `89e6ec8`.
- Repo tree on this branch contains only `.gitignore`, `README.md` (one-line title), `feature-engine/notes/models/FeatureModel.txt`, `feature-engine/pom.xml`, and 29 main java files. No `src/test`, no `scripts/` — the inventory's `dev_tests`/`run-dev-tests.sh` concerns apply to the other local branch (`impr-id-based-integrity-validation`), not to `origin/main`-based `impr`; correctly N/A here.
- Package declarations: all 29 files declare `io.github.dp3510.feature_engine.*`; 13 distinct packages, subpackage structure preserved (`additional_modules.{commands.{infrastructure.{reload,stats},main,processing},configs,loaders.raw_market_data,main,setters}`, `processing{,.handlers}`, `tools.{parsers,sorters}`). Class names unchanged.
- Import audit: 129 `io.github.dp3510.*` imports split as core 62, feature_engine 37, market_data_sdk 17, infra_plane_integration_sdk 7, custom_strategy_parser_01_sdk 5, silver_bullet_strategy_parser_sdk 1; plus `tools.jackson.databind`/`tools.jackson.core` and `java.*` only.
- Legacy-reference grep (excluding `target/`/`.git`): zero hits for unprefixed `feature_engine` root, `import core.`, `import market_data_sdk.`, `import infra_plane_integration_sdk.`, `import custom_strategy_parser_01_sdk.`, `import silver_bullet_strategy_parser_sdk.`, `com.fasterxml`, `DP-3510-frameworks`, `own-frameworks`, `own.frameworks`, stale `fieldNames()`/`isContainerNode()`.
- `feature-engine/pom.xml` diff: groupId `DP-3510-frameworks` → `io.github.dp-3510`; version `1.3.0-SNAPSHOT` → `1.5.1-beta-01-SNAPSHOT`; all 4 internal deps (infra-plane-integration-sdk, market-data-sdk, silver-bullet-strategy-parser-sdk, custom-strategy-parser-01-sdk — matching this branch's actual dep set, which has no direct core dep; core is transitive) → `io.github.dp-3510:*:1.5.1-beta-01-SNAPSHOT`; added explicit `tools.jackson.core:jackson-databind:3.1.8` via `${jackson.version}`; Spring Boot parent `3.5.11` kept; artifactId `feature-engine` unchanged. Matches the sdk-quant precedent (jackson-databind 3.1.8).
- Jackson3 API fixes spot-checked against `git diff`: only semantic changes are `conent.fieldNames()` → `conent.propertyNames().iterator()` (RemoteConfigurationsSetter x2, RemoteReportSetter x2), `section.fieldNames()` → `section.propertyNames().iterator()`, `value.isContainerNode()` → `value.isContainer()`. All faithful Jackson 2→3 renames; no logic change. All other files changed only in package/import lines.
- `Main.java` uses `ModuleManager.initTerminal()`/`getTerminal().start()` and `L2AppStarter` — no ComponentScan string literals or other package-name strings to update; wiring intact.
- Reviewer-run verification (produced independently):
  - `cd /home/main/Projects/Repositories/own/apps/feature-engine-eco-impr && mvn -B -ntp -f feature-engine/pom.xml clean verify` → **BUILD SUCCESS**, 29 source files compiled, "No tests to run" (no `src/test` on this branch), jar `feature-engine-1.5.1-beta-01-SNAPSHOT.jar` built. One pre-existing deprecation warning in `AggTradeParser.java` (unchanged code).
  - `git diff --check` → clean (exit 0); `git diff --cached --check` → clean (exit 0).
  - Built jar contains only `io/github/dp3510/feature_engine` classes (52 class entries under that root).
- `README.md` is a one-line title; `notes/models/FeatureModel.txt` contains only strategy/data-model docs with no package/coordinate refs — nothing stale to update.

## Findings

None blocking.

## Non-blocking observations

1. Spring Boot parent remains `3.5.11`, so `spring-boot-starter-web` still pulls Jackson 2 (`com.fasterxml.jackson`) transitively alongside the explicit `tools.jackson.core:jackson-databind:3.1.8`. Source only uses `tools.jackson` + core's `ModuleManager.getObjectMapper()` (Jackson 3), and compile/verify is green; the Boot 4.2 + Jackson 3 unification is the approved Wave 4 `ext-app-feature-engine` scope — no action needed now.
2. Implementer's report said "4 internal deps" without naming them; the actual branch deps are infra-plane-integration-sdk, market-data-sdk, silver-bullet-strategy-parser-sdk, custom-strategy-parser-01-sdk (the inventory's `core:1.5.0` dep line reflects the other local branch). All four were correctly migrated; no direct core dep was needed or added.
3. `git status` shows renames staged in the index (`RM`) while `pom.xml` is unstaged-modified — mixed staging state, all uncommitted on `impr`. Harmless; publication step will organize commits.

## Follow-up review

No further review pass required for this step.
