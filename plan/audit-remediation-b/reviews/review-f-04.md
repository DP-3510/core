# Review — F-04 (SEC-003) VaultServerAdapterModule String-copy lifetime

- Step: F-04 (audit-remediation-b, SEC-003)
- Stage: implementation review, round 3 (narrow re-review of round-2 blocking fix)
- Date: 2026-12-17
- Verdict: **APPROVED**

## Round history

- Round 1: CHANGES_REQUESTED — `URISyntaxException.getMessage()` embeds the full URI (secret path) and was propagated into `LogEvent.stackTrace` → routed logs.
- Round 2: CHANGES_REQUESTED — round-1 fix verified, but the adjacent `IllegalArgumentException` from `HttpRequest.Builder.header("X-Vault-Token", token)` echoes the token value verbatim (`invalid header value: "tok\nen-value"`, verified against the JDK) and still propagated via the generic catch.
- Round 3 (this review): both findings closed.

## Evidence inspected (round 3)

- `git diff` of `core/src/main/java/io/github/dp3510/core/tools/adapters/VaultServerAdapterModule.java`:
  - `buildVaultRequest` now has a SINGLE `catch (Exception e)` (:152-157) returning a static `ProcessingResult.error(LogStatus.ERROR, "Cannot build the Vault request because the Vault address or secrets produced an invalid request.")` — the throwable is never propagated, so no exception message (URI with secret path, or header value = token) can reach `LogEvent.stackTrace` or any log line. `URISyntaxException` import and separate catch removed; only `java.net.URI` remains (:3).
  - Comment block (:109-124) now states NO throwable propagates and names both verified echo vectors (`URISyntaxException.getMessage()` → URI/secret path; `IllegalArgumentException` from `header()` → token) — accurate and honest.
  - String lifetime unchanged and still minimal: `secretPathString` created/nulled before token copy (:131-135), both nulled after `build()` and in `finally`; copies never enter fields, result `data`, messages, or stack traces. Residual HttpRequest-held Strings until GC remain documented.
  - `fetchSecrets` `finally` char[] wipe (:101-106) unchanged, covers all exits.
- `git diff` of `core/src/test/java/io/github/dp3510/core/tools/adapters/VaultServerAdapterModuleTest.java`:
  - New header-value leg inside `testFetchSecretsErrorResultsNeverContainSecretValues`: token `"tok\nen-value"` → asserts result fails, `assertResultHidesSecrets` on the message, and — via the already-installed capture sink — `fetchCapturedText` contains neither `"tok\nen-value"` nor the `"en-value"` fragment (smart: `ExceptionDiagnostics.normalizeMessage` maps `\n`→space, so the fragment check catches the echoed form). Captured text is cumulative across the URI leg, so both legs' routed output is asserted.
- Commands run by reviewer (own evidence):
  - `cd core && mvn -q test -Dtest='VaultServerAdapterModuleTest,VaultServerAdapterErrorPathTest'` → surefire reports: `VaultServerAdapterModuleTest` **Tests run: 19, Failures: 0, Errors: 0**; `VaultServerAdapterErrorPathTest` **Tests run: 3, Failures: 0, Errors: 0**. (Full `mvn compile` was already verified green in round 2; `mvn test` re-ran compile+test-compile cleanly.)

## Findings

No blocking findings.

Verified against acceptance criteria ("minimize String-copy lifetime in VaultServerAdapterModule; never log them"):

1. String copies exist only inside `buildVaultRequest`, are nulled promptly, and never escape into results/logs/fields — lifetime minimized to the narrowest scope the String-based `HttpRequest` API allows; residual documented honestly.
2. No throwable escapes `buildVaultRequest` — every reachable exception type (`URISyntaxException`, `IllegalArgumentException` from `header()`, NPE, etc.) is caught and replaced by a static message, so no secret-adjacent text can reach `ProcessingResult.stackTrace` or routed logs from this method.
3. char[] wipe in `fetchSecrets` covers all exits including the build-failure return.
4. Tests assert both result messages AND emitted routed-log payloads for all failure legs, including both secret-echo vectors.
5. Style conforms: `ProcessingResult<T>` returns, try/catch, one-param-per-line, static English messages, no forbidden idioms.

## Non-blocking observations

- Dropping the throwable entirely (rather than only for the two known echo types) is the conservative choice and costs exception diagnostics on this narrow builder path — acceptable and documented; the static message still identifies the failure stage, and `fetchSecrets` adds its own context message.
- The remaining `fetchSecrets` catch (:98-100) still propagates throwables from `trySend`/`readTree`, but those carry transport/parse diagnostics sanitized by sibling step F-02 and Vault response bodies — not the secret path/token char[] material; outside F-04 scope.
- Missing-path leg remains untested but shares the static-message shape of the missing-token leg; acceptable.

## Follow-up

No further review pass required for F-04. Orchestrator may mark the step APPROVED; the full-module suite should still be re-run at initiative close once all sibling steps land.
