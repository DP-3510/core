# PERF-06 review — AdaptivePolicyEngineModule

- Step: PERF-06 (implementation, round 1)
- Date: 2026-12-15
- Reviewer: reviewer-subagent
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/modules/perf/AdaptivePolicyEngine.java` (full read, 564 lines)
- `core/src/main/java/io/github/dp3510/core/modules/perf/AdaptivePolicyEngineModule.java` (full read, 443 lines)
- `core/src/main/java/io/github/dp3510/core/modules/perf/models/AdaptiveEvaluationResult.java`
- `core/src/test/java/io/github/dp3510/core/modules/perf/AdaptivePolicyEngineTest.java` (9 tests) and `AdaptivePolicyEngineModuleTest.java` (4 tests) — full read
- `core/src/main/java/io/github/dp3510/core/modules/PerformanceTuningModule.java` (PERF_ADAPTIVE_* defaults) and `builders/env/modules/PerformanceTuningModuleBuilder.java` (env parsing + validation)
- `core/src/main/java/io/github/dp3510/core/modules/perf/models/WorkloadPerformanceProfile.java` (`applyComposedClamp` int/long + `normalizeLimit`)
- `core/src/main/java/io/github/dp3510/core/builders/ModuleBuilderControllerModule.java` (`assemblePerfModuleWithResult`, upsert block ~lines 155–168)
- `core/src/main/java/io/github/dp3510/core/modules/perf/PerfCoordinatorModule.java` (engine slots, `isEngineEnabled` gate, start/stop ordering)
- `core/src/main/java/io/github/dp3510/core/interfaces/LxAdaptivePolicyInt.java`, `LxAdaptiveDirectiveConsumerInt.java`
- `core/src/main/java/io/github/dp3510/core/modules/perf/MemoryPressureMachine.java` header comment (CRITICAL→NORMAL documentation fix)
- `plan/execution-management/sections/08-memory-gc-adaptive.md` (§3) and `sections/07-perf-module.md` (§3.5 config table, §4 composed clamp)
- `git status`/`git log`: no commits; entire 2.0.0-beta-01 refactor is uncommitted working-tree state; PERF-06 files are new/untracked or edits inside the already-modified builder — consistent with sibling-step precedent.
- Independent verification: `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS, Tests run: 828, Failures: 0, Errors: 0, Skipped: 0** (~30s), jar built, jacoco 262 classes. Reproduced the implementer's claim exactly; no LifecycleControllerModuleTest flake observed this run.

## Acceptance criteria check (sections/08 §3 step PERF-06)

- **No directive inside hysteresis band / during cooldown / stabilization** — verified in code (`AdaptivePolicyEngine.evaluate` streak gating, `appendDirectiveIfChanged` per-target cooldown) and by tests `testInBandReadingEmitsNoDirectives`, `testInBandReadingResetsStabilizationStreak`, `testCooldownSuppressesEmissionUntilItElapses`, `testAboveBandEmitsReducedDirectivesAfterStabilization`.
- **suggestedValues respect `min(execution, perf, request)`** — `applyComposedClamp(0L, perfCeiling, newValue)` is applied to every emitted value (`AdaptivePolicyEngine.java:342`); executionCeiling=0 normalizes to `Long.MAX_VALUE` (perf-module cannot know the execution ceiling — the EXE-05 resolver remains enforcement point per §3.4/§07 §4). Traced the math: `concurrencyCeiling ≤ perfCeiling` always, so the pre-clamp can only tighten, never loosen. BATCH_SIZE passes perfCeiling=0 → unconstrained, bounded by the internal 1024 baseline ceiling on RELAX. Floor of 1 enforced on both directions. Verified by `testSuggestedValuesRespectComposedClampAndFloors` (perf ceiling 3 wins over 90% step; floor-1 reached).
- **Expiry honored by `fetchActiveDirectives`** — pull filters `expiresAtNanos <= System.nanoTime()` and scope-mismatches on every read (`AdaptivePolicyEngineModule.java:166–176`); covered by module test expiry/scope assertions.
- **Oscillation freeze via synthetic sequence** — `testOscillationFreezeAfterRepeatedReversals` covers freeze trigger, freeze-hold, and re-arm. Guard fires on the 4th reversal inside 5 min (i.e. >3 reversals), matching the claim.
- **`mvn clean verify` green** — independently reproduced: 828/0.

## Claim-by-claim verification

