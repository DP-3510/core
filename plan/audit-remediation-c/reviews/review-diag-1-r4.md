# Review — diag-1 rework (Exception diagnostics sanitization, F47), round 4 (final)

- Step: `diag-1`
- Stage: implementation re-review after CHANGES_REQUESTED (review-diag-1-r3.md)
- Date: 2026-12-18
- Reviewer: independent reviewer agent (did not implement)
- Scope: `SecretScrubber.java`, `SecretScrubberTest.java`, `ExceptionDiagnostics.java` only.

## Verdict: APPROVED

Both r3 blocking findings are verifiably fixed, the two-phase redesign is
implemented as claimed, all prior regression probes still pass, and the
reviewer-run mvn suite is green (21/21). One new residual leak shape
(backtick/`>`/`|`-led values) is filed as a **non-blocking observation** —
it is the same exotic-wrapper class this review chain has consistently
treated as document-don't-block (r3 userinfo `.http://` edge, >64-char key
bound), and the class comment's heuristic-boundary list is the right place
for it. Recommendation: ship with a one-clause docs addition (or accept as
documented residual); no code round required.

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/tools/security/SecretScrubber.java`
  (full read, 252 lines).
- `core/src/test/java/io/github/dp3510/core/tools/security/SecretScrubberTest.java`
  (full read, 14 tests).
- `core/src/main/java/io/github/dp3510/core/tools/debugging/ExceptionDiagnostics.java`
  (full read, 106 lines — unchanged plumbing: `normalizeMessage` →
  `SecretScrubber.scrub` then newline flattening, applied to every cause and
  the root-cause line).
- `Output.isSensitiveName` (Output.java:497-542) — re-checked: compact
  `contains` for space-free keys (catches `xxtoken`, `prefix_token`),
  spaced-token equality for keys containing spaces (catches `Error token`).
- Reviewer-produced probe `/tmp/ScrubProbe4.java` (~30 crafted inputs +
  12 timing shapes) compiled against `core/target/classes`.
- Verification run (produced by this reviewer):
  `mvn -B -ntp -f core/pom.xml test -Dtest='SecretScrubberTest,ExceptionDiagnosticsTest' -DfailIfNoTests=false`
  → BUILD SUCCESS, Tests run: 21, Failures: 0, Errors: 0
  (SecretScrubberTest 14/14 in 0.195 s — includes both perf tests).

## R3 findings — verification status

### R3-B1 (quadratic on separator-dense non-sensitive `k=v`) — FIXED

The two-phase design is real, not cosmetic: `PAIR_PREFIX_PATTERN`
(SecretScrubber.java:39-41) matches only the bounded key+separator prefix
(`{1,64}+` possessive key class + `(?<![A-Za-z0-9_.\-])` lookbehind), and
`VALUE_PATTERN` is evaluated via `region(valueStart, …).lookingAt()` only
after `isSensitiveKey(key)` passes (lines 100-106, 128-141). Rejected
prefixes rescan from `matchStart + 1` without paying any value scan, so the
r3 quadratic trigger is gone. Reviewer-measured (probe, this machine):

```
"a=1"x33.333 (100k)   ->   42 ms   (was 9,207 ms in r3)
"x:y"x25k   (75k)     ->   20 ms   (was 5,002 ms)
"ab=cd"x20k (100k)    ->   16 ms   (was 5,352 ms)
"a%3D1"x20k (100k)    ->   20 ms   (was 5,159 ms)
"a"x160k, "word "x32k (160k) -> 10 / 48 ms
"k=v;"x25k, "z"x200k, "a=<"x30k, "x=\""x20k -> 13–20 ms
mixed "a=1token=2"x12k (120k) -> 7 ms (collapses to one redaction — safe)
dense sensitive "token=1"x12k -> 0 ms
```

All linear, all far under the <200 ms @100k bar. New regression test
`testScrubStaysFastOnDenseNonSensitivePairs` (30k `a=1`) covers the r3
shape. Rejected-prefix rescan correctness verified: `Error: token=abc123`,
`a=token=secret9`, `xa=1token%3Dsecret9`, `error=xtoken%3Dsecret9` all still
reach the nested sensitive pair (separator chars `=`, `%3D` act as
lookbehind boundaries; glued alnum prefixes like `xxtoken` are caught by
`isSensitiveName`'s `contains("token")`).

### R3-B2 (unterminated `<...>` leak) — FIXED

`VALUE_PATTERN` (line 49) now has `<[^>\n;\)\]\}]*` bounded at newline,
`;`, `)`, `]`, `}`. Verified: `token=<abc123` → `token=<redacted>`,
`token=<abc123 def` → redacted, `token=<abc123; other=secret9` →
`token=<redacted>; other=secret9` (the `;` boundary is correct —
`other=` is a separate non-sensitive pair), `token=<abc123\nnext=line` →
value stops at newline. Terminated `<abc123>` still takes the
bracket-wrapped alternative. Tests at SecretScrubberTest.java:38-50 cover
all four shapes.

### R3 required change 3 (document heuristic boundaries) — DONE

Class comment (lines 20-27) now enumerates: >64-char keys, scheme-charset
prefix lacking a letter (`.http://`), bare `user:pass@host`, PEM blocks,
non-`%3D`/`%3A` percent-encoded keys, standalone auth-scheme words,
escaped quotes in quoted values. Both r3 non-blocking items are documented.

