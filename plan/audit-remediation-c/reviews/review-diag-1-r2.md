# Review — diag-1 rework (Exception diagnostics sanitization, F47), round 2

- Step: `diag-1`
- Stage: implementation re-review after CHANGES_REQUESTED (review-diag-1.md)
- Date: 2026-12-18
- Reviewer: independent reviewer agent (did not implement)

## Verdict: CHANGES_REQUESTED

All four round-1 blocking findings (B1–B4) are genuinely fixed and covered by
real assertions, and the docs are accurate. However the rework leaves one
demonstrated algorithmic defect (quadratic CPU on separator-free input — the
round-1 perf note claimed addressed by "possessive quantifiers" is not) and
two deterministic residual bypasses in the newly reworked value-matching code
paths (angle-bracket wrapped values, unterminated quotes). For a security
control whose input is peer/consumer-controlled exception text, both are
blocking.

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/tools/security/SecretScrubber.java` (full read, 221 lines — new file, untracked).
- `core/src/test/java/io/github/dp3510/core/tools/security/SecretScrubberTest.java` (full read, 10 tests).
- `core/src/main/java/io/github/dp3510/core/tools/debugging/ExceptionDiagnostics.java` — unchanged plumbing from round 1 (`normalizeMessage` → `SecretScrubber.scrub` at chainBuilder line 42 and root-cause line 69; newline flattening after scrub).
- `ExceptionDiagnosticsTest.java` — 7 tests incl. Bearer-header and every-cause-in-chain redaction asserts.
- `git diff docs/core/secrets-management.md` and `docs/operations/known-issues.md` — accurate description of new coverage and honest heuristic-limitation wording; "Last verified" bumped to 2026-12-18.
- Reviewer-produced probe `/tmp/scrubprobe2.java` (~45 crafted inputs vs compiled `core/target/classes`) and timing harness `/tmp/scrubtime.java`.
- Verification run (produced by this reviewer):
  `mvn -B -ntp -f core/pom.xml test -Dtest='SecretScrubberTest,ExceptionDiagnosticsTest' -DfailIfNoTests=false`
  → BUILD SUCCESS, Tests run: 17, Failures: 0, Errors: 0.

## Round-1 findings — verified fixed

- **B1 (non-Bearer auth schemes): FIXED.** `Authorization: Basic dXNlcjpwYXNz`,
  `Proxy-Authorization: Basic ...`, `Authorization: Digest username="u",
  response="v"`, `Authorization: Negotiate ...` all → `Authorization:
  <redacted>` via `isAuthFamilyKey` + `fetchAuthValueEnd` whole-run redaction
  (SecretScrubber.java:91-99, 112-127, 168-179). Auth run correctly survives
  commas/quotes/spaces inside Digest params and stops at `;`/newline/brackets.
- **B2 (bracket-wrapped values): FIXED** for `([{` — `token=(abc123)`,
  `token=[x]`, `token={x}`, `token=(a b c)` all redacted (KEY_VALUE_PATTERN
  bracket alternative, line 33). See R2-B2 for the `<...>` gap.
- **B3 (quoted values with spaces): FIXED** — `passwd = "p a s s"` and
  `token='abc 123'` fully redacted (quoted alternatives in group 2).
- **B4 (session/cookie/jwt keys): FIXED** — `Cookie: sessionid=abc123;
  theme=dark` → `Cookie: <redacted>; theme=dark`, `sessionid=`, `jwt=`,
  `Set-Cookie:`, `csrf_token=`, `ssn=` all redacted; `auth_count=5` and
  `authentication_count=9` correctly pass through (count guard at line 151).
- `%3D`/`%3A` separators work (`token%3Dabc123` → `token%3D<redacted>`).
- Tests genuinely assert the fixes: exact-equality assertions on every B1–B4
  shape (SecretScrubberTest.java:38-54), not just `contains("<redacted>")`.

## Blocking findings (new, rework delta)

### R2-B1 — Quadratic CPU blowup on separator-free key-charset runs (ReDoS-class)

`KEY_VALUE_PATTERN`'s possessive key class (`[A-Za-z0-9_.\- ]++`, line 33)
fixed backtracking *within* one match attempt, but `matcher.find(searchFrom)`
still retries at **every** offset, and each attempt possessively consumes the
entire remaining run before failing on the missing `:`/`=`/`%3x` separator —
O(n) per position → O(n²) per message. Measured against compiled classes
(`/tmp/scrubtime.java`, mode 0 = run of `a` chars, no separator):

```
n=5,000   ->   184 ms
n=10,000  ->   581 ms
n=20,000  -> 2,172 ms
n=40,000  -> 8,552 ms
n=80,000  -> >20,000 ms (timeout kill)
```

~4× per doubling — clean quadratic. Trigger inputs are not exotic: any long
single-line run of letters/digits/`.-_ ` with no `:`/`=` — e.g. a multi-KB
JWT/base64 blob, a minified token list, or a repeated-word prose paragraph —
inside an exception message. `normalizeMessage` runs this once per cause plus
the root cause (up to ~11× per `ExceptionDiagnostics.build`), and exception
text is consumer/peer-controlled (the exact threat model of F47). A ~100 KB
hostile message stalls diagnostics for tens of seconds; this is a
denial-of-service surface *introduced into* the sanitization path, not
pre-existing.

Round-1 listed the whitespace variant as non-blocking with the suggestion
"possessive/atomic group or an input length cap as cheap hardening"; the
possessive was added but does not address the cross-position rescan, so the
concern is now demonstrated rather than theoretical. Cheap fixes (implementer's
choice): bound the key quantifier (e.g. `[A-Za-z0-9_.\- ]++{1,256}`-style bound
so each failed attempt is O(1)), add a possessive lookbehind so attempts only
start at non-key boundaries, or cap the input length passed to the KV pass.

### R2-B2 — `<...>`-wrapped and unterminated-quote values leak completely

The value alternation (line 33) covers `"..."`, `'...'`, `([{...]})` and the
plain class — but `<`/`>` are excluded from the plain class
`[^\s&;,"'`<>|]` and `<` is not in the bracket set, and an opening quote with
no closing quote fails all alternatives. Deterministic full-value leaks:

```
IN : token=<abc123>    OUT: token=<abc123>    ← full leak
IN : token="abc123     OUT: token="abc123     ← full leak (truncated/unterminated)
IN : token='abc123     OUT: token='abc123     ← full leak
```

Round-1's B2 fix direction explicitly included `<` in the suggested wrapper
set (`[(\[{<"']`), so the angle-bracket gap is inside the requested scope.
Unterminated quotes occur in truncated/cut log messages — a realistic shape.
Fix direction: add `<>` to the bracket-wrapped alternative and an
unterminated-quote fallback (`"[^"]*` / `'[^']*` — over-redaction to end of
line/segment is acceptable per the class's own stated tradeoff).

## Non-blocking observations

- Standalone `Digest username="u", response="v"` **without** an
  auth-family key → `Digest <redacted>"u", response="v"` (AUTH_SCHEME_PATTERN
  redacts only one token). Real Digest material almost always sits under
  `Authorization:`/`Proxy-Authorization:`/`WWW-Authenticate:` — all covered —
  so this is a narrow residual; consider noting it in the class comment.
- `token=(a(b)c)` → `token=<redacted>c)` — nested-bracket tail survives
  (`[^)\]}]*` stops at first closer). Edge case.
- `token=Bearer abc def` → `token=<redacted> def` — for non-auth keys the
  scheme-prefix alternative consumes `Bearer abc` but trailing words leak.
  Bearer tokens contain no spaces, so `def` is arguably prose; acceptable.
- `token=abc,def` → `token=<redacted>,def` — comma-joined secret tail
  (pre-existing, noted round 1).
- Prose over-redaction: `use basic authentication for login` → `use basic
  <redacted> for login`. Consistent with the documented over-redaction
  tradeoff; noted for awareness only.
- `myauth=secret and trailing words` → whole run to EOL redacted via
  `endsWith("auth")` — safe direction (over-redaction).

## Required changes

1. Eliminate the quadratic rescan (R2-B1) — bound the key match, gate attempts
   to key-boundary starts, or cap input length; add a regression test with a
   long separator-free input asserting bounded runtime/behavior.
2. Redact `<...>`-wrapped values and unterminated quoted values (R2-B2) — add
   tests for `token=<abc123>`, `token="abc123`, `token='abc123`.
3. Update the class comment / docs heuristic-boundary wording if any of the
   above residuals (e.g. standalone Digest params) remain documented limits.

## Re-review

Another review pass is required — re-run the round-1 probe cases plus the new
cases above, the timing harness, and the mvn test command.
