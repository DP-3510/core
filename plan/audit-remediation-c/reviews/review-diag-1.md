# Review — diag-1 (Exception diagnostics sanitization, F47)

- Step: `diag-1`
- Stage: implementation review, round 1
- Date: 2026-12-18
- Reviewer: independent reviewer agent (did not implement)

## Verdict: CHANGES_REQUESTED

The plumbing is correct (every cause + root-cause message is scrubbed,
fail-closed on internal error, docs updated, tests green), but the scrubber
itself has deterministic bypasses that leak credential material for common,
realistic message shapes. For a security control whose sole purpose is
redaction, these are blocking.

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/tools/security/SecretScrubber.java` (full read, 147 lines).
- `git diff` of `core/src/main/java/io/github/dp3510/core/tools/debugging/ExceptionDiagnostics.java` — `normalizeMessage` now calls `SecretScrubber.scrub` before newline flattening; applied at chainBuilder line 42 (every cause) and root-cause summary line 69.
- `git diff` of `ExceptionDiagnosticsTest.java` (+4 tests), `docs/core/secrets-management.md`, `docs/operations/known-issues.md` (both carry accurate "Last verified" bump and honest heuristic-limitation wording).
- `Output.isSensitiveName` (Output.java:497-536) — covers password/pwd/token/secret/credential(s)/privatekey/apikey/accesskey + spaced-token variants.
- Adversarial probe: compiled `/tmp/scrubprobe.java` against `core/target/classes` and ran 26 crafted inputs through the real `SecretScrubber.scrub` (evidence produced by this reviewer).
- Verification run (produced by this reviewer):
  `mvn -B -ntp -f core/pom.xml test -Dtest='SecretScrubberTest,ExceptionDiagnosticsTest' -DfailIfNoTests=false`
  → BUILD SUCCESS, Tests run: 14, Failures: 0, Errors: 0.

## What is correct

- `normalizeMessage` scrubs EVERY cause message in the chain and the root-cause line — verified in code, not just claimed.
- Fail-closed: `scrub` catch returns the fixed string `"<message sanitization failed>"` — no partial output, no exception escape (SecretScrubber.java:53-55).
- Key=value rescan logic correctly handles nested pairs (`Error: token=abc` → redacted) and rejected pairs are rescanned from `matchStart + 1`, so a non-sensitive prefix cannot mask an inner sensitive pair.
- JSON `"token":"v"`, quoted keys, `?api_key=` query params, `Server=...;Password=...` connection strings, `jdbc:...://user:pass@host` userinfo, `Bearer` fragments, multiple pairs per line — all verified redacted by probe.
- Regexes have no nested quantifiers over the same alphabet in a way that yields catastrophic backtracking on realistic input; 3 linear passes per message, ≤ ~11 messages per exception — performance is a non-issue.
- BC: pure addition (`SecretScrubber` is new; `normalizeMessage` is private). No API change.
- Style: section comments, single-statement `if` without braces, square-bracket conventions in spirit, no Javadoc/streams/lambdas.

## Blocking findings (verified by probe against compiled classes)

### B1 — `Authorization:` non-Bearer schemes leak the credential

`KEY_VALUE_PATTERN` group 2 only special-cases `bearer ` as a scheme prefix.
For any other auth scheme the redaction stops after the scheme word:

```
IN : Authorization: Basic dXNlcjpwYXNz
OUT: Authorization: <redacted> dXNlcjpwYXNz        ← base64 credential leaks
IN : Proxy-Authorization: Basic dXNlcjpwYXNz
OUT: Proxy-Authorization: <redacted> dXNlcjpwYXNz  ← same
```

`Basic`, `Digest`, `Negotiate`, `Token`, `NTLM`, `AWS4-HMAC-SHA256`, etc.
all leak their credential half. `Authorization` headers are among the most
common credential-bearing fragments in HTTP/TLS exception messages — this is
the exact class of leak F47 exists to stop. Fix direction: for
`authorization`/`authentication`-family keys redact scheme + credential
together (e.g. extend the scheme alternation AND consume the following
token, or redact the whole value run for auth-family keys), and/or extend
`BEARER_PATTERN` to a generic auth-scheme pattern
`(?i)\b(bearer|basic|digest|ntlm|negotiate|token|aws4-hmac-sha256)[ \t]+\S+`.

