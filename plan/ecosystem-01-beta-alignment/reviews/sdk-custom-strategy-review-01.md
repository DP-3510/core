# Review — sdk-custom-strategy (round 01)

- Step id: `sdk-custom-strategy` (Wave 1, SDK layer)
- Stage: implementation
- Review round: 01
- Date: 2026-12-12
- Target repo: `/home/main/Projects/Repositories/own/sdks/custom-strategy-01-parser-sdk` (worktree on `impr`, uncommitted changes)
- Verdict: **APPROVED**

## Evidence inspected

- `PLAN.md` §10 step `sdk-custom-strategy` and §4 mapping rules; `research/sdk-repos-inventory.md` §2.
- `git status --porcelain` in target repo: 82 entries — 78 `RM` (rename+modify) java/txt file moves under `custom-strategy-parser-01-sdk/src/{main,test}/java/io/github/dp3510/custom_strategy_parser_01_sdk/`, plus modified `custom-strategy-parser-01-sdk/pom.xml` and `refactor-plan/{00-complete-refactoring-plan.md,03-refactoring-presentation.html}`. No untracked leftovers.
- All 78 `.java` files reside under `io/github/dp3510/custom_strategy_parser_01_sdk` (find count = 78/78).
- Package declarations: 15 packages, all `io.github.dp3510.custom_strategy_parser_01_sdk{.configs,.exec,.interfaces,.models,.modules.{changes,context_features,families,integrity_checks,magnitudes,normalizations},.processing{.handlers},.schema,.tools}` — matches inventory §2 subpackage list exactly; class names/subpackages preserved.
- Import scan (all src files): external imports only `io.github.dp3510.core.tools.debugging.{ProcessingResult,ProcessingResult.LogStatus}`, `io.github.dp3510.market_data_sdk.{interfaces.FeatureStrategyInt,models.features.MarketFeatures,models.not_precise.{AggTrade,Kline,MarketFrame},models.precise.{PreciseAggTrade,PreciseKline,PreciseMarketFrame}}`, `java.*`, `org.junit.jupiter.api.Test`. No `core.*`, `market_data_sdk.*`, `custom_strategy_parser_01_sdk.*` legacy-root imports, no Jackson, no `com.fasterxml`.
- Repo-wide grep excluding `target/`/`.git` for `custom_strategy_parser_01_sdk|DP-3510-frameworks|own-frameworks|market_data_sdk|import core\.|com\.fasterxml`: zero hits outside the new `io.github.dp3510.*` roots.
- `custom-strategy-parser-01-sdk/pom.xml`: groupId `io.github.dp-3510`, artifactId `custom-strategy-parser-01-sdk` (unchanged), version `1.5.1-beta-01-SNAPSHOT`, deps `io.github.dp-3510:market-data-sdk:1.5.1-beta-01-SNAPSHOT` + `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT`, JUnit 5.12.2 test-scoped; compiler/surefire plugins unchanged.
- `refactor-plan` docs: module-tree root updated to `io.github.dp3510.custom_strategy_parser_01_sdk` in both md and html.
- Reviewer-executed verification (own evidence):
  - `cd /home/main/Projects/Repositories/own/sdks/custom-strategy-01-parser-sdk && mvn -B -ntp -f custom-strategy-parser-01-sdk/pom.xml clean install` → **BUILD SUCCESS**, Tests run: 68, Failures: 0, Errors: 0, Skipped: 0; installed `io.github.dp-3510:custom-strategy-parser-01-sdk:1.5.1-beta-01-SNAPSHOT` to `~/.m2`.
  - `git diff --check` and `git diff --cached --check` → clean (no output).
  - Jar inspection: `custom-strategy-parser-01-sdk-1.5.1-beta-01-SNAPSHOT.jar` contains only `io/github/dp3510/custom_strategy_parser_01_sdk/**` classes (85 package entries incl. `notes/custom-strategy-01-vector.txt` resource) plus META-INF.

## Findings

None blocking.

### Non-blocking observations

1. Deviation confirmed and acceptable: actual Maven module dir is `custom-strategy-parser-01-sdk/` while repo root and PLAN text say `custom-strategy-01-parser-sdk`; the plan's verify intent is preserved via `-f custom-strategy-parser-01-sdk/pom.xml`. Already logged in STATUS.md deviation log.
2. Stale git-ignored `custom-strategy-01-parser-sdk/target/` directory pre-exists (contains old `1.0-SNAPSHOT` jar artifacts); it is untracked/ignored, untouched, and does not affect the build or review. No action required for this step.
3. `refactor-plan/` txt/md docs other than the two edited files contain no package refs (verified by repo-wide grep), so no further doc updates were needed.

## Acceptance criteria check

- No legacy `custom_strategy_parser_01_sdk` root / `core.*` / `market_data_sdk.*` / `DP-3510-frameworks` / `own-frameworks` refs in src/docs (target ignored): **PASS** (independently grepped).
- Package dirs/declarations at `io/github/dp3510/custom_strategy_parser_01_sdk`; imports updated; class names/subpackages preserved: **PASS** (78/78 files, 15 packages match inventory).
- pom coordinates/deps as specified: **PASS**.
- `mvn clean install` green + `git diff --check` clean: **PASS** (reviewer re-ran both).

## Re-review requirement

No further review pass required. Step may be marked APPROVED.
