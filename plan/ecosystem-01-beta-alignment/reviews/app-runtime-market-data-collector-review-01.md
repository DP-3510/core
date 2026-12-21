# Review — app-runtime-market-data-collector (round 01)

- Step id: `app-runtime-market-data-collector` (PLAN.md §10, Wave 2)
- Stage: implementation → review
- Review round: 01
- Date: 2026-12-12
- Repo: `/home/main/Projects/Repositories/own/apps/runtime-market-data-collector`, branch `impr`
- Verdict: **APPROVED**

## Evidence inspected

- Implementer report claims: package `runtime_market_data_collector` → `io.github.dp3510.runtime_market_data_collector` (89 main + 14 test files); imports `core.*`/`infra_plane_integration_sdk.*`/`market_data_sdk.*` → `io.github.dp3510.*`; `com.fasterxml.jackson` → `tools.jackson.databind` 3.1.8 with Jackson-3 API fixes; `Main.java` APP_VERSION → `1.5.1-beta-01-SNAPSHOT`; pom coords → `io.github.dp-3510` / `1.5.1-beta-01-SNAPSHOT`; `mvn clean verify` BUILD SUCCESS, 50 tests 0 failures; `git diff --check` clean modulo 38 pre-existing whitespace lines.

Reviewer-produced evidence:

