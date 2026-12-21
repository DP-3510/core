# Review — diag-1 rework (Exception diagnostics sanitization, F47), round 3

- Step: `diag-1`
- Stage: implementation re-review after CHANGES_REQUESTED (review-diag-1-r2.md)
- Date: 2026-12-18
- Reviewer: independent reviewer agent (did not implement)
- **Round cap note: this is the third and final review round for this step.
  Verdict is CHANGES_REQUESTED; the orchestrator must escalate to the user
  rather than schedule another automated review pass.**

## Verdict: CHANGES_REQUESTED

The r3 rework genuinely fixes the r2 probe cases: `token=<abc123>`,
`token="abc123`, `token='abc123` are all redacted, the separator-free `a`-run
and `word `-run are linear (27–32 ms at 100k), all r1/r2 regression cases
still pass, and the mvn suite is green (19/19, reviewer-run). However the
ReDoS fix is incomplete: a *separator-dense* run of non-sensitive `k=v`
pairs — a different but equally hostile input shape — still blows up
quadratically (100k chars → **9.2 seconds**, reviewer-measured), and the
unterminated-value fix covers quotes but not `<...>`, leaving
`token=<abc123` (truncated message) as a deterministic full leak — the same
defect class r2-B2 was filed for.

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/tools/security/SecretScrubber.java` (full read, 228 lines — new regex at lines 37-39, 51-53; rescan loop 81-113).
- `core/src/test/java/io/github/dp3510/core/tools/security/SecretScrubberTest.java` (full read, 12 tests incl. new angle/unterminated and perf tests).
- `core/src/main/java/io/github/dp3510/core/tools/debugging/ExceptionDiagnostics.java` — unchanged plumbing (`normalizeMessage` → `SecretScrubber.scrub`, newline flattening after).
- `Output.isSensitiveName` (Output.java:497-542) — re-checked for key-suffix behavior under the new lookbehind.
- Reviewer-produced probe `/tmp/ScrubProbe3.java` (~50 crafted inputs vs freshly compiled `/tmp/scrubcls`) and timing harness `/tmp/ScrubTime3.java`.
- Verification run (produced by this reviewer):
  `mvn -B -ntp -f core/pom.xml test -Dtest='SecretScrubberTest,ExceptionDiagnosticsTest' -DfailIfNoTests=false`
  → BUILD SUCCESS, Tests run: 19, Failures: 0, Errors: 0. (testCompile succeeded; the other agents' files did not block this run.)

## R2 findings — verification status

- **R2-B1 (quadratic on separator-free runs): PARTIALLY FIXED.** The new
  `(?<![A-Za-z0-9_.\-])` lookbehind + bounded possessive key `{1,64}+` makes
  pure `a`-runs and space-separated word runs linear — measured 27 ms / 32 ms
  at n=100k (was >20 s at n=80k in r2). But see R3-B1: the same algorithmic
  defect survives on separator-dense input.
- **R2-B2 (`<...>` and unterminated quotes): PARTIALLY FIXED.** Terminated
  `token=<abc123>` → `token=<redacted>`; `token="abc123` and `token='abc123`
  → `token=<redacted>`; unterminated quotes correctly stop at `\n` (verified
  `token="abc123\nnext=line` → `token=<redacted>\nnext=line`). But
  `token=<abc123` (unterminated angle) still leaks in full — see R3-B2.
- All r1 B1–B4 and r2 regression probes re-verified: Authorization
  Basic/Digest whole-run redaction, `token=(x)`/`[x]`/`{x}`/`(a b c)`,
  `passwd = "p a s s"`, `Cookie: sessionid=…; theme=dark`, `jwt=`,
  `%3D` separator, `Error: token=abc` nested rescan, `count=`/`auth_count=`
  guard — all correct.

## Blocking findings

### R3-B1 — Residual quadratic blowup on separator-dense non-sensitive `k=v` runs

