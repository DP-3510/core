# Research: Execution engine — exactly-once notifications & cancellation (Claims D, E)

Repo: `/home/main/Projects/Repositories/own/sdks/core`, package `io.github.dp3510.core.execution`.

## Confirmed facts — notification machinery (Claim D)

- `TaskRun.terminalNotificationSent` (AtomicBoolean CAS) guards `onTaskRunFinished` — `models/TaskRun.java:82-84`; claimed in `TaskRunExecutionSupport.java:65` (worker path) and `:158` (dispatch-failure path).
- `WorkloadRun.finishedNotificationSent` guards `onWorkloadFinished` — `models/WorkloadRun.java:71-73`; claimed in `TaskRunExecutionSupport.fireWorkloadFinished` (`:319`) and `ExecutionManagerModule.notifyWorkloadFinishedListeners` (`:986`).
- `TaskRun.observabilityFinishedEmitted` guards the LOG-06 finish bracket separately — `TaskRun.java:91-93`, `ExecutionTaskLogSupport.java:104`.
- Remaining-slot counter: each scheduler creates `new AtomicInteger(taskRuns.size())` (`ParallelTaskSchedulerModule.java:107`, `SequentialTaskSchedulerModule.java:108`, `BatchDistributionStrategyModule.java:91`, `PartitioningStrategyModule.java:104`); exactly one decrement per slot — worker `finally` (`TaskRunExecutionSupport.java:71-73`) or `failTaskRunDispatch` finally (`:164-166`). Rejected pool submissions can never also run.
- Manager-side `failAllTaskRuns` uses a **separate fresh counter** (`ExecutionManagerModule.java:809`), so it cannot double-decrement the scheduler counter — counters cannot go negative through any identified path. **Counter-negative claim: NOT A DEFECT.**
- `ActiveWorkloadRun.finalized` CAS (`ActiveWorkloadRun.java:34,55`; claimed `ExecutionManagerModule.java:1598` listener path, `:857` force-finalize path) makes workload finalization exactly-once.
- `forceFinalizeRun` claims `finishedNotificationSent` *without* notifying consumers (`ExecutionManagerModule.java:860-867`) — deliberate documented decision; stragglers draining later hit `tryClaimFinishedNotification()==false` and are suppressed (`TaskRunExecutionSupport.java:319-322`).

## Confirmed facts — cancellation machinery (Claim E)

- `ExecutionCancellationToken`: volatile flag+reason, parent chain checked at read time (`ExecutionCancellationToken.java:90-113`), reason stored before flag under `stateLock` (`:164-171`), idempotent re-cancel (`:182-185`), `awaitCheckpoint` with pinned result semantics (`:205-252`).
- `requestWorkloadCancellation` calls `requestCancellation(reason, false)` — **interruptThreads=false** (`ExecutionManagerModule.java:516`). Same for app-deactivation (`:690`) and first shutdown wave (`:544`). Only shutdown escalation passes `true` (`:558`).
- **`trackCurrentThread`/`untrackCurrentThread` are never called anywhere in `src/main`** — only defined (`ExecutionCancellationToken.java:280-296`). Therefore `trackedThreads` is permanently empty and `interruptTrackedThreads()` (`:299-314`) is dead code. `LxCancellationTokenInt` does not expose tracking, so no consumer can register either.
- Effective interrupt capability exists only via `workerPool.shutdown()` → `executor.shutdownNow()` (`ExecutionWorkerPoolModule.java:244`) inside `requestGlobalShutdown`.
- Engine checkpoint density is good: before/after task run (`TaskRunExecutionSupport.java:191-227`), per-cycle + ≤100 ms interval slices (`CycleControllerModule.java:330,408,436,452,718`), permit-wait loop (`ExecutionWorkerPoolModule.java:371-382`).
- `markTaskRunRunning` (`ExecutionSchedulerModule.java:141`) is never invoked; bookkeeping stays QUEUED until terminal event — cosmetic gap, terminal fold at `:466-474` covers it.

## Verdicts

### CLAIM D — mostly NOT A DEFECT; notification exactly-once confirmed; two residual risks

