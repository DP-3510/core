# Review — EXE-03 (round 1, fresh review after prior reviewer loss)

- Step: EXE-03 — Instrument execution strategies + scheduler arm fallback
- Stage: implementation (section 01-execution-dispatch.md §3, §2 items 7-9)
- Review round: 1 (fresh; prior reviewer died mid-review, no prior verdict exists)
- Date: 2026-12-17
- Reviewer: independent (68d0550e assignment)
- Verdict: **APPROVED**

## Evidence inspected

- `git status` / `git diff` on `dev` branch. The working tree carries large amounts of unrelated sibling-step work (SEC/CORE/RGP/TOK changes); review confined to the three in-scope files.
- Full `git diff` of:
  - `core/src/main/java/io/github/dp3510/core/execution/BatchDistributionStrategyModule.java` (+31/-9 approx)
  - `core/src/main/java/io/github/dp3510/core/execution/PartitioningStrategyModule.java` (+45/-11 approx)
  - `core/src/main/java/io/github/dp3510/core/execution/ExecutionSchedulerModule.java` (+7)
- Read in full: `BatchDistributionStrategyModule.java` (264 lines), `PartitioningStrategyModule.java` dispatch section (`:60-219`), `ExecutionSchedulerModule.scheduleWorkload` (`:80-165`).
- EXE-01 primitives re-verified at source (dependency contract, not re-reviewed):
  - `models/WorkloadRun.java:32,45,103-110` — `pendingTaskCount = new AtomicInteger(-1)`, `tryArmPendingTaskCount` is `compareAndSet(-1, count)` (idempotent), `getPendingTaskCount()`/`isPendingTaskCountArmed()` present.
  - `models/TaskRun.java:168-220` — all four `tryMark*` are synchronized check-and-set, allocate/log nothing.
  - `TaskRunExecutionSupport.java:110-124` (`completeTaskRunSlot` decrements shared `AtomicInteger`, fires only at 0), `:144-204` (`failTaskRunDispatch` finally-decrements), `:223-257` (`reconcileUndispatchedTaskRuns` semantics), `:267-300` (`failDispatchRejectedTaskRuns`).
- `ExecutionManagerModule.java:517-526` re-read: `builtTaskRuns = run.getTaskRuns()` — the manager arms (EXE-04 pending) and the scheduler/strategies all iterate the same `run.getTaskRuns()` list, so arm sizes are consistent.
- Grep `remainingTaskRuns|AtomicInteger` over the three files: no local dispatch counters remain; the only `AtomicInteger`s left are the unrelated `WorkloadBatchDistributor` offer/take counters (`BatchDistributionStrategyModule.java:177-187`).
- Commands run by reviewer (own evidence):
  - `cd core && mvn -q -DskipTests compile` → exit 0, BUILD SUCCESS.
  - `cd core && mvn test -Dtest='ExecutionStrategyAndSchedulersTest,ExecutionWorkerPoolAndSchedulerTest'` → **Tests run: 27, Failures: 0, Errors: 0, Skipped: 0** (14 + 13), BUILD SUCCESS. Log noise (listener-failure EXCEPTION, pool-rejection ERRORs) is expected test-fixture output, not failures.

## Acceptance criteria check

1. **`mvn -DskipTests compile` passes** — PASS (re-run by reviewer).
2. **`mvn test -Dtest='ExecutionStrategyAndSchedulersTest,ExecutionWorkerPoolAndSchedulerTest'` passes** — PASS (re-run by reviewer, 27/27 green).
3. **Plan conformance §2 items 7-9** — PASS, verified line-by-line (below).

## Semantic verification vs §1 D-EXE-3/D-EXE-4 and §2 items 7-9

**BatchDistributionStrategyModule (`:91-163`)**
- Local `remainingTaskRuns` removed; `pendingTaskCount = run.getPendingTaskCount()` shared counter used for null-slot consume (`:109`), worker runnable (`:120`), and `failTaskRunDispatch` (`:139`). No local counter — D-EXE-3 satisfied.
- `run.tryArmPendingTaskCount(taskRuns.size())` at `:98`, after the empty-list early return (`:86-89`) so empty workloads never arm — matches OQ assumption.
- Mark ordering correct: `tryMarkSubmissionStarted()` (`:130`) after `ExecutionTask` construction, immediately before `workerPool.submit` (`:132`); on error `tryMarkDispatchRejected()` then `failTaskRunDispatch` (`:136-139`); on success `tryMarkDispatchAccepted()` as the next statement (`:142-143`) — the defined linearization point. A worker that starts/instant-completes before the mark is handled by the EXE-01 guards (execution-start proof / `startedAtNanos > 0` carve-out).
- Catch (`:151-164`) calls `reconcileUndispatchedTaskRuns(run, run.getTaskRuns(), run.getPendingTaskCount(), reason)` before returning the EXCEPTION error — D-EXE-4 satisfied; null-`run` guarded defensively (unreachable post-validation, harmless).
- Null slot still consumes exactly one counter slot inline (`:105-111`), preserving the pre-existing "null slot consumes a counter slot" contract.

