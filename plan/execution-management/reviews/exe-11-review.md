# EXE-11 review — ExecutionManagerModule (execution engine keystone)

- Step: EXE-11 (implementation)
- Stage: implementation — orchestrator + ModuleManager deferred EXE-17 inits
- Review round: 1
- Date: 2026-12-15
- Reviewer: reviewer-subagent
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/interfaces/LxExecutionManagerInt.java` — all 9 §5.7 methods present verbatim-in-spirit (register/unregister/runWorkload/runWorkloadSync/requestWorkloadCancellation/requestGlobalShutdown/fetchWorkloadStates/awaitTermination/addRunListener); interface docs pin async-accept vs sync-block semantics and the runId-or-workloadId cancel alias.
- `core/src/main/java/io/github/dp3510/core/execution/ExecutionManagerModule.java` (1503 lines) — read in full.
- `execution/ExecutionWorkloadContext.java`, `execution/ExecutionTaskContext.java`, `execution/ExecutionTaskProcessorAdapter.java` — read in full.
- `execution/models/RegisteredWorkload.java`, `execution/models/ActiveWorkloadRun.java` — read in full.
- `execution/TaskRunExecutionSupport.java` — `failTaskRunDispatch` reason overload + `fireWorkloadFinished` aggregation mirror audited.
- `execution/ExecutionSchedulerModule.java` (`scheduleWorkload`/`registerRunBookkeeping`/`releaseWorkload`), `SequentialTaskSchedulerModule`, `ParallelTaskSchedulerModule`, `BatchDistributionStrategyModule`, `PartitioningStrategyModule` dispatch loops — audited for partial-dispatch error semantics.
- `execution/LifecycleControllerModule.java` allowed-transition table (lines 26–39).
- `core/core/ModuleManager.java` lines 440–859 — all 5 lazy getters + init fns.
- `core/src/test/java/io/github/dp3510/core/execution/ExecutionManagerModuleTest.java` (716 lines) — all 12 tests + fakes read.
- `plan/execution-management/sections/05-execution-engine.md` §5.7 + EXE-11 block; `reviews/exe-17-review.md`; STATUS.md EXE-11 row + 7 deviations.
- Git: HEAD `295d4cd` unchanged, no commits; worktree dirty state is the standing 2.0.0-beta-01 refactor (394 entries), step files all present as untracked/new.

## Reviewer-run verification (own evidence)

- `mvn -B -ntp -f core/pom.xml test -Dtest='ExecutionManagerModuleTest'` → **Tests run: 12, Failures: 0** (surefire report confirmed).
- Isolated full verify (turbulence-avoidance copy `/tmp/exe11-review`, tar of `core/` module minus target): `mvn -B -ntp -f pom.xml clean verify` → **BUILD SUCCESS, Tests run: 866, Failures: 0, Errors: 0, Skipped: 0** (~30s), jar `core-2.0.0-beta-01-SNAPSHOT.jar` built, jacoco 276 classes. Implementer claimed 858; +8 consistent with PERF-09 sibling tests landing mid-flight.

## Acceptance-criteria audit

1. **`runWorkload` returns after dispatch; `runWorkloadSync` blocks to terminal; `onWorkloadFinished` exactly once** — VERIFIED. Dispatch is `scheduler.scheduleWorkload` → pool `submit`; sync path awaits `ActiveWorkloadRun.completionLatch` (counted down in `RunAggregationListener.onWorkloadFinished` `finally`, so it cannot hang). Exactly-once holds on every defined path: normal dispatch (strategy `remainingTaskRuns` counter → `fireWorkloadFinished`), pre-dispatch build failure (`failAllTaskRuns` → fresh counter → same `fireWorkloadFinished`), schedule-rejected (`terminalTaskCount==0` → same), empty run (`completeEmptyRun` → `notifyWorkloadFinishedListeners` → aggregation listener CAS-finalizes), pre-dispatch validation/fetch failure (`failRunBeforeDispatch` synthesized result, consumers still see one `onWorkloadFinished`). `finalized` CAS + scheduler bookkeeping listener appended last by `registerRunBookkeeping`.
2. **Failure-policy matrix** — VERIFIED. FAIL_FAST: first FAILED task → `workloadToken.requestCancellation(reason, false)` gated by `EXECUTION_MODULE_CANCELLATION_ENABLED`; sibling cancel proven by test (0 processCalls). CONTINUE_INDEPENDENT: no cancel, partial FAILED+COMPLETED aggregation proven. RETRY_ONCE: `retried` CAS = exactly one retry, 250 ms interruptible backoff in ≤50 ms slices, never retries when token cancelled — bounded, no infinite retry.
3. **Global shutdown** — VERIFIED ordering: STOP_REQUESTED + cooperative `requestCancellation(…, false)` on all runs → `awaitTermination(drain)` → straggler escalation `interruptThreads=true` + `min(drain,1000)` grace → `workerPool.shutdown(drain)` → `forceFinalizeRun` stragglers (FAILED, full cleanup, latch down). Idempotent (`shutdownInitiated` + CAS finalize + re-entrant safe); new runs rejected post-initiation; `awaitTermination` is a deadline poll over latches with interrupt-restore.
4. **Orchestration correctness** — VERIFIED: lifecycle REGISTERED→READY→RUNNING eagerly, terminal via `driveLifecycleToTerminal` walker (MAX_LIFECYCLE_HOPS=8, every hop a legal table transition — RUNNING→{COMPLETED,FAILED,STOP_REQUESTED}, STOP_REQUESTED→{STOPPING,FAILED}, STOPPING→{STOPPED,FAILED}); token hierarchy = workload token child of global root (`createToken`) + per-task `createChildToken(workloadToken)`; `fetchTasks` once per run; per-task `validate()` + config `validate()`; ONE `configurationResolver.resolve(workload, task, executionModule, perfConstraints)` per task — resolver confirmed pure (null perfConstraints → private sentinel, `ExecutionProfileResolverModule.java:79`); perf constraints fetched once per run via quiet `ModuleManager.getPerformanceConstraints()`.
5. **T-0002** — VERIFIED: no `synchronized`/lock exists in the manager or `RunAggregationListener`; all `ProcessingResult` construction is lock-free. `ModuleManager` inits construct every module OUTSIDE `ModuleManager.class` monitor with DCL store (lines 681–825); `LifecycleControllerModule.transition` builds results outside its transition lock (EXE-09 verified).
6. **ModuleManager deferred inits** — VERIFIED: `initWorkerPool` (WorkerPoolInt + concrete), `initExecutionScheduler` (2 `ExecutionStrategyInt` + 2 `TaskSchedulerInt` as ctor-injected `List`s — correctly NOT typed slots), `initCycleController` (all 4 `LxDataStrategyInt`), `initExecutionResolver`, `initExecutionManager` (dep order pool→scheduler→cycle→resolver→metrics→token→compose, manager ctor-injected); 5 lazy getters; dual typed+concrete registration for cast-free engine access; no eager init breaking startup order.
7. **Contexts** — VERIFIED: `ExecutionTaskContext` overrides `getCancellationToken()`/`getTaskCancellationToken()` → task token while `getWorkloadCancellationToken()` stays workload-scoped; volatile `checkpoint` cell (save/fetch quiet-path); `getCurrentCycle()` null documented; task progress sessions wired with EXPLICIT `workloadProgress` parent (nested-bars rule).
8. **Adapter** — VERIFIED: stored on `TaskRun.task` as `LxTaskInt+LxTaskProcessorInt`; `LxCycleProcessorInt` → `cycleController.runCycles` else delegate `processTask`; outcome mapping COMPLETED→success / FAILED→error / CANCELLED→error-on-cancelled-token / TERMINATED→task-token cancel "cycle-terminated"→CANCELLED bucket; RETRY_ONCE shared for both roles.
9. **Tests** — VERIFIED real: 12 tests, real pool/scheduler/resolver/cycle modules (no mocks of the engine under test), COPY_PER_TASK cycle-loop test asserts exactly 2 `processCycle` calls; `@AfterEach` shuts down every created pool — prevents `execution-worker-*` leaks that would trip `ExecutionModuleWiringTest`'s global thread scan; does not mask leaks (pools are per-test real instances, assertions run before teardown).
10. **Style** — `ProcessingResult` discipline throughout, `*WithoutOutput` on hot/quiet paths, try/catch on every method, no Javadoc/var/streams/lambdas/Optional; import header order present.

## Deviations assessment (7)

1. **Quiet `getPerformanceConstraints()` null vs requireModule+sentinel** — ACCEPTED; resolver contract explicitly treats null identically (`ConfigurationResolverInt` doc + `ExecutionProfileResolverModule:79`); avoids per-run ERROR log spam. Same effective semantics.
2. **No `isAutoUnregister()` → registrations persist** — ACCEPTED; no such contract exists on `LxWorkloadInt` (verified); persist-until-explicit-unregister is the safe default.
3. **Union processor role (`LxTaskProcessorInt` OR `LxCycleProcessorInt`)** — ACCEPTED as the only workable reading: §4.2 mandates `LxTaskProcessorInt` yet `LxCycleProcessorInt.processCycle` is reachable ONLY via `CycleControllerInt.runCycles`, which requires a task-run binding only the adapter can supply. Cycle-preference for both-roles tasks is documented on adapter+manager. Recommend a plan amendment noting the union role.
4. **Cycle TERMINATED → CANCELLED fold** — ACCEPTED; `TaskRunOutcome.TERMINATED` unreachable through the boolean `processTask` machinery; workload aggregation folds CANCELLED/TERMINATED identically into `cancelledTasks` (verified `TaskRunExecutionSupport.fireWorkloadFinished` + manager `aggregateWorkloadResult` mirrors).
5. **workload-id alias for `requestWorkloadCancellation`** — ACCEPTED; pinned on the interface doc; first-match on multi-run workloads documented.
6. **`getCurrentCycle()` always null** — ACCEPTED; no publisher exists (cycle object reaches consumers via `processCycle` param); documented limitation.
7. **EXE-13 boundary (no §5.8 shutdown-hook registration)** — ACCEPTED; hook + `ShutdownController` wiring are EXE-13 scope; manager-side drain/escalate/pool-shutdown is complete and idempotent.

## Findings (non-blocking)

1. **Latent duplicate-notification edge (exception-gated).** If `scheduleWorkload` returns error AFTER partially submitting tasks with zero completions yet (only reachable via an unexpected exception escaping a dispatch loop — all defined error returns are either pre-dispatch or already slot-notified via `failTaskRunDispatch`/`completeTaskRunSlot`), the manager's `terminalTaskCount==0` guard calls `failAllTaskRuns`, which fires FAILED for every slot; later-finishing stragglers then produce duplicate `onTaskRunFinished` and a SECOND `onWorkloadFinished` to consumer listeners (the aggregation listener's CAS blocks re-finalize, but consumer listeners are unguarded in `fireWorkloadFinished`). Recommend hardening: `failTaskRunDispatch` skip slots whose `taskRun.getOutcome() != null`, or an explicit scheduler contract "error ⇒ nothing in flight". Not blocking — requires an exception escaping `catch (Exception)` paths that already isolate all defined failures.
2. **`forceFinalizeRun` never notifies consumer `onWorkloadFinished`.** Shutdown stragglers get lifecycle/metrics/progress/data/bookkeeping cleanup + latch release, but listeners relying on the event see zero `onWorkloadFinished` for that run (deliberate trade-off — `fireWorkloadFinished` has no finalized guard, so notifying could double-fire when stragglers later drain). Worth a doc note or a guarded notify in a follow-up.
3. **`inFlightRuns` cap is check-then-act.** Concurrent `runWorkload` calls can both pass `>= EXECUTION_MODULE_MAX_WORKLOADS` and overshoot the ceiling. Soft cap; acceptable but noted.
4. **`requestGlobalShutdown` worst-case ≈ drain + min(drain,1000) + pool `shutdown(drain)`** — total can reach ~2×drain+1 s before force-finalize. Bounded (never hangs) but exceeds a strict reading of "drain+escalation budget".
5. **Token-unavailable early paths** (`fetchTokenModule` null / `createToken` failure) drive lifecycle FAILED but do NOT attach registered listeners or synthesize `onWorkloadFinished` — inconsistent with the validation-failure path which does. Engine-broken edge only.
6. **Listener ordering nit in `completeEmptyRun`/`failRunBeforeDispatch`:** consumer listeners are notified before the aggregation listener finalizes, so a consumer calling `fetchWorkloadStates()` inside `onWorkloadFinished` may still see the run tracked.
7. **App-activity subscription is lazy** (first `runWorkload` via `ensureAppActivitySubscription`) rather than at init as §5.2 sketches — functionally equivalent; deactivation before any run has nothing to cancel anyway.
8. **Style nits:** 5 enhanced-for loops over `activeRuns.values()` (CHM values aren't indexable; precedent exists — non-blocking); `WorkerPoolInt` custom impls silently skip `registerOwnerToken`/`unregisterOwnerToken` (instanceof-gated — SPI flexibility trade-off, partially documented).

## Follow-up review required?

No. Recommend (non-blocking) that finding 1 be folded into EXE-13/EXE-14 hardening or a deviation-log note, and that deviation #3 (union processor role) be amended into the plan's §4.2 contract wording.
