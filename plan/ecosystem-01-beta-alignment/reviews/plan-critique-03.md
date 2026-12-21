# Plan critique 03 — ecosystem-01-beta-alignment

- Lens: narrow re-check of the three findings from `reviews/plan-critique-02.md` only (Wave 4 ext-* acceptance, compact-entry schema fields, §6 core-test-layer ordering), plus a scan for new blocking defects introduced by those edits.
- Reviewed: revised `PLAN.md` (STATUS: DRAFT, last-updated 2026-12-11), `reviews/plan-critique-02.md`.
- Verdict: **APPROVE** — all three prior findings are resolved; no new blocking defect found.

## Resolution check against critique-02 findings

| # | Prior finding | Status in revised PLAN.md |
|---|---------------|---------------------------|
| 1 (Medium) | Wave 4 `ext-*` steps had no per-step verification or acceptance | Resolved — §10 line 89 adds: "Every Wave 4 `ext-*` step MUST re-run its repo's Wave 1/2 verify command (`clean install` for SDK producers, `clean verify` for apps, same OWASP skip flags) and report majors/pre-releases before acceptance." This is exactly the one-line preamble fix the critique required. `clean install` for SDK producers is additionally correct here (not just `clean verify`) because downstream consumers may need the rebuilt artifact. OWASP skip flags are carried via "same OWASP skip flags", covering `sdk-core-test` / `app-binance-data-collector`. |
| 2 (Low) | Step schema fields absent for Wave 3/4 compact entries | Resolved — §10 line 89 now defines shared compact-entry fields: "stage docs|implementation, depends_on the prior wave's repo step, touches the listed repo's docs/pom/sources, acceptance = repo verify/docs-grep clean + majors reported, size = one repo or docs set." This covers both Wave 3 docs ids and Wave 4 `ext-*` ids with `depends_on` (prior wave's repo step — which maps each `ext-<repo>` to its Wave 1/2 counterpart), `touches`, `acceptance`, and `size`. Wave 1/2 retain inline verify strings with wave-position ordering, which critique-02 accepted as non-blocking. |
| 3 (Low) | §6 install order vs Wave 1 placement of `core-test-layer` disagreed | Resolved — §6 line 68 now states: "`core-test-layer` is a leaf that only needs core + infra-plane-integration-sdk, so it installs in Wave 1 right after `sdk-infra`." This is precisely the "leaf installable any time after its deps" correction requested, and it is consistent with the verified dependency set. |

## New-defect scan of the edited regions

- Line 89's compact-field preamble is grammatically dense but unambiguous; `stage docs|implementation` maps cleanly onto the step schema's stage enum.
- Wave 4 `ext-*` ids (lines 134–135) map 1:1 to Wave 1/2 repo steps; the acceptance rule references "its repo's Wave 1/2 verify command", which exists for all 15 ext steps (7 SDK + 8 app/consumer). Wave 3 docs repos correctly have no `ext-*` counterpart.
- §6 line 68 keeps the sequential list ending at "apps/consumers" and adds the leaf note as a separate sentence — no contradiction with §10 Wave 1 (`sdk-core-test`, line 110) remains.
- No edits touched §11–§13 verification/publication/open-questions content; the no-publication gate (`eco-publish`, line 140) and approval-gated open questions are unchanged.

## Non-blocking observation (no correction required)

- §6 says `core-test-layer` "installs in Wave 1 right after `sdk-infra`", while §10 Wave 1 lists `sdk-core-test` last in the sequential wave (line 110). Both positions are valid given its stated deps (core + infra SDK only), and the load-bearing claim — leaf, deps satisfied early — is now explicit. An implementer placing it last in Wave 1 is equally correct; no plan change needed.

## Findings (by severity)

None blocking. The single observation above is informational only.

## Open questions / unverified assumptions

- Carried unchanged from critique-02: open questions 1–5 in §13 remain gated on user approval (uniform SNAPSHOT version, `io.github.dp-3510` groupId, exclusions, Boot 4.2.0/Jackson 3 + infra-plane `plan/core-alignment` fold, package-segment normalization). Wave 4's scope stays conditional on open question 4, which the plan already handles via the approval gate.
- Carried: stale existing `impr` branch handling is still unspecified (minor; implementer should fetch/fast-forward or recreate per repo at step start).

## Recommendation

Plan is sound for this lens. No further critique round required on these three findings; the plan may proceed to user approval.