**PartitioningStrategyModule (`:104-205`)**
- Same shared-counter replacement (`:109-111`); group ranges `groupStart/groupEnd = p*n/pc` are contiguous and disjoint over `[0, n)` — each slot belongs to exactly one partition group, so group marks cannot double-mark a slot.
- Per-group mark ordering: whole group `tryMarkSubmissionStarted()` before `submit` (`:149-154`), group `tryMarkDispatchAccepted()` on success (`:176-183`), per-slot `tryMarkDispatchRejected()` + `failTaskRunDispatch` on rejection with null slots via `completeTaskRunSlot` (`:163-172`) — matches §2 item 8.
- Rejection of one partition does not abort dispatch of later partitions (loop continues, `allAccepted` latched) — identical to pre-change behavior, not a regression.
- Catch (`:191-205`) reconciles across ALL task runs via `run.getTaskRuns()` — correct, since undispatched groups may sit at any index.
- Worker runnable consumes per-slot counter via `runTaskRunAndNotify(taskRun, pendingTaskCount)` / `completeTaskRunSlot` for nulls (`:133-140`) — shared counter, no local counter.

**ExecutionSchedulerModule (`:150-155`)**
- `run.tryArmPendingTaskCount(taskRuns.size())` placed after `registerRunBookkeeping(run)` (`:148`) and before strategy dispatch (`:157-160`), where `taskRuns = run.getTaskRuns()` (`:136`) — exactly §2 item 9. Idempotent CAS: no-op when `ExecutionManagerModule` already armed (EXE-04), correct arm for direct scheduler use. Empty-workload early return (`:138-141`) precedes the arm.

**Cross-cutting**
- Scope: diff touches only the three assigned files; EXE-02 sibling files (`Parallel`/`SequentialTaskSchedulerModule`) were not modified by this step (their diffs belong to the parallel EXE-02 review).
- Style: 4-space indent, `) {` on own line, `else` on new line after `}`, section comments, English messages with periods, indexed loops, no streams/lambdas/`var` added (anonymous `Runnable`s are pre-existing pattern). Comments correctly cite AUD-001/D-EXE references.
- Reconcile-on-all-exits: both strategy `catch (Exception e)` blocks reconcile before returning; the `!allAccepted` error return does NOT reconcile (correct — rejected slots were already synthesized inline; reconciling again would double-decrement, and `outcome != null`/`ACCEPTED` guards would skip them anyway, but not calling it is cleaner and matches plan).

## Findings

None blocking.

## Non-blocking observations

1. **Null-slot double-accounting edge (plan-level, not implementer error):** `reconcileUndispatchedTaskRuns` treats every `null` list entry as unaccounted and calls `completeTaskRunSlot` unconditionally (`TaskRunExecutionSupport.java:236-238`). If a run contains a null slot that was already consumed inline (Batch `:109`, or a rejected Partitioning group `:171`) or is pending consumption by an already-ACCEPTED partition's worker runnable (`:139`), and a *later* exception escape triggers the catch-path reconcile, the same null slot decrements the shared counter twice — which could fire `onWorkloadFinished` early. Reachability requires null `TaskRun` entries, which the production manager never creates (`ExecutionManagerModule.java:483-492` always constructs a `TaskRun`); only hand-built test `WorkloadRun`s can contain nulls, and the plan itself prescribes both the inline null consume and the reconcile call. Flagging for EXE-06/07 test design awareness and a possible plan note; fixing it would require changing the EXE-01 helper or the prescribed call pattern — outside EXE-03's touch domain.
2. `ExecutionSchedulerModule.scheduleWorkload`'s own `catch (Exception e)` (`:162-164`) returns the error without reconcile. Per §2 item 9 only the arm was required here; leaf schedulers/strategies reconcile in their own catches, and `scheduleSequential`/`scheduleByStrategy` return `ProcessingResult` rather than throwing. Acceptable as specified.
3. In Partitioning, `tryMarkSubmissionStarted` for group *k* runs immediately before that group's submit, so earlier groups may already be ACCEPTED/running while later groups are still `NOT_SUBMITTED` — correct per-slot semantics; reconcile after a mid-loop exception correctly skips the ACCEPTED groups.
4. Implementer report mentioned "reconcile on exception" and "per-slot/partition-group marks" — all confirmed present in the actual diff; no deviation from the reported scope found.

## Follow-up

Another review pass is **not** required for EXE-03. EXE-04 (manager reconciliation, `depends_on: [EXE-02, EXE-03]`) can proceed once the EXE-02 review also lands; both feed `ExecutionManagerModule` which remains untouched by this step as required.
