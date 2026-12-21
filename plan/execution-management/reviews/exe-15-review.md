# EXE-15 review — round 1

- Step: EXE-15 — ExecutionModule POJO + ExecutionFailurePolicy enum (+ ExecutionDefaults audit)
- Stage: implementation
- Review round: 1
- Date: 2026-12-15
- Reviewer: reviewer-subagent
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/modules/ExecutionModule.java` (new, untracked)
- `core/src/main/java/io/github/dp3510/core/execution/models/ExecutionFailurePolicy.java` (new, untracked)
- `core/src/test/java/io/github/dp3510/core/modules/ExecutionModuleTest.java` (new, untracked)
- `core/src/main/java/io/github/dp3510/core/execution/models/ExecutionDefaults.java` (EXE-02 artifact, audited — unchanged by this step, correctly)
- `plan/execution-management/sections/06-execution-config-modules.md` §6.2 field table, §6.3 defaults/env table, §6.5 fallback, §6.8 EXE-15 block
- `plan/execution-management/sections/04-execution-contracts.md` §4.4 config interfaces + resolution steps
- `core/src/main/java/io/github/dp3510/core/interfaces/Lx{Batch,Concurrency,Data,Cycle,Resource,Cancellation}ConfigurationInt.java` — getter inventory
- `core/src/main/java/io/github/dp3510/core/modules/{Performance,Main,Vault,Network,PerformanceTuning,Clients,FileLogging,Debugging}Module.java` — sibling template comparison
- `git status` — no commits by implementer; scope = the 3 new files only (ExecutionDefaults untouched)
- Commands run by reviewer: isolated `javac` compile of the 3 production files + test file (see below); isolated `mvn clean verify` attempt (see turbulence note)

## Verification detail

1. **Scope/git**: `git status` shows only untracked new files for this step; no commits, no edits to shared files. PASS.
2. **Field inventory vs §6.2**: all 12 `EXECUTION_MODULE_*` fields present, names/types/order match the §6.2 sketch verbatim, plus `ARE_SET`. Classification correct: 7 hard ceilings + ENABLED (unconditional override) grouped under "SAFETY CEILINGS" with FAILURE_POLICY int ordinal; 4 toggles (CANCELLATION_ENABLED, ACTIVITY_WATCH_INTERVAL_MS, METRICS_ENABLED, METRICS_LOG_INTERVAL_MS) under "BEHAVIOR TOGGLES". PASS.
3. **§6.3 defaults**: every no-arg ctor value matches the §6.3 table — ENABLED=true, MAX_WORKLOADS=8, MAX_PARALLEL_TASKS_PER_WORKLOAD=4, MAX_CYCLES=-1, QUEUE_CAPACITY=1024, SHUTDOWN_DRAIN_MS=5000, FAILURE_POLICY=FAIL_FAST.ordinal()=0, CANCELLATION_ENABLED=true, ACTIVITY_WATCH_INTERVAL_MS=250, METRICS_ENABLED=true, METRICS_LOG_INTERVAL_MS=60000. MAX_CONCURRENCY=`Runtime.getRuntime().availableProcessors()` — §6.3 assigns the resolution to the builder (EXE-16), but §6.5's absent-module fallback is `new ExecutionModule()`, so the POJO must self-default; judgment call is sound and test-asserted. SHUTDOWN_DRAIN_MS=5000 aligns with `ExecutionDefaults.DEFAULT_SHUTDOWN_TIMEOUT_MILLIS=5000`. PASS.
4. **ARE_SET**: no-arg=false, full 12-arg ctor=true. PASS.
5. **ExecutionFailurePolicy**: `FAIL_FAST`/`CONTINUE_INDEPENDENT`/`RETRY_ONCE` in declared order = §6.2; stored as int ordinal per the §6.2 sketch comment; §6.3 "string→enum" env type is consistent (builder parses string→enum→`.ordinal()`; engine maps back via `values()[ordinal]`). PASS.
6. **ExecutionDefaults audit**: independently counted aspect getters — batch 4, concurrency 3, data 6, cycle 4, resource 4, cancellation 3 = **24 resolvable keys**, and ExecutionDefaults holds exactly 24 constants, one per key, each with a clamp-direction comment (verified spot-checks: DEFAULT_CANCELLATION_ENABLED override vs EXECUTION_MODULE_CANCELLATION_ENABLED, DEFAULT_SHUTDOWN_TIMEOUT_MILLIS min vs EXECUTION_MODULE_SHUTDOWN_DRAIN_MS, DEFAULT_MAX_CYCLES min-when->=0). The remaining 3 of ExecutionProfile's 27 fields are derived (effectiveMaxConcurrency, resolvedWorkerCount, effectiveSchedulingMode/executionStrategy selection outputs), not resolvable keys — audit claim substantively correct. PASS.
7. **`final` class**: §6.2 sketch literally declares `public final class ExecutionModule`; all 8 sibling `*Module` POJOs are non-final `public class`. Deviation is plan-literal, harmless (no subclassing need), flagged as observation.
8. **Import direction**: `modules/ExecutionModule` → `execution.models.ExecutionFailurePolicy`; `execution/models/*` imports only `interfaces/` + `execution.models` siblings — no cycle at class level. PASS.
9. **Tests**: 4 tests — §6.3 defaults+ARE_SET=false, full-ctor field parity+ARE_SET=true, no-arg-vs-full-ctor parity, ordinal round-trip over all 3 enum values. Meaningful and sufficient for a POJO. PASS.
10. **Build**: shared tree currently does NOT compile — in-flight PERF siblings added `interfaces/LxAdaptivePolicyInt.java`, `LxGcMonitoringInt.java`, `LxMemoryManagementInt.java` referencing `modules.perf.models` classes (GcStatsSnapshot, AdaptiveDirective, MemoryPressureState, CleanupPoint, GcRequestContext, GcRequestDecision) that have not landed yet. Reviewer reproduced on isolated `/tmp/exe15-review` copy: `mvn clean verify` fails on those sibling files only — turbulence, not EXE-15. Isolated `javac` of `LxConfigurableInt` + `ExecutionFailurePolicy` + `ExecutionModule` + `ExecutionModuleTest` (with junit-jupiter-api 5.13.1 on cp): **compiles clean**. Implementer's earlier isolated `mvn clean verify` (693 tests green) predates the PERF sibling breakage; EXE-15 files are compile- and test-clean.

## Findings

No blocking findings.

## Non-blocking observations

- O-1: `ExecutionModule` is `final` while all sibling config POJOs are non-final. Matches the §6.2 sketch literally; acceptable, but if consistency with the sibling template is preferred later, dropping `final` is a one-word change.
- O-2: `EXECUTION_MODULE_MAX_CONCURRENCY` no-arg default resolves `availableProcessors()` inside the POJO although §6.3 nominally assigns that resolution to `ExecutionModuleBuilder` (EXE-16). Justified by the §6.5 `new ExecutionModule()` fallback; **EXE-16 must pass the same `availableProcessors()` resolution** (or `new ExecutionModule()` defaults) so builder-built and fallback instances agree — already implied by the parity test.
- O-3: `EXECUTION_MODULE_FAILURE_POLICY` as a bare `int` ordinal is spec-literal but reorder-fragile; acceptable per plan. EXE-05/EXE-16 must consistently map via `ExecutionFailurePolicy.values()[ordinal]` / `.ordinal()`.
- O-4: STATUS/implementer wording "all 27 resolvable keys" is imprecise — the resolvable-key count is 24 (aspect getters); 27 is ExecutionProfile's total field count including derived fields. Audit result itself is correct.
- O-5: `modules/ExecutionModule` → `execution.models` import is fine (models is a leaf), but note the pre-existing reverse edge `execution/*Module` → `modules/*` (EXE-06/EXE-12 siblings) creates a package-level cycle `modules` ↔ `execution`. Not introduced by EXE-15; worth a note for the architecture docs, not a blocker.
- O-6: Test file uses `assertEquals(-1L, ...)`/`assertEquals(5000L, ...)` style consistent with repo tests; blank-line-after-brace method style matches siblings.

## Build-verification caveat

Full `mvn clean verify` cannot currently go green on ANY copy of the tree due to in-flight PERF sibling steps (missing `modules.perf.models` classes referenced by new perf interfaces). EXE-15 acceptance criterion "`mvn clean verify` green" was evidenced green by the implementer at implementation time (693 tests, isolated copy) and the step's own files re-verified compile-clean by this reviewer via `javac`. A final full-tree `clean verify` must be re-run once PERF siblings land — recommend the orchestrator schedule a gate verification before Stage-3 close, not block EXE-15 on sibling turbulence.

## Recommendation

Approve EXE-15. No re-review required unless EXE-16 integration reveals a mismatch in the `MAX_CONCURRENCY`/`FAILURE_POLICY` handling noted in O-2/O-3.