- Exactly-once `onTaskRunFinished`/`onWorkloadFinished`: **CONFIRMED correct** under every audited interleaving (CAS claims + separate counters + finalized CAS). Scenarios validated: finish-vs-cancel, reject-vs-finish, force-finalize-vs-workers, late worker after run removal, schedule-failure after partial dispatch, double finalization — all converge on a single claim winner.
- **POTENTIAL RISK 1 — terminal-state vs notified-result divergence (last-writer-wins outcome).** `executeTaskRun` sets `state=RUNNING` and later `setOutcome(COMPLETED/…)` (`TaskRunExecutionSupport.java:181,232-233`) unconditionally. Interleaving: worker passes the `getOutcome()==null` check at `:57` → manager-side `failTaskRunDispatch`/`failAllTaskRuns` marks the slot FAILED and emits the FAILED notification → worker's real execution finishes and **overwrites** `outcome=COMPLETED`, `state=COMPLETED`. Consumer was notified FAILED; the `TaskRun` object ends COMPLETED; the task body executed after its terminal notification. Also means the workload aggregate in `fireWorkloadFinished`/`aggregateWorkloadResult` (`ExecutionManagerModule.java:916-935`) can count a slot COMPLETED that was reported FAILED. Requires the partial-dispatch/failure-window race; low probability, bounded consequence. Fix direction: CAS `outcome` or check-and-set terminal guard around `executeTaskRun`'s writes.
- **POTENTIAL RISK 2 — late `onTaskRunFinished` after shutdown force-finalize.** `forceFinalizeRun` claims the workload-level flag but never claims per-task `terminalNotificationSent`. A straggler worker that completes after force-finalize still calls `notifyTaskRunFinished` (`TaskRunExecutionSupport.java:65-66` succeeds) → consumer listeners receive task events for a run they were never told finished; `RunAggregationListener.onTaskRunFinished` mutates finalized state (terminalTaskCount, metrics, progress complete on an already-interrupted session — `ExecutionManagerModule.java:1536-1584`). Notification-count invariants hold, but the *temporal* contract (no task events after workload terminalization) is violated. Observability double-emit is prevented by `observabilityFinishedEmitted`.
- Deliberate contract gap (documented at `ExecutionManagerModule.java:860-867`): consumers get **no** `onWorkloadFinished` on the shutdown path — flag claimed to suppress, result built only for logs/metrics. If the audit contract requires "every workload notification", this is a spec deviation, not a bug in mechanics. **Backward-compat decision point.**

### CLAIM E — cooperative-only; one CONFIRMED DEFECT (dead interrupt escalation)

- **CONFIRMED DEFECT — interrupt escalation is inoperative.** `requestCancellation(reason)` / `requestCancellation(reason, true)` promise tracked-thread interruption (single-arg "escalates", `ExecutionCancellationToken.java:153-154`), and shutdown escalation relies on it (`ExecutionManagerModule.java:558`), but `trackedThreads` is never populated (no `trackCurrentThread` call sites). Precise consequence: `requestGlobalShutdown` escalation phase interrupts **nothing** through the token; only `executor.shutdownNow()` interrupts worker threads, and only tasks that honor `InterruptedException`/flag respond. Severity: medium — documented §5.4 escalation path silently does nothing.
- **Cooperative-only: CONFIRMED.** There is no stop/isolation for unresponsive tasks. A `LxTaskProcessorInt.processTask` that never checks the token and ignores interrupts runs to completion; `requestWorkloadCancellation` (interruptThreads=false) cannot even interrupt it — outcome merely flips to CANCELLED after it returns (`TaskRunExecutionSupport.java:217-219`). Cancel between checkpoints is invisible until the next checkpoint — by design.
- Reason preservation: first-writer-wins, stored-before-flag — correct (`ExecutionCancellationToken.java:164-171`); child reads nearest non-null ancestor reason (`:103-113`). Repeated cancel idempotent. Cancel+during-init → CANCELLED pre-start (`:194-197`); cancel+exception → FAILED wins via catch path; cancel+process-failure → CANCELLED (`:214-215`). No defects.
- `awaitCheckpoint`: version captured inside `awaitLock` before waiter registration — race-free (`:220-238`); interrupt restores flag — correct.
- Cancel during workload finalization: finalization paths do not consult the token — cancel cannot wedge `fireWorkloadFinished`/`forceFinalizeRun`. Correct.

## Notification/finalization flow (reconstructed)

1. `runWorkload` builds every `TaskRun` + context + adapter + listeners, registers `RunAggregationListener` (`ExecutionManagerModule.java:328-409`), puts `activeRuns`.
2. `scheduleWorkload` → strategy/scheduler → per-slot `ExecutionTask` → pool `runSubmittedTask` → `runTaskRunAndNotify` → `executeTaskRun` → `tryClaimTerminalNotification` → `onTaskRunFinished` (all listeners, per-listener isolated) → `finally` decrement → at 0 → `fireWorkloadFinished` → `tryClaimFinishedNotification` → `onWorkloadFinished` → `RunAggregationListener` claims `finalized`, aggregates, removes from `activeRuns`, counts down latch.
3. Alternate terminal paths all converge on the same two CAS flags: `failTaskRunDispatch` (rejected/pre-dispatch slots), `failAllTaskRuns` (fresh counter), `failRunBeforeDispatch`/`completeEmptyRun`/`forceFinalizeRun` (synthesized results via `notifyWorkloadFinishedListeners`).

## Potential weaknesses (non-defects)

- `WorkloadRun.listeners`/`taskRuns` are CopyOnWriteArrayList — late `addRunListener` during drain may or may not see final events; acceptable.
- Sequential scheduler: one ExecutionTask loops all runs on a single permit unit — cancellation latency for queued-but-not-started items is per-item-boundary; consistent with cooperative model.
- `notifyTaskRunFinished` swallows listener exceptions per-listener — contract honored; the run cannot be destabilized by listener bugs.

## Open questions / gaps

- `BatchDistributionStrategyModule`/`PartitioningStrategyModule` counter loops not exhaustively read — grep shows the same one-decrement-per-slot shape (`BatchDistributionStrategyModule.java:101,112,123`; `PartitioningStrategyModule.java:129-150`); planner should spot-check.
- Tests exist (`ExecutionCancellationTokenModuleTest`, `ExecutionEngineIntegrationTest`, `ExecutionWorkerPoolAndSchedulerTest`) but were not audited for race coverage.
