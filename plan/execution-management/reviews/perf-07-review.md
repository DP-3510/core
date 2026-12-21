# PERF-07 review — PerfMetricsRegistryModule headless collector + WorkloadMetricSeries

- Step: PERF-07 (implementation, sections/09 §1–2)
- Review round: 1
- Date: 2026-12-15
- Reviewer: reviewer-subagent
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/modules/perf/PerfMetricsRegistryModule.java` (825 lines, full read)
- `core/src/main/java/io/github/dp3510/core/modules/perf/WorkloadMetricSeries.java` (483 lines, full read)
- `core/src/main/java/io/github/dp3510/core/modules/perf/models/PerfSample.java`, `models/WorkloadMetricSnapshot.java` (full read)
- `core/src/main/java/io/github/dp3510/core/interfaces/LxPerfMetricsInt.java` (frozen contract — matches perf-02-review.md §33 description verbatim: register/unregisterWorkloadProfile, recordTaskLifecycle, recordElements, recordWorkerAllocation, closeScope, isActive)
- `core/src/main/java/io/github/dp3510/core/builders/ModuleBuilderControllerModule.java:133-193` (assemblePerfModuleWithResult)
- `core/src/main/java/io/github/dp3510/core/modules/perf/PerfCoordinatorModule.java` (engine slots + config gates)
- `core/src/main/java/io/github/dp3510/core/modules/PerformanceTuningModule.java` (PERF_MONITOR_INTERVAL_MS=1000, PERF_METRICS_HISTORY_WINDOW=300, PERF_WORKLOAD_METRICS_ENABLED=true defaults)
- `core/src/main/java/io/github/dp3510/core/builders/env/modules/PerformanceTuningModuleBuilder.java:131-133` (env parsing present)
- Tests: `PerfMetricsRegistryModuleTest.java` (7 @Test), `WorkloadMetricSeriesTest.java` (11 @Test) — full read
- `plan/execution-management/sections/09-perf-monitoring-integration.md` §1–2 + PERF-07 block; STATUS.md PERF-07 row + implementer notes
- `git status`/`git log`: no commits; all PERF-07 files untracked-new as expected in the uncommitted initiative tree; scope = modules/perf/** + builder upsert + 2 test classes + STATUS.md (matches claim; builder touch is the established PERF-04a/05/06 precedent)

## Verification produced by this reviewer

1. `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS, Tests run: 846, Failures: 0, Errors: 0, Skipped: 0** (~29s) — reproduces the implementer's claim exactly. (Two earlier attempts hit sibling EXE-11 turbulence — `execution/ExecutionManagerModule` mid-edit could-not-find-symbol compile errors; resolved on retry, consistent with prior reviews' turbulence notes.)
2. Independent targeted run: compiled the 6 PERF-07 sources+tests with `javac` against `target/classes` + JUnit 6.1.3 jars into `/tmp/perf07-classes`, ran both test classes via a minimal `junit-platform-launcher` runner → **18/18 tests successful, 0 failed**. Confirms the step's code compiles and tests pass independent of sibling state; also proves the assembly test exercises the real `ModuleBuilderControllerModule` upsert (coordinator started metrics/memory/gc engines and stopped cleanly).
3. Headless grep: zero `Terminal`/`Console`/`System.out` references in all four PERF-07 files; test instantiates and drives the module with no Terminal.

## Acceptance criteria check

- **Runs headless (no console; test without Terminal)** — PASS. Collector never touches console APIs (§4 decision honored); display/persistence deferred to PERF-09/08 as specced.
- **History bounded; rates over window; recording API never logs per-call** — PASS. `sampleTick` evicts via `while (HISTORY.size() >= window) pollFirst()` under HISTORY_LOCK (module:497-502); test asserts size==3 after 6+ ticks with window=3. `rollWindow` derives tasks/min + elements/sec from cumulative deltas; non-positive window keeps previous rates AND baseline (correct — advancing baseline would swallow deltas; regression-tested). All record* paths return `successWithoutOutput`; only `closeScope`/registration emit INFO results at scope boundaries.
- **`mvn clean verify` green** — PASS, reproduced (846/0).

## Detailed checks

