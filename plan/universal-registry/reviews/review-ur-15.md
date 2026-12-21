# Review — ur-15 (DEV-003 aggregate HTTP response-body budget)

- **Reviewer:** independent subagent review
- **Date:** 2026-12-16
- **Branch:** `dev` (uncommitted working tree, per wave-D sequencing)
- **Verdict:** **APPROVED** (with non-blocking observations below)

## Scope verified

Files reviewed:

- `core/src/main/java/io/github/dp3510/core/tools/network/HttpResponseBodyBudgetModule.java` (new)
- `core/src/main/java/io/github/dp3510/core/tools/network/HttpResponseBodyReaderModule.java`
- `core/src/main/java/io/github/dp3510/core/tools/network/NetworkRequestSenderModule.java` (diff)
- `core/src/main/java/io/github/dp3510/core/modules/ClientsModule.java` (diff)
- `core/src/main/java/io/github/dp3510/core/builders/env/modules/ClientsModuleBuilder.java` (diff)
- Tests: `HttpResponseBodyReaderModuleTest.java` (new, 8 tests), `NetworkRequestSenderModuleTest.java` (+2), `ModulesDefaultsTest.java` (+3), `NetworkRequestFailureClassificationTest.java` (ctor → 19 args)
- Docs: `docs/2.0.0/arguments/clients/HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES.md` (new), rows in `arguments/README.md`, `network/README.md`, `network/error-model.md`, `reference/configuration/README.md`, `components/NetworkRequestSenderModule.md`, `CHANGELOG.md`

Spec: `plan/universal-registry/sections/01-architecture-plan.md` ur-15 (~L447-475); D-UR-4 resolved 2026-12-16 (default 1 GiB, MUST be env-configurable) — STATUS.md:41, plan L615.

## Findings per review axis

### 1. CAS budget math — CORRECT

`HttpResponseBodyBudgetModule.tryAcquire` (L37-60):

- `bytes > maxInFlightBytes - currentBytes` rejection is overflow-safe: since `bytes <= max - current` is required to pass, `currentBytes + bytes <= maxInFlightBytes <= Long.MAX_VALUE` — the CAS target can never overflow. The subtraction form also correctly rejects when `currentBytes > maxInFlightBytes` (negative headroom).
- All-or-nothing: single CAS, no partial reservation. Rejection returns `errorWithoutOutput(WARNING)` — quiet, no per-chunk emission; the sender emits one consolidated result. Correct.
- `release` (L65-81): `addAndGet(-bytes)` with `set(0)` floor on negative. The floor is only reachable on over-release, which cannot occur with correct reader pairing (each reader releases exactly its `acquiredBytes` once, in `finally`). Benign.
- Non-positive `bytes`/`maxInFlightBytes` rejected with ERROR — reader can never pass `bytes <= 0` (`InputStream.read(byte[8192])` returns ≥1 or -1), and the reader ctor coerces `aggregateMaxBodyBytes <= 0` to the default, so the ERROR branches are defensive only.

### 2. Release guarantees — CORRECT on every in-`run()` path

`HttpResponseBodyReaderModule.run()` (L65-118): `acquiredBytes` is a local incremented only after a successful `tryAcquire` and **before** `outputStream.write`, so a write-time `RuntimeException`/`Error` still releases the just-acquired chunk. The `finally` block releases `acquiredBytes` and calls `close()` on **every** exit: success, per-response cap early-return (L82), budget rejection early-return (L95), `IOException`, `RuntimeException`, and any `Error` (finally is throwable-agnostic). `release()` itself catches `RuntimeException` internally and cannot throw, so the release call cannot be skipped by a budget-module failure.

- Rejected chunk is correctly **not** counted: `acquiredBytes +=` happens only after `acquireResult.getSuccess()`.
- Exact-bytes accounting verified: sum of `currentReadBytes` over successful acquires only.

**Residual risk (pre-existing, noted not blocking):** if a pathological `InputStream` ignores both `close()` and `interrupt()`, the daemon reader thread never exits `run()` and its reservation is held forever — a permanent budget drain. This is the same stall-guard limitation that already existed for the thread itself; the budget adds a consequence but introduces no new hole. The sender's stall path (`bodyReader.close()` + `interrupt()`, NetworkRequestSenderModule.java ~L895-903) is unchanged.

### 3. Rejection semantics — CORRECT

