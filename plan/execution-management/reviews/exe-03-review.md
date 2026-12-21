# EXE-03 review — data layer (round 1)

- Step: EXE-03 — data strategy layer (`LxDataStrategyInt` + scope-split prepare methods + four strategy modules + dataset/batch SPI)
- Stage: implementation → review
- Review round: 1
- Date: 2026-12-15
- Reviewer: reviewer-subagent
- Verdict: **APPROVED**

## Evidence inspected

Files read in full:

- `core/src/main/java/io/github/dp3510/core/interfaces/LxDataStrategyInt.java`
- `core/src/main/java/io/github/dp3510/core/execution/spi/DatasetPartitionerInt.java`
- `core/src/main/java/io/github/dp3510/core/execution/spi/BatchDistributorInt.java`
- `core/src/main/java/io/github/dp3510/core/execution/models/DataHandle.java`
- `core/src/main/java/io/github/dp3510/core/execution/AbstractDataStrategyModule.java`
- `core/src/main/java/io/github/dp3510/core/execution/{SharedReadOnly,SharedMutable,CopyPerTask,ReloadPerTask}DataStrategyModule.java`
- `core/src/test/java/io/github/dp3510/core/execution/DataStrategyModulesTest.java` (all 440 lines)
- Supporting contracts: `interfaces/{LxDataConfigurationInt,LxDataSourceInt,LxDataHandleInt,LxWorkloadContextInt,LxExecutionContextInt}.java`, `execution/models/DataStrategyType.java`, `execution/{spi,}package-info.java`
- Plan: `plan/execution-management/sections/04-execution-contracts.md` §4.5 (lines 211–259), §4.8 (323–330), EXE-03 block (379–393); `STATUS.md` EXE-03 row + implementer notes (line 280)

Commands run (reviewer-produced evidence):

