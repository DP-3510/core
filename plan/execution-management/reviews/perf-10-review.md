# PERF-10 review — engine-facing metrics facade + NullPerfMetrics

- Step: PERF-10 (implementation, round 1)
- Date: 2026-12-15
- Reviewer: reviewer subagent
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/modules/perf/PerfMetricsFacade.java` (507 lines, read in full)
- `core/src/main/java/io/github/dp3510/core/modules/perf/NullPerfMetrics.java` (103 lines, read in full)
- `core/src/main/java/io/github/dp3510/core/modules/perf/models/MetricTimerSnapshot.java` (read in full)
- `core/src/main/java/io/github/dp3510/core/modules/perf/WorkloadMetricSeries.java` (648 lines, read in full — named counters/gauges/timers, TimerStats EWMA, rollWindow bytes rate)
- `core/src/main/java/io/github/dp3510/core/modules/perf/PerfMetricsRegistryModule.java` lines 180–469 (recordNamed* publics, quiet-path discipline)
- `core/src/main/java/io/github/dp3510/core/modules/perf/AdaptivePolicyEngine.java` lines 120–209 (reversal fix)
- `core/src/main/java/io/github/dp3510/core/modules/perf/AdaptivePolicyEngineModule.java` lines 140–486 (purgeExpiredDirectives, fetchDirectiveRegistrySize seam)
- `core/src/main/java/io/github/dp3510/core/modules/perf/models/WorkloadMetricSnapshot.java` (read in full — named maps + MB/s getter)
- Frozen contracts: `interfaces/LxPerfMetricsInt.java`, `interfaces/LxAdaptivePolicyInt.java` (read in full — signatures unchanged)
- `core/src/main/java/io/github/dp3510/core/core/ModuleManagerModule.java` lines 180–197 (getModule = pure typed-map lookup, no lazy init)
- `core/src/test/java/io/github/dp3510/core/modules/perf/PerfMetricsFacadeTest.java` (367 lines, read in full)
- New tests in `AdaptivePolicyEngineTest.java:287`, `AdaptivePolicyEngineModuleTest.java:304`, `WorkloadMetricSeriesTest.java:208`
- Spec: `plan/execution-management/sections/09-perf-monitoring-integration.md` §2.4 + PERF-10 block; carried findings in `reviews/perf-06-review.md`, `reviews/perf-07-review.md` (via STATUS.md notes)
- Reviewer-produced verification (own evidence):
  - `mvn -B -ntp -f core/pom.xml test -Dtest='PerfMetricsFacadeTest,WorkloadMetricSeriesTest,AdaptivePolicyEngineTest,AdaptivePolicyEngineModuleTest,PerfMetricsRegistryModuleTest'` → **Tests run: 38, Failures: 0, Errors: 0** — BUILD SUCCESS
  - `mvn -B -ntp -f core/pom.xml clean verify` → **Tests run: 878, Failures: 0, Errors: 0, Skipped: 0 — BUILD SUCCESS** (reproduced in-repo, no flake this run)
- `git status`: no commits by this step; HEAD 295d4cd; whole initiative tree uncommitted (established pattern). PERF-10 touches confirmed inside `modules/perf/**` + `modules/perf/models/**` + `modules/perf` tests + STATUS.md; **zero `execution/**` edits** (grep confirms no PerfMetricsFacade/LxPerfMetricsInt references in `execution/`).

## Acceptance criteria check

1. **"engine can record all §2.4 events through one facade; absent module → no-op success results"** — SATISFIED. Facade covers every §2.4 row: registerWorkloadProfile/unregisterWorkloadProfile, recordTaskLifecycle + recordTaskStarted/Finished conveniences, recordElements, recordWorkerAllocation, closeScope, beginScope/endScope/requestCleanup/sweepTempResources (memory delegates), fetchActiveDirectives/registerAdaptiveDirectiveConsumer (adaptive delegates), plus the extended §2.2 named-metric surface. Absent engines degrade to `NullPerfMetrics.INSTANCE` (metrics), `successWithoutOutput` skips (memory/adaptive), empty-list success (directives). Test `testAbsentPerfPlaneDegradesEveryMethodToNoOpSuccess` exercises every method.
2. **"facade signature frozen for LOG-06; contract documented for EXE-11/EXE-12 implementers"** — SATISFIED. Single public entry class, frozen method set; the 40-line class header documents §2.4 semantics, union semantics, quiet-path rule, and the PERF-07 deferred surface — that header is the integration note for EXE-11/EXE-12/LOG-06 implementers.
3. **`clean verify` green** — SATISFIED (878/0 reproduced).

## Checkpoint verification

- **Wiring gap (§2.4) — NOT blocking, acceptable-deferred.** §2.4 states explicitly: "PERF-10 is the facade/consumer side; EXE-12 remains the engine-owned registry impl" and "If the engine lands without these hooks, PERF-10 still provides the registry + facade contracts and a no-op-tolerant adapter; wiring into EXE-11 call sites is coordinated at integration review." Step touches are "`interfaces/` or `modules/perf/` facade, docs" — `execution/**` is out of scope. Verified `ExecutionManagerModule`/`ExecutionMetricsRegistryModule` contain no LxPerfMetricsInt/PerfMetricsFacade references; the facade is intentionally unreferenced production code until LOG-06/EXE-11 wiring lands. The deviation is spec-sanctioned, not a hidden gap.
- **Facade correctness** — contract passthroughs verified against `LxPerfMetricsInt`; memory delegates match `LxMemoryManagementInt` signatures (null/empty scopeId → global `sweepTempResources()`, scoped → `sweepTempResources(scopeId)`); adaptive union = `fetchActiveDirectives(null)` + `fetchActiveDirectives(scopeId)` merged with `contains()` dedup, null/empty scope → contract passthrough. Per-call `ModuleManager.getModule` is a `TYPED_MODULES.get` map lookup (ModuleManagerModule:187) — cheap and assembly-order independent. Canonical keys consistent between facade constants and `WorkloadMetricSeries.METRIC_BYTES_PROCESSED`.
- **PERF-06 fixes** — (a) reversal: `lastDecisionDirection` now updates on every stabilized non-NONE evaluation before emission gating; cooldown-suppressed same-direction ticks cannot inflate `REVERSAL_TIMES_NANOS`; freeze path resets to NONE. New test proves 5 suppressed RELAX ticks → no freeze. (b) `purgeExpiredDirectives` runs under `REGISTRY_LOCK` inside `fetchActiveDirectives` and `registerDirective`; helper is pure map mutation with no `ProcessingResult` construction — T-0002-safe. New purge test uses real 1 s TTL expiry + `fetchDirectiveRegistrySize()` seam.
- **NullPerfMetrics vs PERF-09 bridge** — `isActive()=false`, all methods `successWithoutOutput`; PERF-09's `instanceof PerfMetricsRegistryModule` check fails for it → REGISTRY=INACTIVE / LATEST_SAMPLE=UNSUPPORTED degrade path, exactly as the PERF-09 review predicted. Facade `isActive()` correctly reports false for it.
- **Frozen contracts** — `LxPerfMetricsInt` (6 methods) and `LxAdaptivePolicyInt` (2 methods + isActive) untouched; extended surface added as module-class publics on `PerfMetricsRegistryModule` + facade conveniences only, per the PERF-07 precedent.
- **Extended metrics** — `recordNamedCounter/Timer/Gauge` on series + registry are quiet-path; invalid metric names rejected; `METRIC_BYTES_PROCESSED` delta feeds `rollWindow` → `LAST_WINDOW_BYTES_PER_SECOND`; snapshot exposes `getLastWindowBytesPerSecond`/`getLastWindowMegabytesPerSecond` (÷1e6, −1 until first positive roll — math verified in test at 1 048 576 B/s → 1.048576 MB/s). `MetricTimerSnapshot` immutable with EWMA α=0.25; `WorkloadMetricSnapshot` named maps are unmodifiable defensive copies.
- **Tests are real** — union semantics test serves the same directive object under both keys and asserts dedup + wl-b exclusion; purge test sleeps past TTL and asserts registry size 0; reversal test asserts no freeze after suppressed stretch and exactly-one-reversal semantics; facade test asserts the full §2.4 record→snapshot chain including every named metric key.
- **Style** — ProcessingResult discipline, `successWithoutOutput` on hot paths, `errorWithoutOutput` for facade-side arg validation, one-param-per-line signatures, section comments, no streams/lambdas/Optional/enhanced-for in production code (tests use standard JUnit). Consistent with DP-3510 style.

## Findings

### Blocking
None.

### Non-blocking observations

1. **Union pull failure degradation**: `fetchActiveDirectives(scopeId)` ignores failure of either constituent pull — if the global pull errors but the scoped pull succeeds, the result is scoped-only with `success=true` (and vice versa; both failing yields an empty success list). Acceptable degradation for a metrics facade, but callers cannot distinguish "no directives" from "pull failed". Consider propagating an error result when both pulls fail — optional polish, not required by §2.4.
2. **Validation asymmetry**: `recordTaskStarted`/`recordTaskFinished` and the named-metric helpers pre-validate `scopeKey` with `errorWithoutOutput`, but the contract passthroughs (`recordTaskLifecycle`, `recordElements`, `recordWorkerAllocation`, `closeScope`) delegate validation to the engine, which returns a *logged* `ProcessingResult.error` on bad input. Harmless (invalid input is a caller bug, not a hot path), but the quiet-path discipline is slightly inconsistent.
3. **Dedup is reference-identity**: `AdaptiveDirective` has no `equals`, so union dedup relies on object identity. Correct for the real engine (one registry object per directive) and for foreign impls serving shared references; two distinct equal-valued directive objects would both appear. Acceptable — there is no value-equality contract to dedup on.
4. **Cleanup/temp-sweep metrics are opt-in**: `requestCleanup`/`sweepTempResources` delegates do not auto-record `cleanup.actions`/`temp.*` counters (documented judgment call — avoids double counting; `recordTempResourcesSwept` is the explicit hook). Callers that only use the memory delegates will see zero values for those §2.2 counters; LOG-06/EXE-11 wiring should call the record hooks where counts are known.
5. **No dedicated integration-notes doc file**: acceptance asked for "integration notes for EXE-11/EXE-12 implementers"; delivered as the facade class-header comment. Sufficient for a frozen-signature contract, but PERF-11 docs could restate the call-site contract.

## Re-review required?

No. All acceptance criteria satisfied with reproduced evidence; carried PERF-06 findings 1–2 and the PERF-07 deferred surface are verifiably fixed/delivered; the wiring gap is explicitly deferred by §2.4 to integration review and is therefore out of this step's scope.
