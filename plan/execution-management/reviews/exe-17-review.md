# EXE-17 review — execution engine wiring (round 1)

- Step: EXE-17 (implementation)
- Stage: implementation wiring — ModuleBuilder `// execution` block + ModuleManager slots + lazy engine init
- Review round: 1
- Date: 2026-12-15
- Reviewer: reviewer-subagent
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/builders/ModuleBuilderControllerModule.java` — `EXECUTION_MODULE_KEY = "execution-module"` (line 35), appended last in `BASIC_MODULE_KEYS` after `PERFORMANCE_TUNING_MODULE_KEY` (lines 44–51), matching `ModuleBuildEntry(EXECUTION_MODULE_KEY, ExecutionModule.class, new ExecutionModuleBuilder(environment))` in `createModuleBuildEntries` (line 287). Build order preserved: basic group = debugging → file-logging → main → performance → performance-tuning → execution; additional group (vault/network/clients) untouched.
- `core/src/main/java/io/github/dp3510/core/core/ModuleManagerModule.java:55` — `TYPED_MODULES.put(ExecutionModule.class, new ExecutionModule())` seeded in ctor alongside the other built-in config POJOs; consistent with §6.5 static-seeding + no-arg-defaults fallback (`ARE_SET=false` until the builder's full-ctor instance replaces it via `storeModule` put).
- `core/src/main/java/io/github/dp3510/core/core/ModuleManager.java`:
  - `getExecutionModule()`/`setExecutionModule()` one-liner pair (lines 153–155, 199–202) mirroring sibling accessors.
  - `getExecutionMetrics()` lazy getter + `initExecutionMetrics()` (lines 537–573): idempotent early-return + synchronized double-check under `ModuleManager.class`; registers `ExecutionMetricsRegistryModule` under `LxExecutionMetricsInt.class`; `EXECUTION_MODULE_METRICS_ENABLED`/`_LOG_INTERVAL_MS` read from `getExecutionModule()` OUTSIDE the registry lock (lines 553–560 before `synchronized` at 564) and pushed via the 2-arg ctor — fulfills the EXE-12 documented integration point and honors T-0002 (no `ProcessingResult` constructed under the monitor; the success log is built after lock release at 571–572).
  - `getExecutionCancellationToken()` + `initExecutionCancellationToken()` (lines 579–605): same DCL pattern; registers `ExecutionCancellationTokenModule` under BOTH `LxCancellationTokenInt.class` (consumer-facing contract per §6.5) and `ExecutionCancellationTokenModule.class` (concrete, so EXE-11 reaches `createToken`/`createChildToken` factories without a cast — verified `LxCancellationTokenInt` declares no factory methods, so the alias is necessary, not redundant). Global-root semantics correct: module ctor is `super("global-root", null)` — null parent = root, cancel cascades to all descendants.
  - `initAppActivity` (lines ~515–533) already live from EXE-06 — converged, zero changes needed. Verified.
- `core/src/test/java/io/github/dp3510/core/core/ExecutionModuleWiringTest.java` — 5 tests, all meaningful: slot defaults/accessors/requireModule round-trip (deterministic `ARE_SET=false` via pinned fresh POJO); `buildBasicModules` registers builder+factory under `EXECUTION_MODULE_KEY` AND stores the `ARE_SET=true` built module with `availableProcessors` max-concurrency; metrics lazy init — clean `requireModule` error pre-init, registration under `LxExecutionMetricsInt`, `METRICS_ENABLED=false`/`METRICS_LOG_INTERVAL_MS=0` verified reaching the registry via `isMetricsEnabled()`/`getMetricsLogIntervalMs()`, idempotency; cancellation token — same clean-error-then-register + concrete-class alias identity + idempotency; no `execution-worker-*` threads pre-run (thread-name scan).
- `core/src/test/java/io/github/dp3510/core/builders/ModuleBuilderControllerModuleTest.java` — `ExecutionModule` import, original-module save/restore in `@AfterEach`, `assertModuleBuilderRegistered(EXECUTION_MODULE_KEY, ExecutionModule.class)` added to the basic-modules test.
- `plan/execution-management/STATUS.md` — EXE-17 row (line 166) + implementer notes (line 306) + DEVIATION entry (line 212) all present and accurate.
- Git: HEAD unchanged at `295d4cd`, no commits; worktree scope consistent with claimed touches (whole-tree dirty state is the standing 2.0.0-beta-01 refactor, not this step).

## Reviewer-run verification (own evidence)

- Targeted: `mvn -B -ntp -f core/pom.xml test -Dtest='ExecutionModuleWiringTest,ModuleBuilderControllerModuleTest,ExecutionModuleTest,ExecutionModuleBuilderTest'` → **Tests run: 25, Failures: 0** (wiring 5/5, controller 4/4, module 4/4, builder 12/12), BUILD SUCCESS.
- Isolated full verify (turbulence-avoidance copy `/tmp/exe17-review-verify`, tar of `core/` minus target): `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS, Tests run: 750, Failures: 0, Errors: 0, Skipped: 0** (~27s), jar built, jacoco 227 classes. Matches the implementer's claim independently.

