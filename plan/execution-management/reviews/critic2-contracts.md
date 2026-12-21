# Critic verdict (round 2) — CONTRACT IMPLEMENTABILITY

- Lens: CONTRACT IMPLEMENTABILITY (re-verify execution/perf/logging contracts after round-1 revisions; role-interface genericity, config resolution, cancellation propagation, per-task logging feasibility, worker-pool/strategy style compliance, MXBean approach)
- Plan reviewed: `plan/execution-management/` revised text — `PLAN.md`, `STATUS.md`, `sections/04,05,06,07,08,09,10,11` (STATUS: IN_REVIEW, critic round 2)
- Prior verdict: `reviews/critic-contracts.md` (4 blockers B1–B4)
- Code spot-checked: none new required — round-1 code verification (ModuleManager registry, LogOutput sinks, progress overloads, IS_APP_ACTIVE, ShutdownController) remains valid; this round verified plan-internal contract consistency.

## Verdict: CHANGES

Round-1 blockers B1–B3 are genuinely resolved in the text and the new contracts are mostly coherent — but the cross-plane ceiling fix (B4) introduced a contract-identity mismatch that is itself a blocking implementability defect, plus two contract-level inconsistencies that must be corrected before EXE steps can run without design invention.

## Round-1 blocker re-verification

- **B1 (completion notification) — RESOLVED.** `LxExecutionListenerInt` (`onTaskRunFinished(TaskRunResult)`, `onWorkloadFinished(WorkloadRunResult)`, exactly-once, outside-locks, listener-exception isolation) is defined at sections/04 §4.6 (lines 266–280); `TaskRunResult`/`WorkloadRunResult` are specified as non-`Int` immutable snapshots in `execution/models/`; `ExecutionManagerModule` aggregation via run latch is specified at sections/05 §5.7 step 5 (line 176); consumer hook `addRunListener` added to `LxExecutionManagerInt` (§05 line 165). Async-dispatch rationale (self-deadlock on nested parallelism) is sound.
- **B2 (dual-scope context) — RESOLVED.** `LxWorkloadContextInt` parent + `LxExecutionContextInt extends` it, task-scoped (§04 §4.3a, lines 87–118); strategy/scheduler signatures take `LxWorkloadContextInt` (§4.6 lines 246, 262); `getTaskProgress()`/`getWorkloadProgress()` null contract documented (line 117).
- **B3 (missing `checkpoint`) — RESOLVED.** `boolean checkpoint(String location)` added to `LxCancellationTokenInt` (sections/05 §5.4 line 92) with a defensible plain-boolean justification (pure hot-path check, small-pure-helper exception to the ProcessingResult rule); mandatory checkpoint locations enumerated (line 103); relationship to `registerCheckpoint`/`awaitCheckpoint` clarified (poll vs blocking-wait).
- **B4 (cross-plane ceiling composition) — PARTIALLY RESOLVED, see Finding 1.** The min() formula is now stated in §04 §4.4 step 7, §05 §5.3, §06 §6.2, §07 §4, §08 §3.4 — but the perf-side contract it names does not exist in the perf sections.

## Findings (severity-ordered)

### F1 — BLOCKER: `LxPerformanceConstraintsInt` is referenced as the perf-owned ceiling contract but is never defined in sections 07–09; resolver has no input channel for it

- **Locations**: sections/04 §4.4 step 7 (lines 169, 180, 184–186) and `LxConfigurationResolverInt` signature (lines 158–161); sections/05 §5.3 line 70; sections/06 §6.2 line 46 and OQ-6.4 line 133; contrast sections/07 §4 lines 122–128 and PERF-02 outputs line 176.
- **Evidence**: §04 line 184 states `LxPerformanceConstraintsInt` "is a **perf-module-owned contract** (defined by the perf planner in sections 07–09)" with members `getMaxWorkerThreads()`, `getMaxRealCores()`, `getCpuShareCeiling()`. Grep across sections 07/08/09: the name `LxPerformanceConstraintsInt` appears **zero times**. The perf side instead specifies `PerfCeilings` value object + `LxPerfModuleInt.fetchCeilings()` (§07 line 128, line 176) and `LxPerfMetricsInt` facade (§09). Two different contract identities for the same data.
- **Compounding defect**: §04 line 169 declares resolution a "pure function of (task config, workload config, `ExecutionModule`, `ExecutionDefaults`, live `LxPerformanceConstraintsInt` read)" yet the signature `resolve(LxWorkloadInt, LxTaskInt, ExecutionModule)` carries no perf-ceilings parameter, and line 169 simultaneously forbids "`ModuleManager` reads inside resolution except the passed `global` object". The resolver cannot obtain live perf ceilings as specified — an implementer must invent either a 4th parameter, a provider/supplier parameter, or a ModuleManager read, violating the stated determinism rule.
- **Required correction**: Pick ONE contract identity and write it identically in both planes. Recommended: perf planner defines `LxPerformanceConstraintsInt` (or renames to whatever §07 actually ships — `PerfCeilings`/`fetchCeilings()`) in §07 §2 contract table + PERF-02 outputs, and §04/§05/§06 reference that exact symbol. Separately, extend `LxConfigurationResolverInt.resolve(...)` with an explicit perf-ceilings parameter (or a `Supplier`-free provider param per style — e.g. pass the resolved `PerfCeilings` snapshot or the `LxPerfModuleInt` handle) so the pure-function claim is implementable; update §05 §5.7 step 3 call site accordingly. "Live re-read at permit acquisition" (§05 §5.3) is fine as a pool-side concern and needs no resolver change.

