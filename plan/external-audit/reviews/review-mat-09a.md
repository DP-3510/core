# Review — mat-09a (fault-injection test harness)

**Verdict: APPROVED** (one non-blocking nit noted below)

Repo: `DP-3510/core`, branch `dev`. Scope: `core/src/test/java/io/github/dp3510/core/fault/**` (new) + stub extraction in `tools/network/NetworkRequestFailureClassificationTest` and `NetworkRequestSenderModuleTest`.

## 1. Harness design vs. mat-09-decomposition spec

Matches the spec (`plan/external-audit/research/mat-09-decomposition.md` mat-09a) closely and exceeds the minimum where justified:

- `FaultPolicy` (`fault/FaultPolicy.java`): NEVER/ONCE/ON_NTH(N)/ALWAYS modes; `AtomicInteger INVOCATIONS` + `incrementAndGet()` in `shouldFire()` (lines 176–192) makes the counting genuinely atomic under concurrent `sendAsync` callers — the thread-safety claim is real, not aspirational. Config fields are `volatile`, documented "configure BEFORE sharing". `createThrowable()` returns a fresh instance per call (supplier path or new Exception/RuntimeException/Error). `sneakyThrow` (lines 221–226) is necessary and correctly motivated: `LxExecutionListenerInt`, `LxAppActivityListenerInt`, `LxTaskProcessorInt` declare no `throws`, yet the ki-16 theme requires injecting checked `Exception`s past `catch (Exception)`-only boundaries — sneaky-throw is the only way to model that.
- `ModuleFaultSupport` (`fault/ModuleFaultSupport.java`): `captureTyped/installTyped/restoreTyped` go through `ModuleManager.getModuleRegistry().storeModule` / `ModuleManager.removeModule` (verified: `ModuleManager.removeModule(Class)` exists at `core/src/main/.../ModuleManager.java:344`). Fixed-root helpers use the real setters (`setNetworkClient`, `setTerminalProgressController`) and, for the null-original (absent-state) restore, correctly delegate to `TestSupport.uninstallFixedRootModule` with the right keys (`ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY` / `TERMINAL_PROGRESS_CONTROLLER_KEY`, constants verified at `ModuleManagerModule.java:42–43`). `TestSupport.uninstallFixedRootModule` removes both the type entry and the string key from the universal store — the restore is faithful.
- `fault/http/`: `StubHttpClient` (abstract `HttpClient` base with the same inert metadata defaults the deleted private stubs used), `ScriptedHttpClient` (outcome queue, last-outcome-repeat, `sendCount`/`requests`, all five outcome kinds), `HangingHttpClient` (never-completing tracked futures + `release()`/`releaseWith()`/`releaseWithResponse()`), `ResettingHttpClient`, `StubHttpResponse` (parameterized status/URI/headers — ready for mat-09b non-2xx legs), `FailingInputStream`, `StalledInputStream`, `EndlessBodyInputStream`. Well-designed for reuse; `package-info.java` documents usage rules accurately (no `@Tag` on harness classes — verified by grep).
- `fault/modules/`: `FakeNetworkClient`, `RecordingProgressController`+`RecordingProgressSessionInt`, `FakeMemoryManagement`, `FakeExecutionListener`, `FakeAppActivityListener`, `LatchTask` (bounded 30s park — cannot hang a suite), `ThrowingTask`. All record calls and take `FaultPolicy` hooks where a per-call fault is needed. Matches spec's module-boundary fake list.

## 2. Modified test files — behavior preservation

Reviewed the full `git diff` of both files:

- `NetworkRequestFailureClassificationTest`: 9 private stub classes deleted (~430 lines) and replaced by shared classes. Assertions are unchanged; only constructor/factory call sites changed (`new FailingHttpClient(x)` → `ScriptedHttpClient.alwaysFailing(x)`, `new NeverCompletingHttpClient()` → `new HangingHttpClient()`, `new RespondingHttpClient(stream)` → `ScriptedHttpClient.responding(new StubHttpResponse(stream, TEST_URI))`, field access → getters). Semantics preserved:
  - Old `FailingHttpClient` completed every future exceptionally with the same throwable → `alwaysFailing` repeats its last outcome identically.
  - Old `NeverCompletingHttpClient` returned a bare never-completing future → `HangingHttpClient` does the same (plus tracking/release, unused here).
  - Old `StubHttpResponse` built its request from `TEST_URI` and returned `uri() == TEST_URI` → new parameterized ctor called with `TEST_URI` reproduces this exactly.
  - Old `RecordingProgressController` recorded name/steps only in `startStepProgress` → shared class preserves that (non-step `startProgress` does not record — same as before).
  - `sendCount()` assertions still work (`ScriptedHttpClient.sendCount` counts every `sendAsync`, same as the old counter).
