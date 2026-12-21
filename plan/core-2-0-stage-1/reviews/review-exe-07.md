# Review — EXE-07 (round 1)

- Step: EXE-07 — `ExecutionManagerDispatchReconciliationTest` (cancellation/shutdown during partial dispatch, non-conforming foreign scheduler fallback, mid-dispatch exception escape)
- Stage: tests
- Review round: 1
- Date: 2026-12-17
- Reviewer: independent (did not implement)

## Verdict: APPROVED

## Evidence inspected

- Spec: `plan/core-2-0-stage-1/sections/01-execution-dispatch.md` §3 step EXE-07 (lines 231–243), §4 test matrix S10/S11/S11b/S12/S13 (lines 289–293), D-EXE-4/D-EXE-5/D-EXE-6 (lines 57–99).
- Prior verdicts: `reviews/review-exe-04.md`, `review-exe-05.md`, `review-exe-06.md` (all APPROVED).
- Implementation artifact: `core/src/test/java/io/github/dp3510/core/execution/ExecutionManagerDispatchReconciliationTest.java` (1292 lines, read in full — 5 `@Test` methods + helpers/fakes).
- Commands run by reviewer (in `/home/main/Projects/Repositories/own/sdks/core`, branch `dev`):
  - `mvn -B -ntp -f core/pom.xml -Pconcurrency-tests test -Dtest='ExecutionManagerDispatchReconciliationTest'` → **BUILD SUCCESS; Tests run: 5, Failures: 0, Errors: 0, Skipped: 0** (1.679 s). The previously-reported SEC-03 `RegistryUnlockToken` testCompile blocker has resolved — references now point to `security/RegistryUnlockTokenTypeModule`; no isolated javac/JUnit fallback was needed.
  - `mvn -B -ntp -f core/pom.xml -Pall-tests test -Dtest='ShutdownUnderLoadTest,ExecutionManagerModuleTest'` → **BUILD SUCCESS; Tests run: 25, Failures: 0, Errors: 0** (ShutdownUnderLoadTest 2/2, ExecutionManagerModuleTest 23/23).
- Determinism check: `grep` for `Thread.sleep`/`sleep(` in the new file → no matches. All interleavings use `CountDownLatch.await(timeout)` gates; every wait is bounded (15–30 s) so a broken interleaving fails instead of hanging. `InterruptProofTask` uses a 200 ms latch-poll loop under a 20 s `nanoTime` deadline — bounded, not a sleep.
- Tag/profile wiring verified in `core/pom.xml:440–470`: `@Tag("concurrency")` class runs under `-Pconcurrency-tests` and `-Pall-tests`, matching acceptance commands.

## Acceptance criteria check

- `mvn -Pconcurrency-tests test -Dtest='ExecutionManagerDispatchReconciliationTest'` passes → verified by reviewer, 5/5 green.
- `mvn -Pall-tests test -Dtest='ShutdownUnderLoadTest,ExecutionManagerModuleTest'` still passes → verified by reviewer, 25/25 green.
- Step goal — "accepted tasks are never finalized by dispatch-error paths; explicit force-finalization remains the only escape for ambiguous foreign submissions" → each scenario proves it on real contract assertions (below).

## Scenario-by-scenario verification

