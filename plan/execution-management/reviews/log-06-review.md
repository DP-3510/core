# LOG-06 review — engine emission contract (round 1)

- Step: LOG-06 (implementation, sections/11 §3.2/§5, OQ-11.3/11.4)
- Review round: 1 — 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

Files read in full:
- `core/src/main/java/io/github/dp3510/core/execution/ExecutionTaskLogSupport.java` (NEW, 356 lines)
- `core/src/main/java/io/github/dp3510/core/execution/ExecutionManagerModule.java` (1628 lines; all 7 emission call sites + listener/finalize paths traced)
- `core/src/main/java/io/github/dp3510/core/execution/models/TaskRun.java` (observabilityFinishedEmitted CAS)
- `core/src/main/java/io/github/dp3510/core/execution/TaskRunExecutionSupport.java` (listener dispatch, exactly-once notification claims)
- `core/src/main/java/io/github/dp3510/core/execution/models/WorkloadRun.java` (CopyOnWriteArrayList listeners — no lock held during notify)
- `core/src/main/java/io/github/dp3510/core/tools/debugging/TaskLogSessionControllerModule.java` (API signatures, TASK_LOG_LOCK discipline, marker grammar, quiet returns)
- `core/src/main/java/io/github/dp3510/core/modules/perf/PerfMetricsFacade.java` + `PerfMetricsRegistryModule.java` + `WorkloadMetricSeries.java` + `NullPerfMetrics.java` (§2.4 frozen surface, quiet-path contract)
- `core/src/test/java/io/github/dp3510/core/execution/ExecutionTaskLogSupportTest.java` (3 tests)
- `plan/execution-management/sections/11-task-logging.md` (full), `sections/09-perf-monitoring-integration.md` §2.4, STATUS.md LOG-06 row + implementer notes

