# EXE-05 review — ExecutionProfileResolverModule + ConfigurationResolverInt SPI

- Step: EXE-05 (implementation, round 1)
- Date: 2026-12-15
- Reviewer: reviewer-subagent
- Verdict: **APPROVED** (with one plan-level escalation — deviation #2 spec gap — routed to orchestrator; not an EXE-05 defect)

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/execution/spi/ConfigurationResolverInt.java` (full)
- `core/src/main/java/io/github/dp3510/core/execution/ExecutionProfileResolverModule.java` (full, 664 lines)
- `core/src/test/java/io/github/dp3510/core/execution/ExecutionProfileResolverModuleTest.java` (full, 656 lines, 11 tests)
- `core/src/main/java/io/github/dp3510/core/execution/models/{ExecutionDefaults,ExecutionProfile,ExecutionStrategyType,TaskSchedulingMode}.java`
- `core/src/main/java/io/github/dp3510/core/execution/ExecutionStrategySelector.java` (EXE-04, consumed)
- `core/src/main/java/io/github/dp3510/core/modules/ExecutionModule.java` (field defaults, EXE-15)
- `core/src/main/java/io/github/dp3510/core/modules/perf/models/WorkloadPerformanceProfile.java` (`applyComposedClamp`, PERF-02)
- `core/src/main/java/io/github/dp3510/core/modules/perf/PerformanceConstraintsModule.java`, `interfaces/LxPerformanceConstraintsInt.java`
- `core/src/main/java/io/github/dp3510/core/execution/ExecutionWorkerPoolModule.java` (live ceiling re-read, lines ~440–470, 620–630)
- All eight `interfaces/Lx*ConfigurationInt.java` + composite — grep-verified member lists
- Plan: `sections/04-execution-contracts.md` §4.4 steps 1–7, §4.5, §4.6, §4.8, EXE-05 block; `sections/06-execution-config-modules.md` §6.2, §6.3, §6.6; `STATUS.md` EXE-05 row + implementer notes
- `git status` / `git log`: branch `2.0.0-beta-01`, HEAD `295d4cd`, no commits by this step; scope = the two new source files + test + STATUS.md (all other untracked/modified files belong to sibling steps — turbulence expected)

## Reviewer-produced verification

- Purity grep: `ModuleManager` appears in the resolver module and SPI only inside comments — zero imports/references. `Runtime.getRuntime().availableProcessors()` is spec-mandated (§4.4 step 7 formula input), not an impurity.
- Targeted test: `mvn -B -ntp -f core/pom.xml test -Dtest=ExecutionProfileResolverModuleTest` → **11/11 green** (surefire report).
- Isolated full verify: tar of `core/` minus `target/` to `/tmp/exe05-review-verify`, `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS, Tests run: 786, Failures: 0, Errors: 0, Skipped: 0** (~28 s, jar built, jacoco 244 classes).
- In-repo `mvn clean verify` → BUILD FAILURE with 161 `NoClassDefFoundError` on classes that exist in source (`ParallelTaskSchedulerModule`, `CoreBootstrapModule`, `SslSetterModule`, `LxPerfModuleInt`, `TerminalProgressCommandAdapter`) — classic concurrent-sibling `mvn clean` wiping `core/target` mid-run (PERF-05 in flight). Not attributable to EXE-05; isolated verify is the trustworthy evidence.

## Findings by severity

### Blocking

None.

### Escalation (plan-level, not an EXE-05 defect)

**E-1 — PARTITIONING is unreachable: no config contract carries an execution-strategy request (deviation #2 confirmed REAL spec gap).**
§4.6 selection rule: "`PARTITIONING` only when task config explicitly requests it AND data strategy supports partitioning … Chosen explicitly via profile". The §4.4 contract table — the authoritative member list approved under EXE-02 — contains **no member** for requesting `ExecutionStrategyType` on any of the eight aspect contracts or the `LxExecutionConfigurationInt` composite (verified by reading every interface). `ExecutionProfileResolverModule` therefore calls `ExecutionStrategySelector.selectStrategy(null, …)` — `PARTITIONING` can never be produced in production even though `PartitioningStrategyModule` is fully implemented and tested. This is a genuine spec gap originating in the EXE-02 contract set, not an EXE-05 implementation error — EXE-05 touches (`execution/spi/`, resolver, models helpers) do not include `interfaces/`, and adding a contract member post-approval is a plan decision. **Recommended orchestrator action:** route a plan amendment — most natural home is a nullable `getRequestedExecutionStrategy()`/`getExecutionStrategy()` (`ExecutionStrategyType`, null = unspecified) on `LxExecutionConfigurationInt` or `LxTaskConfigurationInt` (enum already lives in `execution/models`, same precedent as `DataStrategyType`/`BatchDistributionMode` on config interfaces), then a small follow-up touching interfaces + resolver (`requested` arg instead of `null`) + tests, to land before EXE-11 wires the manager. Severity: MEDIUM-HIGH functional gap; zero cost to fix later since `ExecutionStrategySelector` already accepts the `requested` parameter.

### Non-blocking observations

1. **Double clamp log for one consumer wish.** A task `maxParallelTasks` request above the per-workload ceiling produces two INFO lines per task-run: `"MaxParallelTasks [64] clamped to [2]."` (per-key clamp, line ~145) and `"Task concurrency [64] clamped to [2]."` (composed-ceiling report, line ~185), because the composed ceiling is always ≤ `EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD`. Each is a distinct resolved key so "one INFO per clamped key" is literally satisfied, but operators see the same request reported twice. Acceptable; dedup optional.
2. **Inconsistent ≤0 handling for `EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD`.** The `maxParallelTasks` per-key clamp uses `Math.max(1, ceiling)` (0/negative → 1) while the composed step-7 formula normalizes the same field via `normalizeLimit` (≤0 → `MAX_VALUE`). Unreachable in practice — `ExecutionModuleBuilder` validates ≥1 per §6.3 — but the two readings of one key differ on hand-built modules.
3. **`getMaxRealCores`/`getReservedCores` exclusion verified correct-but-worth-noting.** §4.4 step-7 formula enumerates only `getMaxWorkerThreads()` + `availableProcessors()`; the resolver follows it verbatim. However §4.4 line ~180 prose says `getMaxRealCores()` also "feeds the composed-clamp formula" — an internal spec inconsistency. Mitigation confirmed: `ExecutionWorkerPoolModule` live re-read (lines ~442–467) includes `getMaxRealCores` and subtracts `getReservedCores` at permit acquisition, so real-core ceilings still tighten enforcement mid-run. Recommend spec text reconciliation in a docs pass, not code change.
4. **Data-source rule (deviation #3) accepted.** Resolution errors only when a consumer specified a data aspect (`workloadData != null || taskData != null`) and the resolved source is null; with no consumer data config the compiled-in defaults (incl. `DEFAULT_DATA_SOURCE = null`) pass through and the strategy layer reports the missing source only if data is actually prepared. Consistent with §4.4 step 2 ("resolution never fails on absence") and §4.5's "missing LxDataSourceInt → error, never silent fallback" — a literal always-error reading would make data-less tasks unresolvable.
5. **Derived fields sane.** `effectiveSchedulingMode` = PARALLEL iff resolved `maxParallelTasks > 1` (mirrors §4.6 sequential fallback); `resolvedWorkerCount` = `min(preferredWorkerCount, effectiveMaxConcurrency)` when hint > 0 else `effectiveMaxConcurrency`; `preferredWorkerCount` itself unclamped (hint-only per `ExecutionDefaults` comment). `TaskSchedulingMode.MIXED` is never produced — consistent with EXE-04's deferred `isOrderPreserving`/MIXED note.
6. **Validation ordering (§4.4 step 6) verified.** `workload.validate()` → `task.validate()` → per-level `validateConfiguration` (composite `LxExecutionConfigurationInt.validate()` then every non-null aspect's `validate()`, instanceof-dispatched) → resolution; first failing level aborts with `ProcessingResult.error` naming level + aspect(s). Within a level all six aspects are checked and all failures named — slightly broader than "first failure" but compliant with "identifying level+key".
7. **Key spot-checks end-to-end.** `maxParallelTasks`: task>workload>default(1) per-key on the 0-sentinel, then `min(resolved, max(1, MAX_PARALLEL_TASKS_PER_WORKLOAD))`. `effectiveMaxConcurrency`: verbatim six-input `min` with `≤0→MAX_VALUE` normalization + floor 1 — matches §4.4 step 7 and `WorkloadPerformanceProfile.applyComposedClamp` normalization (same `≤0→MAX_VALUE`-before-min convention, PERF-02 consistent). `maxCycles`: `-1`/any negative → capped when `EXECUTION_MODULE_MAX_CYCLES >= 0`, unlimited when `-1`; clamp logged only when a consumer cycle aspect was present (defaults don't spam). Cancellation: consumer resolution then unconditional global kill-switch (`EXECUTION_MODULE_CANCELLATION_ENABLED=false` wins + INFO note). Shutdown timeout: `min(resolved, EXECUTION_MODULE_SHUTDOWN_DRAIN_MS)` when ceiling ≥ 0.
8. **Style conformance.** `ProcessingResult<T>` returns throughout, try/catch `EXCEPTION` wraps, `validateInputArgs` pattern, section comments (`// CONSTANTS` has precedent in `ExecutionWorkerPoolModule`), params one-per-line, `catch`/`else` on new lines, no lambdas/streams/`var`/Optional, result variables suffixed `Result`, messages sentence-style with `[values]`. Test file: 11 tests covering determinism (§4.8), defaults+null-sentinel, per-key precedence across aspects, above-global clamp, perf ceiling in formula, zero-perf ≡ null-perf, maxCycles cap, cancellation kill-switch + drain clamp, data-source error, validation ordering, null-arg rejection — matches §4.8/EXE-05 acceptance.

## Verdict rationale

All EXE-05 acceptance criteria are met with reviewer-produced evidence: SPI signature verbatim vs §4.4, purity contract honored (zero ModuleManager reads), deterministic task>workload>defaults>global-clamp resolution per key, composed step-7 ceiling identical to spec and consistent with PERF-02 normalization, validation ordering per step 6, clamp INFO logging per clamped key, null-global→fresh `ExecutionModule`, null-perf→all-0 sentinel, 11/11 targeted tests green, isolated `clean verify` 786/786 green. The PARTITIONING reachability gap is a real spec defect but belongs to the approved EXE-02 contract set — outside EXE-05's touches and unfixable in-step; escalated for orchestrator routing rather than held against this step.

## Re-review required?

No — unless the orchestrator folds the E-1 contract amendment into this step's scope (in which case resolver + tests change and a re-review is needed).