## Findings

No blocking findings. All deliverable acceptance criteria satisfied:

- §6.4 Option A placement honored (basic group, after performance[-tuning], before additional group); build failure flips the all-modules-built gate via existing `buildRegisteredModules` — no special-casing needed.
- §6.5 typed slot + no-arg-defaults fallback delivered; `requireModule` errors cleanly pre-init (test-pinned).
- EXE-12 metrics-config push delivered exactly at the documented integration point, outside the lock per T-0002.
- Double token registration verified necessary and sane (interface for consumers, concrete for factories).
- No eager thread spawn: metrics registry and token are pure in-memory modules; worker-pool threads only exist via EXE-07's pool on submit — test 5 guards the regression.

## Non-blocking observations

1. **Deferred lazy inits are correctly scoped but now partially unblocked.** The deviation (STATUS.md line 212) is accurate for `initExecutionManager` (EXE-11) and `initResolver` (EXE-05, which depends_on EXE-17 — a genuine cycle making §6.5 completion impossible inside this step). HOWEVER, since the implementer's session, EXE-07 landed `ExecutionWorkerPoolModule`/`ExecutionSchedulerModule`/`ExecutionSchedulerInt` and EXE-04/EXE-09 landed the strategy/scheduler/lifecycle modules — `initWorkerPool` targets now exist. EXE-07's touches did not include `ModuleManager`, so **the orchestrator must schedule a follow-up wiring step** (extend EXE-11 touches or a dedicated step) covering `initExecutionManager`/`initWorkerPool`/`initCycleController`/`initResolver` + SPI registrations (`WorkerPoolInt`, `ExecutionSchedulerInt`, `LifecycleControllerInt` per-run, `CycleControllerInt`, `ConfigurationResolverInt`; `ExecutionStrategyInt`/`TaskSchedulerInt` are multi-impl SPIs needing per-run/keyed registration decided by EXE-07/11 — not singleton typed slots). This is already flagged in the deviation log; reiterating as the actionable carry-forward.
2. `getExecutionCancellationToken()` returns the `LxCancellationTokenInt` interface; consumers needing `createToken`/`createChildToken` must fetch `ExecutionCancellationTokenModule.class` — documented in the code comment; acceptable.
3. Test 5 (no `execution-worker-*` threads) is a global thread-name scan — could theoretically false-positive if a sibling test leaks a worker thread, but it passed in the full 750-test isolated run; acceptable as a guard.
4. `setExecutionModule` logs success unconditionally; `storeModule` silently no-ops only for fixed-root types and `ExecutionModule` is not one — no issue.

## Follow-up review required?

No further review pass required for EXE-17 itself. The deferred §6.5 registrations need their own step review when scheduled (recommend folding into EXE-11 scope or a dedicated EXE-wiring step per deviation log).
