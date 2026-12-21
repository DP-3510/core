# PERF-11 review — perf-module feature docs

- Step: PERF-11 (docs), stage: implementation review, round 1
- Date: 2026-12-15
- Reviewer: reviewer-subagent (independent)
- Verdict: **APPROVED**

## Evidence inspected

- Diff/scope: `git status` — PERF-11 artifacts are the untracked
  `docs/2.0.0/performance/` tree (10 md files: README + 7 feature pages +
  2 examples). No code files touched by this step; zero commits. The wide
  working tree contains many sibling-step changes (REN/FND/EXE/LOG/PERF/DOC)
  — none attributable to PERF-11 beyond `docs/2.0.0/performance/**` and the
  STATUS.md row.
- Files read in full: `docs/2.0.0/performance/{README,perf-module,configuration,memory-management,gc-control,adaptive-policy,metrics-and-persistence,workload-profiles}.md`,
  `examples/{environment,workload-profile}.md`.
- Plan inputs: `sections/07-perf-module.md` (env-var tables §3.1–3.6,
  contract surface §2, resolution order §4 line 121),
  `STATUS.md` PERF-11 row + implementer notes, DOC-05 boundary note
  ("PERF-11 = feature-page content, DOC-05 = index/scaffold/placement").
- Independent link check (own script, re-run): all relative links/anchors
  across the 10 files → **0 broken targets**; every
  `../arguments/perf-module/PERF_*.md` target exists (35 files).

## Accuracy spot-checks vs source (all reproduced by reviewer)

- **Composed clamp**: docs state `effective = min(executionCeiling,
  perfCeiling, workloadRequest)`, non-positive → `MAX_VALUE`, enforcement at
  `ExecutionProfileResolverModule` (EXE-05). Matches
  `WorkloadPerformanceProfile.applyComposedClamp` (models/
  WorkloadPerformanceProfile.java:96+) and plan §07 line 121 verbatim.
- **Coordinator**: start order metrics→memory→GC→adaptive confirmed
  (`PerfCoordinatorModule.java:35-39` ENGINE_* indices 0–3); gates
  confirmed at `isEngineEnabled` (lines ~195-201): metrics=
  `PERF_WORKLOAD_METRICS_ENABLED`, memory always `true`, gc=
  `PERF_GC_MONITOR_ENABLED`, adaptive=`PERF_ADAPTIVE_ENABLED`.
  Daemon thread names `perf-metrics-registry`/`perf-memory-manager`/
  `perf-gc-controller`/`perf-adaptive-engine` all confirmed
  (`setDaemon(true)` at registry:920, memory:560, gc:405, adaptive:461).
- **35 PERF_* vars**: counted 35 unique `PERF_` tokens in
  `PerformanceTuningModuleBuilder.java`; `PerformanceTuningModule.java`
  fields+defaults match every doc table entry (75/90 heap, 80 cleanup, 85
  auto-GC, 60000 cooldown, 3/window, 0/60/85/25/30000/3 adaptive, 1000/300/
  60000 metrics). configuration.md groups them 4+6+6+7+7+5=35. Builder
  validation summary matches the 7 `ProcessingResult.error` guards at
  builder lines 46-82 exactly.
- **GC 5-gate order**: `GcControllerModule.evaluateGcRequest` lines
  193-249 — order is EXPLICIT_GC_ENABLED → AUTO_REQUEST_ENABLED
  (automatic only) → DisableExplicitGC → cooldown → per-window limit →
  automatic triggers. Doc lists exactly this. `MIN_REQUEST_WINDOW_MS =
  60_000` (line 47), window = `PERF_MONITOR_INTERVAL_MS × 60` floored
  (lines 303-315), `ALLOCATION_SPIKE_FACTOR = 2.0` (line 48, used at 287).
  `$ gc` unconditional override confirmed (`CommandSetterModule.java:85`,
  `GcCommand.java` calls `System.gc()` directly); `$ prf-stats` at :119.
- **Pressure machine hysteresis**: `MemoryPressureMachine.java:33-34` —
  `PRESSURE_HYSTERESIS_PERCENT = 5.0`, `BYTE_INPUT_HYSTERESIS_RATIO =
  0.05`; doc's "5 pp / 5%" exact. WARNING inputs, CRITICAL = heap% only,
  step-down-one-level semantics all match comments+code.
- **Adaptive honesty**: `AdaptiveDirectiveTarget` enum declares 5 targets
  (BATCH_SIZE, CONCURRENCY, WORKER_PRIORITY, MEMORY_THRESHOLD,
  SCHEDULING_DELAY); engine emits only CONCURRENCY (line 250) and
  BATCH_SIZE (line 270, `BATCH_SIZE_BASELINE = 1024` line 50);
  `MAX_DIRECTION_REVERSALS = 3`, `OSCILLATION_WINDOW_NANOS =
  300_000_000_000` (5 min) lines 55-56; priorities 10/20 lines 58-59;
  `applyComposedClamp` pre-clamp at line 346. Doc's "shipped targets =
  two, enum declares five, scopeId always null" all accurate.
