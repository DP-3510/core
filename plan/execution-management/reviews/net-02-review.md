# NET-02 review — specific exception taxonomy + classifier

- Step: NET-02 (implementation, section 03 §1.2–1.3)
- Review round: 1
- Date: 2026-12-15
- Reviewer: reviewer-subagent
- Verdict: **APPROVED**

## Evidence inspected

- Plan: `plan/execution-management/sections/03-network-adapter.md` §1.2 taxonomy table, §1.2 `classifyFailure` contract, NET-02 step block (acceptance criteria); `STATUS.md` NET-02 row + implementer notes.
- Diff vs HEAD (`git show HEAD:.../tools/other/HttpRequestSender.java`, `HttpResponseBodyReader.java`): full unified diff of `NetworkRequestSenderModule.java` and `HttpResponseBodyReaderModule.java`; new files `NetworkRequestStage.java`, `NetworkRequestFailureClassificationTest.java` read in full.
- Own greps: `grep -rn "catch (Exception" core/src/{main,test}/.../tools/network/` → 0 hits; `grep -n "catch"` over `tools/network/` → only `catch (RuntimeException)` safety nets + specific `TimeoutException`/`ExecutionException|CompletionException`/`InterruptedException`/`IOException` catches.
- Own build: `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS, Tests run: 612, Failures: 0, Errors: 0, Skipped: 0** (~22s), jar `core-2.0.0-beta-01-SNAPSHOT.jar` built. Surefire confirms `NetworkRequestFailureClassificationTest` ran 8/8 green and `NetworkRequestSenderModuleTest` 6/6 green.
- Git state: HEAD `295d4cd`, no commits by this step; NET-02 delta confined to `tools/network/**` + new test + STATUS.md (the large dirty tree is the whole uncommitted 2.0.0 wave, consistent with wave convention).

## Acceptance criteria check

1. `catch (Exception` empty in tools/network — **PASS** (only `catch (RuntimeException)` safety nets remain, per §1.2 "Unexpected" row).
2. Unit tests: simulated UnknownHost/Connect/SSL/timeout/interrupt → distinct stage-tagged `ProcessingResult.error` — **PASS**. 8 tests drive the real `trySend(request, handler, timeout)` via `HttpClient` stub subclasses (`FailingHttpClient.completeExceptionally`, `NeverCompletingHttpClient`); assertions check kebab tags `[dns-resolve]`/`[connect]`/`[tls-handshake]`/`[timeout]`/`[interrupted]`/`[unknown]`, cause class names, wrapper-name absence for Execution/CompletionException unwrapping, and `LogStatus.ERROR` for generic IO.
3. `mvn clean verify` green — **PASS** (independently re-run, 612 tests).

## Detailed verification

- **Stage inference** (`inferStage`, NetworkRequestSenderModule.java:266-293): InterruptedException→INTERRUPTED; `TimeoutException`/`HttpTimeoutException`/`SocketTimeoutException`→TIMEOUT; `UnknownHostException`→DNS_RESOLVE; `SSLException`/`CertificateException`→TLS_HANDSHAKE (covers SSLHandshake/SSLPeerUnverified/SSLProtocol via inheritance); `ConnectException`/`NoRouteToHostException`/`PortUnreachableException`→CONNECT. Remaining IOException subtypes return null → reported at caller context stage (send window UNKNOWN, body window BODY_READ) — matches §1.2 "Protocol/IO" row and the plan's documented inference limits.
- **Cause-chain walk** (`classifyFailure`, :218-264): depth-capped `while (current != null && depth < 8)`; ExecutionException/CompletionException match no stage and are not IOException → walk continues to `getCause()`; wrapper never reported (test asserts `CompletionException` absent from message). First IOException in chain kept as `ioCandidate` fallback at context stage. Fully unmatched → `LogStatus.EXCEPTION` at context stage. Correct.
- **Interrupt handling**: send-path `catch (InterruptedException)` (:202-207) cancels `responseFuture`, calls `Thread.currentThread().interrupt()`, returns `classifyFailure(INTERRUPTED, e)` immediately — no retry. `readStreamBody` join-interrupt (:375-379) closes reader, restores flag, classifies. `sleepBeforeRetry` (:310-313) restores flag and aborts retry. Test `testInterruptedSendRestoresFlagAndIsClassifiedAsInterrupted` asserts the flag on the worker thread after `trySend` returns — real assertion, not vacuous.
- **Retry loop deviation** (flagged by implementer, verified): classified `failureResult`/`bufferedResponseResult` returned only when `maxAttempts-i-1 < 1`; intermediate attempts still log via `ProcessingResult.error` inside `classifyFailure`, sleep via `sleepBeforeRetry`, and `continue`. Post-loop "All HTTP request attempts were exhausted" retained as defensive return. The deviation is minimal and necessary — without it classified stage tags would be unobservable in the returned `ProcessingResult`. **Accepted.**
- **Message enrichment NOT added**: messages are stage+cause only; no attempt N/max, target, or retry-notice text — correctly deferred to NET-03.
- **HttpResponseBodyReaderModule**: `run()` split `catch (IOException)` + `catch (RuntimeException)` storing into `volatile Exception exception` — correct (read() throws only IOException + unchecked); `close()` same split with EXCEPTION logs. `resolveClient()` catch narrowed to RuntimeException.
- **Style**: `ProcessingResult<T>` returns throughout, no exceptions thrown, messages are sentences with `[bracketed]` values, `LogStatus` usage correct (ERROR for classified failures, EXCEPTION only for unclassified/runtime), 4-space LF, section comments, one-param-per-line ctors. No streams/lambdas/`var` in main code.

## Findings

No blocking findings.

## Non-blocking observations

1. **Body-read interrupt loses the stage tag**: `readStreamBody` returns a `[interrupted]`-classified result and restores the flag, but `processing()` (:163-164) then sees `Thread.currentThread().isInterrupted()` and returns the pre-existing generic `"The thread was interrupted while reading the response body stream..."` ERROR — the `[interrupted]` tag is discarded on that path. Flag restore + distinct result are still satisfied (acceptance met); consider unifying in NET-03 message work.
2. **Unused imports** in `NetworkRequestSenderModule.java`: `java.net.ProtocolException`, `java.net.SocketException` (referenced only in the inferStage comment), `java.net.http.HttpResponse.BodyHandlers` (pre-existing unused at HEAD). Compile-clean; cosmetic.
3. **Body stall path untagged**: `readStreamBody` stall return (:364-365) is a plain ERROR with no stage tag — no exception exists to classify; acceptable for NET-02, candidate for `[body-read]`/`[timeout]` context in NET-03.
4. **`tryToBufferStreamBody`** propagates the classified message into a new `ProcessingResult.error` without the exception object — stage tag survives as text; exception detail dropped from the returned result (minor, NET-03 may revisit).
5. Intermediate-attempt failures still emit a full `ProcessingResult.error` log each attempt (via `classifyFailure`); §1.3's `errorWithoutOutput` consolidation is explicitly NET-03 scope — noted only for completeness.

## Another review pass required?

No — step may proceed to NET-03.
