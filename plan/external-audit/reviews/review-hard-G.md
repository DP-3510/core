# Review — hard-G (DNS stage mapping)

**Reviewer:** independent subagent
**Date:** 2026-12-16
**Branch:** `dev`
**Scope:** `NetworkRequestSenderModule.inferStage` DNS signature handling, tests, docs.

## Verdict: APPROVED

The implementation matches the claim exactly and the classification fix is
correct against the real `java.net.http` behavior. One informational finding
about retry-allowlist coupling is noted below; it is inherent to the approved
classification change, not a defect.

## Findings

### 1. Cause-chain walk correctness — correct

`NetworkRequestSenderModule.java:594-657`:

- `inferStage` order: `InterruptedException` → `TIMEOUT` →
  `UnknownHostException | UnresolvedAddressException` → `TLS_HANDSHAKE` →
  `ConnectException && hasUnresolvedAddressCause` → `DNS_RESOLVE` → plain
  `CONNECT`. The DNS branches sit before the `CONNECT` branch, so the
  `ConnectException → UnresolvedAddressException` signature cannot be
  misclassified as `[connect]`.
- `hasUnresolvedAddressCause` (637-657) walks `getCause()` from
  `throwable.getCause()` (correctly excludes the `ConnectException` itself —
  it is never a `UnresolvedAddressException`, and even if it were, the outer
  `instanceof` checks already ran), depth-capped at 8, wrapped in
  try/catch → `ProcessingResult.error(LogStatus.EXCEPTION, ...)` + `false`
  per house style. It tolerates a null throwable and a throwing `getCause()`
  (degrades to `false` → `CONNECT`, the safe pre-change answer).
- Misclassification analysis:
  - Could a `ConnectException`→UAE chain match an *earlier* branch? No.
    `ConnectException` extends `SocketException`/`IOException`; it is not an
    `InterruptedException`, `TimeoutException`, `HttpTimeoutException`,
    `SocketTimeoutException` (that one extends `InterruptedIOException`,
    not `ConnectException`), `SSLException`, or `CertificateException`.
    `UnresolvedAddressException` extends `IllegalArgumentException`, so it
    is not an `IOException` either — but `ioCandidate` tracking is only a
    fallback and the UAE node itself infers `DNS_RESOLVE` anyway.
  - Could a *non-DNS* `ConnectException` match? Only if its cause chain
    contains `UnresolvedAddressException` within 8 hops. That is precisely
    the DNS signature; an unrelated `SocketException`/`SocketTimeoutException`
    chain returns `false` → `CONNECT`. The negative-pin test covers this.
  - The outer `classifyFailure` walk (497-511) calls `inferStage` per node
    and breaks on first match, so `ConnectException→UAE` reports
    `matchedStage = DNS_RESOLVE` with `matched = ConnectException` — the
    echoed "Remote cause [ConnectException: …]" under a `[dns-resolve]` tag
    is deliberate and documented in the inline comment and tests.
  - Edge: a `ConnectException` caused by `SSLHandshakeException` still
    classifies `[connect]` (the walk breaks at the `ConnectException` before
    reaching the SSL node). This is pre-existing behavior, unchanged by
    hard-G — noted, not a regression.

### 2. Retry coupling (`HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES`) — INFO

`isRetryableStage` (242-259) gates retries on the stage tag.

- **Default (env unset → empty allowlist):** `isRetryableStage` returns
  `true` for every stage — retry behavior is **unchanged**.
- **Configured allowlist:** behavior *does* change. A deployment with
  e.g. `HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES="connect,timeout"` previously
  retried real DNS failures (they were `[connect]`); they are now `[dns-resolve]`
  and will **not** retry unless `dns-resolve` is added. This is the logical
  consequence of the approved reclassification and the variable page's tag
  table + example were updated consistently — but operators with a custom
  allowlist relying on `connect` for DNS coverage should be aware. Worth a
  line in release notes / known-issues if not already covered. Not blocking.

### 3. Tests — deterministic, real negative pin

- `NetworkRequestFailureClassificationTest.java:84-117`: three new stub
  tests — direct UAE cause, nested `IOException` wrapper, and
  `ConnectException`+`SocketException` staying `[connect]` (negative pin is
  real: it asserts the `[connect]` tag, not just absence of `[dns-resolve]`).
  Bare `ConnectException`→`[connect]` is also pinned by the pre-existing
  `testConnectFailureIsClassifiedAsConnect`.
- `NetworkLoopbackFailureMatrixTest.java:142-169` (`@Tag("integration")`):
  leg renamed and re-asserted `[dns-resolve]` + `ConnectException` in message
  + `UnresolvedAddressException` in the stack trace over the real
  `java.net.http` stack. Determinism is handled: `InetAddress.getByName(DNS_HOST)`
  pre-check + `Assumptions.assumeTrue` skips on a wildcard-resolving resolver;
  elapsed bound asserted against a generous ceiling, not synchronization.

### 4. Docs — accurate

- `docs/core/network/error-model.md`: taxonomy table split connect/dns-resolve
  rows + explanatory paragraph matches the code exactly.
- `docs/core/network-request-sender.md`: stage-inference table matches.
- `docs/reference/configuration/variables/clients/HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES.md`:
  `dns-resolve`/`connect` rows match the implementation.
- `docs/2.0.0/` untouched by this lane (frozen per DOCUMENTATION_STANDARDS) —
  the modified `docs/2.0.0/performance/*` files and the `secrets-management.md` /
  `known-issues.md` trust-boundary additions in `git status` belong to sibling
  lanes, not hard-G.

## Commands run

| Command | Result |
|---|---|
| `mvn -B -ntp -f core/pom.xml test -Dtest='*Network*,*FailureClassification*'` | BUILD SUCCESS — 59 tests, 0 failures |
| `mvn -B -ntp -f core/pom.xml test` (full) | BUILD SUCCESS — **Tests run: 1211, Failures: 0, Errors: 0, Skipped: 0** (45.4 s, first attempt, no flake retry needed) |
| `bash tools/docs/check-docs.sh` | GREEN — 485 files, markdownlint 0 issues, links OK, mermaid OK, freshness OK |

Note: the loopback matrix test is `@Tag("integration")` and was not part of
the 59-test targeted run or the 1211-test unit suite; per STATUS it was
verified separately under `-Pintegration-tests` (5/5 green) by the
implementer. I did not re-run the integration profile.

## Files reviewed (not modified)

- `core/src/main/java/io/github/dp3510/core/tools/network/NetworkRequestSenderModule.java` (:594-657, imports, classifyFailure)
- `core/src/test/java/io/github/dp3510/core/tools/network/NetworkRequestFailureClassificationTest.java` (:79-117)
- `core/src/test/java/io/github/dp3510/core/tools/network/NetworkLoopbackFailureMatrixTest.java` (:134-169)
- `docs/core/network/error-model.md`, `docs/core/network-request-sender.md`,
  `docs/reference/configuration/variables/clients/HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES.md`
