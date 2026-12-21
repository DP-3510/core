# Critic verdict — CONTRACT IMPLEMENTABILITY

- Lens: CONTRACT IMPLEMENTABILITY (role interfaces generic/composable, config resolution, cancellation propagation, per-task logging feasibility, worker-pool/strategy style compliance, MXBean approach)
- Plan reviewed: `plan/execution-management/PLAN.md` + `sections/01,04,05,06,07,08,09,10,11,12` (2026-12-15, STATUS: IN_REVIEW)
- Code spot-checked: `core/src/main/java/io/github/dp3510/core/` — `main/ModuleManager.java`, `tools/debugging/LogOutput.java`, `tools/debugging/ProcessingResult.java`, `tools/progress/TerminalProgressController.java`, `interfaces/LxTerminalProgressControllerInt.java`, `interfaces/LxTerminalProgressInt.java`, `lifecycle/ShutdownController.java`, `lifecycle/CoreLifecycleState.java`, `configs/MainConfigurations.java`, `terminal/available_commands/main/{Start,Stop}Command.java`

## Verdict: CHANGES

The contract architecture is fundamentally sound and mostly implementable under Java 21 + DP-3510 style — but four contract-level gaps must be fixed in the plan text before implementation steps can be executed without design invention.

## Blocking findings

### B1. No task-run completion-notification contract — async dispatch has no terminal signal
- **Location**: sections/04 §4.6 (`LxTaskSchedulerInt.scheduleTasks` → `ProcessingResult<Boolean>`, `LxExecutionStrategyInt.executeWorkload` → `ProcessingResult<Boolean>`), sections/05 §5.7 step 5 ("On all task-runs terminal → aggregate outcome → transition").
- **Evidence**: Both scheduler/strategy signatures return a synchronous `ProcessingResult<Boolean>` while §5.3/§5.7 dispatch work asynchronously onto `LxWorkerPoolInt` (`submit(ExecutionTaskInt)`). Nothing in the contract catalog (`LxWorkloadInt`, `LxTaskInt`, `LxTaskProcessorInt`, `LxCycleProcessorInt`, `LxExecutionContextInt`, `LxExecutionManagerInt`) or in §4.6/§5.5 defines how the manager learns a task-run reached a terminal state. `LifecycleControllerModule.transition` is pull-based; `fetchWorkloadStates()` is for stats, not notification.
- **Why blocking**: The engine's core aggregation/finalization path (COMPLETED/FAILED/STOPPED transition, metrics `recordTaskCompletion`, `isAutoUnregister`) cannot be implemented as specified without inventing a callback/listener mechanism mid-step — exactly what a contract section must pre-define.
- **Required correction**: Add an explicit completion contract to the catalog, e.g. `LxTaskRunListenerInt`/`LxExecutionCompletionInt` (`onTaskRunTerminal(LxTaskRunSnapshotInt)` or equivalent) registered by `ExecutionManagerModule` with the scheduler/strategy, OR specify that `scheduleTasks`/`executeWorkload` block until workload completion and `runWorkload` async-ness comes from a dedicated orchestrator thread. Pick one and write it into §4.6 + §5.7.

### B2. `LxExecutionContextInt` is dual-scoped (task AND workload) with undefined semantics
- **Location**: sections/04 §4.3 (`getTaskId()`, `getTaskProgress()`, `getCurrentCycle()`, `fetchCheckpoint()` documented as per-task) vs §4.6 where the same interface is passed as `workloadContext` to `LxExecutionStrategyInt.executeWorkload` and `LxTaskSchedulerInt.scheduleTasks`.
- **Evidence**: §5.7 step 3 says the context is "created per task"; §4.6 passes `LxExecutionContextInt workloadContext` at workload scope. Members like `getTaskId()`, `getTaskProgress()` ("parent handle for nested per-action bars"), `getCurrentCycle()` ("null outside cycle processing") have no defined value/behavior at workload scope. Consumers implementing against this interface cannot know whether `getTaskId()` returns null, `"*"`, or throws at workload scope.
- **Required correction**: Either (a) introduce a separate `LxWorkloadContextInt` (subset: ids, profile, cancellation token, metrics, progress) and have `LxExecutionContextInt extends` it, or (b) explicitly document per-member sentinel/null semantics for workload scope. Option (a) is cleaner and matches the role-interface mandate.