### B2 — Bracket/paren/brace-wrapped values are never redacted

The value character class excludes `(` `)` `[` `]` `{` `}` as the FIRST
character too, so a value that opens with a bracket produces no match at
all — the entire secret survives:

```
IN : token=(abc123)   OUT: token=(abc123)   ← full leak
IN : token=[abc123]   OUT: token=[abc123]   ← full leak
IN : token={abc123}   OUT: token={abc123}   ← full leak
```

Bracketed/parenthesized values are common in JSON-ish and
`key=(value)` log formats. Fix direction: allow an optional leading
`[(\[{<"']` (and matching optional trailing closer) around the value, or add
a dedicated wrapped-value alternative to the pattern.

### B3 — Quoted values containing spaces partially leak

The optional opening quote is consumed by group 1, but the value class still
excludes whitespace, so a quoted multi-word secret leaks its tail:

```
IN : passwd = "p a s s"   OUT: passwd = "<redacted> a s s"
IN : token='abc 123'      OUT: token='<redacted> 123'
```

Fix direction: add a quoted-string value alternative (`"[^"]*"` /
`'[^']*'`) so the whole quoted content is redacted.

### B4 — Credential-like key names missed by the supplementary list

`Output.isSensitiveName` + the supplementary checks do not cover
`session`, `cookie`, `sessionid`, `jwt`, `ssn`, `csrf`:

```
IN : Cookie: sessionid=abc123; theme=dark   OUT: unchanged   ← session cookie leaks
IN : sessionid=abc123                       OUT: unchanged
IN : jwt=eyJhbGciOiJIUzI1NiJ9.x.y           OUT: unchanged
```

Session cookies and JWTs are credential-like fragments by any reasonable
reading of the acceptance criterion "credential-like fragments", and
`Cookie:`/`Set-Cookie:` headers appear verbatim in HTTP exception messages.
Fix direction: extend `isSensitiveKey`'s supplementary list (e.g.
compact-key contains `session`, `cookie`, `jwt`, `csrf`, `ssn`, or token
equals `sessionid`/`jwt`).

## Non-blocking observations

- `user:pass@host` without a `scheme://` prefix is not redacted
  (`connect host=db user:pass@db:5432` passes through). Acceptable documented
  limitation; consider noting it in the class comment.
- `-----BEGIN ... PRIVATE KEY-----` PEM blocks are untouched (no key= form).
  Rare in exception messages; worth a comment at most.
- URL-encoded separators (`token%3Dabc`) are not detected — acceptable
  heuristic boundary.
- `token=abc,def` redacts only `abc` (`,` is a value delimiter) — partial
  redaction of comma-joined secrets; minor.
- Pathological whitespace input: the key class `[A-Za-z0-9_.\- ]+` overlaps
  `\s*`, giving worst-case super-linear backtracking on very long
  separator-free runs. Exception messages are short in practice; consider a
  possessive/atomic group or an input length cap as cheap hardening.
- Suppressed exceptions contribute only a count (pre-existing behavior,
  outside F47 scope).

## Required changes

1. Redact non-Bearer Authorization-scheme credentials (B1) — add coverage
   tests for `Basic`/`Digest`/generic scheme forms.
2. Redact bracket/paren/brace-wrapped values (B2) — add tests for
   `token=(x)`, `token=[x]`, `token={x}`.
3. Redact full quoted values including embedded spaces (B3) — add test for
   `password="p a s s"`.
4. Extend sensitive-key coverage for session/cookie/jwt-class names (B4) —
   add tests for `Cookie: sessionid=...` and `jwt=...`.
5. Update the class comment / docs to state the remaining heuristic
   boundaries accurately after the fix.

## Re-review

Another review pass is required after fixes — re-run the probe cases above
plus the mvn test command.
