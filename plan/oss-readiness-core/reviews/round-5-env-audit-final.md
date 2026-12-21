# Critic verdict — round 5 env audit final

- initiative: `oss-readiness-core`
- lens: authorized final focused micro-recheck of only the round-4 V-ENV blocker: assignment-like lines must union raw full-line and value host-path detection, malformed key/prefix metadata must be redacted, and values must never be printed
- reviewed plan version: current `sections/verification-publication-steps.md`; prior blocker in `reviews/round-4-env-audit.md`
- review date: 2026-12-09

## Verdict: APPROVED

The exact round-4 blocker is closed. No blocking findings remain within the assigned micro-recheck scope.

## Findings ordered by severity

None.

## Why the round-4 blocker is resolved

1. Raw full-line detection is now retained for assignment-like lines instead of being discarded. The audit computes `line_path_category` from the complete raw line before blank/comment/non-assignment filtering at `sections/verification-publication-steps.md:591-594`. After splitting an assignment-like line at `sections/verification-publication-steps.md:605-607`, it calculates `path_category = line_path_category or forbidden_host_path_category(normalized)` at `sections/verification-publication-steps.md:609`. This is the required union behavior: a forbidden host path in the raw key/prefix portion, elsewhere on the raw line, or in the right-hand value produces the hard-fail classification. The value-only check cannot erase or supersede the raw-line hit.
2. The fail-closed path is complete. When `path_category` is non-empty, the script forces `safe = False` and `state = "FORBIDDEN-HOST-PATH"` at `sections/verification-publication-steps.md:610-612`, increments `issues` at `sections/verification-publication-steps.md:619-620`, and exits nonzero when any issue exists at `sections/verification-publication-steps.md:625-626`. Therefore a malformed assignment-like line with a forbidden host path in its key/prefix cannot bypass the gate merely because its right-hand value is empty or placeholder-shaped.
3. Malformed key/prefix output is redacted. `env_key_metadata` returns `<redacted-key-prefix>` when the key/prefix itself contains a forbidden host path and `<malformed-key>` for any key that is not a valid env key at `sections/verification-publication-steps.md:566-571`. The normal audit output uses only this `key_metadata` at `sections/verification-publication-steps.md:622-623`; it does not print the raw malformed key/prefix.
4. Values are not printed. The assignment-line output emits only `value-length={len(normalized)}` at `sections/verification-publication-steps.md:623`, while comment/empty/malformed-non-assignment output emits `value-length=redacted` at `sections/verification-publication-steps.md:603`. No audit print statement emits `raw`, `line`, `value`, or `normalized` contents.
5. The written acceptance contract now matches the corrected executable behavior: `sections/verification-publication-steps.md:636` explicitly requires detection in assignment values, raw assignment key/prefix portions, comments, malformed lines, and non-assignment lines; explicitly states that assignment-line detection unions the raw full line with the right-hand value; and explicitly requires malformed keys/prefixes to be emitted only as `<malformed-key>` or `<redacted-key-prefix>` with raw values never printed.
6. The compensating-scan gap remains closed by design rather than by exception: V-HYGIENE still deliberately excludes env-like files from value-printing recursive greps at `sections/verification-publication-steps.md:693-700` and states that env-like files are inspected only through V-ENV at `sections/verification-publication-steps.md:723`. That exclusion is now sound because V-ENV itself covers the formerly bypassed malformed assignment-like key/prefix case.

## Open questions and unverified assumptions

1. I did not read `.env`/`*.env` contents, execute the audit against real env templates, print secret values, mutate git state, or write implementation files. This verdict is based on static inspection of the executable audit embedded in the current plan and synthetic reasoning about the round-4 bypass shape.
2. This micro-recheck reviewed only the exact round-4 blocker assigned here. It makes no new claim about other plan areas outside that blocker.

## Re-review requirement

No further critique round is required for this exact blocker.
