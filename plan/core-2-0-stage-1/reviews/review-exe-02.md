# Review — EXE-02 (implementation, round 2 / fresh review)

- Step: EXE-02 — Instrument task schedulers (SEQUENTIAL/PARALLEL)
- Stage: implementation
- Review round: 2 (prior reviewer died; fresh independent review)
- Date: 2026-12-17
- Reviewer: 6a11b2bf (fresh)

## Verdict: APPROVED

## Evidence inspected

- `git diff` of the two in-scope files (full diffs read):
  - `core/src/main/java/io/github/dp3510/core/execution/ParallelTaskSchedulerModule.java` (+32/-6)
  - `core/src/main/java/io/github/dp3510/core/execution/SequentialTaskSchedulerModule.java` (+37/-6)
- Full current contents of both files (166/165 lines) read end-to-end.
- EXE-01 primitives verified against actual sources (not the report):
  - `models/TaskRun.java:168-220` — `tryMarkSubmissionStarted` / `tryMarkDispatchAccepted` / `tryMarkDispatchRejected` / `tryMarkExecutionStarted`, all synchronized check-and-set, guards match D-EXE-1/D-EXE-5 (rejection denied once ACCEPTED; acceptance denied for terminal outcome without execution evidence).
  - `models/WorkloadRun.java:103-110` — `tryArmPendingTaskCount` CAS `-1 -> size` (idempotent), `getPendingTaskCount`, `isPendingTaskCountArmed`.
  - `TaskRunExecutionSupport.java:46-103` (`runTaskRunAndNotify` takes `AtomicInteger`, calls `tryMarkExecutionStarted` at `:70`, decrements via `completeTaskRunSlot` in `finally`), `:110-124` (`completeTaskRunSlot` fires `fireWorkloadFinished` only on decrement-to-zero), `:144-204` (3-arg `failTaskRunDispatch` first-wins terminal claim + exactly-once notification + counter consume), `:223-257` (`reconcileUndispatchedTaskRuns(run, taskRuns, pendingTaskCount, reason)` — null slot → `completeTaskRunSlot`, outcome != null → skip, ACCEPTED → skip, else mark REJECTED + `failTaskRunDispatch`).
- Plan spec: `plan/core-2-0-stage-1/sections/01-execution-dispatch.md` §1 D-EXE-1..D-EXE-4, §2 items 5-6, §3 EXE-02 acceptance.
- Prior verdict `reviews/review-exe-01.md` context; `STATUS.md` row 56 (EXE-02 REVIEWING).

## Commands run (own evidence)

- `cd core && mvn -q -DskipTests compile` — PASS (no output, exit 0).
- `cd core && mvn -q test -Dtest='ExecutionStrategyAndSchedulersTest,ExecutionWorkerPoolAndSchedulerTest'` — PASS.
  - Surefire: `ExecutionStrategyAndSchedulersTest` 13 run / 0 failures / 0 errors / 0 skipped; `ExecutionWorkerPoolAndSchedulerTest` 14 run / 0 failures / 0 errors / 0 skipped.
- `-Pall-tests` not required: neither test class carries `@Tag` (grep found none); default excluded groups `slow,concurrency,integration` do not apply to them.

## Acceptance-criteria check

1. Compile passes — YES (verified myself).
2. Named test classes pass — YES (verified myself via surefire reports).
3. Instrumentation matches §2 items 5-6 — YES, verified line by line (below).

## Detailed findings

### ParallelTaskSchedulerModule.scheduleTasks

