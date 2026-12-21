# Review — EXE-14 Integration validation (round 1)

- Step: EXE-14 — tests — Integration validation (§5.10)
- Stage: tests | Review round: r1 | Date: 2026-12-15
- Reviewer: fresh independent reviewer (prior reviewer crashed mid-review; full audit redone)
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/test/java/io/github/dp3510/core/execution/ExecutionEngineIntegrationTest.java` — 1172 lines, 5 `@Test` methods + private fakes/helpers (read in full).
- `core/src/main/java/io/github/dp3510/core/core/ModuleManager.java` lines 630–825 — verified `getExecutionManager()` lazily delegates to `initExecutionManager()` (production composition root: initWorkerPool → initExecutionScheduler → initCycleController → initExecutionResolver → initExecutionMetrics → initExecutionCancellationToken → ExecutionManagerModule ctor-injected with the four engine deps).
- `core/src/main/java/io/github/dp3510/core/modules/ExecutionModule.java` — verified the 12-arg ctor used by tests matches field order (MAX_CONCURRENCY=2, MAX_PARALLEL_TASKS_PER_WORKLOAD=4, SHUTDOWN_DRAIN_MS=5000, etc.).
- `core/src/main/java/io/github/dp3510/core/interfaces/LxExecutionManagerInt.java`, `LxExecutionListenerInt.java` — signatures match test usage (`requestGlobalShutdown(long drainTimeoutMillis)`, listener callbacks).
- `plan/execution-management/sections/05-execution-engine.md` §5.10 EXE-14 block (lines 338–350) and `STATUS.md` EXE-14 row + implementer notes (line 346).
- `git status` / `git log` / file mtimes — no commits (HEAD `295d4cd` predates step); `plan/` is gitignored; newest production `.java` mtimes belong to sibling LOG-01/PERF-10 work, none under `execution/` postdate the test file (19:33).

## Commands run (reviewer-produced evidence)

1. `mvn -B -ntp -f core/pom.xml test -Dtest=ExecutionEngineIntegrationTest` → **Tests run: 5, Failures: 0, Errors: 0** (3.74s), BUILD SUCCESS.
2. `mvn -B -ntp -f core/pom.xml test` (full suite, first attempt) → 868 run / 240 errors, all `NoClassDefFoundError` — **environmental**: a concurrent sibling `mvn clean verify` (PID 1354941, PERF-10) wiped `target/` mid-run. Confirmed via `ps` + missing-then-present class file. Exactly the turbulence class the implementer documented.
3. After sibling finished: `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS, Tests run: 894, Failures: 0, Errors: 0, Skipped: 0** (35.4s). Independently reproduces the claimed 894/0.

## Acceptance criteria check (§5.10 EXE-14)

| Criterion | Result |
|---|---|
| Ordered sequential run | PASS — `testSequentialRunPreservesOrderAndAggregatesListenerResults` asserts executed order [seq-a, seq-b, seq-c] on the real SEQUENTIAL_SINGLE path plus dual-listener identical `WorkloadRunResult` (COMPLETED, 3/3/0/0) and 3 `TaskRunResult`s each. |
| Bounded-parallel run with max-in-flight assertion | PASS — `testBoundedParallelRunRespectsWorkerCeiling`: ExecutionModule MAX_CONCURRENCY=2 + workload maxParallelTasks=4 → real pool ceiling; shared `InFlightProbe` asserts `maxInFlight <= 2` AND `>= 2` (real overlap across 4×250 ms tasks). |
| RELOAD_PER_TASK data freshness | PASS — `testReloadPerTaskGivesEachTaskFreshData`: RELOAD_PER_TASK config + `CountingDataSource`; asserts reloadCount=2 and two distinct `DataPayload` ids observed via `cycle.getData().fetchPartition(0)` per task. |
| Cancel → STOPPED with INTERRUPTED progress | PASS (with documented judgment) — RUNNING snapshot asserted, `requestWorkloadCancellation`, stop-state observed via `fetchWorkloadStates` (disjunction STOP_REQUESTED/STOPPING/STOPPED — STOPPED itself is sub-millisecond observable), outcome CANCELLED on workload+task, and EVERY fake progress session finalizes `completeInterrupted`/`TerminalProgressStatus.INTERRUPTED`. Judgment (STOPPED mapped via CANCELLED terminal + empty states) is sound; the racy direct STOPPED observation cannot be asserted deterministically. |
| Shutdown drain path | PASS — `testShutdownDrainWithStragglerForceFinalizes`: token+interrupt-ignoring 2500 ms straggler, bounded `requestGlobalShutdown(400)` (<5000 ms assert vs ~1.2 s expected), `awaitTermination`, states empty, consumer listener `workloadFinishedCount==0` (EXE-11 finding-2 no-notify contract), workload bar `completeFailed` + straggler task bar `completeInterrupted`, late straggler completion emits no duplicate `onWorkloadFinished`. |
| `clean verify` green, recorded | PASS — independently reproduced 894/0; STATUS row + notes record it. |

