# Plan critique 01 — ecosystem-01-beta-alignment

- Lens: completeness against the user's task + verification realism + ecosystem correctness + step sizing.
- Reviewed: `PLAN.md` (STATUS: DRAFT, 2026-12-11), `STATUS.md`, `research/repo-inventory.md`, `research/sdk-repos-inventory.md`, `research/apps-other-inventory.md`.
- Verdict: **CHANGES**

## Findings (by severity)

### High

1. **Wave 4 is an unbounded mega-step that violates the step-sizing rule.**
   - Location: `PLAN.md` §10 "Wave 4 — external dependency modernization" (lines 125–127).
   - Evidence: one wave entry covers "all Wave 1–2 Java repos" (~15 repos) with a Boot `3.5 → 4.2.0` + Jackson 3 (`tools.jackson`) migration — a major framework migration, not a mechanical rename. The plan itself admits "This wave may be split into sub-steps per repo if Boot4/Jackson3 migration proves large" — i.e., the planner already knows it is oversized. A fresh-context agent cannot implement Boot4/Jackson3 migration across 15 repos in one focused session, and `infra-plane` already has an untracked `plan/core-alignment` initiative (`research/apps-other-inventory.md:86`) targeting exactly that migration with a different pom shape (BOM import, `io.github.dp-3510:infra-plane:1.5.1-beta-01-SNAPSHOT`, `mongodb-driver-sync`). Two initiatives editing the same pom/package tree will conflict.
   - Correction: replace Wave 4 with explicit per-repo sub-steps (one per Java repo, `depends_on` its Wave 1/2 step), each with its own inputs/acceptance; add an open question or confirmed decision on whether infra-plane's Boot4/Jackson3 work is executed here or deferred to `plan/core-alignment` (and if deferred, exclude infra-plane from Wave 4 to avoid double migration).

2. **No `mvn install` step for producer artifacts — Wave 2 verifies cannot resolve new coordinates.**
   - Location: `PLAN.md` §10 Wave 1/2 step acceptance lines (98–114) and §6 install order (line 63).
   - Evidence: every consumer step verifies with `clean verify`, which resolves internal deps from the local `~/.m2` repository. After a producer repo changes `groupId` to `io.github.dp-3510` and `version` to `1.5.1-beta-01-SNAPSHOT`, the artifact must be **installed**, not just verified, before any consumer can compile. Only `sdk-market-data` ambiguously says "verify ... after `mvn install`" (line 99) without stating what is installed or that every producer needs it. §6 lists an install order but no step performs it.
   - Correction: add to every Wave 1 and Wave 2 producer step an acceptance line `mvn -B -ntp -f <repo>/<module>/pom.xml clean install` (or state explicitly that each step runs `clean install` instead of `clean verify`), so downstream `depends_on` steps resolve the new `io.github.dp-3510:*:1.5.1-beta-01-SNAPSHOT` artifacts. Keep `clean verify` where tests/OWASP gates matter.

### Medium

3. **Core API drift is not addressed — package/coordinate rename alone will not compile for apps pinned to old core.**
   - Location: `PLAN.md` §4 mapping rules (lines 43–49), Wave 2 steps (107–114).
   - Evidence: apps pin core versions from `1.0-SNAPSHOT` (binance-data-collector, `research/apps-other-inventory.md:41` — research already warns "very old `core:1.0-SNAPSHOT` API (`CoreStarter.start()`, `Terminal::start`) will not match core `1.5.1-beta-01`", line 45) up to `1.5.0-SNAPSHOT`. SDKs pin `core:1.3.0-SNAPSHOT` (`research/sdk-repos-inventory.md:78-79,195-196,217-218`). The plan's rules cover packages/poms/docs only; nothing accounts for source-level API changes between core 1.0/1.3/1.4/1.5.0 and `1.5.1-beta-01` (starter signatures, `ModuleManager`, terminal commands, `ProcessingResult` API). `clean verify` will fail on these until code is adapted — this is implementation work, not verification.
   - Correction: add a mapping-rule/step note that each repo step includes "fix compile errors against `io.github.dp3510.core` 1.5.1-beta-01 API" as an explicit sub-concern, and flag binance-data-collector (core 1.0) and infra-plane (core 1.3.0, Boot 3.5.11) as highest-risk steps possibly needing their own research pass before implementation.

4. **Verification commands lack an explicit working directory; paths are only correct from each repo root.**
   - Location: `PLAN.md` §10 verify strings (lines 98–114) and §11 (line 135).
   - Evidence: actual pom paths are nested one level deep, e.g. `sdks/market-data-sdk/market-data-sdk/pom.xml`, `apps/feature-engine/feature-engine/pom.xml` (verified via `find`). The plan's `-f market-data-sdk/pom.xml` resolves correctly **only** when cwd is the repo root `sdks/market-data-sdk/` — research states this for core-test-layer (`research/sdk-repos-inventory.md:36`) but the plan never states the cwd convention. A fresh-context agent running from `own/` or the ecosystem root will get "POM not found".
   - Correction: in §11 state "all `mvn -f` commands run from the target repo's root directory" (or rewrite commands as repo-root-relative like `mvn -f market-data-sdk/market-data-sdk/pom.xml` from `own/sdks/`).

