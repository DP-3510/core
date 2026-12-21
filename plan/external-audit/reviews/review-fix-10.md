# Review — fix-10 (round 1)

- Step: fix-10 — Isolate shutdown sequence steps
- Stage: implementation review
- Review round: r1
- Date: 2026-12-15
- Reviewer: independent reviewer subagent
- Verdict: **APPROVED**

## Evidence inspected

- `plan/external-audit/sections/01-defect-fixes.md` — fix-10 schema + acceptance (lines 162-178).
- `plan/external-audit/research/registry-lifecycle-shutdown.md` — claim Q (CONFIRMED DEFECT #3: one unchecked exception in `performanceMonitor.stop()` aborts perf stop, file-logging stop, and `System.exit` via the shared try/catch at pre-edit `:53-84`; drain already isolated at `:89-106`).
- `plan/external-audit/STATUS.md` — step table, implementer deviation/evidence entries (fix-10 implementer note).
- `git diff core/src/main/java/io/github/dp3510/core/lifecycle/ShutdownControllerModule.java` — the uncommitted fix-10 diff (whole method restructured).
- Full current file read (167 lines) — `shutdown` at `:50-123`, `drainExecutionWorkloads` at `:130-151`, new `isFailedStep` helper at `:156-166`.
- `git diff core/src/test/java/io/github/dp3510/core/lifecycle/ShutdownControllerModuleTest.java` — `failOnStop` flag on `RecordingPerformanceMonitor` (`:74`, `:98-99`) + new `testShutdownContinuesWhenMonitorStopThrows` (`:169-191`); full test file read for snapshot/restore and fakes.
- Signature audit: `LxStoppableInt.stop()` → `ProcessingResult<Boolean>` (`interfaces/LxStoppableInt.java:9`); `LxPerfModuleInt extends LxStoppableInt` (`interfaces/LxPerfModuleInt.java:12`); `LxPerformanceMonitorInt extends LxStoppableInt` (`interfaces/LxPerformanceMonitorInt.java:6`); `FileLoggingControllerModule.stop()` → `ProcessingResult<Boolean>` (`:165`); `LxExecutionManagerInt.requestGlobalShutdown` → `ProcessingResult<Boolean>` (`:52`). All five step results are consumable by `isFailedStep`.
- `ProcessingResult` internals (`tools/debugging/ProcessingResult.java:35-93`) — `success` is a `Boolean` field, `error(...)` factories set `success=false`; `getLogStatus()` exists at `:93`. WARNING semantics: `error(LogStatus.WARNING, ...)` yields `getSuccess()==false` + `getLogStatus()==WARNING` → `isFailedStep` returns `false` (non-fatal) — D16 preserved.
- `git diff --check` on the tree — clean (exit 0).
- Single-caller audit: `grep -rn "drainExecutionWorkloads\|isFailedStep"` across `core/src` — only `ShutdownControllerModule.java` (`:65` call, `:130` def, `:71/87/100/144/165` helper uses). Private signature change `void`→`boolean` is safe.
- Reviewer-run command (evidence produced by this reviewer, not reused): `mvn -B -ntp -f core/pom.xml test -Dtest='io.github.dp3510.core.lifecycle.ShutdownControllerModuleTest'` from repo root → **Tests run: 6, Failures: 0, Errors: 0, Skipped: 0, BUILD SUCCESS**. Surefire log shows the new test's injected `RuntimeException` logged as `EXCEPTION` at `ShutdownControllerModule.java:77` and the aggregate `ERROR` "completed with failures for status [0]".

## Acceptance criteria check

1. **Each of `performanceMonitor.stop()`, `perfModule.stop()`, `fileLoggingController.stop()` has its own try/catch logging `ProcessingResult.error` and continuing** — PASS. Three separate `try { ModuleManager.get*(); if (x != null) { result = x.stop(); if (isFailedStep(result)) stepsFailed = true; } } catch (Exception e) { stepsFailed = true; ProcessingResult.error(LogStatus.EXCEPTION, "...", e); }` blocks at `:67-78`, `:83-94`, `:96-107`. Module fetches moved inside each step's try — a getter failure cannot skip later steps (improvement over a literal reading; logged in implementer note).
2. **`SHUTDOWN_HANDLER.shutdown(status)` invoked unconditionally — never skipped by earlier failure** — PASS. It is the last isolated step at `:111-117` with its own try/catch; every prior step's failure is captured into `stepsFailed` and execution reaches the handler. Equivalent to the spec's "in a `finally` or as the last isolated step". Not in a literal `finally`, but no path can bypass it (all earlier catches are `catch (Exception)`; an `Error` escape would propagate — consistent with the repo's `catch (Exception)` convention; the worker-pool `catch (Throwable)` precedent applies to worker threads, not this path, and the step schema does not require `Throwable`).
3. **`drainExecutionWorkloads()` isolation preserved** — PASS. Still the first step, still its own try/catch at `:130-151`; now returns `boolean` so its `requestGlobalShutdown` `ProcessingResult` also feeds the aggregate (`isFailedStep(drainResult)` at `:144`). Behavior change is additive: a WARNING drain result stays non-fatal, an ERROR/EXCEPTION result now flips the aggregate to error — within the step's "final `ProcessingResult` reflects aggregate failure" requirement.
4. **Aggregate `ProcessingResult` reflects any-step failure while WARNING semantics preserved (D16)** — PASS. `stepsFailed` accumulates across drain + three stops + handler; `:119-122` returns `error(LogStatus.ERROR, "...completed with failures...")` when any step failed, else the unchanged `success(INFO, "...was completed...")` wording. `isFailedStep` (`:156-166`): null result → failed; `getSuccess()` true → not failed; `!getSuccess()` + `WARNING` → not failed (D16 — matches `testShutdownProceedsWhenMonitorStopReportsNotActive`, whose WARNING stop result leaves the aggregate successful); any other `!getSuccess()` (ERROR/EXCEPTION/SECURITY) → failed.
5. **Private signature change `void`→`boolean` safe (single caller)** — PASS. `drainExecutionWorkloads` is `private static`, called only at `:65`. Repo-wide grep confirms no other references.
6. **Regression test deterministically proves handler invocation after monitor failure** — PASS. `testShutdownContinuesWhenMonitorStopThrows` (`ShutdownControllerModuleTest.java:169-191`): `failOnStop` flag makes `RecordingPerformanceMonitor.stop()` record `"monitor-stop"` then throw `RuntimeException` (`:98-99`); asserts ordered events `["monitor-stop", "handler-exit"]`, `receivedStatus == 0`, and `assertFalse(result.getSuccess())`. Deterministic — no timing, no sleeps; the `@BeforeEach detachExecutionManager`/`@AfterEach restoreRuntimeState` snapshot pattern (`:32-47`) keeps shared JVM state clean. Pre-fix this test fails deterministically (handler never invoked, exception escapes `shutdown`).
7. **DP-3510 style** — PASS. `catch`/`else` on new line after `}`; braces on multi-statement bodies; messages are English sentences ending with periods; result variables suffixed `Result`; lowercase step comments; param-per-line signature for `isFailedStep`; no Javadoc/Lombok/streams/lambdas/`var`; `ProcessingResult.error(..., e)` with `LogStatus.EXCEPTION` for caught exceptions; no `ProcessingResult` construction inside any lock (no locks involved). `ProcessingResult.error(LogStatus.ERROR, msg, true)` uses the existing `(LogStatus, String, T)` factory — valid.
8. **Required test command green** — PASS (reviewer-produced evidence): 6/0/0, BUILD SUCCESS.

## Findings

No blocking findings.

## Non-blocking observations

- N1. `isFailedStep` treats a `null` `ProcessingResult` as failure — a defensive choice; all `stop()`/`requestGlobalShutdown` implementations return non-null results today, so this path is unreachable in practice. Harmless.
- N2. The handler step is isolated by sequencing rather than a literal `finally`; functionally identical here because it is the last step and every earlier failure mode is caught. If a future step were appended after the handler, the pattern would need revisiting — noted only as a maintenance observation.
- N3. `getSuccess()` returns `Boolean` (boxed); `isFailedStep` auto-unboxes at `:162`. All factories set a non-null boolean, so no NPE path exists; if one ever did, it would be caught by the enclosing step `try` and counted as a failure anyway.
- N4. `testShutdownContinuesWhenMonitorStopThrows` does not null `ModuleManager.getPerfModule()` explicitly; correctness does not depend on it (perf stop neither appends to `events` nor can mask the assertions — a perf failure would only reinforce `assertFalse(result.getSuccess())`). Other tests in the class share the same exposure.
- N5. Concurrent fix-11 edits to `ModuleManager*.java`/tests are present in the same working tree (out of scope, untouched by this step); the reviewer test run passed against the combined tree state.

## Another review pass required?

No. All acceptance criteria are satisfied with reviewer-produced verification evidence.