1. `git status --porcelain` / `git log`: branch `impr` points at `1bd791c Initial commit` (main, `.gitignore` only). 141 files staged as `A` (all of early-impl's content minus `.gitignore`), plus untracked `runtime-market-data-collector/target/` from the reviewer's own build. No commits made — correct.
2. `git ls-tree -r early-impl` vs `git diff --cached --name-only --diff-filter=A`: file sets match 1:1 (141 = 141); only path differences are the intended `runtime_market_data_collector/**` → `io/github/dp3510/runtime_market_data_collector/**` moves. Staged file list is sane; no unrelated files.
3. `git diff early-impl` content review: 127 files differ — all Java sources (rename + package/import/Jackson-3 edits), `pom.xml`, 5 plan docs partially updated (`plan/README.md`, `plan/02-ecosystem/{01,02}*.md`, `plan/07-implementation/{01,05}*.md`), and `.gitignore` (see Finding 2). `plan/audit-and-completion/**` untouched (historical, as reported). Spot diffs (`MarketDataProcessing.java`, `Main.java`, `RemoteConfigurationsParser.java`) show only package/import/version/Jackson-API changes — no unrelated drift. Jackson fixes verified faithful: `isTextual()`→`isString()`, `asText()`→`asString()`, `TextNode`→`StringNode`, `fieldNames()`→`propertyNames().iterator()`.
4. Legacy-ref grep (excluding `target/`, `.git`): zero `import core.`, `import infra_plane_integration_sdk`, `import market_data_sdk`, `com.fasterxml.jackson.databind`, `DP-3510-frameworks`, `own-frameworks`, or unprefixed `runtime_market_data_collector` refs in sources/pom. Remaining hits are only inside `plan/audit-and-completion/**` (historical audit docs, intentionally preserved) and one explanatory sentence in `plan/02-ecosystem/02-build-and-dependencies.md:13`. All 103 `.java` files declare `package io.github.dp3510.runtime_market_data_collector.*`; all non-`java.*`/`org.*`/`okhttp3`/`tools.jackson` imports are `io.github.dp3510.*`.
5. `pom.xml` (lines 7-9, 25-42, 44-86): groupId `io.github.dp-3510`, artifactId `runtime-market-data-collector`, version `1.5.1-beta-01-SNAPSHOT`; internal deps `io.github.dp-3510:{core,infra-plane-integration-sdk,market-data-sdk}:1.5.1-beta-01-SNAPSHOT`; `tools.jackson:jackson-bom:3.1.8` import declared BEFORE `spring-boot-dependencies:3.5.11` in `dependencyManagement` (correct — earlier BOM import wins, pinning `jackson-annotations` new enough for Jackson 3's `JsonSerializeAs`); `tools.jackson.core:jackson-databind` explicit `${jackson.version}`.
6. Reviewer re-ran `cd /home/main/Projects/Repositories/own/apps/runtime-market-data-collector && mvn -B -ntp -f runtime-market-data-collector/pom.xml clean verify` → **BUILD SUCCESS**, Tests run: 50, Failures: 0, Errors: 0, Skipped: 0 (independently reproduced, ~5s).
7. `git diff --check` clean; `git diff --cached --check` reports exactly 38 trailing-whitespace lines, all in `plan/audit-and-completion/**` — confirmed pre-existing in `early-impl` (`git diff early-impl` on those files is empty; `git show early-impl:...ecosystem-conformance.md` already contains the whitespace). Not introduced by this step.
8. Class names, subpackage layout, and intentional misspellings preserved (e.g., `AssetReport_Model`, `RuntimeConfigurations_Model`, `UnrecoveredGap_Model`, `configurations_secrets_managment`-style naming untouched; verified against inventory §13 package list — all 15 main subpackages + test root present).

## Findings

### Blocking

None.

### Non-blocking / for orchestrator & user decision

1. **Provenance & publication implication (orchestrator/user decision required — reviewer does not decide).** `origin/main`/`impr` (`1bd791c`) contains only an "Initial commit" (`.gitignore`); all sources were materialized via `git checkout early-impl -- runtime-market-data-collector plan` and are staged-uncommitted. Two publication shapes exist: (a) commit the staged tree on `impr` — yields a single squashed import of early-impl content plus migration edits, loses early-impl commit history/granularity, and bakes in the `.gitignore` regression below; (b) rebase `impr` onto `early-impl` (or merge it) and re-apply the migration — preserves history and naturally restores early-impl's `.gitignore`. Must be decided before `eco-publish`; per rules no commit was made by the implementer or reviewer.
2. **`.gitignore` regression vs early-impl (resolve at publication).** The staged `.gitignore` is main's version and lacks early-impl's `# Maven build output` / `target/` entry (`git diff early-impl -- .gitignore`). Consequence observed during review: `runtime-market-data-collector/target/` now appears as untracked `??` and would be swept into a commit by a blanket `git add -A`. Trivial restore (`git checkout early-impl -- .gitignore`) or it resolves itself if publication rebases onto early-impl. Non-blocking for code correctness.
3. **Cross-repo flag — `apps/market-data-collector` has the same jackson-annotations risk (report to orchestrator; do NOT fix here).** `apps/market-data-collector/market-data-collector/pom.xml:38-42` declares `tools.jackson.core:jackson-databind:3.1.8` under `spring-boot-starter-parent:3.5.11` with no `jackson-bom`/annotations pin. Boot 3.5.11 manages `com.fasterxml.jackson.core:jackson-annotations` to a version lacking `JsonSerializeAs`, which Jackson 3 databind requires — the exact `NoClassDefFoundError` this step hit in tests. market-data-collector has no tests and uses `tools.jackson.databind.ObjectMapper`/`JsonNode` at runtime (`tools/parsers/AggTradesJsonParser.java`, `KlineJsonParser.java`, `processing/handlers/{DateHandler,DataHandler}.java`), so `clean verify` cannot catch it; the packaged app risks a runtime failure. Recommend a follow-up fix (jackson-bom import ordered before Boot deps, or explicit annotations pin) — candidate for Wave 4 `ext-app-market-data-collector` or a corrective note on the already-approved `app-market-data-collector` step.

## Non-blocking observations

- `plan/audit-and-completion/**` retains old package paths and legacy coordinates — intentional (historical audit record), consistent with how other steps treated historical docs.
- Plan docs updated are limited to dependency/package references; behavioral audit findings inside `audit-and-completion` were not rewritten — correct scope.
- `Main.java:19` `@SpringBootApplication` still does not scan `core` (pre-existing inventory risk, unchanged by migration) — out of scope for this step.

## Re-review requirement

No re-review required for the code state. If the orchestrator chooses the "commit staged tree" publication path, ensure `.gitignore`'s `target/` entry is restored in the same publication step (or verified absent-of-risk) — that is a publication-time check, not a step re-review.