### B3. `LxCancellationTokenInt` interface listing lacks the `checkpoint` method the design depends on
- **Location**: sections/05 §5.4 — interface block defines `isCancellationRequested`, `getCancellationReason`, `requestCancellation` ×2, `registerCheckpoint`, `awaitCheckpoint`; but the mandatory-checkpoint paragraph describes `token.checkpoint(String location)` → `ProcessingResult<Boolean>` invoked "before/after each batch dispatch, before/after each cycle iteration, before/after each task start/finish, inside `acquirePermit` wait loop, inside `CycleController` sleep intervals, and once before finalization."
- **Evidence**: §5.4 line ~96 names `checkpoint(String location)` as the mechanism; it is absent from the interface signature block. `registerCheckpoint(LxCancellationCheckpointInt)` registers engine-internal hooks — a different direction (engine→token callbacks vs consumer→token polls).
- **Required correction**: Add `ProcessingResult<Boolean> checkpoint(String location)` (name/semantics TBD — return cancelled-vs-continue) to `LxCancellationTokenInt` in §5.4, and clarify the relationship between `checkpoint(...)` (poll-style, called by engine/consumer code) and `registerCheckpoint`/`awaitCheckpoint` (hook-style). Without this, every EXE step's checkpoint call sites reference a non-existent method.

### B4. Cross-plane ceiling composition (EXECUTION_* vs PERF_*) is unspecified — two configs claim authority over the same limit
- **Location**: sections/04 §4.4 step 3 (resolver clamps to `ExecutionConfigurations`), sections/05 §5.3 (pool size = min(demand, `EXECUTION_MAX_CONCURRENCY`, cpus×factor)), sections/06 §6.2/OQ-6.4, sections/07 §4 + §3.1 (`PERF_MAX_WORKER_THREADS`, `PERF_MAX_REAL_CORES` ceilings), sections/08 §3.5.
- **Evidence**: §07 says effective concurrency ≤ `PERF_MAX_WORKER_THREADS`; §05 says pool bounded by `EXECUTION_MAX_CONCURRENCY`. OQ-6.4 explicitly leaves "the actual enforcement point (perf-module vs worker pool)" open. No section states the composed order (e.g. `min(taskWish, workloadWish, EXECUTION_MAX_PARALLEL_TASKS_PER_WORKLOAD, EXECUTION_MAX_CONCURRENCY, PERF_MAX_WORKER_THREADS, coresBudget)`) or which module reads the other's config POJO.
- **Required correction**: Specify one authoritative clamp composition: recommend the resolver clamps to `ExecutionConfigurations` ceilings only, and `ExecutionWorkerPoolModule` additionally clamps acquired permits/worker count to `PerfModuleConfigurations` ceilings (read via typed-module getter, null-tolerant when perf-module absent). Write the formula into §4.4/§5.3 and resolve OQ-6.4 in the plan text, not at implementation time.

## Non-blocking findings (fix during revision or at step start)

### N1. Engine-internal run descriptors typed `Lx...Int` blur the consumer/engine boundary
§4.6 declares `LxWorkloadRunInt`/`LxTaskRunInt` "engine-internal … not consumer contracts" yet they carry the `Int` role suffix and appear in public strategy/scheduler signatures. Either rename without `Int` (e.g. `WorkloadRunDescriptor`) or document them as engine SPI that only built-in strategy modules consume. Related: `ExecutionPermitInt`, `ExecutionTaskInt`, `CycleRunOutcome`, `LxCancellationCheckpointInt`, `LxExecutionCheckpointInt`, `AdaptiveDirective` are referenced across sections but absent from PLAN §5's interface list — produce one authoritative contract catalog in the FND/EXE contract step.

### N2. `getTaskProgress()` null-contract unspecified
§4.3 returns `LxTerminalProgressInt`; headless runs (`runWorkloadSync` on a bare thread) may have no active session. Document whether the engine supplies a no-op progress impl or returns null, and the consumer null-check obligation.

### N3. `TaskLogSessionController` writer registry is unbounded per session
§11 §3.2 keeps writers open after `taskFinished` for slug reuse; many distinct task slugs in one session → many open `BufferedWriter`s. Suggest a cap or idle-close policy note (minor robustness, not a contract break — the single-FILE_SINK concern itself is correctly avoided: verified `LogOutput.java:40-41` has exactly `SINK` + `FILE_SINK`, and the explicit-channel design is the right call).

### N4. `requireModule(...).getData()` best-effort in §5.8
`requireModule` returns `ProcessingResult<T>` (`ModuleManager.java:230-238`); `.getData()` on an error result yields null — §5.8's "best-effort, ignore failure" needs an explicit null check in the ShutdownController snippet. Trivial implementer detail.

## Verified-feasible claims (affirmed, no action needed)

