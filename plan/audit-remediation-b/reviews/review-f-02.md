# Review — F-02 (audit-remediation-b, round 1)

- Step: F-02 — BUG-002 (unconditional retry of any method) + BUG-004 (`new Thread` per streaming body) + SEC-002 (verbatim exception `getMessage()` echo)
- Stage: implementation review
- Date: 2026-12-17
- Verdict: **APPROVED**

## Evidence inspected

- `git diff` of `core/src/main/java/io/github/dp3510/core/tools/network/NetworkRequestSenderModule.java` (+482/-~60), `core/src/main/java/io/github/dp3510/core/modules/ClientsModule.java` (+165), `core/src/main/java/io/github/dp3510/core/builders/env/modules/ClientsModuleBuilder.java` (+27).
- New test `core/src/test/java/io/github/dp3510/core/tools/network/NetworkRequestSenderAuditRemediationTest.java` (7 tests, read in full).
- Full read of the touched regions of `NetworkRequestSenderModule.java` (retry loop, classifyFailure, toFinalResult, readStreamBody, executor factory, sanitizer).
- Commands run by reviewer:
  - `cd core && mvn -q -DskipTests compile` → BUILD SUCCESS (exit 0).
  - `cd core && mvn test -Dtest='NetworkRequestSenderAuditRemediationTest,NetworkRequestSenderModuleTest,NetworkRequestFailureClassificationTest' -Dtest.excluded.groups='concurrency'` → **Tests run: 52, Failures: 0, Errors: 0, Skipped: 0** (7 + 13 + 32). JaCoCo "execution data does not match" warnings are pre-existing noise, not failures.

## Findings by acceptance criterion

### BUG-002 — non-idempotent retry collapse: VERIFIED

- `resolveEffectiveMaxAttempts` (NetworkRequestSenderModule.java:372-388) returns `this.maxAttempts` only for idempotent methods (`isIdempotentMethod`: GET/HEAD/OPTIONS/PUT/DELETE/TRACE, RFC 9110 set) or when `resolveRetryNonIdempotentMethods()` is true; otherwise collapses to 1. The collapsed value feeds both the retry loop bound and `startRequestProgress` total, so attempt counters/messages stay consistent (`attempt [1/1]`, "No retry will follow").
- Opt-in gating is double-safe: `resolveRetryNonIdempotentMethods` (:304-315) requires `clientsModule != null && ARE_SET && HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS`; the no-arg `ClientsModule()` leaves `ARE_SET=false` and the flag `false`, and `ClientsModuleBuilder` parses `HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS` default `false` with `getSuccess()` in the aggregate check.
- Even WITH opt-in, `isRetryPermittedForMethod` (:349-366) restricts non-idempotent retries to `isDefinitelyPreSendStage` = DNS_RESOLVE / CONNECT / TLS_HANDSHAKE only; TIMEOUT, BODY_READ, UNKNOWN/ambiguous stages never retry. The gate is ANDed after `isRetryableStage` at all three retry decision points (:554-555, :571, :582). Independently confirmed by tests: POST default → 1 send; POST opt-in + ConnectException → 3 sends; POST opt-in + SocketException ([unknown]) → 1 send; GET default → 3 sends.

### BUG-004 — bounded body-reader pool: VERIFIED

- `readStreamBody` (:1206-1245) submits `HttpResponseBodyReaderModule` to a lazily created shared `ThreadPoolExecutor` via double-checked locking on `volatile bodyReaderExecutor` (:1308-1327); shutdown executors are replaced defensively.
- `createBodyReaderExecutor` (:1336-1360): fixed `poolSize`/`poolSize` threads (bounded), daemon threads named `http-body-reader-N` via anonymous `ThreadFactory` + `AtomicInteger` (style-conformant, no lambda), `LinkedBlockingQueue`, `allowCoreThreadTimeOut(true)` with 60s keep-alive so idle readers self-clean (no close hook exists on the module — matches HttpClient selector lifecycle).
- Pool size resolution (:1281-1302): `HTTP_BODY_READER_POOL_SIZE` from ARE_SET `ClientsModule`, `<=0` or missing → default 4, hard-clamped to `MAX_BODY_READER_POOL_SIZE=64`.
- Stall/join semantics preserved: `readerFuture.get(timeout, MS)` loop replaces `thread.join(timeout)`; per-iteration `TimeoutException` re-checks `bodyReader.getReadBytes()` vs `lastReadBytes` and only declares stall when no bytes arrived; stall path does `bodyReader.close()` + `readerFuture.cancel(true)` (interrupts worker, equivalent to old `interrupt()`); `ExecutionException` break falls through to the same `getSuccess()/getException()` post-checks a dead thread produced. `InterruptedException` still propagates to the outer catch which closes the reader and re-interrupts.
- Test `testStreamingBodiesUseBoundedSharedExecutor` proves pool-size-1 serialization with latch-held streams.