- **Persistence honesty**: `PerfMetricsPersistenceModule.java:54` —
  dedicated `perf-metrics.log` resolved NOT-implemented (comment);
  gates `PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED`/`_INTERVAL_MS` at
  lines 507/517; `[perf-metrics]`/`[perf-workload]` prefixes lines 67-68;
  `event=scope-summary` via `recordTaskPerformance` line 217 (no second
  writer); `allocMB` renders `UNAVAILABLE`="-1" when scope/engine absent
  (lines 437-467). Line-format field lists in doc match
  `buildSampleLine`/`buildWorkloadLine` (doc shows representative subset
  with `…`, accurate).
- **Facade keys**: `PerfMetricsFacade` constants confirmed —
  `METRIC_BYTES_PROCESSED="bytes.processed"` (line 42, re-exported from
  `WorkloadMetricSeries:52`), `cleanup.actions`, `temp.resources.swept`,
  `temp.bytes.released`, `gc.events`, `pressure.events.` prefix,
  `cycle.duration.nanos`, `queue.wait.nanos`, `batch.size` (lines 43-50).
- **WorkloadPerformanceProfile**: 9 fields + constructor order match doc
  table and example snippet exactly; `defaults()` factory confirmed;
  scope-key `indexOf('/')` first-slash split at
  `WorkloadMetricSeries.java:118`.
- **PerfStatsCommand**: "Perf module" + "Workload metrics" sections,
  MISSING/INACTIVE/UNAVAILABLE degradation, `MAX_WORKLOAD_TABLE_ROWS=25`,
  `MAX_DIRECTIVE_ROWS=10` — all match doc claims.
- **Footer**: `PerformanceLineBuilderModule.java:107-108` `[alloc …]` +
  `[direct …]` segments confirmed.
- **Assembly**: `CoreStarterModule.java:184` calls
  `assemblePerfModuleWithResult()` after config builds, before
  `CoreLifecycleState.STARTED` — matches perf-module.md lifecycle claim.

## Boundary check (DOC-05)

- `docs/2.0.0/performance/README.md` retains the explicit
  "Index/scaffold placeholder — owned by DOC-05" header; it links feature
  pages but does not rewrite the index. No index/scaffold/arguments-index
  content created: `arguments/perf-module/` has no dir README (index stays
  in `arguments/README.md`), no `usage/performance-tuning.md` created —
  correctly deferred to DOC-05 per the resolved boundary. Boundary
  respected.

## Findings

Blocking: none.

Non-blocking observations:

1. Implementer notes say "8 feature pages"; actual count is 7 feature
   pages + README + 2 examples = 10 md files. Cosmetic miscount in STATUS
   notes only — the docs themselves are consistent (README links all 7
   feature pages + examples/). No doc change needed.
2. `memory-management.md` states "entering CRITICAL fires one
   `requestCleanup(CleanupPoint.PRESSURE, null)` per escalation" — verified
   against `MemoryManagerModule.java:417-421` comment/logic; accurate.
3. Docs correctly hedge the one genuinely unverifiable-by-static-read
   claim class (e.g., "sustained" tracking is caller's responsibility) —
   matches `GcControllerModule` comment at line ~283.

## Verification evidence produced by this reviewer

- `git status --short` (scope isolation), `ls`/`wc` of performance tree.
- Scripted relative-link check over all 10 files → 0 broken.
- `grep -o 'PERF_[A-Z_]*' | sort -u | wc -l` on
  `PerformanceTuningModuleBuilder.java` → 35.
- Direct source reads: PerfCoordinatorModule (start/stop/gates),
  GcControllerModule (evaluateGcRequest + window), MemoryPressureMachine
  (hysteresis constants), AdaptivePolicyEngine (targets/freeze/priority/
  baseline), PerfMetricsPersistenceModule (line builders/gates/allocMB),
  PerfMetricsFacade + WorkloadMetricSeries (canonical keys, scope split),
  WorkloadPerformanceProfile (fields/clamp), PerfStatsCommand (sections/
  caps), CommandSetterModule (command registration),
  PerformanceTuningModule (all defaults), PerformanceTuningModuleBuilder
  (validation), CoreStarterModule (assembly order),
  PerformanceLineBuilderModule ([alloc]/[direct]).

## Recommendation

Approve. DOC-05 may now consume the feature pages; its remaining scope is
the real index/scaffold, `arguments/perf-module/` enumeration refresh, and
the `usage/performance-tuning.md` pointer page flagged by the implementer.
