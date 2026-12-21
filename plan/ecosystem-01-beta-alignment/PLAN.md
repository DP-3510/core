# PLAN — ecosystem-01-beta-alignment

- slug: `ecosystem-01-beta-alignment`
- created: 2026-12-11
- last-updated: 2026-12-11
- STATUS: APPROVED
- work type: `impr`
- purpose branch: `impr` in every touched repo (created from latest `origin/main` when absent)

## 1. Goal and outcome

Bring every DP-3510 repo under `own/` onto the same organization as `core`: reverse-domain Maven coordinates (`io.github.dp-3510`), core-style packages (`io.github.dp3510.<service_root>.*`), the shared `1.5.1-beta-01-SNAPSHOT` train, updated docs/deployment/usage examples, aligned internal and external pom dependencies, and updated consumers — without changing `infra-plane-integration-sdk` off `1.5.1-beta-01-SNAPSHOT`.

## 2. Confirmed scope and non-goals

Confirmed:

- All git repos under `own/apps`, `own/sdks`, `own/other` that are part of the DP-3510 ecosystem.
- Per-repo `impr` branch from latest `origin/main`.
- Core-style package roots and Maven coordinates; consumers included.
- Docs, deployment examples, usage examples, and pom dependencies (internal and external) aligned.
- Shared `1.5.1-beta-01` train; infra-plane-integration-sdk stays `1.5.1-beta-01-SNAPSHOT`.
- Include `core-test-layer`; update it to work with core `impr`.
- Report every major/pre-release dependency decision in chat.

Non-goals / explicit exclusions:

- No commit/push/PR unless explicitly requested later.
- `sdks/core` is already aligned (`io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT`, `io.github.dp3510.core.*`); it is a precondition, not a step.
- Non-git/tooling dirs are excluded: `own/apps/orch` (controller tooling) and `own/other/empty`.
- `apps/console-controller` (`com.example.*`, generic Spring/Vault, no DP-3510 deps) is assessed as N/A unless the user overrides.
- `apps/runtime-exchanges-order-messenger` is effectively empty; `other/docker-images` is a deployment template — docs/deployment examples only, no Java rename.
- No renames of established class/method/field identifiers or intentional misspellings (`metrices`, `configurations_secrets_managment`, `Compraision`, `Mextric`, `Additionl`, `OwnedEntites`, `checkExistanceById`, `Permittion`).

## 3. Current-state constraints (evidence)

- Only `sdks/core` uses `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT` + `io.github.dp3510.core.*` (`research/sdk-repos-inventory.md:5-6`).
- Only `sdks/infra-plane-integration-sdk` is migrated to new core coords but still has groupId `DP-3510-frameworks` and package root `infra_plane_integration_sdk` (`research/sdk-repos-inventory.md:119-161`).
- Every other Java repo uses legacy `core.*`/snake-case packages and `DP-3510-frameworks`/`own-frameworks` coords with stale versions (`research/apps-other-inventory.md:7-9,217-224`).
- Jackson split: core/infra SDK on Jackson 3 (`tools.jackson`); quant-sdk undeclared Jackson 2, hyperliquid-java-sdk Jackson 2.17.3, core-test-layer Jackson 2 via old core (`research/sdk-repos-inventory.md:253-256`).
- Several repos are docs-only or templates; verification is non-uniform (nested `-f <module>/pom.xml`, dev-tests bypass surefire, OWASP dependency-check, untracked plans) (`research/apps-other-inventory.md:217-224`).
- Apps pin core `1.0.0`–`1.5.0-SNAPSHOT`; package/coordinate rename alone will NOT compile against core `1.5.1-beta-01` API — each consumer step must include "fix compile against beta core" (`research/apps-other-inventory.md:37-39,219-222`).

## 4. Conventions and mapping rules