- **(a) Role interfaces**: catalog in §01 is genuinely role-based (lifecycle/buildable/registry roles), not API mirrors; `ProcessingResult<T>`-everywhere discipline preserved; `Lx...Int` flat-package placement consistent with existing `interfaces/` (`LxTerminalProgressControllerInt.java` etc.).
- **(b) Hierarchical config resolution**: pure-function resolver over (task config, workload config, `ExecutionDefaults`, `ExecutionConfigurations`) is implementable; clamps-are-ceilings semantics + once-per-task-run resolution + "clamp logged once per task-run" (§06 §6.6) is deterministic and enforceable since consumers only supply config interfaces and the engine consumes only the resolved `ExecutionProfile`.
- **(c) Cancellation propagation**: IS_APP_ACTIVE → `AppActivityControllerModule` (subscribe/notify + 250 ms watchdog) → workload token → child task tokens → `checkpoint` at batch/cycle/task/permit boundaries → `Thread.interrupt()` escalation on tracked threads is implementable with `volatile` + `ConcurrentHashMap` + daemon threads. Verified the premise: `IS_APP_ACTIVE` is a bare `public volatile boolean` (`MainConfigurations.java:12`) flipped directly by `StartCommand.java:18`/`StopCommand.java:18` with no listener mechanism, and `ShutdownController.shutdown` (`lifecycle/ShutdownController.java:40-52`) has no execution quiesce — both new modules are genuinely required.
- **(d) Per-task logging**: feasible. `LogOutput` has only `SINK`/`FILE_SINK` (`LogOutput.java:40-41`); `TaskLogSessionController` as a separate explicit-channel writer registry correctly sidesteps the single-slot limit. T-0002 rule (no `ProcessingResult` under `CAPTURE_LOCK`/`OUTPUT_LOCK`/task-writer lock, deferred `printStreamFailure` reporting) mirrors the proven `TerminalSessionCaptureController`/`FileLogSink` discipline (`LogOutput.java:24-38` comment block documents the exact deadlock being avoided).
- **(e) Worker pool + strategies**: `ThreadPoolExecutor` with anonymous `ThreadFactory` (daemon `execution-worker-*`), bounded `LinkedBlockingQueue`, `Semaphore.tryAcquire(timeout)` permit gate, anonymous/`ExecutionTaskInt implements Runnable` task wrappers — all style-legal (ban list is streams/lambdas/var/enhanced-for/Javadoc/Lombok/records; concurrency utils are explicitly permitted, §05 §5.3 reasons this correctly). Batch-distribution (shared queue, work-conserving) vs partitioning (N pinned partitions) are both implementable without new primitives.
- **(f) GC/memory MXBeans**: all proposed sources exist on Java 21 HotSpot — `MemoryMXBean`, `BufferPoolMXBean` (`java.nio:type=BufferPool`), `MemoryPoolMXBean`, `ThreadMXBean.getThreadAllocatedBytes` (Java 16+, guarded by `isThreadAllocatedMemorySupported`), `GarbageCollectorMXBean` + `NotificationEmitter`/`GarbageCollectionNotificationInfo` (`com.sun.management`, guarded). Per-workload attribution via named worker-thread allocation deltas is honestly scoped as approximation (§08 §1.3) — implementable as specified.
- **Progress contract**: parent-aware `startProgress`/`startStepProgress` overloads with explicit `LxTerminalProgressInt parentProgress` exist (`LxTerminalProgressControllerInt.java:33-44`); `completeInterrupted`/`completeFailed`/`markInterrupted`/`advanceSteps` exist on `LxTerminalProgressInt`; `totalSteps < 1` is rejected (`TerminalProgressController.java:91-92`), confirming the plan's sliding-window workaround for unbounded cycles is necessary, not optional.
- **ModuleManager seam**: typed registry `addModule`/`requireModule`/`replaceModule` exists (`ModuleManager.java:190-239`); `requireModule` returns `ProcessingResult<T>`; string-keyed `ADDITIONAL_MODULES` exists for consumer extensions — matches §4.1/§5.1/§6.5 usage.

## Open questions / unverified assumptions

- All `[ASSUMPTION]` package/class names pending planner A's rename output (OQ-4.1, OQ-5.x, OQ-6.x) — acceptable as flagged, but B1–B4 are design gaps independent of naming.
- `Environment.parseInt` existence flagged in §06 §6.3 as an implementation detail to verify — confirmed minor, not contract-level.
- Whether `LxWorkloadInt.fetchTasks()` is called once per registration or once per run is stated ambiguously ("once per registration/run"); recommend clarifying "once per `runWorkload`" since profiles resolve per run.

## Recommendation to orchestrator

Return to planner B for a focused revision of sections 04/05/06 adding: (1) the task-run completion-notification contract, (2) workload-vs-task context separation or explicit sentinel semantics, (3) the missing `checkpoint` method on `LxCancellationTokenInt`, (4) the composed EXECUTION_*/PERF_* clamp formula. These are spec corrections, not redesign — after revision, a second critique round on the same lens is warranted but should be quick.
