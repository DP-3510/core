# eco-verify-01 — ecosystem-wide verification report

- initiative: `ecosystem-01-beta-alignment`
- step: `eco-verify` (Wave 5)
- date: 2026-12-12
- scope: all migrated repos on their `impr` branches (uncommitted work)
- verdict: **ALL GREEN — ready for publication decision** (with noted non-blocking flags)

## 1. Build verification (dependency order, libraries first)

All commands run from each repo root with `-f <module>/pom.xml`, Maven `-B -ntp`.

| # | Repo | Command | Result | Tests |
|---|------|---------|--------|-------|
| 1 | sdks/core | `mvn -B -ntp -f core/pom.xml clean install` | PASS | 256 run, 0 failures |
| 2 | sdks/infra-plane-integration-sdk | `mvn -B -ntp -f infra-plane-integration-sdk/pom.xml clean install` | PASS | 38 run, 0 failures |
| 3 | sdks/market-data-sdk | `mvn -B -ntp -f market-data-sdk/pom.xml clean install` | PASS | 46 run, 0 failures |
| 4 | sdks/quant-sdk | `mvn -B -ntp -f quant-sdk/pom.xml clean install` | PASS | 9 run, 0 failures |
| 5 | sdks/custom-strategy-01-parser-sdk | `mvn -B -ntp -f custom-strategy-parser-01-sdk/pom.xml clean install` | PASS | 68 run, 0 failures |
| 6 | sdks/silver-bullet-strategy-parser-sdk | `mvn -B -ntp -f silver-bullet-strategy-parser-sdk/pom.xml clean install` | PASS | 19 run, 0 failures |
| 7 | sdks/hyperliquid-java-sdk | `mvn -B -ntp -f hyperliquid-java-sdk/pom.xml clean install` | PASS | no tests (repo has none) |
| 8 | sdks/core-test-layer | `mvn -B -ntp -f core-test-layer/pom.xml clean verify -Ddependency-check.skip=true` | PASS | 189 run, 0 failures; OWASP skip honored |
| 9 | apps/feature-engine-eco-impr (worktree) | `mvn -B -ntp -f feature-engine/pom.xml clean verify` | PASS | no tests (branch has no test sources) |
| 10 | apps/market-data-collector | `mvn -B -ntp -f market-data-collector/pom.xml clean verify` | PASS | no tests (repo has none) |
| 11 | apps/quant-research-engine/quant-research-engine | `mvn -B -ntp -f pom.xml clean verify` | PASS | no surefire tests; dev tests below |
| 12 | apps/runtime-market-data-collector | `mvn -B -ntp -f runtime-market-data-collector/pom.xml clean verify` | PASS | 50 run, 0 failures |
| 12b | qre dev tests | `RunAllDevTests` + `RunPrototypeDevTests` on `target/classes` + dep classpath | PASS | 8/8 `*_DEV_TEST_OK` next-gen + 6/6 prototype |
| 13 | apps/infra-plane | `mvn -B -ntp -f infra-plane/pom.xml clean verify` | PASS | no tests reported |
| 14 | other/infr-test-repo mtls-server | `mvn -B -ntp -f mtls-server/pom.xml clean verify` | PASS | no tests reported |
| 15 | other/infr-test-repo mtls-client | `mvn -B -ntp -f mtls-client/pom.xml clean verify` | PASS | no tests reported |

Notes:
- QRE dev-test runner classes moved to `io.github.dp3510.quant_research_engine.dev_tests.*`; first invocation with the old `quant_research_engine.dev_tests.*` FQN failed with ClassNotFoundException (expected — AGENTS.md still documents the old FQN; docs updated in-repo per review, this is an invocation detail only). Re-run with new FQN: both suites green.
- Excluded per plan: apps/binance-data-collector, apps/hyperliquid-order-execution, apps/console-controller, other/docker-images, apps/runtime-exchanges-order-messenger, own/apps/orch, own/other/empty.

## 2. `git diff --check` / `--cached --check`

- `--cached --check`: clean in ALL 14 repos.
- `git diff --check`: clean in all repos EXCEPT `apps/runtime-market-data-collector`, which reports trailing-whitespace in `plan/audit-and-completion/research/ecosystem-conformance.md` (lines ~217–221+) — pre-existing content staged from the `early-impl` branch, already recorded as a known non-blocking finding in `reviews/app-runtime-market-data-collector-review-01.md`. No new whitespace errors introduced by this initiative.

## 3. Legacy sweep (excluding `target/` and `.git`)

Patterns: `import core.`, unprefixed old package roots (`infra_plane_integration_sdk`, `market_data_sdk`, `quant_sdk`, `custom_strategy_parser_01_sdk`, `silver_bullet_strategy_parser_sdk`, `hyperliquid_java_sdk`, `core_test`, `feature_engine`, `market_data_collector`, `quant_research_engine`, `runtime_market_data_collector`, `mtls_server`, `mtls_client`), `package <old-root>`, `DP-3510-frameworks`, `own-frameworks`, `com.fasterxml.jackson`, old `*-SNAPSHOT` versions in poms.

Result: **no legacy references in migrated source/pom files.**

