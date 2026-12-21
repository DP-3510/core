# EXE-04 review — execution strategy + scheduler SPI (round 1)

- Step: EXE-04 (implementation)
- Review round: 1
- Date: 2026-12-15
- Reviewer: reviewer-subagent
- Verdict: **CHANGES_REQUESTED**

## Evidence inspected

- Plan: `plan/execution-management/sections/04-execution-contracts.md` §4.5–4.6, §4.8; `sections/05-execution-engine.md` §5.3 (WorkerPoolInt sketch) + EXE-07 block; STATUS.md EXE-04 row + implementer notes/deviations.
- Implementation files (all new, uncommitted working tree — no commits, consistent with factory mode):
  - `core/src/main/java/io/github/dp3510/core/execution/spi/ExecutionStrategyInt.java`, `TaskSchedulerInt.java`, `WorkerPoolInt.java`, `ExecutionPermitInt.java` (+ pre-existing `BatchDistributorInt`, `DatasetPartitionerInt` from EXE-03)
  - `core/src/main/java/io/github/dp3510/core/execution/{TaskRunExecutionSupport,SequentialTaskSchedulerModule,ParallelTaskSchedulerModule,BatchDistributionStrategyModule,PartitioningStrategyModule,ExecutionStrategySelector}.java`
  - `core/src/test/java/io/github/dp3510/core/execution/ExecutionStrategyAndSchedulersTest.java`
  - Supporting models re-read for contract check: `WorkloadRun`, `TaskRun`, `TaskRunResult`, `WorkloadRunResult`, enums (`WorkloadOutcome`, `TaskRunOutcome`, `ExecutionStrategyType`, `TaskSchedulingMode`, `ExecutionLifecycleState`), `ExecutionTask`.
- `git status`: step files all untracked under `execution/`; no commits made; scope confined to `execution/` + one test file + STATUS.md. Large pre-existing uncommitted tree belongs to sibling/in-flight steps — not EXE-04 scope creep.
- Commands run by reviewer: `mvn -B -ntp test -Dtest=ExecutionStrategyAndSchedulersTest` in `core/` → surefire `tests="10" errors="0" failures="0"` (10/10 green, ~1.3s). Implementer's isolated full `mvn clean verify` (713 tests, sole failure = sibling EXE-09 flake) reused as evidence, not re-run.

## What checks out

1. **SPI signatures verbatim**: `ExecutionStrategyInt` (getType + executeWorkload(WorkloadRun, LxWorkloadContextInt)), `TaskSchedulerInt` (getMode + scheduleTasks(List<TaskRun>, LxWorkloadContextInt)), `WorkerPoolInt` (all 7 §5.3 methods: acquirePermit/releasePermit/submit/getActiveWorkerCount/getQueuedCount/shutdown/isShutdown) match the §4.6/§5.3 sketches. No `Lx` prefix in `execution/spi/` — correct per §4.5 boundary note. `ExecutionPermitInt` is a minimal opaque handle; EXE-07 may refine.
2. **TaskRunExecutionSupport**: outcome mapping is cancellation-aware (pre-start token check → CANCELLED; failed processResult + cancelled → CANCELLED; success + cancelled → CANCELLED; missing processor/context → FAILED); `onTaskRunFinished` fires exactly once per executed slot with per-listener try/catch isolation (throwing listener logged via `ProcessingResult.error(EXCEPTION)`, never propagates); `onWorkloadFinished` fires only when the remaining-slot counter hits 0, outside listener iteration, aggregating FAILED > CANCELLED > COMPLETED. `WorkloadRun.listeners`/`taskRuns` are `CopyOnWriteArrayList` — safe for worker-thread notify.
3. **SequentialTaskSchedulerModule**: one `ExecutionTask` walking taskRuns in declared order; same-WorkloadRun membership + null-entry validation; empty list → success no-op. Order + exactly-once verified by test.
4. **ParallelTaskSchedulerModule**: one `ExecutionTask` per taskRun submitted in declared order; pool permit gate bounds concurrency (test proves maxInFlight ≤ 2 with 5 tasks); start-order = FIFO submission order documented; `isOrderPreserving`/`MIXED` deferral to EXE-07 documented.
5. **BatchDistributionStrategyModule**: dynamic per-task-run dispatch (work-conserving spread) + `WorkloadBatchDistributor` (unbounded `LinkedBlockingQueue`, idempotent `finish()`, drain-then-terminal-error, timeout → WARNING for caller retry) — matches `BatchDistributorInt` contract.
6. **PartitioningStrategyModule**: contiguous declared-order groups via `i*size/count` boundaries pinned one-ExecutionTask-per-group; `DatasetPartitionerInt` impl is deterministic for (dataset, maxPartitions), supports `List`/`Object[]`, unsupported types → error never silent fallback.
7. **ExecutionStrategySelector**: §4.6 rule correct — PARTITIONING only when explicitly requested AND dataStrategy ∈ {SHARED_READ_ONLY, COPY_PER_TASK}; unsupported explicit request → WARNING + fallback; else BATCH_DISTRIBUTION when maxParallelTasks>1 else SEQUENTIAL_SINGLE. Pure function, no ModuleManager reads.
8. **Tests**: 10 tests cover §4.8 scheduler bullets (sequential order, parallel bound, exactly-once incl. failure/exception/cancel/throwing-listener, arg validation, selection rule 6-case matrix, batch dispatch + distributor drain, partitioning pins + dataset partition + unsupported-type errors).
9. **Deviations accepted**: WorkerPoolInt/ExecutionPermitInt pull-forward is explicitly sanctioned by EXE-07 touches ("if not in EXE-04"); taskRun-granularity dispatch (batch pipeline binds EXE-10/11) is consistent with the SPI contract; TERMINATED→cancelledTasks fold is forced by the EXE-01-approved `WorkloadRunResult` shape (no `terminatedTasks` field) and is documented in code.