1. `git status` / `git status --porcelain` — all EXE-03 files are untracked (`??`); no commits made by this step. The large staged rename set is pre-existing REN-* branch work, not EXE-03 scope.
2. `mvn -B -ntp -f core/pom.xml clean verify` in the real repo — BUILD FAILURE, but every error was `NoClassDefFoundError` across unrelated packages: a concurrent sibling agent's `mvn clean verify` (observed live, PID 1113179) wiped `core/target/classes` mid-test-run. Environmental turbulence, not code failure.
3. Isolated verification: copied `core/` module to `/tmp/exe03-verify/core` and ran `mvn -B -ntp clean verify` → **BUILD FAILURE with exactly one test failure**: `ExecutionMetricsRegistryModuleTest.metricsFileLineRespectsIntervalThrottle` (expected `<0>` but was `<1797352924101>`), `Tests run: 676, Failures: 1, Errors: 0`. That test/module is **EXE-12 scope** (IMPLEMENTING sibling), not EXE-03. Re-ran that single test 3× standalone → deterministic failure (sibling-owned defect/flaky-timing bug to route to EXE-12's owner).
4. `DataStrategyModulesTest` in the isolated build: **Tests run: 11, Failures: 0, Errors: 0** — all 11 green.
5. `PublicCoordinatesTest` (the second failure seen in the raced repo run): 4/4 green in the isolated build — confirms the in-repo failures were clean-race artifacts.

## Acceptance criteria check

| Criterion | Result |
|---|---|
| Each strategy module implements the scope-correct prepare method; wrong-scope call returns `ProcessingResult.error` | PASS — `AbstractDataStrategyModule` implements both `prepareSharedData`/`prepareTaskData` as `wrongScopeResult` errors; each concrete module overrides exactly one. Tests assert error + zero source calls (`loadCount`/`reloadCount` == 0). |
| `RELOAD_PER_TASK` invokes `reload()` before each task and `releaseData` on success AND failure paths | PASS — `prepareTaskData` calls `reloadAndValidateSourceData` unconditionally per invocation (test: 2 tasks → `reloadCount==2`, `loadCount==0`, `isReloadRequired()==true`); `releaseData` is the inherited no-op success, invocable on any path. The "on failure" half is engine finalization duty (EXE-10/11), correctly not duplicated here. |
| Unknown `DataStrategyType` → error result, never silent fallback | PASS — `validateStrategyMatch` rejects null strategy and any config↔module mismatch with `ProcessingResult.error`; missing source → error naming `sourceId` (`AbstractDataStrategyModule.java:98`). Resolver-level unknown-enum handling is correctly deferred to EXE-05. |
| Unit tests per §4.8 strategy bullet green | PASS — 11 tests cover all four modules, scope rejection with zero source calls, reload-per-task counts, copy load-once/copy-per-task + cache eviction + reuse flag, mutable flag, mismatch/null/missing-source/load/validate/null-args failures. Fake `LxDataSourceInt`/config/context approach is sound (AtomicInteger counters, `FakeExecutionContext extends FakeWorkloadContext implements LxExecutionContextInt` matching the real `extends` hierarchy). |

## Point-by-point verification

1. **Git/scope** — PASS. All claimed files present as untracked; no commits. One extra file `AbstractDataStrategyModule.java` beyond the literal touches list — deviation logged by implementer, justified (see §8 below). No sibling-file edits.
2. **`LxDataStrategyInt` verbatim vs §4.5** — PASS. Signature is character-for-character the §4.5 sketch: `getType()`, `prepareSharedData(LxDataConfigurationInt, LxWorkloadContextInt)`, `prepareTaskData(LxDataConfigurationInt, LxExecutionContextInt)`, `releaseData(LxDataHandleInt, LxWorkloadContextInt)` → `ProcessingResult<Boolean>`. Placement in `interfaces/` is correct: Lx-prefixed consumer-facing role contract; touches explicitly allowed either location.
3. **SPI contracts** — PASS. `DatasetPartitionerInt` (`resolvePartitionCount(dataset, maxPartitions)` documented `[1, max]`, `fetchPartition(dataset, index, count)`, determinism contract in comments) and `BatchDistributorInt` (`offerBatch`/`takeBatch(timeoutMillis)`/`finish`, drain-then-terminal-error documented) are in `execution/spi/` with no `Lx` prefix, matching the §4.5 boundary note and `spi/package-info.java` rule.
4. **Scope-split enforcement** — PASS, verified in code and tests. Wrong-scope calls never reach `resolveDataSource`/`load`/`reload`/`copy` (validators run first; wrong-scope methods short-circuit in the base class before any override body).
5. **COPY_PER_TASK** — PASS. `ConcurrentHashMap<String,Object>` keyed by `workloadId`, `putIfAbsent` race-safe (losing racer uses the winner's base — correct); `isDataReusedAcrossTasks()==false` or null `workloadId` → fresh `load()` per task, no caching; `releaseData` evicts by `context.getWorkloadId()` best-effort (WARNING on eviction failure, never fails release, delegates to super for the success result). No memory leak beyond the documented per-workload cache lifetime; eviction is engine-finalization duty.
6. **RELOAD_PER_TASK** — PASS. `reload()` before every `prepareTaskData` invocation; handle flagged `reloadRequired=true`; nothing cached so inherited `releaseData` no-op success is correct.
7. **Unknown/missing strategy** — PASS (module level). Null `DataStrategyType` → error; mismatch → error; `getSource()==null` → error message includes `config.getSourceId()` (line 98).
8. **`AbstractDataStrategyModule` deviation** — ACCEPTED. Not literally in touches, but it is the polymorphic-module answer to the scope rule: each concrete module overrides exactly one prepare method while the base guarantees the other returns error — this *is* the enforcement mechanism, not hidden semantics. It centralizes only genuinely shared plumbing (arg validation, strategy match, source resolution, load/reload/copy+validate wrappers, handle wrapping). Per-strategy semantics (mutable flag, reload flag, caching) stay in the concrete modules. Justified.
9. **`DataHandle` extra accessors** (`getData`, `getPartitioner`, `isMutable`) — ACCEPTABLE. `DataHandle` is an internal `execution/models/` class, not a consumer contract; `isMutable()` is the documented carrier for the engine's SHARED_MUTABLE writer gate (OQ-4.3). `fetchPartition` is bounds-checked, delegates to the attached `DatasetPartitionerInt`, single-partition fast path, and errors (not throws) when `partitionCount>1` without a partitioner.
10. **Tests** — PASS. 11 tests, all green in isolated verify; cover the full §4.8 strategy bullet including the wrong-scope-zero-source-calls invariant.
11. **Build** — PASS with caveat. In-repo `mvn clean verify` could not complete cleanly due to concurrent sibling `mvn clean` runs wiping `core/target` mid-build (observed live). Isolated `/tmp` copy of the same sources: 676 tests, sole failure = sibling-owned EXE-12 `ExecutionMetricsRegistryModuleTest.metricsFileLineRespectsIntervalThrottle` (deterministic, 3/3 standalone reruns red — route to EXE-12 owner; unrelated to EXE-03 files). All EXE-03 tests green.

## Findings

### Blocking

None.

### Non-blocking observations

1. `SharedReadOnlyDataStrategyModule` class comment says the read-only source requirement is "validated via `LxDataSourceInt.validateSource`" — `validateSource` is a generic consumer hook and does not (cannot) verify thread-safety; it is a consumer contract only. Comment slightly overstates; harmless.
2. `CopyPerTaskDataStrategyModule` cache key is `workloadId` alone, not `(workloadId, sourceId)`. Correct for the intended one-data-config-per-workload model; a pathological workload with two data configs sharing a `workloadId` would collide. Worth a note in consumer docs, not a code change.
3. `AbstractDataStrategyModule.releaseData` constructs a `ProcessingResult.success(...)` purely for its log side-effect, then returns a second success — consistent with the codebase's "constructing one prints the log" idiom, but reads awkwardly; a comment already explains intent.
4. `prepareTaskData` implementations pass `LxExecutionContextInt` into `validatePrepareArgs(LxDataConfigurationInt, LxWorkloadContextInt)` relying on the `extends` relationship — compiles and is semantically fine (task context IS a workload context), but the validator name no longer describes both scopes precisely. Cosmetic.
5. EXE-12's `ExecutionMetricsRegistryModuleTest.metricsFileLineRespectsIntervalThrottle` fails deterministically in isolation — flag to orchestrator for the EXE-12 owner; it will keep `mvn verify` red until fixed (also explains EXE-06's earlier "flaky" note — that failure mode may have since become deterministic).

## Another review pass required?

No — all acceptance criteria verified with reviewer-produced evidence.
