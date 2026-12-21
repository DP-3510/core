# Critic verdict — round 2, steps / verification / publication

- initiative: `oss-readiness-core`
- lens: step decomposition, verification realism, review-loop operability, publication plan, cost honesty, risk/rollback/escalation gates
- reviewed plan version: `PLAN.md` dated/last-updated 2026-12-09, STATUS `DRAFT`, revised after round 1
- verdict: `CHANGES_REQUESTED`

## Round-1 blocker recheck

The main round-1 execution blockers are materially corrected: the step-evidence mechanism now defines owners, timing, before/after copies, manifests, no-index diffs, untracked-file evidence, fix-round evidence, and env-file redaction; the old-core regexes use negative-prefix logic and no longer match correct `io.github.dp3510.core.*` names; `expl/consumer-maven` is the consistent canonical consumer path; package/Spring/JUnit/Jackson/plugin ordering is now consistent; the oversized round-1 documentation step was split; the env classifier is key-aware; rollback uses the recorded immutable baseline; the Central-plugin preflight is structural; the cost estimate was updated; and the master plan contains 21 schema-complete steps with an operable serial dependency chain.

Only the remaining concrete defects below block approval.

## Findings ordered by severity

### 1. BLOCKING — the git-history/publication privacy gate is still not an operable recorded pre-push prerequisite, and the detailed push checklist omits it

Affected locations:

- `PLAN.md:166` — requires a maintainer git-history/publication privacy decision before final publication.
- `PLAN.md:733` — correctly says publication stops if that decision is unanswered.
- `PLAN.md:760` — keeps the decision open.
- `sections/verification-publication-steps.md:576` — repeats the maintainer decision requirement.
- `sections/verification-publication-steps.md:1232-1240` — the executable pre-push gate checklist omits the git-history/publication privacy decision entirely.
- `sections/verification-publication-steps.md:1281-1290` — the env-template risk gate says the `.env` versus `.env.example` layout must be explicit before `impl-04`, but `impl-03` is the step that performs env/template hygiene and needs that decision before it starts.

Evidence and reasoning: the round-1 correction required either a no-value history audit or an explicit maintainer manual-history-review prerequisite with recorded evidence. The revision introduces the decision in prose, but does not define what evidence proves that it was answered, where that evidence is recorded, or what exact decision states are acceptable. More importantly, the detailed executable pre-push checklist can be satisfied without the decision because it checks branch, ancestry, worktree state, verification evidence, and reviews but not the privacy gate. A publication operator following `### 6.5 Push point and evidence recording` can therefore push while the master-plan privacy prerequisite remains unresolved. The `impl-04` reference is also too late as written: `impl-03` cannot choose the template layout without the decision.

Precise correction required:

1. Define the required recorded evidence before push, for example a `GIT_HISTORY_PUBLICATION_DECISION_RECORDED` entry in `STATUS.md` or final publication evidence containing the decision date, the maintainer-approved choice (`publish-existing-history` or `fresh/history-sanitized-publication`), confirmation that the decision was made after current-file sanitization, and a no-value attestation that agents did not scan or print historical secret values. If the maintainer performs a manual history review, record the attestation/evidence reference without storing or printing secret contents.
2. Add that exact evidence check to `sections/verification-publication-steps.md:1232-1240` so the detailed pre-push gate cannot pass without it.
3. Change the env-layout timing in `sections/verification-publication-steps.md:1290` from before `impl-04` to before `impl-03`, matching `PLAN.md:317-319`.
4. Keep the prohibition on agent scanning/printing historical secret values unchanged.

### 2. MAJOR — the canonical commit split has no destination for a permitted `LICENSE` correction

Affected locations:

- `PLAN.md:454` — `docs-02` touches `LICENSE` and `NOTICE`.
- `PLAN.md:460` — a small focused `LICENSE` or `NOTICE` correction is explicitly allowed if verification proves one is needed.
- `PLAN.md:687-692` — the canonical documentation commit includes `NOTICE` corrections but omits `LICENSE`.
- `sections/verification-publication-steps.md:1171-1185` — the detailed canonical commit table likewise includes `NOTICE` at line 1183 but omits `LICENSE`.

Evidence and reasoning: if license verification finds even the small focused correction expressly permitted by `docs-02`, none of the six canonical commits owns that modified file. The publication operator would either leave a tracked modification uncommitted and fail the final cleanliness gate, or improvise outside the approved commit split. This is a path-coverage inconsistency in the publication plan even though the likely outcome is no edit.

Precise correction required: update both canonical commit tables identically. Either add `LICENSE` alongside `NOTICE` to the `Synchronized open-source documentation.` commit as a conditional correction path, or add an explicitly conditional separate license/notice commit with a capitalized commit message and exact pathspec. Do not rely on operator improvisation.

## Open questions and unverified assumptions

1. I did not run Maven builds, the consumer build, or the release dry run because this critique was restricted to writing exactly one verdict file and those commands write build output.
2. The remaining findings do not depend on resolving the already disclosed external user gates such as Central namespace ownership, old-artifact distribution, security-contact enablement, or execution-time Jackson patch state.

## Required next action

Return these two corrections to the planner/orchestrator. A focused additional critique round is required after revision because finding 1 affects the safety and operability of the final publication gate.
