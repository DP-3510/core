# Review — PERF-02 (round 1)

- Step: PERF-02 — perf-module contract interfaces and profile model
- Stage: implementation
- Review round: 1
- Date: 2026-12-15
- Reviewer: reviewer-subagent

## Verdict: APPROVED

## Evidence inspected

- `plan/execution-management/sections/07-perf-module.md` §2 (contract table), §4 (per-workload profile + composed-clamp formula), PERF-02 step block (acceptance lines 187–193).
- `plan/execution-management/sections/09-perf-monitoring-integration.md` §2.4 (engine-metric event table), PERF-10 facade-stability note.
- `plan/execution-management/sections/08-memory-gc-adaptive.md` §1.4/§1.6/§2.2/§2.3/§3.2 (enum/model requirements), PERF-04a/05 touches (deferred-surface ownership).
- `plan/execution-management/STATUS.md` PERF-02 row + implementer notes (line ~296) + judgment calls.
- Actual files (all read in full):
  - `core/src/main/java/io/github/dp3510/core/interfaces/LxPerfModuleInt.java`, `LxMemoryManagementInt.java`, `LxGcMonitoringInt.java`, `LxAdaptivePolicyInt.java`, `LxAdaptiveDirectiveConsumerInt.java`, `LxPerfMetricsInt.java`, `LxWorkloadPerformanceProfileInt.java`, `LxPerformanceConstraintsInt.java`
  - `core/src/main/java/io/github/dp3510/core/modules/perf/models/`: `WorkloadPerformanceProfile.java`, `AdaptiveDirective.java`, `AdaptiveDirectiveTarget.java`, `CleanupPoint.java`, `MemoryPressureState.java`, `GcStatsSnapshot.java`, `GcRequestContext.java`, `GcRequestDecision.java`, `package-info.java`
  - `core/src/test/java/io/github/dp3510/core/modules/perf/models/WorkloadPerformanceProfileTest.java`
- `git status`/`git log`: no commits for this step; branch tip unchanged (`295d4cd`); whole initiative tree is uncommitted working state. PERF-02 files are all new (`??`), timestamps 17:50–17:51 batch vs `LxPerformanceConstraintsInt.java` at 17:19 (EXE-01 batch).
- Prior review cross-check: `reviews/exe-01-review.md` line 19 confirms `LxPerformanceConstraintsInt` was APPROVED there with "exactly 4 getters, 0=unconstrained, verbatim vs §4.4 frozen signature" — consistent with PERF-02's "verified unchanged" claim.
- Reviewer-run verification (isolated copy `/tmp/perf02-verify`, tar of `core/` minus `target`, to avoid sibling `mvn clean` turbulence):
  - `mvn -B -ntp -f core/pom.xml clean verify` → first run: 1 failure `LifecycleControllerModuleTest.testConcurrentTransitionsHaveExactlyOneWinner` (EXE-09 sibling scope, concurrency flake — "exactly one concurrent transition must win, round 6 expected:<1> but was:<2>"); rerun → **BUILD SUCCESS, Tests run: 725, Failures: 0, Errors: 0, Skipped: 0** (~27s), jar built, jacoco 215 classes.
  - `mvn test -Dtest=WorkloadPerformanceProfileTest` → 10/10 green.
  - `mvn test -Dtest=LifecycleControllerModuleTest` standalone → 8/8 green (confirms flake, not a real regression).

## Acceptance criteria check (sections/07 PERF-02 block)