### F2 — MAJOR: `getWorkloadCancellationToken()` is referenced as declared on `LxWorkloadContextInt` but is absent from the interface block

- **Location**: sections/04 §4.3a — prose line 116 ("`getWorkloadCancellationToken()` (declared on `LxWorkloadContextInt`) always returns the parent") vs the interface listing lines 92–99, which declares only `getCancellationToken()`.
- **Evidence**: At task scope, `getCancellationToken()` is documented to return the TASK token (line 108), leaving no declared way to reach the workload/parent token — yet §4.6 strategies receive `LxWorkloadContextInt` and §4.3a line 116 asserts the accessor exists.
- **Required correction**: Add `LxCancellationTokenInt getWorkloadCancellationToken();` to the `LxWorkloadContextInt` block (it returns `this`-equivalent parent at workload scope, the parent token at task scope), or delete the prose claim and document that task-scope consumers reach the parent via `getTaskCancellationToken().getParentToken()`.

### F3 — MAJOR: internal `WorkloadRun`/`TaskRun` types appear in `interfaces/` contract signatures, contradicting the stated consumer boundary

- **Locations**: sections/04 §4.3a line 124 ("internal types must not leak into `interfaces/`") vs §4.6 lines 246 (`executeWorkload(WorkloadRun run, ...)`) and 262 (`scheduleTasks(List<TaskRun> taskRuns, ...)`) — both interfaces live in `interfaces/` per §4.1.
- **Evidence**: `WorkloadRun`/`TaskRun` are `execution/models/` internal descriptors (line 286). Having them as parameter types of `Lx...Int` contracts forces `interfaces/` → `execution.models` imports and exposes engine internals to anyone implementing the strategy/scheduler roles — which the plan says consumers never do (selection is resolver-determined, §4.6 line 255).
- **Required correction**: Either (a) move `LxExecutionStrategyInt`/`LxTaskSchedulerInt` out of `interfaces/` into `execution/` as engine SPI (they are built-in modules, not consumer contracts — this is the cleaner fix and matches the boundary rule), or (b) change their signatures to consume only contract types (`LxWorkloadContextInt`, `LxWorkloadInt`, `List<LxTaskInt>`-derived descriptors) and amend the line-124 boundary statement to explicitly permit internal types in SPI signatures. State the choice in §4.6.

### F4 — MINOR: naming drift and unresolved ambiguities carried into revised text

- sections/05 line 76: `LxExecutionSchedulerInstance` — almost certainly meant `LxExecutionSchedulerInt` (interface suffix convention).
- sections/05 line 150: `LqExecutionCheckpointInt` — typo for `LxExecutionCheckpointInt`.
- sections/05 line 142: outcome type written as both `CycleRunResult.CANCELLED` and `CycleRunOutcome` in the same paragraph — fix to one name (`CycleRunOutcome` per the decision sentence).
- sections/04 line 122 vs §05 line 174: profile type alternates between `LxExecutionProfileInt` (resolver return, context getter) and `ExecutionProfile` (POJO) — state once that `ExecutionProfile implements LxExecutionProfileInt` (or that the interface IS the profile contract and the POJO is the impl).
- sections/04 line 27: `fetchTasks()` still says "called once per registration/run" — round-1 open question unresolved; recommend "once per `runWorkload`/`runWorkloadSync`" (profiles resolve per run).
- sections/04 OQ-4.6 recommends adding `getTaskIndex()` to `TaskRunResult` — cheap and should just be added to the field list at line 277 rather than left open.

## Verified-feasible / internally consistent (no action)

- `LxExecutionListenerInt` void-return SPI with exception-isolated invocation is implementable under the ProcessingResult-everywhere rule (listener callbacks are the narrow exception, analogous to `LxAppActivityListenerInt`); exactly-once + outside-locks + manager-latch aggregation is fully specified.
- `LxWorkloadContextInt`/`LxExecutionContextInt` hierarchy compiles cleanly under Java 21 + DP-3510 style (interface extension, covariant-semantic token accessors documented).
- `checkpoint(String)` as plain boolean is justified and consistent with the hot-path `WithoutOutput` precedent; `registerCheckpoint`/`awaitCheckpoint` roles now disambiguated.
- Composed min() formula is directionally identical across §04/§05/§06/§07/§08 (execution resolver enforces, perf supplies ceilings, live re-read at permit acquisition, never-loosen rule) — modulo Finding 1's contract identity.
- `TaskLogSessionController` explicit-channel API (§11) and PERF-08's "consume LOG-04 registry, no second writer" boundary are consistent; LOG-06 depends on the frozen PERF-10 facade — coherent.
- `LxPerformanceConstraintsInt` sentinel semantics (`Integer.MAX_VALUE` when perf absent) degrade gracefully and are style-legal.

## Open questions / unverified assumptions

- All `[ASSUMPTION]` package/class names pending planner A's rename output — acceptable as flagged.
- Whether `LxExecutionStrategyInt`/`LxTaskSchedulerInt` are consumer-implementable or engine-closed SPI is unstated; Finding 3's fix should state it.

## Recommendation to orchestrator

Return to planners for a focused revision: (1) reconcile `LxPerformanceConstraintsInt` vs `PerfCeilings`/`fetchCeilings()` into one named contract defined in §07 and add the missing resolver input parameter; (2) add `getWorkloadCancellationToken()` to `LxWorkloadContextInt`; (3) resolve the internal-types-in-`interfaces/` boundary (recommend moving strategy/scheduler contracts to `execution/` SPI); (4) sweep the F4 typos/drift. All are spec corrections, not redesign. A third quick critique round on this lens is warranted after revision.