- `NetworkRequestSenderModuleTest`: same extraction; `EndlessBodyInputStream` and `StubHttpResponse` defaults (`http://127.0.0.1/`) match the deleted copies.
- Caveat: the working tree is shared across the whole mat-09 epic (uncommitted), so this file's diff also contains unrelated sub-step additions (e.g. aggregate-body-budget tests and the `DEFAULT_HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES` ctor arg — a different sub-step's production change in `NetworkRequestSenderModule.java`/`ClientsModule`). The mat-09a portion itself is strictly tests-only; nothing under `core/src/main` belongs to this sub-step.

## 3. FaultHarnessSmokeTest — non-vacuous?

Yes. 25 tests, each asserting real behavior: per-mode fire sequences with exact invocation counts (`invocations()` asserted), Error-vs-Exception type separation (`assertFalse(throwable instanceof Exception)` on the Error leg — the ki-16 probe), fresh-instance-per-fire (`assertNotSame`), scripted ordering (failure-then-200), last-outcome repeat (3 sends all fail), synchronous throw, `enqueueFault` onNth (first call 200, second fails with `RuntimeException` cause), hanging-until-release (asserts NOT done after 300ms, then `release()` completes it exceptionally with `SocketTimeoutException`), reset-then-recover, all module fakes including fault hooks (`FakeExecutionListener` once-policy: first call throws `Error`, second records), and the fixed-root install/restore round-trip with `assertSame` on capture before/after. No vacuous assertions found.

## 4. Style compliance

Test code follows DP-3510 conventions: 4-space indent, `// java`/`// mvn`/`// own` import sections, `// VARIABLES`/`// CONSTRUCTORS`/etc. section comments, `ProcessingResult` returns in fakes, English messages with values in brackets, fluent factory style consistent with the codebase. Lambdas appear only inside `assertThrows` — same as existing tests. No `src/main` edits attributable to mat-09a; no commits made.

## 5. Hazards

- `HangingHttpClient` futures are plain `CompletableFuture`s — they hold no threads; an unreleased future is GC'd. `release()` exists for post-release assertions. Safe.
- `StalledInputStream` sleeps in a loop but exits on `close()`/interrupt (restores interrupt flag) — matches the old private copy.
- `LatchTask` parks on a latch with a bounded `MAX_WAIT_SECONDS` (default 30s) — cannot hang the suite even if a test forgets `release()`.
- `ScriptedHttpClient.enqueueHang()` returns an untracked never-completing future — documented as "prefer HangingHttpClient when a release() is needed"; acceptable since it leaks no threads.
- `awaitDone` helper polls with a deadline rather than sleep-as-sync — correct.

## 6. Spot-run

```
mvn -B -ntp -f core/pom.xml test -Dtest='FaultHarnessSmokeTest,NetworkRequestFailureClassificationTest,NetworkRequestSenderModuleTest'
→ Tests run: 67, Failures: 0, Errors: 0, Skipped: 0 — BUILD SUCCESS
```
(25 smoke + 29 classification + 13 sender-module, matching the implementer's claim.)

## Non-blocking nit

`FaultPolicy.withCause` is documented as attaching a cause "to the built Exception/RuntimeException/Error", but the `ERROR` branch of `createThrowable()` (`FaultPolicy.java:210`) returns `new Error(message)` and silently drops `CAUSE`. Also, supplier-based kinds (`asCustom`, `asError(Supplier)`) ignore `CAUSE`/`MESSAGE` entirely (reasonable, but the doc doesn't say so). Suggest tightening the comment or honoring the cause — cosmetic only, does not affect mat-09a acceptance.