### SEC-002 — exception echo sanitization: VERIFIED

- Both former verbatim echo sites in `classifyFailure` (:702 unmatched/deepest cause, :706 matched cause) now wrap `getMessage()` in `sanitizeExceptionMessage` (:1119-1146): strips ISO control chars (`stripControlCharacters` :1148-1159, defeats log/ANSI injection), redacts per-send collected sensitive header values (`collectSensitiveHeaderValues` :390-420, case-insensitive match against authorization/proxy-authorization/x-api-key/api-key/x-auth-token/x-vault-token/cookie), caps at 500 chars + `...[truncated]` marker, null→"null" preserving concat semantics, RuntimeException fallback `"<unsanitizable-message>"`.
- Mirror-chain channel closed: `toFinalResult` (:884-898) now passes the cause through `sanitizeThrowableForEcho` (:847-880), which rebuilds the chain as `Exception` links carrying `"originalClassName: sanitizedMessage"`, preserving stack traces, class names, order, depth-capped at 10 — so `ExceptionDiagnostics`' raw `getMessage()` printing cannot leak unsanitized text. Verified no other `getMessage()` reaches a result message unsanitized (line 1182 propagates an already-sanitized body-read message; :894/:896 echo the sanitized consolidated message).
- TRUST BOUNDARY class comment (:58-72) updated to describe sanitization + remaining non-exhaustive boundary honestly.
- Tests cover control-char strip + `Bearer super-secret-token` → `[redacted]`, and 2000-char message → truncated bounded output.

### ROUTINE/success paths: UNCHANGED where required

- Success path, progress session lifecycle, retry timing/backoff/jitter, stage allowlist semantics for idempotent methods, and all static messages are untouched; only `maxAttempts`→`effectiveMaxAttempts` renames propagate the collapsed budget consistently. The only intentional behavior change is the BUG-002 collapse itself, which the plan mandates.

### Sibling merge (F-03 ctor chain): VERIFIED

- `ClientsModule` ctor chain: old 20-arg ctor delegates → +`TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE` 21-arg ctor delegates → new 23-arg full ctor (+`HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS`, `HTTP_BODY_READER_POOL_SIZE`). `ClientsModuleBuilder` passes all 23 args in correct order; `TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE` parsed and validated alongside. Compile + 52 tests green — no signature breakage.

## Non-blocking observations

1. `LinkedBlockingQueue<Runnable>()` is effectively unbounded; "bounded" holds for thread count (fixed pool) but queued `HttpResponseBodyReaderModule` tasks each retain a response `InputStream` until scheduled. Bounded by in-flight send concurrency and cancelled on stall, so no leak — but a bounded queue with rejection would be tighter. Not a plan violation.
2. A body-reader task queued behind a saturated pool accumulates stall time: if it waits > `timeout` before starting, `get(timeout)` TimeoutException + `readBytes==0==lastReadBytes` reports a body-stall and cancels it. Arguably correct (request exceeded its timeout budget) but the "no bytes received" wording conflates queue wait with read stall. Edge case, acceptable.
3. Style nit: `collectSensitiveHeaderValues` and `sanitizeExceptionMessage` use enhanced-for over `Map.Entry`/`Set` where the house style prefers indexed loops — "prefer", not absolute; cosmetic only.
4. `processing()`'s outer `catch (RuntimeException e)` (:504-505) still attaches the raw throwable to `ProcessingResult.error`; reachable only by framework-internal failures escaping `sendWithRetries` (which catches RuntimeException per attempt), so peer-controlled text cannot reach it in practice. Residual boundary already documented.
5. New env vars `HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS` / `HTTP_BODY_READER_POOL_SIZE` have no `docs/reference/configuration/variables/` entries yet — sibling steps added docs; flag to orchestrator whether docs coverage is a separate step.

## Blocking findings

None.

## Re-review required

No — approved as implemented.
