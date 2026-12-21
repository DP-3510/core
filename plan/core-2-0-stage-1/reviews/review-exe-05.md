# Review — EXE-05 (tests stage, round 1)

- Step: EXE-05 — Update existing dispatch-failure tests to the marking contract
- Stage: tests | Review round: r1 | Date: 2026-12-17
- Verdict: **APPROVED**

## Evidence inspected

- Plan: `sections/01-execution-dispatch.md` §1 D-EXE-4/D-EXE-5, §2 test changes, §3 EXE-05 (~lines 57-59, 82-86, 132-137, 203-215).
- Prior verdict: `reviews/review-exe-04.md` (EXE-04 APPROVED; 3 regression failures were expected EXE-05 fallout).
- Actual diff (`git diff HEAD`): only two files changed under `core/src/test/java/io/github/dp3510/core/execution/`:
  - `ExecutionManagerDispatchFailureRegressionTest.java` (+80/-~25 region changes)
  - `TaskRunExecutionSupportTerminalOutcomeTest.java` (+12 comment-only)
- `git status`/`diff --stat` confirms `ExecutionManagerFaultInjectionTest.java`, `ExecutionListenerFaultInjectionTest.java`, and all other execution tests are untouched; no main-source file is attributable to this step (other tree modifications belong to already-reviewed sibling steps).
- Read the flipped test body (`ExecutionManagerDispatchFailureRegressionTest.java:283-344`) and the `FailingScheduler` fake (`:623-660`).
- Grepped all `core/src/test` for `scheduleWorkload`/`executeWorkload`/`scheduleTasks` error-return fakes: the only error-returning `scheduleWorkload` fake is `FailingScheduler` (now marking); `ExecutionManagerFaultInjectionTest.FaultScheduler` and `ExecutionManagerModuleTest.EscapingScheduler` throw unchecked exceptions (exception path, unaffected by the marking contract); `SelectiveRejectingWorkerPool` rejects at `WorkerPoolInt.submit` level, which built-in schedulers already mark.

## Verification performed by reviewer (not reused)

- `cd core && mvn -B -ntp test -Dtest='ExecutionManagerDispatchFailureRegressionTest,ExecutionManagerFaultInjectionTest,ExecutionListenerFaultInjectionTest'`
  - First attempt failed at `testCompile` on sibling in-flight file `core/src/test/java/io/github/dp3510/core/security/TokenManagerModuleValidationTest.java:395,404` (`Boolean.intValue()` — TOK-04 work in progress, unrelated to EXE-05). Retried once after ~45s per protocol; the sibling file had been fixed in the interim and the run completed: **Tests run: 13, Failures: 0, Errors: 0** — BUILD SUCCESS.
- `mvn -B -ntp -Pall-tests test -Dtest='TaskRunExecutionSupportTerminalOutcomeTest,TaskRunExecutionSupportCancellationTest'`
  - **Tests run: 9, Failures: 0, Errors: 0** — BUILD SUCCESS.

## Findings

Blocking: none.

Verified against acceptance criteria:

1. **Fakes express intent via marks, not expectation hacks.** `FailingScheduler.scheduleWorkload` (`:648-658`) calls `taskRuns.get(i).tryMarkDispatchRejected()` on every `TaskRun` before returning `ProcessingResult.error`. This is exactly the D-EXE-4 marking contract: the fake declares proven zero-acceptance through engine state rather than relying on the manager guessing from `terminalTaskCount`. The header comment (`:56-72`, `:623-632`) documents the contract and explains why unmarked error returns take the conservative tracked-run path.
2. **Flipped assertion matches D-EXE-4 proven-zero semantics — strengthened, not weakened.** `testSequentialDispatchRejectionFailsEverySlotExactlyOnce` (`:311-320`) now asserts `assertFalse(runResult.getSuccess())` plus message contains `"could not be dispatched"`. Under D-EXE-4, a fully pool-rejected sequential dispatch marks every slot REJECTED → `provenAccepted == 0 && ambiguous == 0` → error is the *correct new behavior*. The test additionally pins the failure provenance via the message check.
3. **Exactly-once listener assertions preserved.** Same test still asserts `taskFinishedCount == 2` (`:324`), all outcomes FAILED with "rejected" in the error message (`:326-331`), `workloadFinishedCount == 1` with FAILED/2-total/2-failed/0-completed (`:333-338`), `processCalls == 0` (`:340-341`), and `getActiveRunCount() == 0` (`:343`). The zero-dispatch and concurrent-failure tests retain their per-slot/per-workload exactly-once counters.
4. **CAS test narrowed to mechanism scope (D-EXE-5).** `TaskRunExecutionSupportTerminalOutcomeTest.java:124-133` adds a scope note: the test pins first-wins `trySetTerminalOutcome`/`tryClaimTerminalNotification` mechanism for genuine terminal writers; it is explicitly NOT a policy that dispatch-error paths may fail an accepted slot. Test body unchanged.
5. **No main-source changes** attributable to this step; scope is exactly the two planned test files plus comment updates.

## Non-blocking observations

- The `FailingScheduler` marks REJECTED but does not synthesize FAILED outcomes itself — correct per contract (the manager's `failDispatchRejectedTaskRuns` pass synthesizes them through the shared `pendingTaskCount`), and confirmed by the passing assertions and observed "could not be dispatched" logs.
- Transient sibling breakage (`TokenManagerModuleValidationTest`) during review resolved without reviewer action; flagged for orchestrator awareness only — TOK-04 is still IMPLEMENTING and the tree is mid-flight.

## Another review pass required?

No. Step is approved as implemented.
