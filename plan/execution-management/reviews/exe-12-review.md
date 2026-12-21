# EXE-12 review — ExecutionMetricsRegistryModule (round 1)

- Step: EXE-12 — `LxExecutionMetricsInt` impl — per-workload/task counters, timers, throughput, throttled file line
- Stage: implementation → review
- Review round: 1
- Date: 2026-12-15
- Reviewer: reviewer-subagent
- Verdict: **APPROVED**

## Evidence inspected

Files read in full:

- `core/src/main/java/io/github/dp3510/core/execution/ExecutionMetricsRegistryModule.java` (681 lines)
- `core/src/main/java/io/github/dp3510/core/execution/models/ExecutionMetricSeries.java`
- `core/src/main/java/io/github/dp3510/core/execution/models/ExecutionTimerStats.java`
- `core/src/main/java/io/github/dp3510/core/execution/models/ExecutionTimerSnapshot.java`
- `core/src/main/java/io/github/dp3510/core/execution/models/ExecutionMetricsSnapshot.java`
- `core/src/test/java/io/github/dp3510/core/execution/ExecutionMetricsRegistryModuleTest.java` (298 lines, all 7 tests)
- `core/src/main/java/io/github/dp3510/core/interfaces/LxExecutionMetricsInt.java` (contract)
- `core/src/main/java/io/github/dp3510/core/tools/performance/PerformanceMonitorModule.java` `writeStatsFileEntry`/`writeSessionFileEntry`/`fetchSessionEntryTimestamp` (:193-257) — the mirrored pattern
- Supporting models: `execution/models/{WorkloadRunResult,TaskRun,WorkloadRun}.java` getters used by the record paths

Plan/research read:

- `plan/execution-management/sections/05-execution-engine.md` §5.7 (:155-203, metrics wiring bullet :186-187), EXE-12 block (:310-323)
- `plan/execution-management/research/observability-progress.md` §6 (:151-160)
- `plan/execution-management/sections/06-execution-config-modules.md` :35-36, :72-73, :84, :89, :157, :174 (`EXECUTION_MODULE_METRICS_ENABLED`/`_LOG_INTERVAL_MS` defaults true/60000, 0=off; `initMetrics()` lazy registration is EXE-17 scope)
- `plan/execution-management/STATUS.md` EXE-12 row (:161), implementer notes (:209), evidence log (:287), and the EXE-03 review's routing of a prior `metricsFileLineRespectsIntervalThrottle` failure to this step

Commands run (reviewer-produced evidence):

1. `git status --short` / `git log --oneline -3` — no commits by this step (HEAD `295d4cd` pre-existing); all EXE-12 files are untracked `??` under `execution/` + `execution/models/` + test tree. Large staged/modified set is sibling REN-*/FND-*/EXE-* in-flight work — disjoint from EXE-12 files.
2. `mvn -B -ntp -f core/pom.xml test -Dtest=ExecutionMetricsRegistryModuleTest` → **Tests run: 7, Failures: 0, Errors: 0** — BUILD SUCCESS.
3. `mvn -B -ntp -f core/pom.xml test` (full suite, no clean) → **Tests run: 676, Failures: 0, Errors: 0, Skipped: 0** — BUILD SUCCESS, ~22s.
4. `mvn -B -ntp -f core/pom.xml test -Dtest='ExecutionMetricsRegistryModuleTest#metricsFileLineRespectsIntervalThrottle'` ×3 → **3/3 green**. This resolves the deterministic failure the EXE-03 reviewer routed here (`expected <0> but was <timestamp>`); the test was evidently reworked (now asserts `firstWriteAt` invariance instead of `0`) and passes consistently.

## Acceptance criteria check

