# NET-04 review — network adapter failure-matrix verification

- Step: NET-04 (tests stage), review round 2
- Date: 2026-12-15
- Verdict: **APPROVED** (round 1 was CHANGES_REQUESTED on finding B-1; fixed and re-verified)

## Evidence inspected

- Plan: `plan/execution-management/sections/03-network-adapter.md` §1.2 failure
  matrix + §NET-04 block; `STATUS.md` NET-01..NET-03 rows (all APPROVED).
- Implementation: `core/src/main/java/io/github/dp3510/core/tools/network/`
  (`NetworkRequestSenderModule.java`, `NetworkRequestStage.java`,
  `HttpResponseBodyReaderModule.java`, `BufferedHttpResponse.java`).
- Tests: `core/src/test/java/io/github/dp3510/core/tools/network/`
  `NetworkRequestFailureClassificationTest.java` (was 14 tests → now 25),
  `NetworkRequestSenderModuleTest.java` (6 tests).
- Commands run by reviewer:
  - `mvn -B -ntp -f core/pom.xml test -Dtest=NetworkRequestFailureClassificationTest`
    → 25 run, 1 failure (the new unmatched-cause test).
  - `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD FAILURE**,
    `Tests run: 629, Failures: 1, Errors: 0, Skipped: 0` (~23 s). The single
    failure is `testUnmatchedFailureIsReportedAsUnclassifiedException`;
    every other test in the suite passes.

## Failure-matrix coverage (§1.2 rows)

| §1.2 row | Coverage | Tests |
|---|---|---|
| DNS resolution | covered | `testUnknownHostFailureIsClassifiedAsDnsResolve` |
| Connect (Connect/NoRoute/PortUnreachable) | covered | ConnectException, NoRouteToHostException, PortUnreachableException → `[connect]` (2 new) |
| Timeout (HttpTimeout/SocketTimeout/j.u.c.Timeout) | covered | HttpTimeoutException-in-CompletionException, future-get TimeoutException, SocketTimeoutException (1 new) → `[timeout]` |
| TLS/SSL + CertificateException | covered | SSLHandshakeException, CertificateException (1 new) → `[tls-handshake]` |
| Protocol/IO → context stage | covered | EOFException → `[unknown]`; SocketException "Connection reset" → `[unknown]` Remote cause (1 new) |
| Interruption | covered | send-window `[interrupted]` + flag restore + Local cause; body-read-window `[interrupted]` (1 new) |
| Async wrapper unwrap | covered | ExecutionException and CompletionException unwrapped for matched causes |
| Body read | covered (new) | SocketException/EOFException in body stream → `[body-read]`; retry exhaustion `attempt [2/2]`; stall → `body-stall`; interrupt → `[interrupted]` (4 new) |
| Retry exhaustion | covered | send-window `attempt [3/3]` + "No retry will follow"; body-read `attempt [2/2]` |
| Unexpected RuntimeException safety net | covered (new) | `sendAsync` throwing IllegalStateException → EXCEPTION "Unexpected runtime exception ... [unknown]" |
| Unmatched throwable → EXCEPTION | **DEFECT** | see finding B-1 |
| Validation / fixed-root | covered | `NetworkRequestSenderModuleTest` (null request, null clients module, unset timeout, interface registration, mutation rejection) |

Eleven new tests were added to `NetworkRequestFailureClassificationTest`
(test code only, per the NET-04 tests-stage mandate): connect subtypes,
CertificateException, SocketTimeoutException, connection reset,
RuntimeException safety net, and the full body-read window (IO failure,
retry exhaustion, stall, interrupt) via new `RespondingHttpClient` /
`StubHttpResponse` / `FailingInputStream` / `StalledInputStream` /
`ThrowingHttpClient` stubs.

## Findings

### B-1 (blocking) — `classifyFailure` reports the async wrapper as the unclassified cause

`NetworkRequestSenderModule.java` ~line 296-299: when the cause-chain walk
finds no taxonomy match and no `IOException` candidate, the unmatched branch
builds `"Unclassified cause [" + throwable.getClass().getSimpleName() + ": " +
throwable.getMessage() + "]"` using the **original** `throwable` parameter —
which, for the dominant send-window path, is the `ExecutionException` /
`CompletionException` wrapper, not the real cause.

Observed (from the failing test):

```
HTTP request failed at stage [unknown], attempt [1/1], target [http://unit.test/].
Unclassified cause [ExecutionException: java.lang.IllegalStateException: boom].
No retry will follow; this was the last attempt.
```

Section 03 §1.2 states for `ExecutionException`/`CompletionException`:
"UNWRAP cause and re-dispatch to the taxonomy above (**never report the
wrapper as the cause**)". The matched-cause path complies; the unmatched path
reports `ExecutionException` as the cause class. The fix belongs to
production code (report the deepest unmatched cause in the chain, e.g. the
last non-wrapper throwable walked, capped at depth 8) and is outside this
reviewer's mandate — route back to the NET-02/NET-03 implementer.

The new test `testUnmatchedFailureIsReportedAsUnclassifiedException`
encodes the correct contract and is kept failing as the regression proof.

## Non-blocking observations

- `SocketException`/`EOFException`-class IO failures are reported at the
  caller context stage by design (§1.2 "ambiguous → context stage"); the new
  tests pin `[unknown]` for the send window and `[body-read]` for the body
  window.
- Body-stall and body-read interrupt paths added in NET-03 had zero coverage
  before this step; now covered.
- No production files were modified by this review; diff is confined to
  `NetworkRequestFailureClassificationTest.java` + `STATUS.md`.

## Round 2 — B-1 fix verification (2026-12-15)

The NET-03 implementer fixed `classifyFailure`: the walk now tracks
`deepestCause` (updated only for non-wrapper throwables via the new
`isAsyncWrapper` helper covering `ExecutionException`/`CompletionException`),
and the unmatched branch reports `deepestCause` instead of the original
`throwable` (`NetworkRequestSenderModule.java` ~lines 273-304, 349-355).

Reviewer independently verified:

- Read the fixed code: `deepestCause` is initialized to `throwable` and
  overwritten by every non-wrapper element of the walked chain (depth cap 8);
  the unmatched branch emits `"Unclassified cause [" + deepestCause... + "]"`.
  For `ExecutionException → IllegalStateException` the reported cause is now
  `IllegalStateException` — wrapper never reported. Matched-cause and
  `ioCandidate` paths unchanged.
- Re-ran `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS**,
  `Tests run: 629, Failures: 0, Errors: 0, Skipped: 0` (~24 s), jar built.
  Surefire: `NetworkRequestFailureClassificationTest` 25/25 (incl. the
  round-1 regression test `testUnmatchedFailureIsReportedAsUnclassifiedException`),
  `NetworkRequestSenderModuleTest` 6/6.
- Full §1.2 failure-matrix coverage documented in round 1 still holds —
  no test was weakened or removed; the only production diff since round 1 is
  the B-1 fix inside `classifyFailure` (+ `isAsyncWrapper` helper).

Residual non-blocking edge: a cause chain consisting solely of async wrappers
(e.g. `ExecutionException` with no cause) still reports the outermost wrapper
as `deepestCause` — degenerate input with no better candidate; acceptable.

## Required next action

None for NET-04 — step APPROVED. Downstream unblocked: FND-11 depends on
NET-04; SDK-01 depends on [REN-08, FND-10, NET-04].