5. **Step sizing at the upper bound for the largest consumers; no split guidance.**
   - Location: `PLAN.md` §10 Wave 2 steps `app-feature-engine` (line 107) and `app-quant-research-engine` (line 109).
   - Evidence: feature-engine has ~26 package roots, 52 `market_data_sdk` importers, 10 infra-SDK importers, test-only `dev_tests`/`dev_tests.fakes` roots excluded from surefire plus `./scripts/run-dev-tests.sh` (`research/apps-other-inventory.md:62-69`); quant-research-engine has ~40 package roots and no surefire tests at all (`research/apps-other-inventory.md:134-141`). Each is one step covering package moves + pom + docs + compile fixes + dev-test evidence — likely more than one focused session for a fresh-context agent.
   - Correction: either pre-authorize a split (e.g., `app-feature-engine-code` then `app-feature-engine-docs`/`app-feature-engine-devtests`) in the step schema, or reduce scope per step (package+pom only, docs folded into Wave 3-style pass). At minimum, record in each step's `size` field why one repo = one step is acceptable.

### Low

6. **Undocumented non-git directories in scope roots.**
   - Location: `PLAN.md` §2 scope (line 18) vs `research/repo-inventory.md` (which lists only git repos).
   - Evidence: `own/apps/orch/` (controller tooling: `registry.md`, `tasks/`, `sweeps/`, `audits/`, `controller-loop-watch.py` — not a git repo, no `inbox/`+`README.md` mailbox signature) and `own/other/empty/` (empty dir, not a git repo) exist but are not mentioned anywhere in the plan or inventory.
   - Correction: add one line to §2 non-goals: "`apps/orch` (non-git controller tooling) and `other/empty` are excluded — not git repos / not ecosystem code."

7. **`core` itself has no explicit done/excluded statement.**
   - Location: `PLAN.md` §5/§10.
   - Evidence: core is the style reference and already on `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT` (`sdks/core/core/pom.xml:8-10`), but no step or non-goal says "core is already aligned; only verify/install it." §6 install order says "core (done)" without evidence of a completed `mvn install` of the beta SNAPSHOT into `~/.m2`, which Wave 1 depends on.
   - Correction: add a Wave-0/§3 note confirming core's `impr` state and that `mvn -B -ntp -f core/core/pom.xml clean install` is a Wave-1 precondition (or fold into `sdk-infra` depends_on).

8. **Wave 2 items could be parallel but are presented as one sequential wave.**
   - Location: `PLAN.md` §10 Wave 2 (lines 106–114).
   - Evidence: each app step touches a disjoint repo; after Wave 1 installs, they have no `touches` overlap and could run in parallel per the plan's own rule (line 83). Presenting them as a flat list without `depends_on` edges is fine, but the plan should state they are mutually independent to let the orchestrator parallelize.
   - Correction: add "Wave 2 steps are mutually independent; schedule in parallel after Wave 1 installs complete" (or explicit `depends_on: [sdk-*]` per step).

## Verified-as-sound items (for the record)

- Repo coverage is complete: all 22 git repos in the inventory map to a step or explicit N/A (console-controller, docker-images, runtime-exchanges-order-messenger). `other/infr-test-repo` correctly scoped as two modules with two verify commands.
- Mapping rules cover all discovered package-root exceptions found in research: default-package `Main` (hyperliquid-order-execution, core-test-layer), top-level `additional_modules.*` (hyperliquid-order-execution), test-only `dev_tests` (feature-engine test sources, quant-sdk `src/main` dev_tests, quant-research-engine `dev_tests`), `com.example.*` (excluded via console-controller N/A), mixed-case `HyperliquidL1Encoders` → `hyperliquid_l1_encoders`, and intentional misspellings kept (`metrices`, `configurations_secrets_managment`, `Compraision`, `Mextric`, `checkExistanceById`, `Permittion`).
- `groupId=io.github.dp-3510` / package `io.github.dp3510` split matches core exactly (`core/pom.xml:8`, `io/github/dp3510/core/...`).
- Verification commands match research-discovered commands, including OWASP skip flags for core-test-layer and binance-data-collector, and the non-surefire dev-test paths for feature-engine (`./scripts/run-dev-tests.sh` exists) and quant-research-engine (manual `dev_tests.processing()`).
- Publication correctly gated: no commit/push/PR without explicit request; `impr` branches from `origin/main`; per-repo commit splitting by concern in `eco-publish`.
- infra-plane-integration-sdk correctly keeps `1.5.1-beta-01-SNAPSHOT` and only needs groupId + package migration (already on new core coords — verified `infra-plane-integration-sdk/pom.xml:65`).

## Open questions for the planner/orchestrator

1. Should Wave 4 Boot4/Jackson3 migration be executed in this initiative at all, or deferred to per-repo initiatives (infra-plane's `plan/core-alignment` already exists)? This is the largest scope risk in the plan.
2. Is a uniform `1.5.1-beta-01-SNAPSHOT` version acceptable for *application* artifacts (apps, mtls test modules), or should apps keep independent versions? (Already open question 1 in the plan — this critique endorses keeping it an explicit gate item.)
3. For apps pinned to core ≤1.5.0, is API adaptation in-scope per repo step, or should a core-compatibility shim/migration guide be produced first?
4. Does `silver-bullet-strategy-parser-sdk` (no known consumers) still get the full treatment, or is it lower priority within Wave 1?
