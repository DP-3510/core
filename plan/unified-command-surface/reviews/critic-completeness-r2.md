# Critic verdict — unified-command-surface — completeness / contract-implementability / step-sizing / verification-realism (r2)

Lens: COMPLETENESS + CONTRACT IMPLEMENTABILITY + STEP SIZING + VERIFICATION REALISM (round 2 — re-review of revised plan).
Reviewed: `sections/naming-spec.md`, `sections/execution-plan.md`, `sections/rename-manifest.md`,
`reviews/critic-completeness-r1.md` findings F1–F6, plus spot-checks against the actual repos
(`apps/{infra-plane,quant-research-engine,market-data-collector,runtime-market-data-collector,feature-engine}`,
`sdks/{core,infra-plane-integration-sdk,core-test-layer}`).
Date: session date. Plan state: PLANNING, pre-approval.

## Verdict: CHANGES (minor — two small residual defects; all r1 blocking findings resolved)

Every round-1 finding is substantively resolved and the revised plan is internally consistent,
acyclic, and repo-accurate. Two minor residual defects remain — both are one-line corrections,
neither blocks the architecture of the plan. A third r2 critique round is NOT required; the
orchestrator can apply the corrections and proceed to the approval gate.

---

## Round-1 finding resolution check

- **F1 (phantom FE file) — RESOLVED.** `naming-spec.md` §3.6 lockstep note (line ~188) now
  explicitly states `RunRandomEntriesSimulationCommand.java` lives in quant-research-engine,
  not feature-engine, and that FE needs no message edits. `app-fe-rename` is gone; `app-fe-verify`
  is verify-only. `app-qre-rename` owns the fix with the correct repo path
  (`apps/quant-research-engine/quant-research-engine/.../processing/RunRandomEntriesSimulationCommand.java`)
  — file verified to exist; `NextGenCommandSupport.java` verified at
  `.../commands/common/NextGenCommandSupport.java`. Residual stale text survives in §6 — see N1.
- **F2 (no-op impl steps) — RESOLVED.** `app-mdc-verify`, `app-rmdc-verify`, `app-fe-verify`
  are explicit VERIFY-ONLY steps: `touches: []`, acceptance = name-set greps + `clean verify` +
  "escalation if deviations found", and R13 records the scope-creep hazard. RMDC REST coupling
  is now a policy note (naming-spec OQ-2) routed to `policy-gates`, not implied work.
  Verified against the repos: MDC `L2CommandSetter` registers exactly the 9 §3.4 names,
  RMDC exactly the 13 §3.5 names, FE the 9 + `$ help` of §3.6 — "already canonical" claims are true.
- **F3 (conditional depends_on) — RESOLVED.** All `depends_on` are concrete ids; every impl
  step is `[]` (frozen `$ help`/`$ all-stats` rationale stated per-step and in §2.3). Graph is
  acyclic: impl → tests/docs → `final-verify-all`. Wave schedule §2.3 matches the graph exactly
  (Wave 0 `policy-gates`; Wave 1 = all `[]`-dep steps; Wave 2 = tests/docs; Wave 3 = core docs +
  final sweep). `ctl-rename-tests` correctly waits on BOTH `core-cmd-rename-impl` and
  `sdk-rename-impl`.
- **F4 (CHANGELOG criterion) — MOSTLY RESOLVED, residual in two docs steps — see N2.**
  `core-cmd-rename-docs` acceptance now has an explicit CHANGELOG rule (historical entries may
  retain old names; current/unreleased entry uses canonical). `sdk-rename-docs` references the
  core criterion. Verified `sdks/core/CHANGELOG.md` does contain renamed names (`$ rebuild-conf`
  :70,:76,:112, `$ run-stats` :150, `$ edit-env` :61) — the criterion is needed and correct.
- **F5 (gating text + tally) — RESOLVED.** §3.1 now correctly states 20 canonical names /
  11 hidden aliases / 2 removals / 31 total `placeCommand` calls. `rename-manifest.md` is an
  honest pointer to naming-spec §3; the gating block (execution-plan lines ~23-29) correctly
  describes approval as ratifying dispositions + OQ-1..OQ-6.
