# Review — app-market-data-collector (round 01)

- step id: `app-market-data-collector`
- stage: implementation (Wave 2, apps/consumers)
- review round: 01
- date: 2026-12-12
- repo: `/home/main/Projects/Repositories/own/apps/market-data-collector`, branch `impr` (work uncommitted)
- verdict: **APPROVED**

## Evidence inspected

- `git status --porcelain`: 36 entries — 35 `RM` (staged renames `market_data_collector/**` → `io/github/dp3510/market_data_collector/**`) + 1 ` M` (`market-data-collector/pom.xml`). No untracked leftovers; old package dir absent (`find` shows only `src/main/java/io`).
- Package declarations: all 35 java files declare `package io.github.dp3510.market_data_collector.*`; 16 unique subpackages exactly match the inventory list (`research/apps-other-inventory.md:99`): root, `additional_modules.{commands.infrastructure.{reload,stats},commands.{main,processing},configs,main,setters}`, `configs`, `controllers`, `models`, `processing{,.handlers}`, `services`, `tools.{adapters,parsers}`.
- Legacy-ref grep (excluding `target/`, `.git`): zero hits for unprefixed `market_data_collector.`/`infra_plane_integration_sdk.`/`market_data_sdk.`/`quant_sdk.`, `import core.`, `"core"` scan strings, `com.fasterxml`, `DP-3510-frameworks`, `own-frameworks`, `own.frameworks`, `1.5.0-SNAPSHOT`, `1.3.0*` — repo-wide, all file types.
- Import migration spot-check (`KlineJsonParser.java` unstaged diff): `com.fasterxml.jackson.databind.*` → `tools.jackson.databind.*`, `core.*` → `io.github.dp3510.core.*`, own packages → `io.github.dp3510.market_data_collector.*`. Import-header comment sections preserved.
- Jackson3 API fixes verified in source: `ProcessingValidator.java:149` and `RemoteConfigurationsSetter.java:72` use `propertyNames().iterator()`; `RemoteConfigurationsSetter.java:61` uses `asString()`. No remaining Jackson2 API calls (`asText`, `fieldNames()`, `.fields()`) anywhere.
- `Main.java`: `@ComponentScan` comment updated to `{"io.github.dp3510.market_data_collector", "io.github.dp3510.core"}` (line 17, per PLAN §9); `APP_VERSION` = `"1.5.1-beta-01-SNAPSHOT"` (line 21) — fixes the inventory-noted stale hardcoded `1.3.0-SNAPSHOT`; `core.*` imports → `io.github.dp3510.core.*`.
- `market-data-collector/pom.xml`: groupId `io.github.dp-3510`, artifactId `market-data-collector` unchanged, version `1.5.1-beta-01-SNAPSHOT`; deps `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT` + `io.github.dp-3510:infra-plane-integration-sdk:1.5.1-beta-01-SNAPSHOT`; explicit `tools.jackson.core:jackson-databind:3.1.8` (same precedent as approved `sdk-quant`). Spring Boot parent `3.5.11`, Java 21 unchanged — Boot4/Jackson3 BOM is approved Wave 4 scope.
- Class names and misspellings preserved: `EndPointConfiggurations`, `BinanceRespopnseZipParser`, `BinanceKlineScvParser`, `L2*` naming, kebab-free identifiers unchanged.
- Reviewer-run verification: `cd apps/market-data-collector && mvn -B -ntp -f market-data-collector/pom.xml clean verify` → **BUILD SUCCESS**, 35 source files compiled, no tests (repo has none, matching inventory). `git diff --check` and `git diff --cached --check` both clean (exit 0).
- Jar spot-check: `target/market-data-collector-1.5.1-beta-01-SNAPSHOT.jar.original` contains only `io/github/dp3510/market_data_collector` classes (57 entries incl. inner classes).

## Findings

None blocking.

## Non-blocking observations

1. **Staging asymmetry**: the git index holds pure renames with OLD file content (`git diff --cached --stat` = 0 insertions/deletions); all content edits (package decls, imports, pom, Jackson fixes) are unstaged worktree changes (`RM`/` M` status). Committing the index alone would produce files at new paths still declaring `package market_data_collector`. Publication step (`eco-publish`) must stage everything (`git add -A`) before committing. No action needed for this step.
2. `jackson-databind` pinned at `3.1.8` while newer 3.3.x exists — identical note to approved `sdk-quant`; revisit in Wave 4 `ext-app-market-data-collector`.
3. `ModuleManager.getObjectMapper()` consumers now hold `tools.jackson.databind.ObjectMapper`; compile success confirms core `1.5.1-beta-01-SNAPSHOT` already exposes the Jackson3 type. Consistent.

## Follow-up

No second review pass required; step is complete pending Wave 5 ecosystem verification.