- `WorkloadRun run` hoisted above `try` (`:77`) so the catch path can reconcile — required, correct.
- `run.tryArmPendingTaskCount(taskRuns.size())` at `:111`, then `pendingTaskCount = run.getPendingTaskCount()` at `:113` — shared counter replaces local `remainingTaskRuns`; arm is idempotent so a manager-armed counter is a no-op. Matches D-EXE-3.
- Per slot: `tryMarkSubmissionStarted()` (`:133`) immediately before `workerPool.submit` (`:135`); on `!submitResult.getSuccess()` → `tryMarkDispatchRejected()` + `failTaskRunDispatch(taskRun, pendingTaskCount, <specific reason>)` (`:141-142`); on success → `tryMarkDispatchAccepted()` (`:146`) as the next non-throwing statement after the submit result — matches the D-EXE-1 linearization contract.
- Catch (`:155-163`): `if (run != null) reconcileUndispatchedTaskRuns(run, taskRuns, run.getPendingTaskCount(), ...)` before returning the EXCEPTION error — reconciles on every exception exit after `run` is bound; ACCEPTED slots are skipped by the helper, never falsified.
- Partial rejection (`allAccepted == false`, `:150-151`): rejected slots already synthesized FAILED exactly once; accepted slots continue; counter reaches zero only after all slots accounted — same exactly-once semantics as before, now on the shared counter.

### SequentialTaskSchedulerModule.scheduleTasks

- Same hoist/arm/counter pattern (`:77`, `:111-113`).
- All slots marked `SUBMISSION_IN_PROGRESS` before the single group submit (`:118-119`) — correct for the one-`ExecutionTask`-wraps-all-slots model; ACCEPTED/REJECTED claimed for all together on the atomic submit result.
- Rejection path (`:137-147`): marks every slot REJECTED then `failTaskRunDispatch` per slot with the shared counter — every scheduled slot reaches terminal notification exactly once.
- Success path (`:149-150`): marks all ACCEPTED after submit success.
- Catch (`:154-163`): same guarded reconcile.

### Cross-cutting

- Null-slot accounting: both schedulers reject null `taskRuns` entries in the pre-arm validation loop (`:88-92`), so nulls never reach the armed paths; the catch-path `reconcileUndispatchedTaskRuns` additionally handles nulls via `completeTaskRunSlot` defensively. No double-decrement path found: `failTaskRunDispatch` consumes the counter in `finally` exactly once per call, and every call site pairs one mark with one fail.
- No behavior change beyond instrumentation: validation order, error messages (one improved to name the rejected task run — additive detail, not a contract change), return values, and the `allAccepted` partial-failure contract are unchanged. `remainingTaskRuns` → `pendingTaskCount` is the intended D-EXE-3 swap.
- Style conformance: 4-space indent, no tabs, comments in the established `// lowercase` step-comment style, single-statement `if`/`for` without braces where the body is one call, no new imports needed (`TaskDispatchState` correctly not referenced directly), no streams/lambdas/`var` introduced.
- Scope: only the two assigned files contain EXE-02 changes; EXE-03 sibling edits (`BatchDistributionStrategyModule`, `PartitioningStrategyModule`, `ExecutionSchedulerModule`) are present in the working tree but are out of scope for this review and were not relied upon.

## Non-blocking observations

- The catch-path reconcile fires whenever `run != null`, including a hypothetical exception inside the validation loop before arming (e.g., a throwing getter). In that case `pendingTaskCount` would still be `-1`, so `completeTaskRunSlot` decrements a negative counter and `fireWorkloadFinished` cannot fire — slots would be synthesized FAILED without the workload-finished latch. This is unreachable in practice (all calls in the validation loop are plain getters) and the manager-side EXE-04 pass owns the pre-arm failure path anyway; noted for completeness, not a finding.
- On `!allAccepted` in Parallel, already-REJECTED slots keep `dispatchState == REJECTED` with synthesized outcomes; the future EXE-04 `failDispatchRejectedTaskRuns` pass skips them via the `outcome != null` guard — no double-fail.

## Verification-evidence log additions (for orchestrator to merge into STATUS.md)

- 2026-12-17 EXE-02 review (fresh, 6a11b2bf): `mvn -q -DskipTests compile` PASS; `mvn -q test -Dtest='ExecutionStrategyAndSchedulersTest,ExecutionWorkerPoolAndSchedulerTest'` PASS (13+14 tests, 0 failures). `-Pall-tests` not needed — no `@Tag` on either class. Verdict: APPROVED — `plan/core-2-0-stage-1/reviews/review-exe-02.md`.

## Next action

EXE-02 approved. EXE-04 (ExecutionManagerModule reconciliation) is unblocked once EXE-03's review also approves; orchestrator should proceed with EXE-03 review / EXE-04 dispatch per STATUS.md.