- **S10 `testCancellationDuringPartialDispatchKeepsAcceptedTaskHonest` (lines 252–333):** ordinal-1 pool rejection under BATCH_DISTRIBUTION; accepted slot parked on latch while rejected slot FAILED once. Asserts `dispatchState == ACCEPTED` + `outcome == null` pre-cancellation, then `requestWorkloadCancellation` → honest `CANCELLED` outcome with "cancelled" reason, rejected slot `FAILED` with "rejected" reason, `assertExactlyOnceAccounting(listener, 2, 0, 1, 1, FAILED)`, `getActiveRunCount() == 0`. Proves dispatch-error paths never falsified the accepted slot.
- **S11 `testShutdownDuringPartialDispatchForceFinalizesStragglerExactlyOnce` (lines 343–448):** `InterruptProofTask` swallows the escalation interrupt (bounded 20 s deadline prevents worker leak). Asserts exactly 2 per-task notifications (straggler suppressed), exactly 1 `onWorkloadFinished`, straggler slot stamped `FAILED` with "shutdown" reason, and post-release the late worker exit emits nothing and cannot overwrite the forced outcome. This is the audit's explicit force-finalization escape.
- **S11b `testMidDispatchExceptionEscapeReconcilesAcceptedAndUndispatched` (lines 458–524):** `ThrowingAfterAcceptWorkerPool` throws `RuntimeException` at submit ordinal 1 after ordinal 0 was accepted — the built-in strategy catch must reconcile. Asserts `runWorkload` returns success (WARNING/proven-accepted path, not the removed `terminalTaskCount==0` fail-all), accepted slot `COMPLETED` with null error message and `ACCEPTED` mark, both undispatched slots `FAILED` once with "dispatch" reconcile reason, `assertExactlyOnceAccounting(listener, 3, 1, 2, 0, FAILED)`, `processCalls == 0` for non-dispatched tasks.
- **S12a `testAmbiguousForeignSchedulerKeepsRunTrackedUntilForceFinalize` (lines 535–605):** doubly-non-conforming foreign `ExecutionSchedulerInt` submits nothing, marks nothing, returns error. Asserts success+runId return, run stays in `activeRuns`, **zero** synthesized FAILED outcomes and zero notifications while slots remain `NOT_SUBMITTED`, then `requestGlobalShutdown` force-finalizes exactly once (1 `onWorkloadFinished`, 0 task notifications, all 3 slots stamped FAILED). Proves force-finalization is the only escape for ambiguous foreign submissions.
- **S12b `testUnmarkedForeignSubmitsCompleteHonestlyWithoutSynthesizedFailures` (lines 617–694):** foreign scheduler submits all slots unmarked to the real pool; a worker gate parks runnables **before** `runTaskRunAndNotify` so slots are provably `NOT_SUBMITTED`/ambiguous at reconcile time. After gate release, workers retro-mark `ACCEPTED` on start and all 3 complete honestly — `assertExactlyOnceAccounting(listener, 3, 3, 0, 0, COMPLETED)`, zero synthesized failures.

## Findings

Blocking: none.

Non-blocking observations:

1. `FakeTask.processTask` waits on `releaseLatch.await(30s)` rather than observing the cancellation token directly; the CANCELLED outcome is produced by the engine's cancellation path after release. This still pins the required contract (no dispatch-error FAILED on accepted slots, honest terminal outcome), so it is a mechanism note, not a gap.
2. `UnmarkedForeignScheduler` (lines 1183–1291) is a faithful doubly-non-conforming fake: it ignores `tryMark*` contract and returns error after submitting. Its gated-runnable design correctly separates "submitted but unproven" from "executed", which is exactly what S12 needs.
3. The 1292-line single file is large, but it is one test concern (dispatch reconciliation lifecycle interleavings) and mirrors the established fake-helper pattern of `ExecutionManagerDispatchFailureRegressionTest`/`ExecutionManagerPartialDispatchAccountingTest`. Within plan scope (`touches` lists only this new file).
4. `CREATED_POOLS` + `@AfterEach` drain (lines 92, 236–244) prevents leaked `execution-worker-*` threads tripping the global thread-name scan — consistent with S13's no-leak requirement.

## Verification evidence produced by this reviewer

- Both acceptance Maven commands executed and green (output above); no reliance on implementer's claimed JUnit-launcher/sanity numbers.
- `git status` shows the step's file as the only new test artifact; production diffs belong to already-approved EXE-01..06 steps plus other in-flight initiatives (SEC/CORE/TOK) on the shared `dev` working tree.

## Another review pass required?

No. Step is approved as-is.