- **PERF_ADAPTIVE_ENABLED default OFF** — `PerformanceTuningModule` no-arg ctor sets `false` (line 86); builder parses `parseBoolean("PERF_ADAPTIVE_ENABLED", false)`; coordinator `isEngineEnabled` case `ENGINE_ADAPTIVE_POLICY` returns the flag; module `engineTick` re-checks the flag defensively; module test `testDisabledConfigStartsButEmitsNoDirectives` proves a manually started module emits nothing. Triple-gated. ✓
- **Daemon thread** — `perf-adaptive-engine`, `setDaemon(true)`, single-thread scheduled executor, interval floored at 100 ms. ✓
- **Inputs via quiet getModule (T-0002)** — `ModuleManager.getModule(...)` returns bare refs; `fetchLatestSample`/`fetchPressureState`/`fetchGcStatsSnapshot` are called outside all locks; `ProcessingResult` construction in `registerDirective` happens after the `REGISTRY_LOCK` block closes; `fetchActiveDirectives` snapshots under lock then filters outside. ✓
- **Directive registry expiry + scope filter** — keyed `target|scopeId`, pull filters expired + `scopeMatches` (null/empty request → global directives only; exact match otherwise). ✓
- **Single-slot push consumer + failure isolation** — volatile `DIRECTIVE_CONSUMER`, null clears, consumer invoked on engine thread inside try/catch; consumer throw → WARNING, tick survives, directive stays in registry (test `testConsumerFailureIsIsolatedAndDirectiveStaysRegistered`). ✓
- **LxStartable/LxStoppable via coordinator** — module implements both; coordinator slot 3 gated by `PERF_ADAPTIVE_ENABLED`; stop order is reverse (adaptive → gc → memory → metrics). ✓
- **Builder upsert placement** — `assemblePerfModuleWithResult` upserts `LxAdaptivePolicyInt` AFTER `GcControllerModule`/`LxGcMonitoringInt` and BEFORE `PerfCoordinatorModule` construction + `start()`. Correct: engine resolves inputs lazily per tick anyway, but registration order guarantees the coordinator's `fetchEngine(ENGINE_ADAPTIVE_POLICY)` finds it. Outside literal `modules/perf/**` touches — same deviation as approved PERF-04a/05 precedent, required for production wiring. Acceptable. ✓
- **MemoryPressureMachine comment fix** — header now documents CRITICAL may drop straight to NORMAL in one evaluation while WARNING still steps down (lines 13–17). Comment-only, matches the PERF-04b non-blocking observation. ✓
- **13 tests real** — 9 engine + 4 module, all substantive (synthetic sequences, fake constraints/memory/GC, lifecycle, failure isolation, OFF default). No trivial/assertion-free tests. ✓

## Deviations assessment

- **Oscillation N=3 reversals / 5-min window** — plan §3.4 leaves N/window as open question ("N default 3?"); resolved to freeze on the 4th reversal (>3) per 5 min. Consistent with the step claim and spec intent. Acceptable.
- **Directive TTL = max(cooldown, 2×checkInterval), floor 1 s** — plan fixes no value; formula guarantees a persistent condition never gaps between re-emissions while expiring stale directives after resolution. Acceptable judgment call.
- **BATCH_SIZE baseline 1024 engine-internal** — no perf-plane batch ceiling exists (§07 has none); RELAX caps at the baseline so suggestions never exceed it; CONCURRENCY seeds at composed ceiling floor 1. Verified in code and tests. Acceptable.
- **scopeId always null/global; per-workload attribution deferred to PERF-10** — registry keying and `scopeMatches` already support scoped directives; PERF-10 facade/engine scope markers will populate scopeId. Design supports the workload-configurable requirement (directives consumable per scope, values pre-clamped to perf ceilings, final clamp at EXE-05 resolver). Acceptable.
- **GC stats annotate reasons only** — matches §2.4 JVM-wide honesty (GC never workload-attributed). ✓
- **Priority 10 normal / 20 under CRITICAL** — reasonable, unspecified by plan. ✓

## Findings

No blocking findings.

### Non-blocking observations

1. **Reversal counting is per-evaluation, not per-emission** (`AdaptivePolicyEngine.java:139–169`): a reversal timestamp is recorded whenever the stabilized direction differs from `lastActionDirection`, but `lastActionDirection` only updates when `emitDirectives` returns a non-empty list. Under configurations where a direction flip stabilizes faster than `PERF_ADAPTIVE_COOLDOWN_MS` (e.g. low `PERF_ADAPTIVE_STABILIZATION_SAMPLES` × short check interval vs long cooldown), each suppressed tick records another "reversal", so the freeze can trigger after ~2 real direction changes instead of >3. Fail-safe direction (less adaptation, never more), plan leaves the guard parameters open, and default config (3 samples × 10 s ≈ 30 s cooldown) sits exactly at the boundary — but worth a follow-up fix (record the reversal only when directives are actually emitted, or track last *direction* rather than last *emitted* direction) in a later step or small fix cycle.
2. **Expired registry entries are never purged** — `DIRECTIVE_REGISTRY` keeps expired directives until overwritten by the same `target|scopeId` key. Bounded today (2 targets × 1 global scope = ≤2 entries); PERF-10 should add a sweep or bounded eviction when scoped directives proliferate.
3. **Scoped pulls do not see global directives** — `scopeMatches` returns global directives only for null/empty scopeId; a workload querying `"w1"` gets only `scopeId=="w1"` directives. Reasonable per-scope semantics, but PERF-10 consumers may need global+scope union — flag for the facade design.
4. **`AdaptiveEvaluationResult.getDirectives()` never returns null** (constructor normalizes) — module's `directives == null` check is dead but harmless.

## Recommendation

Approve. No further review pass required for PERF-06. Consider carrying observation 1 (reversal-counting edge) into the PERF-10 or a small fix step; observations 2–3 belong to PERF-10 design.
