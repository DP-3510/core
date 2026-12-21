# Plan critique 02 — ecosystem-01-beta-alignment

- Lens: completeness against the user's task + verification realism + ecosystem correctness + step sizing.
- Reviewed: revised `PLAN.md` (STATUS: DRAFT, last-updated 2026-12-11), `STATUS.md`, prior verdict `reviews/plan-critique-01.md`, plus live filesystem checks of `own/` repo layout and pom paths.
- Verdict: **CHANGES** (one medium verification-realism gap; all eight prior findings are resolved).

## Resolution check against critique-01 findings

| # | Prior finding | Status in revised PLAN.md |
|---|---------------|---------------------------|
| 1 | Wave 4 unbounded mega-step | Resolved — §10 Wave 4 (lines 132–136) now enumerates one `ext-*` id per Java repo (7 SDK + 8 app/test steps), scoped to external deps + Boot 4.2.0/Jackson 3 proposal per repo. |
| 2 | No `mvn install` for producers | Resolved — §6 line 69 states producer/library steps run `clean install`, consumers `clean verify`; §10 line 89 repeats the rule and Wave 1 header (line 103) declares producers use `clean install`. |
| 3 | Core API drift unaddressed | Resolved — §10 line 113 adds "fix compile against `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT` API" as an explicit sub-concern for every Wave 2 step; §3 line 42 records the evidence. |
| 4 | Missing cwd for Maven commands | Resolved — §4 line 53 fixes the convention: commands run from each repo root with `-f <module>/pom.xml`; every verify string in §10 already uses that form. Verified against the filesystem: all 7 SDK poms and all 8 app poms sit exactly one level down (`sdks/<repo>/<repo>/pom.xml`, `apps/<repo>/<repo>/pom.xml`, `other/infr-test-repo/{mtls-server,mtls-client}/pom.xml`). |
| 5 | feature-engine / QRE sizing | Resolved — §10 lines 114 and 116 pre-authorize a split into package-rename and pom/API-fix sub-steps when one session is too large. |
| 6 | Non-git dirs undocumented | Resolved — §2 line 30 excludes `own/apps/orch` and `own/other/empty`; both confirmed present and non-git. |
| 7 | Core done-state precondition | Resolved — §2 line 29 marks core aligned as a precondition; §6 line 67 adds the concrete precondition `cd sdks/core && mvn -B -ntp -f core/pom.xml clean install` (path verified: `sdks/core/core/pom.xml` is the module pom). |
| 8 | Wave 2 parallelism unstated | Resolved — §10 line 89 states Wave 2 app steps touch disjoint repos and MAY run in parallel after Wave 1 installs. Verified safe: no app pom depends on another app's artifactId (all internal deps resolve to `core`, `infra-plane-integration-sdk`, `market-data-sdk`, `custom-strategy-parser-01-sdk`, `hyperliquid-java-sdk` — all Wave 1 producers). |

## Findings (by severity)

### Medium

1. **Wave 4 `ext-*` steps have no per-step verification or acceptance — a Boot 4.2.0/Jackson 3 migration can land unverified until Wave 5.**
   - Location: `PLAN.md` §10 Wave 4 (lines 132–136).
   - Evidence: each `ext-*` entry is a bare id plus a shared description ("updates external deps to latest stable GA and ... proposes Boot `4.2.0` BOM + Jackson 3"). Unlike Wave 1/2 steps, no verify command, no `clean install`/`clean verify` requirement, and no acceptance criterion is attached. A Boot-major + Jackson-3 migration is exactly the kind of change that breaks compilation; per the pipeline rule "every implemented step receives independent review," the reviewer would have no commanded evidence for these 15 steps. `eco-verify` (line 139) re-runs everything only after all of Wave 4 completes, so a broken intermediate state would not be caught at the step that caused it.
   - Correction: add to the Wave 4 preamble (or per step) an explicit acceptance rule: "each `ext-*` step re-runs its repo's Wave 1/2 verification command (`clean install` for SDK producers, `clean verify` for apps/test modules, with the same `-Ddependency-check.skip` flags) and reports majors/pre-releases before the step is accepted." One line in §10 suffices; no new step ids needed.

### Low

2. **Step schema fields are absent for Wave 3 and Wave 4 entries.**
   - Location: `PLAN.md` §10 Waves 3–4 (lines 123–136).
   - Evidence: the plan-format contract requires every step to carry `depends_on`, `touches`, `inputs`, `outputs`, `acceptance`, and `size`. Wave 3 docs steps and Wave 4 `ext-*` ids are compressed one-liners with none of these. Waves 1–2 carry verify strings inline but also lack formal `depends_on`/`size` fields; ordering is only implied by wave position.
   - Correction: not blocking if the orchestrator accepts wave-position ordering, but add at minimum `depends_on` (Wave 3/4 → prior wave ids; `ext-<repo>` → its Wave 1/2 counterpart) and an `acceptance` line per step group. If full schema conformance is waived, record that waiver explicitly in §10.

3. **§6 install order lists `core-test-layer` after apps, but Wave 1 installs it before Wave 2.**
   - Location: `PLAN.md` §6 line 68 vs §10 Wave 1 (`sdk-core-test`, line 110).
   - Evidence: §6 order ends "... → apps/consumers → core-test-layer" while `sdk-core-test` executes in Wave 1 (before any app). Both positions are technically valid if core-test-layer only needs core + infra SDK (research indicates those deps), but the two sections disagree and a fresh agent could sequence installs wrongly.
   - Correction: align §6 with execution order (core-test-layer within/after the SDK block it depends on) or add a parenthetical that core-test-layer is a leaf installable any time after its deps.

## Verified-as-sound items (for the record)

- Coverage vs user requirements is complete: all git repos under `own/apps`, `own/sdks`, `own/other` map to a step or explicit N/A/exclusion; consumers, `core-test-layer`, docs/deployment/usage examples, internal+external pom deps, shared `1.5.1-beta-01` train, infra SDK pinned at `1.5.1-beta-01-SNAPSHOT`, `impr`-from-`origin/main`, major-decision reporting, and the no-publication gate are all present.
- All verify commands in §10 resolve against the real filesystem (nested `<repo>/<repo>/pom.xml` layout confirmed for every repo; `infr-test-repo` has two top-level module poms matching the two `-f` commands).
- OWASP skip flags preserved where research flagged them (`sdk-core-test`, `app-binance-data-collector`); dev-test paths (`./scripts/run-dev-tests.sh` for feature-engine, manual `dev_tests.processing()` for QRE) carried from research.
- Publication remains correctly gated: `eco-publish` runs only on explicit user approval, per-repo `impr` branches, commits split by concern, never `main`.

## Open questions / unverified assumptions

1. (Carried, now gated) Uniform `1.5.1-beta-01-SNAPSHOT` for app artifacts and Boot `4.2.0` + Jackson 3 migration remain open questions 1 and 4 — Wave 4's scope is conditional on the user's answers; the plan handles this correctly via the approval gate.
2. What if a repo already has an `impr` branch that is stale relative to `origin/main`? §2/§12 say "created from latest `origin/main` when absent" but do not specify rebase/reset behavior for an existing stale `impr`. Minor; recommend the implementer fetch and fast-forward or recreate per repo at step start.
3. `app-infra-plane` depends on resolution of open question 4 (fold/supersede its untracked `plan/core-alignment`); if the user defers Boot4, Wave 2's infra-plane step and Wave 4's `ext-app-infra-plane` scope both change — acceptable as gated, but STATUS.md should record the dependency when answered.