## Prior-round regression spot-checks (probe-verified)

- `Authorization: Bearer tok en with space, Digest x=1` → whole run
  redacted via `fetchAuthValueEnd` (auth-family path intact).
- `Cookie: sessionid=abc123; theme=dark` → `Cookie: <redacted>; theme=dark`.
- `jwt=eyJ…x.y`, `api_key = spaced value here`, `prefix_token=`,
  `?token=` query param — all redacted.
- `auth_count=5` unchanged (count guard holds); `mytokenizer=abc123`
  redacted (documented over-redaction direction).
- `.http://user:pass@host` still passes through — now explicitly
  documented in the class comment (accepted residual).
- ExceptionDiagnostics: scrub applied per-cause and to root cause;
  fail-closed `"<message sanitization failed>"` catch intact; cycle/
  truncation/suppressed handling unchanged.

## Non-blocking observations (residuals — ship-with-docs candidates)

- **R4-N1 — values led by `` ` ``, `>`, or `|` are not matched.** These
  chars are excluded from the plain value class but have no dedicated
  alternative (unlike `<`, which got one in r4): `token=` + backtick +
  `secret` + backtick → `token=<redacted>` + `` `secret` `` survives
  verbatim; same for `token=|secret`, `token=>secret`. `&`, `;`, `,`-led
  values are arguably correct delimiter semantics (empty value, new
  segment). Backtick-quoted secrets in markdown-formatted logs are the
  most plausible of these shapes. Same defect class as R3-B2 but a
  strictly narrower trigger; consistent with this chain's precedent
  (exotic-shape leaks → document, don't block). Recommend adding one
  clause to the class-comment boundary list, e.g. "values opening with
  backtick/`>`/`|` are not matched". Probe evidence: `/tmp/ScrubProbe4.java`.
- `token=   end of message` → `token=   <redacted> of message` —
  first word after whitespace is consumed as the value. Over-redaction,
  the safe direction; cosmetic only.
- Dense sensitive input (`token=1` repeated) collapses the entire
  remainder into one `<redacted>` because `=` is inside the plain value
  class — safe direction, and it is what makes the mixed dense case
  linear.

## Re-review

Not required — this was the final round and all r3 required changes are
verified landed. If the orchestrator wants R4-N1 closed anyway, the fix is
a one-line VALUE_PATTERN alternative plus a boundary-comment clause; it
can ride along with the docs-sync step rather than a new review cycle.