## Blocking findings

### B-1 — Partial dispatch rejection loses `onWorkloadFinished` forever (all three dispatch modules)

`ParallelTaskSchedulerModule.scheduleTasks` (line ~107), `BatchDistributionStrategyModule.executeWorkload` (line ~91), and `PartitioningStrategyModule.executeWorkload` (line ~104) all do:

```java
final AtomicInteger remainingTaskRuns = new AtomicInteger(taskRuns.size());
// ... submit loop ...
if (!submitResult.getSuccess()) { allAccepted = false; /* continue/flag */ }
```

The counter is initialized to the FULL task-run count **before** submission, but rejected submissions never decrement it and never produce a `TaskRunResult`/`onTaskRunFinished`. When `WorkerPoolInt.submit` rejects part of the dispatch (reachable — §5.3 specifies queue-bound `RejectedExecution`-style errors), the counter stalls above 0 → `fireWorkloadFinished` is never invoked → the `WorkloadRun` never reaches a terminal state → the manager's terminal latch (§4.6, EXE-11) hangs indefinitely. This violates the step's core acceptance: "async dispatch + exactly-once `LxExecutionListenerInt` completion" — the workload-finished event is *lost*, not delayed, and listeners also never see a terminal `TaskRunResult` for the rejected task runs.

Same defect via a second path in `BatchDistributionStrategyModule`: a `null` element in `run.getTaskRuns()` sets `allAccepted=false` and `continue`s without decrementing the counter → guaranteed lost workload-finished even with a healthy pool.