- Maven coordinates: all DP-3510 artifacts → `groupId=io.github.dp-3510`, `artifactId` unchanged, `version=1.5.1-beta-01-SNAPSHOT` (uniform shared train). Internal deps reference these coords.
- Package root: `io.github.dp3510.<service_root>` where `service_root` = snake_case artifact/module name (e.g., `market_data_sdk`, `feature_engine`, `infra_plane_integration_sdk`).
- Subpackage rule: `io.github.dp3510.<service_root>.<original_subpath_after_old_root>`; packages not under an old root are placed under `<service_root>` with normalized snake segments.
- Package segments normalized to lower_snake (fix `HyperliquidL1Encoders` dir/package → `hyperliquid_l1_encoders`); class names and intentional misspellings unchanged.
- Default-package `Main` → `<service_root>` package. `additional_modules.*` → `<service_root>.additional_modules.*`. Test-only `dev_tests` → `<service_root>.dev_tests` unless already under the service root.
- `core-test-layer`: `core_test` → `io.github.dp3510.core_test`; default-package `Main.java` → `io.github.dp3510.core_test`.
- External deps: latest stable GA by default; newer milestones/RCs reported but not applied unless explicitly approved; majors reported in chat.
- Verification cwd: every Maven command runs from that repo's root and uses `-f <module>/pom.xml` because poms are nested one level down (e.g., `cd sdks/market-data-sdk && mvn -B -ntp -f market-data-sdk/pom.xml clean verify`).

## 5. Proposed structure / per-repo targets

SDKs (dependency order): infra-plane-integration-sdk → market-data-sdk → quant-sdk → custom-strategy-01-parser-sdk → silver-bullet-strategy-parser-sdk → hyperliquid-java-sdk → core-test-layer.

Apps/consumers: feature-engine, market-data-collector, quant-research-engine, runtime-market-data-collector, hyperliquid-order-execution, infra-plane, binance-data-collector, other/infr-test-repo (mtls-server/mtls-client).

Docs-only/plan repos: network-controller, order-execution-clients-messenger-tlg, runtime-decision-engine, runtime-feature-engine, runtime-exchanges-order-messenger (docs alignment only).

N/A/template: console-controller (assess only), docker-images (deployment examples only).

## 6. Ecosystem integration

- Precondition: `cd sdks/core && mvn -B -ntp -f core/pom.xml clean install` so `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT` is in `~/.m2`.
- Install order for verification: core (precondition) → infra-plane-integration-sdk → market-data-sdk → quant-sdk/custom/silver parser SDKs → hyperliquid-java-sdk → apps/consumers. `core-test-layer` is a leaf that only needs core + infra-plane-integration-sdk, so it installs in Wave 1 right after `sdk-infra`.
- Producer/library steps must run `clean install` (not only `clean verify`) so consumers resolve the new SNAPSHOT coordinates; consumer steps run `clean verify` after upstream installs.
- Consumers must migrate in lockstep because old `core.*` and new `io.github.dp3510.core.*` types cannot mix on one classpath (`research/sdk-repos-inventory.md:246-249`).
- Apps currently pin stale SNAPSHOTs; all internal deps move to `io.github.dp-3510:*:1.5.1-beta-01-SNAPSHOT` and each consumer fixes compile against the beta core API.

## 7. Data contracts

Not applicable — no API/data contract changes; only packages, coordinates, versions, docs, and dependency declarations.

## 8. Deployment plan

- Update deployment/usage examples and docs per repo (READMEs, `docs/`, `plan/` evidence, docker/env templates where they reference artifacts/versions/packages).
- `other/docker-images` is a template: update generic references only if they cite artifact coordinates/versions.
- No new deployment images.

## 9. Control and operational surface

- Terminal commands, endpoints, and logs unchanged except where package strings appear in help/stats text or component-scan annotations (`@ComponentScan`, `@SpringBootApplication` scan lists) — those must be updated to new package roots.

## 10. Step decomposition (waves)

Each repo step = create/use `impr` from latest `origin/main`, apply mapping rules, update pom coords/deps, update docs/examples/deployment references, run the repo verification command, and receive independent review. Library/producer steps use `clean install`; consumer steps use `clean verify`. Steps in the same wave may run in parallel only if `touches` do not overlap; dependency-ordered waves are sequential. Wave 2 app steps touch disjoint repos and MAY run in parallel after Wave 1 installs complete. Compact entries (Wave 3 docs, Wave 4 ext) share these fields: stage docs|implementation, depends_on the prior wave's repo step, touches the listed repo's docs/pom/sources, acceptance = repo verify/docs-grep clean + majors reported, size = one repo or docs set. Every Wave 4 `ext-*` step MUST re-run its repo's Wave 1/2 verify command (`clean install` for SDK producers, `clean verify` for apps, same OWASP skip flags) and report majors/pre-releases before acceptance.