Commands run by reviewer (own evidence):
- `git status` / `git log` — HEAD unchanged at `295d4cd`, no commits; branch `2.0.0-beta-01`.
- `mvn -B -ntp -f core/pom.xml test -Dtest='ExecutionTaskLogSupportTest'` → Tests run: 3, Failures: 0.
- `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS, Tests run: 943, Failures: 0, Errors: 0, Skipped: 0** (~37s) — implementer's 943 claim reproduced exactly, no flake this run.

## Findings

### Blocking

None.

### Acceptance criteria — verified

1. **N tasks → N `<slug>.log` + N `<slug>.perf.log` under `tasks/`** — `emitTaskStarted` fires in the `runWorkload` build loop immediately after `run.addTaskRun(taskRun)` (ExecutionManagerModule.java:373-378), the same point `startTaskProgress` creates the nested bar, so every built TaskRun — including pre-dispatch failures and shutdown stragglers — gets a bracketed pair. Test 1 asserts both files per task with `[task-run <slug> #1 started`/`finished`, `status=COMPLETED`, outcome record, `event=task-started`/`event=task-finished outcome=COMPLETED` perf records, ANSI-stripped.
2. **Workload→task nesting + exactly-once bar finalize** — no LOG-06 changes needed, verified: `startTaskProgress` passes `workloadProgress` as the explicit `parentProgress` arg (ExecutionManagerModule.java:1136-1141, §5.2 explicit-parent rule); per-task finalize exactly once via `terminalNotificationSent` CAS + `finalizeStragglerTaskProgressQuietly` `completeInterrupted()` for outcome==null stragglers; `RunAggregationListener.onTaskRunFinished` completes the bar once per terminal notification.
3. **Cancel/failure paths finalize files and bars** — traced: normal exec (`runTaskRunAndNotify`→`notifyTaskRunFinished`), `failTaskRunDispatch` pre-dispatch/schedule failures, cancelled slots, and `buildError`/`schedule-failed` `failAllTaskRuns` paths all funnel through `RunAggregationListener.onTaskRunFinished` → `emitTaskFinished`. Test 2 proves FAILED + CANCELLED markers on a FAIL_FAST run.

### Contract conformance — verified

- **Quiet channels / T-0002**: `ExecutionTaskLogSupport` fetches the controller per call via `ModuleManager.getFileLoggingControllerModule()` (quiet getter, null-safe, `isActive()` gate). Controller write methods return `successWithoutOutput` on accepted writes and construct no `ProcessingResult` inside `TASK_LOG_LOCK` (deferred `emitDeferredFailure()` after release — verified at TaskLogSessionControllerModule.java:233-264). `emitTaskFinished` is invoked from `onTaskRunFinished`, which runs on `CopyOnWriteArrayList` listener iteration with no engine lock held; the only `ProcessingResult` constructions in the bridge are exception-path `error(...)` logs, matching `TaskRunExecutionSupport` precedent (same void fire-and-forget style).
- **Exactly-once finish**: `TaskRun.observabilityFinishedEmitted` CAS is claimed first inside `emitTaskFinished` (ExecutionTaskLogSupport.java:104) — a straggler force-finalized as INTERRUPTED cannot re-emit a finish marker/`recordTaskLog`/`closeScope` when its daemon thread later drains through the listener. Kept deliberately separate from `terminalNotificationSent`, so the consumer-notification contract (EXE-11/13) is untouched — verified `forceFinalizeRun` still does not claim the consumer notification.
- **Call-site coverage**: all 7 sites verified by path tracing — `emitWorkloadStarted` after `setCancellationToken` (line 291; token-create failures return before it, so started/finished stay paired); `emitTaskStarted` in build loop; `emitTaskFinished` in `onTaskRunFinished` (line 1552) + straggler INTERRUPTED (line 1332, `outcome==null` only — outcome!=null stragglers correctly skip and emit via the listener); `emitWorkloadFinished` in `onWorkloadFinished` post-`finalized` CAS (line 1609), `forceFinalizeRun` post-CAS (line 871), `failRunBeforeDispatch` (line 789 — correct: that path fires before `RunAggregationListener` is attached, so it cannot double-emit). `completeEmptyRun` correctly relies on the listener-owned claim (lines 841-844 comment verified against code).
- **Marker grammar + perf schema**: markers produced by `buildTaskRunMarker` match §3.1 `[task-run <taskId> #<seq> started|finished <ISO-8601> status=<STATUS>]`; `.perf.log` records are engine-owned key=value (`event=task-started|task-finished outcome=… durationNanos=… itemsProcessed=… taskRunId=… workloadRunId=… workloadId=… taskId=…`) per OQ-11.4; `recordTaskLog` uses the `LogStatus` enum overload per OQ-11.3 lean.
- **Facade scope keys**: run-scoped `workloadRunId`/`workloadRunId/taskRunId` via `ExecutionMetricsRegistryModule.workloadScopeKey/taskScopeKey` — the SAME keyspace the engine metrics registry uses for its own series, so facade events and engine metrics co-locate. Deviation #4 (vs facade comment's `workloadId[/taskId]`) is documented and consistent.
- **Disabled gate**: test 3 proves `FILE_LOGGING_TASK_LOGS_ENABLED=false` → no `tasks/` dir, successful run, all emission no-ops.

### Deviations — adjudicated

1. taskStarted at build time — ACCEPTED; required for "N tasks → N files" incl. stragglers.
2. TERMINATED→INTERRUPTED mapping — ACCEPTED; `TaskLogFinishStatus` has no TERMINATED by LOG-04 design.
3. Engine-owned key=value perf schema — ACCEPTED per OQ-11.4.
4. Run-scoped facade keys — ACCEPTED; consistent with `ExecutionMetricsRegistryModule` series keys.
5. `recordWorkerAllocation`/`beginScope`/`endScope`/`requestCleanup`/`registerWorkloadProfile` NOT wired — ACCEPTED as documented deviation: §2.4's own note defers EXE-11 call-site wiring to integration review, and the engine genuinely has no per-scope allocation/cleanup counts at these points (beginScope/endScope belong to `LxMemoryManagementInt`/PERF-08; cleanup requests are perf-module-initiated; profile registration is not an emission-bridge concern). Flagged below for the integration review to confirm the remaining §2.4 events land in PERF-08/task-processor steps.
6. Zero progress-bar changes — ACCEPTED; §5 contract already satisfied by EXE-11/EXE-13 (verified in code above).

## Non-blocking observations

- `PerfMetricsRegistryModule.closeScope` (PERF-10-owned, already APPROVED) returns a LOUD `ProcessingResult.success(INFO, "The metric scope [...] was closed...")` — unlike the quiet `successWithoutOutput` discipline of its sibling record methods. LOG-06 now calls it once per task + once per workload, so each run emits N+1 global INFO lines. This is PERF-10's designed "summaries on scope close" behavior, not a LOG-06 defect, but the per-task granularity may deserve a quiet-path revisit in a PERF follow-up.
- Rare unpaired-scope gap: an exception escaping `runWorkload` between `emitWorkloadStarted` (line 291) and a terminal path would leave a facade scope open without finish. All intervening helpers are internally exception-isolated, so this requires an unexpected throw; best-effort observability, acceptable.
- `emitTaskFinished` claims the CAS before emission; a mid-emission failure (e.g., controller throw — itself caught) could leave a claimed-but-partial finish. Exception-isolated and consistent with the fire-and-forget contract.

## Recommendation

Approve. No re-review required. Carry the two non-blocking notes (loud `closeScope` summary; unwired §2.4 remainder) to the integration/perf follow-up steps.
