# Critic verdict — round 3 final focused review

- initiative: `oss-readiness-core`
- lens: focused verification of the remaining round-2 approval blockers: secret-safe env audit behavior, forbidden env host paths, strict-main file-logging behavior, pre-`impl-03` decision timing, git-history/prepush privacy gate, LICENSE/NOTICE commit consistency, canonical consumer path, 21-step schema/dependencies, STATUS rows, and plan-index state
- reviewed plan version: `PLAN.md` dated/last-updated 2026-12-09, `STATUS: DRAFT`, revised sections, `STATUS.md`, `plan/README.md`, and the three round-2 verdict files
- review date: 2026-12-09

## Verdict: CHANGES_REQUESTED

Most focused round-2 corrections are now present. The strict-main file-logging matrix now includes immediate module installation, the disabled replacement branch, and stale stopped-controller state; the env-layout and git-history decisions are consistently required before `impl-03`; the detailed pre-push gate now checks `GIT_HISTORY_PRIVACY_DECISION_EVIDENCE_OK`; LICENSE and NOTICE are consistently conditional documentation-commit paths; `expl/consumer-maven` is consistently canonical; the master plan has 21 schema-complete steps with an operable serial dependency chain; `STATUS.md` has the requested 21 rows in master order; and `plan/README.md` is now `IN_REVIEW`.

The plan is still not approval-ready because the env-audit safety control remains partially fail-open in concrete key-classification cases, and forbidden host-path verification still does not cover all public env-template content.

## Findings ordered by severity

### 1. BLOCKING — V-ENV still does not implement the required fail-closed sensitive-key predicate

Affected locations:

- `sections/verification-publication-steps.md:527-540` — the executable `secret_value_key` predicate.
- `sections/verification-publication-steps.md:560-568` and `sections/verification-publication-steps.md:591-615` — non-sensitive values are allowed by the separate safe-default classifier while sensitive keys are supposed to fail closed.
- `sections/docs-hygiene-style.md:296-298` — the prose policy explicitly includes key-material fields and says path-like suffixes never override sensitive classification.
- `reviews/round-2-readiness-completeness.md:34-37` — the unresolved round-2 correction required narrow exceptions plus passphrase and key-material forms.

Evidence and reasoning:

The exact/full-match placeholder part of the round-2 correction is fixed: `obvious_placeholder` now uses exact values and `fullmatch` patterns rather than substring matching (`sections/verification-publication-steps.md:542-548`). The sensitive-key predicate is still incomplete and contradictory:

1. It has no `PASSPHRASE` check and no `KEY_MATERIAL`/`KEYMATERIAL` check, even though round 2 explicitly required those forms at minimum and the revised prose still advertises key-material handling. For example, a numeric value under `TRUST_STORE_PASSPHRASE` or `APP_KEY_MATERIAL` is classified as `non-sensitive-key` and then passes `safe_nonsecret_value` through `normalized.isdigit()`, although a sensitive key must make numeric values `REVIEW-REQUIRED`.
2. The first predicate branch returns non-sensitive for every key containing `SECRET_PATH` before any token/password/credential/key-material check. That is not a narrow Vault-coordinate exception. A composite key such as `APP_SECRET_PATH_TOKEN` would be classified as non-sensitive even though it also names token material, again allowing digit-only or safe-default-shaped values through the wrong classifier. The documented deliberate exception is a Vault secret coordinate such as `NTW_VAULT_SECRET_PATH`, not an unlimited substring override.

This is not merely a naming concern. The audit's whole fail-closed guarantee depends on the key class. Misclassified sensitive keys receive the non-sensitive classifier and can pass in exactly the numeric/ordinary-value cases the round-2 finding required to be `REVIEW-REQUIRED`.

Required correction:

1. Add passphrase and key-material forms to the sensitive-material predicate, using the repository's uppercase/underscore env-key conventions and accounting for both separated and unseparated spellings where applicable.
2. Make sensitive-material detection win before coordinate exceptions. Replace the blanket `"SECRET_PATH" in upper` exception with an exact, explicitly documented allowlist of pure coordinate keys, at most including `NTW_VAULT_SECRET_PATH` and any equally pure path/coordinate keys the plan names. A key that also contains password/passphrase/token/credential/private-key/key-material material must remain sensitive.
3. Keep the corrected rule that `_FILE` or other path-like suffixes never override sensitive-material classification.
4. Add a no-value classifier acceptance matrix or equivalent inspection expectation proving that password, passphrase, token, credential, private-key, key-material, and secret-file key examples are sensitive; numeric values under those keys are `REVIEW-REQUIRED`; exact/full-match placeholders pass; and the narrow Vault-path coordinate remains non-sensitive.

### 2. BLOCKING — forbidden host paths in env-template comments or non-assignment lines remain outside every verification scan

Affected locations:

- `sections/verification-publication-steps.md:578-590` — V-ENV skips comments, blank lines, and lines without `=` before it performs the forbidden-host-path classification.
- `sections/verification-publication-steps.md:676-677` and `sections/verification-publication-steps.md:700` — V-HYGIENE excludes every env-like path and says those files are inspected only through V-ENV.
- `PLAN.md:321` and `PLAN.md:644` — the master plan relies on scans that exclude env-like paths and says env-like files are inspected only through V-ENV.

Evidence and reasoning:

The value-based forbidden-host-path correction is present for assignment values: after splitting `KEY=VALUE`, V-ENV classifies values equal to or below `/srv/docker-fs`, `/home`, or `/Users` as `FORBIDDEN-HOST-PATH` and fails them (`sections/verification-publication-steps.md:550-558`, `sections/verification-publication-steps.md:586-598`). However, the loop first discards comments and every line without `=` (`sections/verification-publication-steps.md:580-582`). Because V-HYGIENE intentionally excludes env-like files entirely to avoid printing secrets, no remaining scan inspects those skipped lines.

The nine tracked env templates are public template files, and their contents were not read during planning. A public template can therefore still expose a host-specific path in an explanatory comment, commented-out example, or malformed/non-assignment line while both required controls pass structurally. That leaves part of the exact round-2 env-host-path blind spot unresolved. The master `impl-03` acceptance also still says only that the safe scans excluding env-like paths show no active host path (`PLAN.md:321`); it does not explicitly state that env-template host-path freedom is supplied by the no-value V-ENV extension, which was part of the round-2 correction.

Required correction:

1. Extend V-ENV, or add a companion no-value env-template scan, so every non-empty line in every env-like template is checked for forbidden host-path literals before comment/non-assignment filtering. The output must remain redacted: path, line number, key or a non-assignment/comment marker, classification, and length/metadata only; never print the line or value.
2. Treat forbidden host-path hits in comments, examples, malformed lines, and assignments as `FORBIDDEN-HOST-PATH`/`REVIEW-REQUIRED` hard gate failures unless a reviewer explicitly classifies a deliberately documented negative example; do not silently skip them.
3. Update `impl-03` and final V-HYGIENE acceptance to state explicitly that non-env public files are covered by the safe file-type-filtered scans while env-like files are covered for forbidden host paths by the key-only/redacted V-ENV extension.

## Open questions and unverified assumptions

1. I did not read `.env`/`*.env` contents, print secret values, run Maven builds, create evidence directories, or perform git mutation. The audit findings above are derived from the executable classifier embedded in the plan and therefore do not depend on knowing any actual env value.
2. The git-history/prepush privacy gate is now structurally present and operable enough for this lens: the exact evidence fields are defined, `impl-03` is blocked without them, and the executable pre-push check emits `GIT_HISTORY_PRIVACY_DECISION_EVIDENCE_OK`. Its remaining reliance on maintainer honesty is inherent to a human privacy gate and is disclosed.

## Re-review requirement

A focused round-4 review is required after the planner corrects the two remaining env-audit defects. The correction should be small and localized; no broad redesign is needed.