1. **Contracts compile against ProcessingResult/LogStatus conventions; no perf logic leaks into interfaces/** — PASS. All 7 new interfaces declare signatures + contract comments only; every fallible method returns `ProcessingResult<T>`; `isActive()`/checkers are plain getters per the narrow exceptions. No logic bodies.
2. **`LxPerformanceConstraintsInt` exactly four ceiling getters, 0=unconstrained** — PASS. File unchanged since EXE-01 (mtime 17:19 vs PERF-02 batch 17:50; exe-01-review already verified the frozen signature). Current content: `getMaxWorkerThreads`, `getMaxRealCores`, `getReservedCores`, `getDefaultWorkerPriority`, all `int`, comments mark 0=unconstrained. No memory/GC policy getters leaked in.
3. **Clamp tests prove `min(execution, perf, request)` and app ceilings win** — PASS. `testComposedClampPicksStrictestOfThreePlanes`, `testComposedClampTreatsNonPositiveAsUnconstrained`, `testComposedClampLongVariant`, `testAppLevelCeilingAlwaysWinsOverProfileHint` (fake `LxPerformanceConstraintsInt` maxWorkerThreads=4 beats request 64 → 4), `testUnconstrainedPerfContractDegradesToExecutionClamp` (all-zero → execution-only 8).
4. **`LxPerfMetricsInt` facade signature stable for LOG-06 (via PERF-10)** — PASS. §09 §2.4 event table fully covered: `registerWorkloadProfile`/`unregisterWorkloadProfile`, `recordTaskLifecycle(scopeKey, phase, outcome)`, `recordElements(scopeKey, count)`, `recordWorkerAllocation(scopeKey, allocated, active)`, `closeScope(scopeKey)`; scope begin/end lives on `LxMemoryManagementInt.beginScope/endScope` and cleanup request on `requestCleanup(CleanupPoint, scopeId)` exactly as the table specifies. Quiet-path contract documented in the interface comment ("MUST use quiet-path ProcessingResult factories internally and never log per call"). Signature-freeze noted for LOG-06/PERF-10.
5. **`mvn clean verify` green** — PASS on isolated verify (see evidence; in-tree run avoided due to sibling turbulence, same approach prior reviewers used).

## Detailed verification

- **Contract completeness vs §2/§4/§09§2.4/§08**: all 8 named contracts present (`LxPerfModuleInt` umbrella extends `LxStartableInt`+`LxStoppableInt` per `LxPerformanceMonitorInt` precedent; `LxAdaptiveDirectiveConsumerInt` push callback per §3.2). `LxMemoryManagementInt` covers §1.3–1.6 surface: `fetchPressureState`, `beginScope(scopeId, threadId)`/`endScope(scopeId)`, `requestCleanup(CleanupPoint, scopeId)`, `registerTempResource`/`releaseTempResource`/`sweepTempResources()`/`sweepTempResources(scopeId)`, `isActive`. `LxGcMonitoringInt` covers §2: `fetchGcStatsSnapshot`, `evaluateGcRequest(GcRequestContext)` returning `ProcessingResult<GcRequestDecision>` verbatim per §2.2, `isExplicitGcDisabled()` (DisableExplicitGC correctly placed on the GC-policy contract). `LxAdaptivePolicyInt` covers §3.2 pull (`fetchActiveDirectives`) + push (`registerDirectiveConsumer`, null-clears, single consumer documented).
- **`WorkloadPerformanceProfile`**: `final`, implements `LxWorkloadPerformanceProfileInt`, immutable; `metricLabels` defensively copied into `Collections.unmodifiableMap(new LinkedHashMap<>(...))` with null→empty; `defaults(workloadId)`/`defaults(workloadId, taskId)` factories produce all-zero hints; `equals`/`hashCode`/`toString` over all 9 fields (value-object determinism per ExecutionProfile precedent). `applyComposedClamp(int|long)` independently re-derived: `normalizeLimit` maps `<=0 → MAX_VALUE`, then `min(min(exec,perf),request)` — math verified against §4 formula `min(executionCeiling, perfCeiling, workloadRequest)`; all-unlimited → `MAX_VALUE` sentinel is the documented "0=unlimited" normalization consistent with EXE-05's `0→MAX_VALUE` rule.
- **Enum/model coverage**: `MemoryPressureState` = NORMAL/WARNING/CRITICAL (§1.4); `CleanupPoint` = AFTER_BATCH/AFTER_TASK/AFTER_CYCLE/MANUAL/PRESSURE (§1.6); `AdaptiveDirectiveTarget` = BATCH_SIZE/CONCURRENCY/WORKER_PRIORITY/MEMORY_THRESHOLD/SCHEDULING_DELAY (§3.2); `AdaptiveDirective` fields = target/scopeId/suggestedValue(long, target-dependent unit documented)/reason/expiresAtNanos/priority (§3.2); `GcRequestContext` = heapUsedPercent/allocationRateBytesPerSec/cleanupPoint/scopeId/automatic covering §2.2 triggers + auto/manual gate; `GcRequestDecision` = allowed+reason with `allow()`/`deny()` factories; `GcStatsSnapshot` = totals, collectionsPerMinute, avg/max pause, reclaimedBytesEstimate, gcTimeShare (throughput estimate), per-collector count/time maps with defensive unmodifiable copies.
- **Judgment calls**: (a) `modules.perf.models` subpackage mirrors `execution.models` — sane, PERF-03+ modules land in parent `modules.perf`; (b) memory *read* surface (MXBean snapshots) deferred — VERIFIED: PERF-04a touches explicitly include "`interfaces/` memory read contracts" and PERF-04b touches "`interfaces/` scope/cleanup-point contracts", so PERF-02 declaring the policy-side contracts now and leaving reads to PERF-04a is correct ownership, not a gap; (c) `recordTaskLifecycle` phase/outcome as free-form `String` avoids perf→execution.models coupling — consistent with the engine-internal-SPI boundary decision; (d) nullable bare-ref accessors on `LxPerfModuleInt` documented ("null when not assembled") — sane vs ModuleManager ergonomics; (e) `sweepTempResources()`/`sweepTempResources(scopeId)` overloads are unambiguous (no nullable-scope ambiguity).
- **Scope**: clean — only `interfaces/` additions, `modules/perf/models/` (new package), one test, STATUS.md. No shared-file edits, no commits. Sibling in-flight files (EXE-04/EXE-16 etc.) untouched by this step.
- **Style**: no Javadoc/`var`/streams/lambdas/enhanced-for; `ProcessingResult` discipline holds (interfaces can't violate it; pure helpers `applyComposedClamp`/`normalizeLimit`/`equals`/`hashCode`/`toString` fall under the exempt categories); class member order (VARIABLES → CONSTRUCTORS → GETTERS → FACTORIES/OTHER) and one-line getters with `this.` match repo precedent (`ExecutionProfile`, `TerminalProgressState`); `// java`/`// mvn`/`// own` import sections present; interfaces→`modules.perf.models` imports have precedent (interfaces already import `execution.models` types, e.g. `LxExecutionProfileInt`).

## Findings

### Blocking

None.

### Non-blocking observations

1. `LxAdaptivePolicyInt.java` places `import java.util.List;` after the framework imports (under the `// own` section) instead of grouped under `// java` — one-line import-ordering nit vs the section convention (`LxModuleRegistryInt`/`LxEnvironmentInt` show the canonical grouping). Cosmetic only.
2. `WorkloadPerformanceProfileTest.java` header puts `import io.github...LxPerformanceConstraintsInt` under `// java` and JUnit under `// own` — inverted vs the `// mvn`=JUnit/`// own`=framework convention seen in `NetworkRequestSenderModuleTest`. Repo test headers are inconsistent anyway (`ExecutionModuleTest` uses plain imports); cosmetic only.
3. `GcStatsSnapshot` does not yet carry the §2.3 "last-N event summaries (bounded ring, default 100)" — implementer documented this as deferred to PERF-05, whose outputs explicitly name `GcStatsSnapshot`; acceptable step boundary, flagged so PERF-05's reviewer checks the ring lands there.
4. `AdaptiveDirective`/`GcRequestContext`/`GcRequestDecision` have `toString()` but no `equals`/`hashCode` — §3.2 requires immutability only, not value equality; `WorkloadPerformanceProfile` (the resolution-compared object) has full equality. No action needed.
5. `LxPerfModuleInt` exposes `start()`/`stop()` (via `LxStartableInt`/`LxStoppableInt`) rather than the literal `processing()` named in §2's loose parenthetical — matches the established monitor-interface precedent; no action.
6. Full-suite flake observed once: `LifecycleControllerModuleTest.testConcurrentTransitionsHaveExactlyOneWinner` (EXE-09 sibling scope) failed round 6 of a concurrency race, passed standalone and on full-suite rerun. Not PERF-02 scope, but worth noting for the EXE-09 reviewer/orchestrator as a possible flaky test.

## Follow-up

No further review pass required for PERF-02. Recommend orchestrator note the `LifecycleControllerModuleTest` flake for the EXE-09 review.