- `aggregateBudgetExceeded` flag → `IOException` in reader → sender checks the flag **before** `classifyFailure` (L917-924), returning `errorWithoutOutput(WARNING, "[body-read] ... aggregate-body-budget ...")`.
- `toFinalResult` (L611-627) promotes via `ProcessingResult.error(attemptResult.getLogStatus(), ...)` → emits a WARNING-status event through `emitLogEvent` → gated by `WARNING_OUT_PUT`/`FILE_LOGGING_WARNING_OUT_PUT` in `LogEventProcessorModule` (L63, L87). WARNING-not-ERROR is consistent with the expected-under-load classification and the ki-15 consolidated-result convention (per-attempt results are `*WithoutOutput`; one final result emitted).
- Retryable: stage `BODY_READ` flows through `isRetryableStage` against `HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES` (empty = all retryable, preserving historical behavior). A later attempt can succeed once earlier reads release — matches docs.
- Partial body never escapes: on rejection `body` stays `null`, `success=false`; `readStreamBody` returns the error before touching `getBody()`; `tryToBufferStreamBody` only reads `getData()` on success. Verified.

### 4. Env var — CONSISTENT with ki-04 conventions

- Name `HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES`, `parseLong` with `DEFAULT_AGGREGATE_MAX_BODY_BYTES = ClientsModule.DEFAULT_HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES` (1073741824L), `validatePositiveLong` (>0) — identical pattern to `HTTP_RESPONSE_MAX_BODY_BYTES` in the same builder.
- Spot-check docs vs code: per-var page says type Long >0, default `1073741824`, resolved per-send via `resolveAggregateMaxBodyBytes()` with absent/non-positive → default — all match `ClientsModuleBuilder.java` L148-149, L179, L199-200, L247 and `NetworkRequestSenderModule.resolveAggregateMaxBodyBytes()` (new, ~L150-170). `arguments/README.md:315`, `network/README.md:72`, `reference/configuration/README.md:281`, CHANGELOG entry all accurate.

### 5. Constructor arity — ALL CALL SITES UPDATED

- `ClientsModule` fullest ctor is now 19 args (new param appended last, after `HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES`); the 14-arg ctor delegates with `DEFAULT_HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES`; no-arg sets `0` → resolver falls back to default (same contract as `HTTP_RESPONSE_MAX_BODY_BYTES=0`). Only `ClientsModuleBuilder` and tests use the fullest signature; `NetworkRequestFailureClassificationTest:524` updated to 19 args. Older arities (10/11/14) untouched and still compile — confirmed by green `testCompile`/`test` run.
- `HttpResponseBodyReaderModule`: 1-arg → 2-arg → 3-arg delegation chain correct; older ctors get the 1 GiB aggregate default. Sole production call site (`NetworkRequestSenderModule.java:879`) passes all three.

### 6. During-read-only accounting — ACCEPTABLE, DOCUMENTED

The reservation is held only while the body is being read and released when the `byte[]` is complete; fully buffered bodies delivered to callers no longer count. The spec acceptance wording "sum of concurrently buffered bodies" is ambiguous; the implementer chose the "in-flight during read" reading and **documented it explicitly** in the per-var page ("the budget covers bytes while they are being read; a completed buffered body ... no longer counts"). This is the only feasible lifecycle anyway — there is no consumption/close hook on the returned `byte[]` to release later. Flagging for orchestrator awareness; not a defect.

### 7. Disable option — NONE, spec-compliant

Env `<= 0` fails the whole `ClientsModuleBuilder.build()` (returns null) — consistent with the sibling cap. Programmatic `ClientsModule` with `<= 0` resolves to the 1 GiB default, not "unlimited". D-UR-4 required configurability, not an unlimited mode; `Long.MAX_VALUE` is the effective escape hatch. Observation only.

### 8. Tests — NON-VACUOUS, GREEN

`mvn -B -ntp -f core/pom.xml test -Dtest='HttpResponseBodyReaderModuleTest,NetworkRequestSenderModuleTest,ModulesDefaultsTest'` → **36 tests, 0 failures, BUILD SUCCESS** (testCompile clean — no sibling issues).

The reader tests assert `getInFlightBytes() == 0` after success, size-cap, stream-error, interrupt, and budget-reject paths — a leaked reservation would fail these. The latch-synchronized concurrency test (`testConcurrentReadersShareTheAggregateBudget`) genuinely holds 600 bytes mid-read and verifies a second reader is rejected with only 424 bytes of headroom, then verifies release to 0 after unblock. Sender tests assert WARNING `LogStatus`, `[body-read]` tag, `aggregate-body-budget` local cause, and stream closure.

### 9. Style — COMPLIANT, one nit

Import sections, section comments, `ProcessingResult` returns, no-`var`/streams/lambdas, `*WithoutOutput` fabrics, UPPER_SNAKE constants — all conform. **Nit:** `HttpResponseBodyReaderModule.java:89-90` — the `acquireResult` assignment continuation is not indented relative to the statement start (style guide indents wrapped expressions). Cosmetic only.

## Verdict

**APPROVED.** The mechanism is correct: overflow-safe all-or-nothing CAS, guaranteed release on every `run()` exit path, WARNING-gated rejection consistent with ki-15 conventions, env knob matching ki-04 conventions, docs accurate, tests non-vacuous and green. The during-read-only accounting is a documented interpretation of the spec wording, and the missing "unlimited" mode is spec-compliant.