Remaining hits are all intentional/historical:
- `sdks/core`: README/CHANGELOG/docs/`expl/` + `plan/**` references to `DP-3510-frameworks`/`core.*` — migration documentation describing the old line (correct).
- `sdks/infra-plane-integration-sdk`: README/CHANGELOG/`docs/1.5.0/**` mention `com.fasterxml.jackson`/`DP-3510-frameworks:core` only as "legacy/pre-migration" notes (correct).
- `apps/quant-research-engine/quant-research-engine/pom.xml:62`: `com.fasterxml.jackson.core:jackson-annotations` dependency — **accepted**: jackson-annotations 2.x is the correct companion for Jackson 3 databind (resolves 2.23).
- `apps/infra-plane/plan/core-alignment/**`, `apps/runtime-market-data-collector/plan/**`: untracked/plan historical docs — superseded plans, intentionally left.
- `sdks/core/plan/oss-readiness-core/step-evidence/**`: frozen before/after evidence poms with old versions — intentional evidence snapshots.
- All module poms verified: `groupId=io.github.dp-3510`, `version=1.5.1-beta-01-SNAPSHOT` (Boot 4.2.0 parent apps confirmed).

## 4. `git status` summary (all on `impr`, all uncommitted)

| Repo | Status entries | Notes |
|------|---------------|-------|
| sdks/core | 1 modified (`core/pom.xml`) | jackson-bom 3.3.0 import added (Wave 4 unification); `plan/` is gitignored here so initiative docs stay local |
| sdks/infra-plane-integration-sdk | 47 (31 staged RM, 16 M) | mixed staged/unstaged rename edits |
| sdks/market-data-sdk | 45 | staged renames + unstaged content edits |
| sdks/quant-sdk | 24 | 22 staged RM + 2 M |
| sdks/custom-strategy-01-parser-sdk | 82 | 79 staged RM + 3 M |
| sdks/silver-bullet-strategy-parser-sdk | 52 + 6 untracked | repo tracks `target/` in git (pre-existing); build renamed surefire reports → 4 D + 6 ?? under `target/` |
| sdks/hyperliquid-java-sdk | 51 | staged renames; 3 tracked `target/` files pre-existing |
| sdks/core-test-layer | 32 | 31 staged RM + 1 M |
| apps/feature-engine-eco-impr | 30 | worktree on `impr` (main `apps/feature-engine` checkout stays on `impr-id-based-integrity-validation` with unrelated dirty work — untouched) |
| apps/market-data-collector | 36 | index holds pure renames; all content edits unstaged — `eco-publish` must `git add -A` |
| apps/quant-research-engine | 345 + 7 untracked | 330 staged RM + 14 M + 1 ??; untracked `simulation-to-validate/` pre-existing |
| apps/runtime-market-data-collector | 142 + 34 untracked | 140 staged `A` + 1 `AM` — content staged from `early-impl` provenance (publication decision pending); untracked `runtime-market-data-collector/target/` (`.gitignore` `target/` entry lost — restore at publication) |
| apps/infra-plane | 68 + 19 untracked | 66 staged RM + 1 M + 1 ??; untracked `plan/` (`core-alignment` superseded plan + README) left untouched per step scope |
| other/infr-test-repo | 24 | 17 staged RM + 7 M |

## 5. Non-blocking flags carried into publication decision

1. **runtime-market-data-collector provenance**: `impr` = main's empty "Initial commit"; all content is staged-uncommitted from `early-impl`. Publication must choose commit-staged-tree vs rebase-onto-early-impl (recorded in Wave 2 review).
2. **runtime-mdc `.gitignore`**: early-impl's `target/` entry absent → `target/` now untracked (34 entries); restore ignore at publication.
3. **Staged/unstaged splits**: most repos have renames staged but content edits unstaged (or vice versa); `eco-publish` must `git add -A` per repo before committing.
4. **silver-bullet-strategy-parser-sdk** tracks `target/` in git (pre-existing); this build renamed surefire report files (4 deletions + 6 untracked under `target/`). Decide whether to include target churn in commits or restore.
5. **quant-research-engine** untracked `simulation-to-validate/` is pre-existing user content — exclude from commits.
6. **infra-plane** untracked `plan/` (`core-alignment` superseded plan + README) left untouched; infra-plane `.gitignore` covers `target/` but not `plan/` (core ignores `plan/`). Decide at publication whether to leave untracked or add the ignore entry — same question applies to rmdc's missing `target/` ignore (§5.2).
7. **hyperliquid-order-execution / binance-data-collector**: excluded by user; unchanged.
8. Majors/pre-releases already reported per repo in Wave 4 reviews (Boot 4.2.0, Jackson 3.3.0/`tools.jackson`, JUnit 6.1.3, web3j 6.1.0, okhttp-jvm 5.5.1, shade 3.6.2, maven-compiler 3.16.0).

## 6. Conclusion

- 15/15 verify commands PASS (incl. QRE dev tests 8/8 + 6/6).
- `git diff --check` clean except known pre-existing rmdc plan-doc whitespace.
- Zero legacy package/coordinate/Jackson-2 references in migrated code.
- All work uncommitted on `impr` branches as required.

**Ready for publication decision: YES** — pending user approval of `eco-publish` and resolution of flags §5.1–§5.3 at minimum.
