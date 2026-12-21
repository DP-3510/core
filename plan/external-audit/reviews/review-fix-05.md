# Review — fix-05 (round 1)

- Step: fix-05 — Bound `HttpResponseBodyReaderModule` buffering with a configurable size cap (D10 option a, RESOLVED)
- Stage: implementation → review
- Review round: 1
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `git diff` on the five in-scope files (ClientsModule, ClientsModuleBuilder, HttpResponseBodyReaderModule, NetworkRequestSenderModule, NetworkRequestSenderModuleTest). SecretManagerModule/SecretManagerModuleTest diffs = fix-04, out of scope.
- Full current sources: `HttpResponseBodyReaderModule.java` (102 lines), `NetworkRequestSenderModule.java:96-115,148-238,624-710`, `ClientsModuleBuilder.java` (full), `ClientsModule.java` diff, `NetworkRequestSenderModuleTest.java` diff.
- Plan inputs: `sections/01-defect-fixes.md` fix-05 schema+acceptance, `sections/02-decision-points.md` D10 (RESOLVED option a), `research/network-secrets-security.md` claim J.
- Commands run by reviewer: `mvn -B -ntp -f core/pom.xml test -Dtest=NetworkRequestSenderModuleTest` → **Tests run: 9, Failures: 0, Errors: 0, BUILD SUCCESS**; `git diff --check` on the five files → clean.

## Acceptance verification

1. **Cap enforced inside read loop** — `HttpResponseBodyReaderModule.java:59-71`: `readBytes` incremented per `read`, `readBytes > maxBodyBytes` checked BEFORE `outputStream.write`, early `return` on exceed. A fast peer cannot grow the buffer past the cap within a stall window; overshoot is bounded by one 8 KiB read and the exceeding chunk is never written. `body` is only assigned after EOF (`:74`), so no truncated body can be produced.
2. **Cleanup mirrors stall path** — the early `return` flows through the existing `finally { close(); }` (`:85-87`), which closes `bodyStream` — same stream-close semantics as the stall path (`NetworkRequestSenderModule.java:676-677`); the reader thread then exits so `readerThread.join` returns and `!isAlive()` breaks the poll loop (`:669-684`). No sender-side interrupt needed since the thread self-terminates.
3. **Exceed → clear error, partial discarded** — `sizeLimitExceeded` volatile flag set before return (`:65`); sender detects it at `:690-694` and returns `errorWithoutOutput(ERROR, buildFailureMessage([body-read], "Local cause [response-body-size-limit: ...]"))`. Partial `outputStream` content is never exposed (`body` stays null, `success=false`). Result flows through the standard retry loop like other body-read failures (per implementer note; see nit N1).
4. **Config additive via env builder** — `HTTP_RESPONSE_MAX_BODY_BYTES` parsed via `environment.parseLong(..., DEFAULT_MAX_RESPONSE_BODY_BYTES)` (`ClientsModuleBuilder.java:84-85`), included in the all-success gate (`:100`) and `validatePositiveLong` (`:112-113`). Default = `ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES = 1073741824L` (1 GiB, D10 recommendation) referenced by builder, sender fallback, and reader legacy ctor — single canonical constant. Unset env → default; programmatic `new ClientsModule()` leaves field `0` → `resolveMaxResponseBodyBytes()` (`NetworkRequestSenderModule.java:96-115`) falls back to the default; reader ctor also clamps `<=0` (`HttpResponseBodyReaderModule.java:35`). Env `<=0` is rejected at build time — consistent with every sibling timeout field via the same `validatePositiveLong`.
5. **Backward compat** — `ClientsModule` 10-arg public ctor retained and delegates to the new 11-arg ctor with the default (`ClientsModule.java:48-80`); no-arg ctor unchanged signature; `HttpResponseBodyReaderModule` 1-arg ctor retained delegating with the default (`:24-28`). No interface/signature breaks; all existing `new ClientsModule(...)` test callers compile unchanged (verified by grep — ModulesDefaultsTest, HttpClientBuildersTest, ClientsStatusCommandTest, NetworkSecretsLoaderModuleTest, BuildModulesCommandTest).
6. **Cap read per-send via ModuleManager** — `resolveMaxResponseBodyBytes()` called once in `processing()` (`:184`), which is the single funnel for BOTH `trySend` overloads (`:149-167`); covers the 3-arg explicit-timeout overload even when `clientsModule` is null (falls back to default instead of erroring — correct, since the 2-arg overload already null-checks the module for the timeout).
7. **Tests deterministic** — `testResponseBodyExceedingConfiguredCapIsRejected` uses `EndlessBodyInputStream` (infinite bytes until closed) + cap 1024: exceed is guaranteed on the first read regardless of timing; asserts `[body-read]` tag, `response-body-size-limit`, cap value, and `bodyStream.isClosed()`. `testResponseBodyWithinConfiguredCapIsBuffered` and `testResponseBodyCapDefaultsToOneGiBWhenUnset` (pins constant, legacy-ctor default, unset-module fallback) are timing-free. Stub `HttpClient`/`HttpResponse` are deterministic fakes. Reviewer re-ran: 9/9 green.
8. **DP-3510 style** — `ProcessingResult` returns on the sender path, `errorWithoutOutput`/`buildFailureMessage` conventions match the stall path, `catch (RuntimeException)` + `ProcessingResult.error(LogStatus.EXCEPTION, ...)` in the resolver, `// VARIABLES`/`// CONSTRUCTORS`/`// GETTERS` member ordering, 4-space LF, no lambdas/streams/`var` in production code (test stubs use standard JUnit idioms per convention).

## Non-blocking observations

- N1: A `response-body-size-limit` failure is deterministic (the body will never fit), yet it flows through `sendWithRetries` and may burn remaining `maxAttempts` before the final error — same treatment as other body-read failures, harmless and consistent; a dedicated non-retryable classification could be a future refinement.
- N2: `readBytes` may exceed `maxBodyBytes` by up to one buffer read (≤8191 bytes) before detection — cosmetic only; nothing is written past the cap and `readBytes` is diagnostics, not the enforcement boundary.
- N3: Env `HTTP_RESPONSE_MAX_BODY_BYTES <= 0` fails the whole module build rather than silently defaulting — matches sibling-field convention and the spec's `validatePositiveLong` requirement; worth a line in docs when the env var is documented (doc steps own that).
- N4: `resolveMaxResponseBodyBytes()` returns a primitive `long` (not `ProcessingResult`) — falls under the small-pure-helper exception; it still logs via `ProcessingResult.error` on the catch path.

## Re-review required

No. All acceptance criteria satisfied with reviewer-produced verification evidence.