## Real-engine / no-hand-wiring claim

VERIFIED. `freshEngine()` calls `ModuleManager.setExecutionModule(...)` then `ModuleManager.getExecutionManager()` — the production lazy-init path — and asserts registration of `ExecutionManagerModule`, `WorkerPoolInt`, `ExecutionSchedulerInt`, `CycleControllerInt`, `ConfigurationResolverInt`. No manager is constructed directly in the test. `shutdownEngineQuietly()` drains the real `WorkerPoolInt` (1500 ms) and removes all 14 engine slots (manager, pool, scheduler, cycle controller, resolver, metrics, cancellation token — interface + concrete keys); `@AfterEach` restores `ExecutionModule` and `LxProgressControllerInt` snapshots taken in `@BeforeEach`. Per-test rebuild is clean; full-suite green confirms no cross-test pollution.

## Flakiness assessment

- All waits bounded and generous: latches 10 s/6 s, `awaitTermination` 5–15 s, shutdown elapsed assert <5000 ms against ~1.2 s worst-case budget math (400 drain + ≤400 interrupt grace + 400 pool + finalize).
- `maxInFlight >= 2` requires two 250 ms task bodies to overlap on 2 workers — overlap window is ~250 ms, scheduling would have to stall >250 ms to flake; low risk, acceptable for an integration test.
- Cancel test's checkpoint poll is 100 ms; cancel observed within the widened window — deterministic enough (task sleeps 10 s total).
- Straggler `Thread.sleep(250)` settle before the no-duplicate assert is adequate since the notification path is synchronous on task completion.
- Known flake `LifecycleControllerModuleTest.testConcurrentTransitionsHaveExactlyOneWinner` did NOT appear in the 894-test run.

## Findings

Blocking: none.

Non-blocking observations:

1. Import ordering nit — `LxCancellationTokenInt` (line 41) sits after `LxExecutionCycleInt` instead of alphabetically with the other `LxCancellation*` imports; `// own` section header is present but empty. Cosmetic only; sibling test files share the same looseness.
2. `InFlightProbe.enter()` CAS-max loop is correct but could be `accumulateAndGet`/`updateAndGet`-style; fine as-is, no change requested.
3. The straggler test leaves the 2500 ms task running on a pool worker until natural completion — but the test awaits `finishedLatch` (6 s) before ending, so no thread leaks across tests.
4. Environmental note for the record: in-repo full-suite runs are currently unsafe while sibling agents run `mvn clean verify` concurrently (observed 240 NoClassDefFoundError mid-run); implementer's isolated-copy workaround and post-sibling rerun both produced 894/0.

## Scope check

- No commits made (git log unchanged; step work is uncommitted as required).
- Step scope = NEW test file only + STATUS.md (gitignored pipeline state). No production files touched by this step — consistent with "no integration bugs surfaced"; the engine code under test was delivered by EXE-01..13.

## Recommendation

APPROVED. No further review pass required. Next: DOC-04 (execution docs + consumer examples) is unblocked — it depends on EXE-14.