### Wave 0 — freeze rules (this plan)
- id: eco-00
- stage: implementation
- title: Freeze mapping rules and exception list
- goal: Approved PLAN.md is the contract for all repo steps.
- depends_on: []
- touches: [plan/ecosystem-01-beta-alignment/**]
- inputs: [research/*.md, user decisions]
- outputs: [approved PLAN.md]
- acceptance: user approval recorded in STATUS.md.
- size: planning artifact

### Wave 1 — SDK layer (sequential; producers use `clean install`)
- id: sdk-infra — infra-plane-integration-sdk (package→`io.github.dp3510.infra_plane_integration_sdk`, groupId→`io.github.dp-3510`, keep version, update docs/getting-started groupId refs). verify `cd sdks/infra-plane-integration-sdk && mvn -B -ntp -f infra-plane-integration-sdk/pom.xml clean install`.
- id: sdk-market-data — market-data-sdk (→`io.github.dp3510.market_data_sdk`, core dep→`io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT`). verify `cd sdks/market-data-sdk && mvn -B -ntp -f market-data-sdk/pom.xml clean install`.
- id: sdk-quant — quant-sdk (→`io.github.dp3510.quant_sdk`, fix undeclared Jackson→Jackson3/`tools.jackson` decision, dev_tests under service root). verify `cd sdks/quant-sdk && mvn -B -ntp -f quant-sdk/pom.xml clean install`.
- id: sdk-custom-strategy — custom-strategy-01-parser-sdk (→`io.github.dp3510.custom_strategy_parser_01_sdk`, deps market-data-sdk+core beta). verify `cd sdks/custom-strategy-01-parser-sdk && mvn -B -ntp -f custom-strategy-01-parser-sdk/pom.xml clean install`.
- id: sdk-silver-bullet — silver-bullet-strategy-parser-sdk (→`io.github.dp3510.silver_bullet_strategy_parser_sdk`, deps market-data-sdk+core beta). verify `cd sdks/silver-bullet-strategy-parser-sdk && mvn -B -ntp -f silver-bullet-strategy-parser-sdk/pom.xml clean install`.
- id: sdk-hyperliquid — hyperliquid-java-sdk (→`io.github.dp3510.hyperliquid_java_sdk`, normalize `HyperliquidL1Encoders` package segment, external deps latest-stable decision incl. Jackson2/web3j). verify `cd sdks/hyperliquid-java-sdk && mvn -B -ntp -f hyperliquid-java-sdk/pom.xml clean install`.
- id: sdk-core-test — core-test-layer (→`io.github.dp3510.core_test`, package default Main, deps core+infra SDK beta, address OWASP/spring-boot-plugin hazards or document skips). verify `cd sdks/core-test-layer && mvn -B -ntp -f core-test-layer/pom.xml clean install -Ddependency-check.skip=true`.

### Wave 2 — Java apps/consumers (after Wave 1 installs; may parallelize disjoint repos)
Each step includes "fix compile against `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT` API" as an explicit sub-concern.
- id: app-feature-engine — feature-engine (largest consumer; packages + 4 deps + dev_tests decision; pre-authorized split into package-rename and pom/API-fix sub-steps if one session is too large). verify `cd apps/feature-engine && mvn -B -ntp -f feature-engine/pom.xml clean verify` and `./scripts/run-dev-tests.sh` if feasible.
- id: app-market-data-collector — market-data-collector. verify `cd apps/market-data-collector && mvn -B -ntp -f market-data-collector/pom.xml clean verify`.
- id: app-quant-research-engine — quant-research-engine (pre-authorized split like feature-engine; manual dev-tests per AGENTS.md). verify `cd apps/quant-research-engine && mvn -B -ntp -f quant-research-engine/pom.xml clean verify`.
- id: app-runtime-market-data-collector — runtime-market-data-collector. verify `cd apps/runtime-market-data-collector && mvn -B -ntp -f runtime-market-data-collector/pom.xml clean verify`.
- id: app-hyperliquid-order-execution — hyperliquid-order-execution (fix `additional_modules.*`+default Main, stale SDK coord, possible secret-like comment → verify before publication). verify `cd apps/hyperliquid-order-execution && mvn -B -ntp -f hyperliquid-order-execution/pom.xml clean verify`.
- id: app-infra-plane — infra-plane (has untracked `plan/core-alignment` for Boot4/Jackson3; default decision: fold/supersede that plan into this initiative and coordinate, packages + core dep + beta API fixes). verify `cd apps/infra-plane && mvn -B -ntp -f infra-plane/pom.xml clean verify`.
- id: app-binance-data-collector — binance-data-collector (preserve dirty pom/source; packages + core dep + beta API fixes; OWASP skip for routine verify). verify `cd apps/binance-data-collector && mvn -B -ntp -f binance-data-collector/pom.xml clean verify -Ddependency-check.skip=true`.
- id: other-infr-test — infr-test-repo mtls-server/mtls-client (packages + core dep + beta API fixes; two modules). verify `cd other/infr-test-repo && mvn -B -ntp -f mtls-server/pom.xml clean verify` and `mvn -B -ntp -f mtls-client/pom.xml clean verify`.

### Wave 3 — docs-only / plan repos and templates
- id: docs-network-controller — update planned package/deps to beta coords; no code.
- id: docs-order-execution-clients-messenger-tlg — same.
- id: docs-runtime-decision-engine — same.
- id: docs-runtime-feature-engine — same.
- id: docs-runtime-exchanges-order-messenger — empty; record N/A.
- id: docs-console-controller — assess N/A; update only if user overrides exclusion.
- id: docs-docker-images — update deployment template references if they cite coords/versions.

### Wave 4 — external dependency modernization (per repo, after Waves 1–3 stable)
One step per Java repo; each updates external deps to latest stable GA and, for Spring Boot apps, proposes Boot `4.2.0` BOM + Jackson 3 (`tools.jackson`) + Java 21 to match core/infra. Majors/pre-releases reported in chat. Non-Java/docs repos excluded.
- id: ext-sdk-infra, ext-sdk-market-data, ext-sdk-quant, ext-sdk-custom-strategy, ext-sdk-silver-bullet, ext-sdk-hyperliquid, ext-sdk-core-test
- id: ext-app-feature-engine, ext-app-market-data-collector, ext-app-quant-research-engine, ext-app-runtime-market-data-collector, ext-app-hyperliquid-order-execution, ext-app-infra-plane, ext-app-binance-data-collector, ext-other-infr-test
- infra-plane note: its untracked `plan/core-alignment` already targets Boot4/Jackson3; default is to fold/supersede it here rather than run two migrations (open question 4).

### Wave 5 — ecosystem verification & publication
- id: eco-verify — clean install order across repos, run all verify commands, dev-tests where applicable, `git diff --check` everywhere, produce final report with majors/pre-releases and publication result.
- id: eco-publish — only if user explicitly approves: per-repo commits on `impr` split by concern (packages, pom coordinates, docs/examples, external deps), then push.

## 11. Verification plan

Per-repo commands are in `research/sdk-repos-inventory.md` and `research/apps-other-inventory.md`; all run from each repo root with `-f <module>/pom.xml`. Ecosystem order: install libraries before consumers; use `-Ddependency-check.skip=true` for OWASP-bound repos unless the CVE gate is required; run dev-tests separately where surefire excludes them. Final gate: all repo verifies green (or documented pre-existing failures), `git diff --check` clean, no legacy `core.*`/old groupId imports remain in migrated repos.

## 12. Publication plan

- No publication approved yet.
- If approved: one `impr` branch per repo from latest `origin/main`; commits split by concern; push each repo's `impr` once at the end (or per-repo as directed). Never `main`.

## 13. Open questions — resolved at approval gate (2026-12-11)

1. Uniform `1.5.1-beta-01-SNAPSHOT` for ALL DP-3510 artifacts — APPROVED.
2. GroupId migration to `io.github.dp-3510` for all DP-3510 artifacts — APPROVED.
3. Exclusions — APPROVED, plus user-added exclusions: `apps/binance-data-collector` and `apps/hyperliquid-order-execution` are OUT of scope.
4. Wave 4 = Boot `4.2.0` + Jackson 3 per repo — APPROVED; infra-plane `plan/core-alignment` folded/superseded here.
5. Package-segment normalization to lower_snake while keeping class names/misspellings — APPROVED.
