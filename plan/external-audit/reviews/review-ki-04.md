# Review — ki-04 (Configurable retry delay/backoff + retryable failure classes, D11)

- step: ki-04 · stage: implementation · round: 1 · date: 2026-12-16
- verdict: **APPROVED** (source-level; no exec tool — implementer test evidence reused; orchestrator re-ran focused suite)

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/tools/network/NetworkRequestSenderModule.java` (full file, 889 lines)
- `core/src/main/java/io/github/dp3510/core/modules/ClientsModule.java` (full, 244 lines)
- `core/src/main/java/io/github/dp3510/core/builders/env/modules/ClientsModuleBuilder.java` (full, 259 lines)
- `core/src/main/java/io/github/dp3510/core/tools/network/NetworkRequestStage.java`
- `core/src/test/.../ModulesDefaultsTest.java` (+4 ki-04 tests, lines 128–194)
- `core/src/test/.../NetworkRequestFailureClassificationTest.java` (+4 ki-04 tests, lines 432–524)
- `docs/2.0.0/arguments/clients/HTTP_REQUESTS_RETRY_{DELAY_MS,BACKOFF_BASE_MS,BACKOFF_MAX_MS,JITTER_MS,RETRYABLE_FAILURE_STAGES}.md` (all 5)
- `docs/2.0.0/arguments/README.md` rows 317–321; `CHANGELOG.md` `### Added` lines 77–86
- spec `sections/06-known-issues-closure.md` ki-04; assessment D11; STATUS.md ki-04 row + evidence

## Criterion check

- **(a) spec compliance / defaults** — `resolveRetryPolicy()` (:148–164) precedence exactly ctor `>=0` → `ARE_SET` CLIENTS_MODULE → historical `0`/`null`. `-1` sentinel fields (:56–60) normalized in full ctor (:103–107). Default path = fixed 0 ms + `null` stages = retry-everything, byte-identical to prior behavior. PASS.
- **(b) backoff math** — `computeRetryDelayMs` (:170–198): `base*2^(failedAttempt-1)`, saturation check before doubling, cap after. Jitter `nextLong(jitterMs+1)` uniform `[0,jitterMs]` via ThreadLocalRandom. PASS.
- **(c) AttemptOutcome shared gate** — carries `NetworkRequestStage` through classifyFailure/tryToBufferStreamBody/readStreamBody; retry loop + buildFailureMessage use same `isRetryableStage` allowlist; interrupted stage fails fast via re-interrupt + isInterrupted check. PASS.
- **(d) ctor backward-compat** — all four prior signatures intact; new params additive; old retryDelayMs ≥0 wins over env. PASS.
- **(e) builder validation** — parseLong ×4 + validateNonNegativeLong; parseRetryableFailureStages normalizes case + `_`→`-`, validates vs NetworkRequestStage.getTag(), unknown tag fails build. PASS.
- **(f) tests** — non-allowlisted fails attempt 1/3 sendCount==1; allowlisted retries to exhaustion sendCount==3; env 150ms delay honored; backoff base 60 replaces 5000ms fixed. PASS.
- **(g) docs/CHANGELOG** — 5 pages state correct defaults; README rows; CHANGELOG accurate. PASS.

## Findings

No blocking findings.

## Non-blocking observations

1. `sleepBeforeRetry` (:619): `sleepMs += jitter` can wrap negative at Long.MAX_VALUE saturation — unreachable at realistic maxAttempts.
2. Ctor-provided `retryableFailureStages` Set not normalized to lowercase-hyphen tags (env path does) — programmatic caller passing "TLS_HANDSHAKE" gets silently non-matching allowlist. Document/normalize later.
3. `HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS.md` off-by-one-ambiguous wording ("delay before attempt N grows as base*2^(N-1)") — worked example correct, cosmetic.
4. `resolveRetryPolicy()` invoked 3× per attempt — repeated ModuleManager lookups, cosmetic.
5. No direct unit test for jitter bound or BACKOFF_MAX cap — spec's required set satisfied.

## Re-review: not required.