The lookbehind gates *match attempts* to key-charset boundaries, but every
boundary that still forms `key + separator` produces a full match whose
value alternative `[ ^\s&;,"'`<>|]+` greedily consumes **to the end of the
run**. When the key is non-sensitive the match is rejected and the loop
resumes at `matchStart + 1` (SecretScrubber.java:89-93) — so each embedded
boundary triggers another O(remaining) value scan. Input `"a=1"` repeated
(every char is in the value class, `=` is a boundary after each `1`):

```
n=75,000  ("a=1"x25k)   ->  4,718 ms
n=100,000 ("a=1"x33k)   ->  9,207 ms
n=75,000  ("x:y"x25k)   ->  5,002 ms
n=100,000 ("ab=cd"x20k) ->  5,352 ms
n=100,000 ("a%3D1"x20k) ->  5,159 ms
```

~4× per doubling — clean quadratic, same defect class as r2-B1, different
trigger shape. Controls: `"k=v;"`×20k (80k, `;` breaks the run) → 15 ms;
`"id=9,x=8"`×15k (`,` breaks) → 23 ms; realistic spaced/`;`-separated
exception text (2000 pairs, 66k) → 41 ms. So the trigger is a long
separator-free run *containing* `:`/`=`/`%3x` separators with non-sensitive
keys — minified `k=v` chains, encoded blobs, or deliberately hostile
exception text (the F47 threat model). A 100 KB hostile message stalls
diagnostics ~9 s per `scrub` call, × up to ~11 causes per
`ExceptionDiagnostics.build`.

Fix directions (implementer's choice): make the rejected-match rescan not
re-pay the value scan (e.g. advance `searchFrom` past the already-scanned
value region while still finding nested pairs — the nested case only needs
the region near the rejected key), bound the plain-value alternative and
extend manually like `fetchAuthValueEnd`, or cap input length. A
regression test should use a dense non-sensitive `k=v` input, not only a
separator-free run — the current `testScrubStaysFastOnSeparatorFreeRuns`
(SecretScrubberTest.java:46-65) does not cover this shape.

### R3-B2 — Unterminated `<...>`-wrapped value leaks completely

The bracket alternative requires a closing `[)\]\}>]` and `<`/`>` are
excluded from the plain value class, so an opening `<` with no closer
produces no match at all:

```
IN : token=<abc123          OUT: token=<abc123          ← full leak
IN : token=<abc123 def      OUT: token=<abc123 def      ← full leak
IN : token=<abc123; other=1 OUT: token=<abc123; other=1 ← full leak
```

This is the identical defect r2-B2 filed for unterminated quotes
(`token="abc123`), which r3 fixed via `"[^"\n]*` / `'[^'\n]*` fallbacks —
the `<` case was missed. Truncated/cut log messages are exactly the
realistic shape that motivated the quote fix, so the coverage is
inconsistent. Note `token=[abc`, `token={abc`, `token=(abc` ARE redacted
(parens/brackets/braces are not excluded from the plain class) — `<` is
the only asymmetric gap. Fix: add `<[^>\n]*`-style unterminated fallback
(or include `<`-led values in the plain class) + tests for
`token=<abc123` and `token=<abc123 tail`.

## Non-blocking observations

- **`{1,64}` key bound bypass:** a sensitive key longer than 64 chars is
  never matched — `"a"*60 + "password=s3cret"`, `"x"*70 + "token=abc123"`,
  `"password" + "p"*60 + "=s3cret"` all pass through unchanged (verified).
  Real-world keys >64 chars are rare and an attacker who controls the key
  name already controls the value, so impact is low — but it is a
  deterministic coverage hole introduced by the bound; consider documenting
  it in the class comment's heuristic-boundary list or using a larger
  bound.
- **USERINFO_PATTERN lookbehind edge:** `(?<![a-z0-9+.\-])` blocks scheme
  starts after scheme-charset chars, but the scheme class greedily absorbs
  earlier letters, so leaks need a scheme-charset prefix with NO letter:
  `.http://user:pass@host`, `9http://user:pass@host`, `see .http://…` all
  pass through with credentials intact (verified). Rare shape; document or
  widen the boundary.
- `token=(a(b)c)` → `token=<redacted>c)` — nested-bracket tail survives
  (carried from r2).
- `token='it\'s here'` → `token=<redacted>s here'` — escaped-quote partial
  (no escape handling; acceptable heuristic boundary, undocumented).
- Standalone `Digest username="u", response="v"` → `Digest <redacted>"u",
  response="v"` — now explicitly documented in the class comment
  (SecretScrubber.java:20-22). Good.
- `x="unterminated…` with non-sensitive key passes through unchanged —
  correct (no over-redaction of benign text).

## Required changes (for orchestrator/user decision — round cap reached)

1. Eliminate the residual quadratic on separator-dense non-sensitive
   `k=v` runs (R3-B1) — and extend the perf regression test to that shape.
2. Redact unterminated `<...>`-wrapped values (R3-B2) + tests.
3. Document (or fix) the >64-char key bound and the userinfo-lookbehind
   edge in the class comment heuristic-boundary list.

## Re-review

Per pipeline rules this was the review-round cap. If the user chooses to
continue, another pass should re-run `/tmp/ScrubProbe3.java`,
`/tmp/ScrubTime3.java` (add a dense `k=v` timing case), the r1/r2 probe
cases, and the mvn test command above.