- **F6 (PLAN.md stub) — RESOLVED as flagged.** §2.5 records PLAN.md assembly (14 contract
  sections) as a pending orchestrator task before the approval gate. `PLAN.md` is still the
  5-line INTAKE stub — expected at this stage; must exist before user approval.

## Coverage re-check (fresh)

Every §3 disposition still maps to a step: §3.1→core-cmd-rename-{impl,tests,docs};
§3.2→sdk-rename-{impl,docs}; §3.3→app-infra-plane-{rename,docs}; §3.4/§3.5/§3.6→the three
verify steps; §3.7→app-qre-{rename,docs} (incl. embedded-message fixes);
§3.8/§3.10/OQ-3→`policy-gates`; §3.9/§3.10 plan-only→explicitly out of scope. No step lost
coverage in the re-scope; no manifest rename lacks a covering step.

## Findings (ordered by severity — all minor)

### N1 — Stale contradiction in naming-spec §6 OQ-6
- **Location:** `naming-spec.md` §6 OQ-6 (line ~277): "…apps/{infra-plane,
  quant-research-engine, **feature-engine (message fix only)**, market-data-collector (none),
  runtime-market-data-collector (none)}".
- **Evidence:** §3.6 was corrected to state FE needs NO edits (its embedded messages reference
  only unchanged names; the plural-name message fix is in QRE). OQ-6 still describes FE as
  receiving a "message fix", contradicting the corrected disposition and the verify-only
  re-scope of `app-fe-verify`.
- **Required correction:** reword OQ-6's repo list to reflect reality — real-change repos are
  sdks/core, sdks/infra-plane-integration-sdk, sdks/core-test-layer (tests), apps/infra-plane,
  apps/quant-research-engine; MDC/RMDC/FE are verify-only (zero-diff expected).

### N2 — Two docs steps omit CHANGELOG.md from acceptance greps while listing it in touches
- **Location:** `app-infra-plane-docs` (touches include `CHANGELOG.md`, line ~240; acceptance
  grep covers only `docs/ README.md`, line ~244) and `app-qre-docs` (touches include
  `CHANGELOG.md`, line ~295; acceptance grep covers `notes/ docs/ presets/ README.md`,
  line ~299). Same defect class as r1-F4, which was fixed only for core.
- **Evidence:** both repos DO have `CHANGELOG.md` (verified). Currently both files contain zero
  renamed-name hits (verified by grep), so this is latent rather than active — but the acceptance
  criterion is formally incomplete for a file in `touches`, and if a CHANGELOG entry is later
  added or an old name appears, nothing would catch it.
- **Required correction:** extend each acceptance grep to include `CHANGELOG.md` (or add the
  same "historical entries may retain old names" per-file criterion used for core/sdk).

## Non-blocking observations (no correction required)

- `depends_on` does not encode `policy-gates` → impl-step ordering; impl steps are `[]`-dep and
  rely on the gating preamble + Wave-0 schedule. This is documented and acceptable for a
  human/orchestrator-driven pipeline, but if the scheduler ever reads `depends_on` alone,
  impl steps could start before ratification. Consider adding `policy-gates` to impl-step
  `depends_on` or a one-line note that all impl steps implicitly depend on it.
- Verify-step acceptance greps use `src/main/java/**/L2CommandSetter.java` glob syntax that
  requires the implementer to locate the file (bash `**` needs globstar); harmless since the
  steps say "implementer locates via grep", and all target files were verified to exist.
- Step sizing remains fine: largest real-edit step (`app-qre-rename`) touches ~5 of ~40
  registrations plus embedded strings; `app-qre-docs` is large but mechanical; verify steps
  are single passes. All implementable in one focused session.

## Unverified assumptions

- No builds were run (read-only critique); command correctness verified against READMEs/AGENTS.md
  and repo file presence, not execution.
- `mvn test -Dtest='...'` surefire filtering for the listed core test classes assumed standard.

## Required after revision

Apply N1 + N2 (both one-line edits), then proceed to the approval gate — no further critic
round needed; corrections are mechanical and self-verifying.
