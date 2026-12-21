# Critic verdict — round 4 env audit

- initiative: `oss-readiness-core`
- lens: authorized focused round-4 review of only the two round-3 blockers: fail-closed sensitive-key classification and forbidden host-path detection inside env-like templates
- reviewed plan version: `PLAN.md` created/last-updated 2026-12-09, `STATUS: DRAFT`; current `sections/verification-publication-steps.md`; `reviews/round-3-final-focused.md`
- review date: 2026-12-09

## Verdict: CHANGES_REQUESTED

The round-3 sensitive-key classification blocker is corrected: `PASSPHRASE`, separated and unseparated key-material forms, terminal `_KEY` forms, secret-file forms, and composite sensitive keys now fail closed, with only the exact `NTW_VAULT_SECRET_PATH` coordinate exception. Numeric values under sensitive keys cannot pass through the non-sensitive safe-default classifier.

The forbidden-host-path blocker is still not fully closed. The executable audit now covers assignment values, comments, and lines without `=`, but it discards the full-line host-path result as soon as a malformed assignment-like line contains `=`. A host-path literal in the key/prefix portion can therefore bypass every scan when the value portion is empty or placeholder-shaped.

## Findings ordered by severity

### 1. BLOCKING — V-ENV discards full-line forbidden-host-path hits after seeing `=`

Affected locations:

- `sections/verification-publication-steps.md:584-603` — the executable line loop, raw-line classification, filtering, split, and value-only reclassification.
- `sections/verification-publication-steps.md:624-630` — acceptance claims that detection applies to assignment values, comments, malformed lines, and non-assignment lines and that every hit fails the gate.
- `sections/verification-publication-steps.md:685-692` and `sections/verification-publication-steps.md:715` — V-HYGIENE excludes env-like files and leaves them to V-ENV, so there is no compensating scan.
- `PLAN.md:318`, `PLAN.md:321`, and `PLAN.md:644` — the master gate relies on V-ENV plus env-excluding hygiene scans for public-template path freedom.

Evidence and reasoning:

The loop correctly computes `line_path_category` from the raw line before comment/non-assignment filtering at `sections/verification-publication-steps.md:586`. However, that result is used only inside the branch for blank lines, comments, and lines without `=` at `sections/verification-publication-steps.md:587-597`. As soon as a line contains `=`, the script splits it at `sections/verification-publication-steps.md:598` and then replaces the effective classification with `forbidden_host_path_category(normalized)` at `sections/verification-publication-steps.md:600-603`, where `normalized` is only the right-hand value.

Consequently, a malformed assignment-like line carrying a forbidden host-path literal in the key/prefix portion and using an empty or explicitly placeholder-shaped right-hand value is not classified as `FORBIDDEN-HOST-PATH`. Because the malformed key is not sensitive and the empty/placeholder value passes `safe_nonsecret_value`, the audit can exit zero while the public template still exposes a host-specific path. The normal output path at `sections/verification-publication-steps.md:615` can also print the raw malformed key text; if that malformed key portion is itself the host-path-bearing text, the redaction expectation is weakened even though no right-hand value is printed.

This is a concrete residual part of the round-3 blocker, not a new redesign request. Round 3 required every non-empty env-template line to be checked before filtering and required host-path hits in comments, examples, malformed lines, and assignments to hard-fail. Since V-HYGIENE deliberately excludes env-like files, no other control covers this bypass.

Required correction:

1. For assignment-like lines, derive the hard-fail host-path classification from the raw full line, or union the already computed raw-line category with the value-only category, so a hit anywhere on the line is fail-closed.
2. When the hit is in a malformed key/prefix rather than in a valid assignment value, emit redacted malformed-line/key-length metadata instead of the raw malformed key text; never print the raw line or value.
3. Add a no-value acceptance/inspection matrix covering at least: forbidden host path in an assignment value, in a comment, in a non-assignment malformed line, and in a malformed assignment-like key/prefix with an empty or placeholder right-hand value.
4. While making this localized correction, finish the round-3 wording correction: `impl-03` and final V-HYGIENE acceptance should explicitly state that non-env public files are covered by the safe file-type-filtered scans, while env-like files are covered for forbidden host paths by the redacted V-ENV audit.

## Verified resolution of round-3 blocker 1

The sensitive-key predicate itself is now sound for the assigned round-3 cases:

1. `PASSPHRASE` is present at `sections/verification-publication-steps.md:535`; `KEY_MATERIAL` and `KEYMATERIAL` are present at `sections/verification-publication-steps.md:539-540`; password, token, credential, private-key, terminal `_KEY`, and secret forms are covered at `sections/verification-publication-steps.md:533-542`.
2. The only coordinate exception is exact `NTW_VAULT_SECRET_PATH` at `sections/verification-publication-steps.md:525` and `sections/verification-publication-steps.md:530-531`. There is no blanket `SECRET_PATH` substring exception. A composite such as a secret-path-plus-token key is not exact and remains sensitive through token/secret material detection.
3. No `_FILE` or other path-like suffix override exists, so secret-file and private-key-file forms remain sensitive.
4. Sensitive keys use only `obvious_placeholder` at `sections/verification-publication-steps.md:606-608`; that helper uses empty values, exact allowlisted values, or full-match patterns at `sections/verification-publication-steps.md:546-552`. Numeric values therefore become `REVIEW-REQUIRED` rather than passing through `safe_nonsecret_value`.
5. Acceptance items at `sections/verification-publication-steps.md:626-627` correctly require this fail-closed behavior and name the exact narrow Vault-coordinate exception.

## Open questions and unverified assumptions

1. I did not read `.env`/`*.env` contents, execute the audit against real env templates, print secret values, mutate git state, or write implementation files. The host-path finding is established from the executable classifier embedded in the plan using only synthetic reasoning.
2. I reviewed only the two round-3 blockers assigned for this round. This verdict makes no claim about the previously accepted strict-main, git-history, LICENSE/NOTICE, consumer-path, step-schema, STATUS, or plan-index areas.

## Re-review requirement

A short focused re-review is required after the planner makes the localized V-ENV full-line/malformed-assignment correction. No broad redesign is needed.
