# EXE-05 contract amendment — review (round 1)

- Step: EXE-05 contract amendment (post-approval fix for confirmed spec gap — reviews/exe-05-review.md deviation #2 / escalation E-1)
- Stage: review of amendment only (interfaces + resolver + tests)
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/interfaces/LxTaskConfigurationInt.java` (full read, 20 lines)
- `core/src/main/java/io/github/dp3510/core/interfaces/LxExecutionConfigurationInt.java` (grep — composite member list, no strategy getter)
- `core/src/main/java/io/github/dp3510/core/execution/ExecutionProfileResolverModule.java` (full read, 668 lines; amendment at lines 417–425, profile ctor at 431–459)
- `core/src/main/java/io/github/dp3510/core/execution/ExecutionStrategySelector.java` (full read, 63 lines)
- `core/src/main/java/io/github/dp3510/core/execution/models/ExecutionProfile.java` (grep — `executionStrategy` field/getter/equals/hashCode/toString)
- `core/src/main/java/io/github/dp3510/core/execution/models/ExecutionStrategyType.java` (full read — BATCH_DISTRIBUTION | PARTITIONING | SEQUENTIAL_SINGLE)
- `core/src/main/java/io/github/dp3510/core/execution/ExecutionSchedulerModule.java` lines 280–323 (`resolveRunStrategyType` consumes `profile.getExecutionStrategy()`)
- `core/src/test/java/io/github/dp3510/core/execution/ExecutionProfileResolverModuleTest.java` (full read, 698 lines; new tests at 249–285, fake at 505–545)
- `plan/execution-management/sections/04-execution-contracts.md` §4.6 (selection rule text, line ~280)
- `plan/execution-management/reviews/exe-05-review.md` deviation #2 / E-1
- `plan/execution-management/STATUS.md` EXE-05 implementer + reviewer notes
- Greps: `getRequestedExecutionStrategy`/`selectStrategy` repo-wide; `implements LxTaskConfigurationInt|LxWorkloadConfigurationInt|LxTaskInt|LxWorkloadInt` across `core/src`

## Reviewer-produced verification

- `mvn -B -ntp -f core/pom.xml test -Dtest=ExecutionProfileResolverModuleTest` → **BUILD SUCCESS, Tests run: 13, Failures: 0, Errors: 0, Skipped: 0** (~3.4s). Console output shows the WARNING path live: `Execution strategy [PARTITIONING] was requested but data strategy [RELOAD_PER_TASK] does not support partitioning; falling back.`

## Findings

### Blocking — none.

### Verified claims

1. **Scope minimal.** The amendment touches exactly three files: `LxTaskConfigurationInt.java` (+1 method, lines 12–19), `ExecutionProfileResolverModule.java` (+9 lines: null-safe extraction 417–419, `requestedExecutionStrategy` arg 421–425), `ExecutionProfileResolverModuleTest.java` (+2 tests 249–285, +1 field/setter/getter on `FakeConfiguration` 513/526/542). Repo-wide grep confirms `getRequestedExecutionStrategy` appears only in the interface, the resolver call site, and the test. (All step files are untracked in this branch's working tree — the whole EXE feature set is uncommitted — so "diff" was verified by content + mtime batch 18:32 + grep scope rather than `git diff`.)
2. **Placement correct per §4.6.** Method exists ONLY on `LxTaskConfigurationInt`; `LxExecutionConfigurationInt` composite member list (getBatch/getConcurrency/getData/getCycle/getResource/getCancellation/validate) verified unchanged — workload configs cannot carry a strategy request, matching "task config explicitly requests it". Nullable semantics (`null` = unspecified → auto-selection) and the deliberate non-placement on the composite are documented in the interface comment (lines 12–18). Enum-on-interface precedent holds: `DataStrategyType`/`BatchDistributionMode` already ride aspect config interfaces; `ExecutionStrategyType` lives in `execution/models` same as those enums. `public` modifier on the interface method matches sibling interfaces' style.
3. **Resolver wiring correct.** `requestedExecutionStrategy` extracted null-safe from `taskConfiguration` only (417–419); passed as first arg to `ExecutionStrategySelector.selectStrategy` (421–425) alongside resolved `effectiveDataStrategy` and `maxParallelTasks`. Selector's WARNING+fallback path (unsupported PARTITIONING request → `LogStatus.WARNING` + auto-selection) preserved verbatim and observed live in test output.
4. **Tests real.** `testExplicitPartitioningRequestSelectsPartitioning` (253–267): task config requests PARTITIONING on `SHARED_READ_ONLY` with `maxParallelTasks=4` → asserts `getExecutionStrategy()==PARTITIONING` AND `getEffectiveSchedulingMode()==PARALLEL` (strategy/scheduler orthogonality documented). Without the amendment this test cannot pass (requested was hardcoded `null`). `testIncompatiblePartitioningRequestFallsBack` (273–285): PARTITIONING request on `RELOAD_PER_TASK` → asserts strategy != PARTITIONING and == BATCH_DISTRIBUTION; WARNING emission verified in surefire console. Both exercise the full resolver path end-to-end.
5. **No signature breaks.** Repo-wide grep: the ONLY `implements LxTaskConfigurationInt` in the codebase is the test `FakeConfiguration` (which implements both level interfaces; the getter returns a nullable field defaulting null — all 11 pre-existing tests still pass unchanged, proving unspecified→auto-selection). Other test fakes (`ExecutionStrategyAndSchedulersTest.FakeTask`, `ExecutionWorkerPoolAndSchedulerTest.FakeWorkload`, metrics test) return `null` from `getConfiguration()` and never implement the config interface. No production implementors exist — these are consumer-facing contracts.
6. **Profile carries resolved strategy for downstream.** `ExecutionProfile` has `executionStrategy` field + getter + equals/hashCode/toString participation; resolver populates it via the 27-arg ctor (line 451). `LxExecutionProfileInt.getExecutionStrategy()` exists; `ExecutionSchedulerModule.resolveRunStrategyType` (lines 282–323) already dispatches on `profile.getExecutionStrategy()` → PARTITIONING is now reachable end-to-end (config request → resolver → profile → scheduler → `PartitioningStrategyModule`).
7. **Build.** Targeted test run reproduced green in-repo (13/13). Full `clean verify` not re-run — sibling agents are concurrently mutating this working tree (observed turbulence pattern in prior rounds); the amendment's blast radius is one interface + one call site + one test class, all compile-verified by the targeted run which rebuilt main+test sources.

### Non-blocking observations

- An explicit request for `BATCH_DISTRIBUTION` or `SEQUENTIAL_SINGLE` is accepted by the contract but ignored by the selector (auto-selection still applies). This is consistent with §4.6, which sanctions only PARTITIONING as requestable ("Chosen explicitly via profile, never auto-selected" applies to partitioning; the other two are derived). The interface comment scopes the getter to "the §4.6 selection rule", so semantics are documented. No action needed; noted for EXE-11/docs awareness.
- The shared `FakeConfiguration` implements both level interfaces, so a workload-slot config could technically return a non-null requested strategy — but the resolver reads the getter only from `taskConfiguration`, so the task-level-only rule is enforced by the consumer, not the type system. Acceptable for a test fixture; production contract placement is correct.
- No production caller of `ConfigurationResolverInt.resolve` exists yet (EXE-11 manager pending) — consistent with the plan; the amendment is complete for its scope.

## Re-review required?

No. Amendment verified against every claimed element; no findings.