Required fix (implementer's choice of mechanism): make the slot accounting match reality — e.g. initialize/decrement the counter per *accepted* submission, or call `TaskRunExecutionSupport.completeTaskRunSlot(run, remainingTaskRuns)` (plus ideally a synthesized FAILED `TaskRunResult` + `onTaskRunFinished`) for every rejected/null slot so the counter always reaches 0 and the workload result aggregates the unexecuted runs as FAILED (null outcome already maps to `failedTasks` in `fireWorkloadFinished`). Add a regression test with a `WorkerPoolInt` fake that rejects the Nth submit and assert `onWorkloadFinished` still fires exactly once with FAILED outcome.

## Non-blocking observations

- **N-1**: Empty `taskRuns` early-returns success in all dispatch modules without firing `onWorkloadFinished`. If EXE-11's manager awaits the terminal event for every run, a zero-task workload would hang the same way. Likely EXE-11's responsibility to special-case empty runs, but worth an explicit note in the EXE-11 step or a defensive fire-here decision — flag for planner/EXE-11, not this step.
- **N-2**: `fireWorkloadFinished` maps `null` task outcome → `failedTasks` and never produces `WorkloadOutcome.TERMINATED`; TERMINATED task outcomes fold into `cancelledTasks`. Forced by the approved `WorkloadRunResult` shape; nothing produces `TaskRunOutcome.TERMINATED` yet (EXE-10 cycle controller). Documented in code comment — acceptable.
- **N-3**: `WorkloadRunResult` lacks the `failureResult` summary field named generically in §4.6 ("failureResult summary") — EXE-01 model already approved; `errorMessage` covers the diagnostic need. No action.
- **N-4**: `WorkloadRun.startedAtNanos` is set at descriptor construction, so `WorkloadRunResult.durationNanos` includes pre-dispatch queueing time. Reasonable interpretation; EXE-11 may want run-start vs finish timestamps if it needs pure execution time.
- **N-5**: `ParallelTaskSchedulerModule` start order is "FIFO submission order" not a hard guarantee under pool queueing — documented honestly; `isOrderPreserving` config flag deferred to EXE-07 wiring, consistent with plan.

## Re-review requirement

Yes — one more review pass after B-1 is fixed (the fix touches all three dispatch modules' slot accounting; the new regression test must be inspected).

---

# EXE-04 re-review — round 2 (after B-1 fix cycle)

- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected (round 2)

- `TaskRunExecutionSupport.failTaskRunDispatch` (lines 90–133): sets FAILED outcome/state/finishedAt/errorMessage on the TaskRun, synthesizes the FAILED `TaskRunResult`, fires `onTaskRunFinished` (per-listener isolated via existing `notifyTaskRunFinished`), then consumes the counter slot in `finally` via `completeTaskRunSlot` → exactly-once decrement guaranteed even on internal exception. `taskRun == null` early-returns but `finally` still decrements (null slots carry no ids — documented).
- All 4 call sites re-read: `ParallelTaskSchedulerModule:130` (per rejected submit), `SequentialTaskSchedulerModule:128-129` (all slots on single-dispatch rejection), `BatchDistributionStrategyModule:101` (null entry → `completeTaskRunSlot`) + `:123` (rejected submit → `failTaskRunDispatch`), `PartitioningStrategyModule:131` (null inside accepted group → slot consume), `:144-151` (rejected group → per-index terminate covering the whole `[groupStart, groupEnd)` range). No path double-fires: rejected tasks are never submitted, so `runTaskRunAndNotify` cannot also run for them; counter decrements exactly once per slot.
- Regression tests (lines 899–1015): `FakeWorkerPool.rejectSubmissions` flag makes `submit` return error; 3 new tests assert schedule/execute returns error AND `onWorkloadFinished` fires exactly once with synthesized FAILED `TaskRunResult`s, `WorkloadOutcome.FAILED`, `failedTasks == task count`, run state FAILED. Real assertions, not vacuous.
- Reviewer-run verification: `mvn -B -ntp clean verify` in `core/` → **BUILD SUCCESS, Tests run: 728, Failures: 0, Errors: 0, Skipped: 0** (~27s); surefire `ExecutionStrategyAndSchedulersTest` tests=13 errors=0 failures=0; jar built, jacoco 215 classes. EXE-09 flake did not recur. No commits (HEAD 295d4cd).

## Round-1 finding disposition

- **B-1 RESOLVED**: every rejected/null dispatch slot now reaches a terminal notification exactly once and consumes its counter slot; the workload-finished latch cannot stall on partial or total pool rejection.

## Remaining non-blocking observations (carried + new)

- PartitioningStrategyModule's group-rejection path (`:144-151`) is code-verified but has no dedicated regression test (parallel/batch/seq covered). Acceptable — same support method, same pattern.
- `fireWorkloadFinished` iterates `run.getTaskRuns()` and dereferences each `taskRun.getOutcome()` without a null guard; dispatch modules defensively handle null entries, so a null inside `run.getTaskRuns()` would NPE → caught → `onWorkloadFinished` lost. Corrupt-input edge only (manager must not add null TaskRuns); EXE-11 owns list integrity. Non-blocking.
- Empty `taskRuns` still early-returns success without firing `onWorkloadFinished` (round-1 N-1) — remains an EXE-11 wiring concern.
- Round-1 N-2..N-5 unchanged (TERMINATED fold, WorkloadRunResult fields, durationNanos semantics, FIFO start-order documentation).

## Conclusion

All EXE-04 acceptance criteria satisfied; B-1 fixed correctly with real regression coverage; full in-repo `clean verify` green on reviewer run. **EXE-04 APPROVED** — unblocks EXE-07 (WorkerPoolInt/ExecutionSchedulerInt SPI consumers) and downstream EXE-05/EXE-11 wiring.