| Criterion (EXE-12 block, sections/05 :318-321) | Result |
|---|---|
| Metric writes never construct non-`WithoutOutput` `ProcessingResult`s per record | PASS — every per-record path (`recordScopedCounter/Duration/Gauge`, `recordTaskCompletion`, `recordWorkloadCompletion`, scoped handle delegates) returns `successWithoutOutput`/`errorWithoutOutput` on success and validation failure. The only loud `ProcessingResult`s are (a) the throttled file line — once per interval, explicitly allowed by the goal — and (b) `catch (Exception)` arms using `error(EXCEPTION, …, e)`, which is the house rule for exceptional paths. `maybeWriteMetricsFileLine` performs its throttle check-and-set under `throttleLock` and constructs the `ProcessingResult` only after release — satisfies §5.9 rule 2. |
| Throttled file line respects interval + `EXECUTION_MODULE_METRICS_ENABLED` | PASS — `metricsEnabled=false` → all writes accepted silently (`successWithoutOutput`, nothing stored, `lastMetricsFileWriteAtMs` stays 0 — proven by `disabledRegistrySkipsRecordingAndFileLine`); `intervalMs<=0` disables the line (matches §06 "0=off"); first record always emits (`lastWriteAtMs=0` → due, same first-tick semantics as `PerformanceMonitor`); check-and-set inside short lock; `[execution-metrics]` session mirror via `recordTerminalSessionEntry` with TOGGLE_TIME_HOURS-adjusted timestamp, null-safe on missing `FileLoggingControllerModule`/`DebuggingModule`. |
| `mvn -B -ntp -f core/pom.xml test` green | PASS — reviewer ran it: 676/676 green. |

## Point-by-point verification