- **T-0002 lock discipline** — PASS. Verified every lock site: SERIES_LOCK/HISTORY_LOCK/LIFECYCLE_LOCK guard only raw collections/counters; all `ProcessingResult` constructions occur after monitor release (`WorkloadMetricSeries` uses the `windowRolled` flag pattern in `rollWindow`; `captureSnapshot` copies maps under lock then constructs the snapshot outside; `fetchAllSeriesSnapshots`/`applyGcCorrelation`/`rollSeriesWindows` snapshot the series list under SERIES_LOCK then operate per-series outside it — no nested module→series lock inversion).
- **Daemon/threading** — `perf-metrics-registry` single-thread scheduler, `daemon=true`, interval floored at 100 ms, initial delay 0; lifecycle via LxStartableInt/LxStoppableInt; stop ordering already covered by PERF-03 ShutdownController wiring (perf stop before file logging).
- **Sibling reads** — live `ModuleManager.getModule` typed lookups each tick for LxMemoryManagementInt (sample + pressure state), LxGcMonitoringInt (pause stats + recent-event ring), LxAdaptivePolicyInt (global directive count, -1 unavailable); own MXBean reads for GC counters+deltas, threads, uptime, OS/CPU loads (HotSpot `com.sun.management` guarded by instanceof, -1 degrade). Every engine absence degrades independently — sample still lands.
- **PerfSample/WorkloadMetricSnapshot** — immutable final-field models; snapshot maps wrapped `unmodifiableMap` defensive copies; -1/unavailable conventions consistent.
- **WorkloadMetricSeries** — scopeKey=workloadId[/taskId] parsed at first `/`; phase+outcome-keyed counters; in-flight floored at 0; FIFO open-start deque pairs terminal outcomes to oldest open start (documented approximation for concurrent same-scope tasks — acceptable, noted in code); EWMA α=0.25 with first-sample seed; worker utilization = active/allocated (-1 when unallocated); closed flag informational; GC correlation accumulates pause hints.
- **Builder/coordinator** — `assemblePerfModuleWithResult` upserts LxPerfMetricsInt before memory/gc/adaptive engines (constraints module first is pre-existing PERF-03 order; §5 engine order metrics→memory→gc→adaptive preserved for the coordinator slots). `isEngineEnabled(ENGINE_PERF_METRICS)` → `PERF_WORKLOAD_METRICS_ENABLED`, default `true` in PerformanceTuningModule — gate default ON correct; env parsing present in builder.
- **Frozen contract** — `LxPerfMetricsInt` content identical to the PERF-02-approved signature set (verified against reviews/perf-02-review.md); no signature changes; EXE-12/LOG-06 consumers unaffected. Query API correctly lives as module-class publics (fetchLatestSample/fetchSampleHistory/fetchSeriesSnapshot/fetchAllSeriesSnapshots) since the contract is frozen — the only option pre-PERF-10.

## Deviations — all assessed acceptable

- `record*` auto-creates bare series on unknown scopeKey (recording must not fail pre-registration); `closeScope` on unknown errors per contract comment — consistent split, tested.
- `unregisterWorkloadProfile(workloadId)` removes ALL series whose parsed workloadId matches (incl. task scopes and auto-created ones) — reasonable reading of "removes the profile/series registration for a workload id"; tested.
- null/blank phase/outcome → `"unspecified"` normalization; empty outcome = non-terminal — documented, tested.
- Builder file touch outside literal `modules/perf/**` — identical to PERF-04a/05/06 precedent, required for registration.

## Non-blocking observations

1. §2.2's full counter/timer surface (bytes processed, cleanup actions, temp resources swept, per-cycle duration, queue/wait time, current batch size, MB/s rate) has no recording methods on the frozen `LxPerfMetricsInt` — correctly deferred to the PERF-10 facade extension; flag carried forward.
2. EWMA math is only weakly asserted (`>= 0.0`) in tests; formula verified correct by inspection (seed-then-`0.75·ewma+0.25·sample`). A precise-value assertion could be added in a later pass — not required.
3. `stop()` uses `shutdown()` (not `shutdownNow`); an in-flight tick may complete after stop — benign for a metrics sampler.
4. Closed series remain recordable (`CLOSED` is informational, not enforced) — spec silent; PERF-08 summaries-on-close may want to note this.
5. Enhanced-for over `entrySet` in `WorkloadMetricSeries.totalOutcomeCount` and `unregisterWorkloadProfile` — style prefers indexed loops but entrySet cannot be indexed; same precedent already accepted non-blocking in PERF-04b.
6. `fetchSeriesSnapshot` mixes `error` (logging) for null scopeKey vs `errorWithoutOutput` for unknown series — cosmetic inconsistency only.

## Recommendation

Approve. No further review pass required for PERF-07. Carry observations 1–2 forward as PERF-10/PERF-08 input notes.
