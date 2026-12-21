# PERF-08 review — perf persistence: file + session entries + per-workload summaries

- Step: PERF-08 (implementation, sections/09 §2.3)
- Review round: 1 (fresh independent review — prior reviewer crashed mid-review)
- Date: 2026-12-15
- Repo: /home/main/Projects/Repositories/own/sdks/core, branch `2.0.0-beta-01`, HEAD 295d4cd (no commits; all work uncommitted)

## Verdict: APPROVED

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/modules/perf/PerfMetricsPersistenceModule.java` (613 lines, read in full)
- `core/src/main/java/io/github/dp3510/core/modules/perf/PerfMetricsRegistryModule.java` — PERSISTENCE field/ctor (lines 83, 131), `fetchPersistence()` (146), start/stop wiring (174, 204), `closeScope` → `recordScopeClosed` (432), `sampleTick` tail → `flushIfDue` (611), `sampleTick`/`fetchAllSeriesSnapshots`/`fetchSeriesSnapshot` lock context (522–616, 472–518)
- `core/src/main/java/io/github/dp3510/core/modules/perf/MemoryManagerModule.java` — `fetchScopeAllocatedBytes` (199–224)
- `core/src/main/java/io/github/dp3510/core/modules/perf/WorkloadMetricSeries.java` — TASK_ID parsed from scopeKey tail (115–127); `WorkloadMetricSnapshot.getTaskId`
- `core/src/main/java/io/github/dp3510/core/tools/debugging/TaskLogSessionControllerModule.java` — `recordTaskPerformance` (322–368), `MAX_OPEN_TASK_WRITERS=256` (35, 506), `resolveTaskSlug` (693)
- `core/src/main/java/io/github/dp3510/core/execution/ExecutionTaskLogSupport.java` (read in full) + `ExecutionMetricsRegistryModule.taskScopeKey` (146–151: `workloadRunId + "/" + taskRunId`)
- `core/src/main/java/io/github/dp3510/core/tools/performance/PerformanceMonitorModule.java` — `[perf-stats]` session-entry precedent (263–289)
- `core/src/main/java/io/github/dp3510/core/builders/env/modules/PerformanceTuningModuleBuilder.java` (134–135) + `PerformanceTuningModule.java` (53–54, 97–98): `PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED` default **false**, `..._INTERVAL_MS` default **60000**, `<=0` rejected when enabled
- `core/src/test/java/io/github/dp3510/core/modules/perf/PerfMetricsPersistenceModuleTest.java` (330 lines, read in full — 4 tests)
- `plan/execution-management/sections/09-perf-monitoring-integration.md` §2.3 + PERF-08 block; `reviews/log-06-review.md` (run-scoped keys deviation #4 ACCEPTED)

### Commands run (reviewer-produced)

- `mvn -B -ntp -f core/pom.xml clean verify` → 953 tests run, **1 failure**: `LifecycleControllerModuleTest.testConcurrentTransitionsHaveExactlyOneWinner` (round 47, 2 winners) — the documented cross-step concurrency flake (same failure recorded by NMT-02/FND-11 reviewers).
- `mvn -B -ntp -f core/pom.xml test -Dtest='LifecycleControllerModuleTest,PerfMetricsPersistenceModuleTest,PerfMetricsRegistryModuleTest,MemoryManagerModuleTest'` → **31/31 green**, BUILD SUCCESS — flake confirmed non-deterministic; all PERF-08 tests pass.

## Acceptance criteria check

1. **Throttled lines in file sink + session capture at configured interval; disabled → zero writes** — MET. `flushIfDue` rides `sampleTick` (registry:611), throttle = `PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS` (default 60000, <=0 → default), gate = `PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED` default false. Disabled test asserts zero writes to core.log/terminal-session.log/console/tasks perf file. Throttle test proves skip-inside-interval + fire-after.
2. **Per-workload summary contains scope key, tasks, elements, duration avg, allocation MB** — MET. `buildWorkloadLine` emits `scope= workload= task= tasks= inFlight= elements= avgTaskMs= lastTaskMs= tasksPerMin= elementsPerSec= workers= peakWorkers= allocMB= closed= outcome.*`; test asserts `scope=wl-a/task-1 tasks=1 elements=2048 avgTaskMs= allocMB=` with real `allocMB` (not -1) via a real `MemoryManagerModule` scope bracket.
3. **Per-task perf.log via LOG-04 registry, no second writer** — MET with ruled deviation (below). `recordScopeClosed` → `TaskLogSessionControllerModule.recordTaskPerformance` — the same writer registry/flush/gating path LOG-06 uses; no new file handles.
4. **No ProcessingResult inside CAPTURE_LOCK/sink monitors (T-0002)** — MET, verified by reading: `FLUSH_LOCK` sections only move `LAST_FLUSH_EPOCH_MILLIS`; `flush()` gathers snapshots outside locks (`fetchAllSeriesSnapshots` copies under `SERIES_LOCK`, releases, then `captureSnapshot` per series); `emitPersistedLine`/`writeSessionFileEntry` run after release; `recordScopeClosed`→`fetchSeriesSnapshot`→`captureSnapshot` returns a model, ProcessingResult built outside locks; controller builds results after `TASK_LOG_LOCK` release.
5. **`mvn clean verify` green** — MET modulo known flake (953 run, sole failure = documented LifecycleControllerModuleTest flake, green standalone; implementer's clean 953/0 run also on record).

## Deviation adjudication

1. **Registry passed per-call, not a field** — ACCEPTED. `PerfMetricsPersistenceModule` ctor takes only `PerformanceTuningModule`; `this`-escape under `-Werror` is a real javac constraint and the per-call parameter is the minimal correct fix. Compile is green.
2. **Dedicated `perf-metrics.log` NOT implemented** — ACCEPTED. §2.3 marks the dedicated file an explicit `[open question]`; rationale is sound (single `LogOutput` FILE_SINK slot already owned by `FileLogSinkModule`; INFO-line path lands in info.log/core.log per level modes; session mirror covers the session tree). No `tools/debugging` sink composite added — consistent with touches.
3. **Per-task slug = scope's task segment → `<taskRunId>.perf.log` sibling of engine's `<taskId>.perf.log`** — **RULED ACCEPTABLE (documented inherited deviation, non-blocking)**. Reasoning:
   - The literal acceptance "`tasks/<taskId>/`" is approximated: the landed LOG-04 layout is flat `tasks/<slug>.perf.log` (already accepted), and under LOG-06's APPROVED run-scoped key deviation (`workloadRunId/taskRunId`, log-06-review deviation #4) the task segment IS `taskRunId` — the task-instance id of the run-scoped keyspace.
   - No in-scope alternative exists: `WorkloadMetricSeries.TASK_ID` is itself parsed from the same scopeKey tail; the engine never calls `registerWorkloadProfile`; no taskRunId→taskId index exists in `TaskLogSessionControllerModule` or anywhere PERF-08 may read (execution/** is outside touches; "additive API only, no ownership transfer"). Producing `<taskId>` would require upstream contract changes to LOG-06 keys or a new controller mapping — correctly deferred to integration review per §2.4's own note.
   - The criterion's operative intent — per-task perf consumption in its own file **via the LOG-04 registry with no second writer** — is fully met; the record carries the full `scope=` key for attribution.
   - See non-blocking observations for the two consequences to track at integration review.
4. **`allocMB=-1` when memory engine absent/foreign/unknown** — ACCEPTED. `fetchScopeAllocatedBytes` returns -1 for non-`MemoryManagerModule` engines, error results, and exceptions; `MemoryManagerModule.fetchScopeAllocatedBytes` is a quiet module-class read (frozen `LxMemoryManagementInt` untouched); unknown scope → error → -1. Test covers real-value (2.0 MB) and missing-scope paths.
5. **Scope-close perf records gated by `FILE_LOG_ENABLED`** — ACCEPTED. `isFlushable` applies the same triple gate (component ACTIVE + registry ACTIVE + env flag) to both flush and scope-close; the acceptance's "disabled config → zero writes" is honored, and `recordTaskPerformance` additionally inherits `FILE_LOGGING_TASK_LOGS_ENABLED` inside the controller. Conservative double-gating is correct for a default-off feature.

## Findings

No blocking findings.

## Non-blocking observations

1. **Writer-cap pressure from per-run-instance slugs**: engine perf/log slugs prefer stable `taskId` (reused across runs → few writers), while PERF-08 scope-summaries key on `taskRunId` (unique per run → one writer per task run). `TaskLogSessionControllerModule.MAX_OPEN_TASK_WRITERS=256` caps the registry; beyond it `recordTaskPerformance` silently returns "writer limit reached". Long sessions with >256 task runs will drop scope-summary records (best-effort, never throws — acceptable degradation, but worth an integration-review note; a taskRunId→taskId mapping or coarser slug would relieve it).
2. **Consumer correlation**: scope-summary records live in `<taskRunId>.perf.log` while engine `task-started`/`task-finished` records live in `<taskId>.perf.log`; correlating a logical task's full perf picture requires joining on the `scope=`/`taskRunId=`/`taskId=` fields. Acceptable per run-scoped keyspace; document for PERF-11/docs consumers.
3. **Double prefix in session mirror**: session entry renders `[perf-workload] <ts> [perf-workload] scope=…` (prefix + line's own prefix). Cosmetic only; matches the `[perf-stats]` helper shape.
4. **Slug parsing asymmetry (edge)**: `WorkloadMetricSeries` parses taskId with `indexOf('/')` (first separator) while `recordScopeClosed` uses `lastIndexOf('/')`; identical for contract-conformant single-slash keys, diverges only on multi-slash scopeKeys outside the `workloadId[/taskId]` contract. No action needed.
5. **`flushNow` is a loud `ProcessingResult.success(INFO)`** — each explicit call emits a log line; consistent with style (result value unused = the log), fine for a manual/test API.

## Verification evidence log

- Reviewer-run `clean verify`: 953 tests, 1 failure = known `LifecycleControllerModuleTest` flake; targeted rerun 31/31 green incl. all 4 `PerfMetricsPersistenceModuleTest` tests.
- Implementer evidence reused: targeted 23/23 green; clean verify 953/0.

## Recommendation

Approved. No further review pass required for PERF-08. Carry observations 1–2 forward as integration-review notes (they belong to the LOG-06/PERF-08 seam, not this step's scope).