1. **Git/scope** — PASS. No commits. New files only: `ExecutionMetricsRegistryModule.java`, four `execution/models/` metric types, `ExecutionMetricsRegistryModuleTest.java`. No sibling-file edits attributable to this step.
2. **`LxExecutionMetricsInt` completeness + shared scope keys** — PASS. All three contract methods implemented (`incrementCounter`/`recordDurationNanos`/`setGauge` → `recordScoped*` → `GLOBAL_SCOPE_KEY`). `workloadScopeKey(id)=id`, `taskScopeKey(w,t)=w+"/"+t` are the exact keys used by both the engine record paths and the `createWorkloadMetricsHandle`/`createTaskMetricsHandle`/`createMetricsHandle` factories — consumer handles and engine records provably land in the same `seriesByScope` series (test `recordTaskCompletionAggregatesTaskAndWorkloadScopes` reads back engine-written series; `scopedHandleRecordsCounterTimerAndGauge` reads back handle-written series). Static helpers + class comment document that EXE-11 must use them.
3. **Metrics correctness** — PASS. Counters `AtomicLong` get-or-create via `putIfAbsent`; timers `ExecutionTimerStats` lock-serialized (count/total/min/max/last/avg); gauges `AtomicLong`. `ExecutionMetricsSnapshot` is immutable (defensive `TreeMap` copies wrapped `unmodifiableMap`); throughput `items*1e9/totalDurationNanos`, `0.0` when no durations — sane. Disabled mode stores nothing and emits nothing.
4. **Bounded registry / FIFO eviction** — PASS with observation. `MAX_TRACKED_SCOPES=4096`; `scopeOrder` queues each key exactly once at creation (only the `putIfAbsent` winner enqueues); `evictOverflowScopes` polls head and removes from map until ≤ bound. Race-safe under concurrency (CHM + CLQ; loser of `putIfAbsent` returns winner's series without double-enqueue). Live-scope eviction is possible in principle (see Non-blocking #1) — plan is silent on retention, so this is a documented judgment call, not a violation.
5. **`recordWorkloadCompletion` double-counting** — PASS. Task-scope series gets `recordRun` per task (items+duration → per-task throughput); workload-scope series gets task counters + `task.duration.nanos` samples per task but items/run accumulators land exactly once via `recordWorkloadCompletion` — verified by test asserting `itemsProcessedTotal==0` on the workload scope before workload completion and `==15` after. `tasks.*`/`workloads.*` outcome counters are distinct namespaces; no metric is incremented twice for the same event.
6. **Config injection posture** — PASS. No-arg ctor → `(true, 60000)` matching §06 defaults; `(enabled, intervalMs)` ctor clamps negative interval to 0; `updateMetricsConfiguration` rejects `<0` and pushes volatile fields — the single integration point for EXE-17 `initMetrics()` (documented in class comment). Module never reads `ExecutionModule`/`ModuleManager` for config, so its absence is a non-issue; §06 :89 confirms registration under `LxExecutionMetricsInt.class` is EXE-17 scope — correctly not done here.
7. **Tests** — PASS. 7 meaningful tests: counter delta incl. negative + timer stats + gauge + sorted snapshot maps; global scope; task+workload scope aggregation incl. the no-double-count sequencing; disabled gate (no series created, no file-line timestamp); throttle gating (first-emit / interval-not-elapsed / interval-0 / re-emit after window); invalid args incl. `updateMetricsConfiguration(-1)`; `fetchAll` sorted scope order. All green, incl. the previously-failing throttle test (3/3 standalone reruns).
8. **Style** — PASS. `ProcessingResult` discipline per house rules; `AtomicLong`/CHM/CLQ for concurrency; volatile config fields; no Javadoc/`var`/streams/lambdas/enhanced-for (indexed loops, `putIfAbsent` instead of `computeIfAbsent`); 4-space, `catch`/`else` on new line; member hierarchy VARIABLES→CONSTRUCTORS→GETTERS&SETTERS→VALIDATORS→rest respected; validators log their own failure before returning false.

## Findings

### Blocking

None.

### Non-blocking observations

1. **FIFO eviction can drop live scopes.** `evictOverflowScopes` evicts strictly oldest-first with no liveness tracking and no explicit scope-removal API — with >4096 concurrently tracked scopes an in-flight workload's earlier metrics are discarded and its series restarts on next write. The plan is silent on retention and 4096 concurrent scopes is far beyond realistic workloads, so this is acceptable — but EXE-11/EXE-18 owners should know there is currently no "close scope on run end" hook; if stats accuracy for ultra-long runs matters, a `removeScope(scopeKey)`/retention policy is a future addition, not an EXE-12 defect.
2. **Throttle slot consumed on empty build.** `maybeWriteMetricsFileLine` sets `lastMetricsFileWriteAtMs` before `buildMetricsFileLine()`; if the build throws/returns empty the interval is still consumed. Harmless (build failure already logs EXCEPTION) and matches the perf-monitor ordering.
3. **No validation of negative `durationNanos`/`itemsProcessed`** in `recordTaskCompletion`/`recordWorkloadCompletion` — engine-owned inputs; a negative duration would skew timer min/max. Cosmetic; engine produces these.
4. **`tasks.*` on the workload scope undercounts tasks that never reach a terminal transition** (e.g. cancelled pre-dispatch) — implementer already flagged this; reconciles with the EXE-05/EXE-11 aggregation ownership (`WorkloadRunResult` lacks a terminated-tasks count). No action for EXE-12.
5. `ExecutionTimerStats` initializes `min/max` to 0 and relies on the `sampleCount==0` first-sample guard; `ExecutionTimerSnapshot` gates min/max on `sampleCount>0`. Correct for non-negative durations; negative samples would corrupt min/max (see obs 3).

## Verification evidence produced by this reviewer

- `mvn -B -ntp -f core/pom.xml test -Dtest=ExecutionMetricsRegistryModuleTest` → 7/7 green.
- `mvn -B -ntp -f core/pom.xml test` (full suite) → 676 tests, 0 failures.
- `mvn -B -ntp -f core/pom.xml test -Dtest='ExecutionMetricsRegistryModuleTest#metricsFileLineRespectsIntervalThrottle'` ×3 → 3/3 green (prior deterministic failure resolved).

## Re-review requirement

None — approved as-is. Non-blocking observations may be revisited by EXE-11 (scope-key usage + possible scope-removal need) or deferred.
