# Review — perf-1 (round 1)

- Step: `perf-1` — Perf coordinator/builder/GC fixes (F32, F34, F35)
- Stage: implementation review
- Review round: 1
- Date: 2026-12-18
- Reviewer: independent reviewer agent (did not implement)

## Verdict: CHANGES_REQUESTED

All functional claims verified against the diff and all targeted tests pass, but the step ships new lock/shared-state concurrency logic (the `STARTED_ENGINES` up-front reservation) with zero concurrency coverage, violating the plan's mandatory invariant (PLAN.md §3: "Concurrency tests mandatory for lock/shared-state changes"). One blocking finding; everything else verified clean.

## Evidence inspected

- `git diff` of all four production files (uncommitted, branch `dev`):
  - `core/src/main/java/io/github/dp3510/core/modules/perf/PerfCoordinatorModule.java`
  - `core/src/main/java/io/github/dp3510/core/builders/ModuleBuilderControllerModule.java`
  - `core/src/main/java/io/github/dp3510/core/modules/perf/GcMonitorModule.java`
  - `core/src/main/java/io/github/dp3510/core/modules/perf/GcControllerModule.java`
- Full reads of `PerfCoordinatorModule.java`, `ModuleBuilderControllerModule.java`, `GcMonitorModule.java`, `GcControllerModule.java` (post-change).
- Test diffs: `PerfCoordinatorModuleTest.java`, `GcControllerModuleTest.java`. Note: `ModuleBuilderControllerModuleTest.java` is **unmodified** (tracked since `384e1b9`); the rebuild-abort test actually lives in `PerfCoordinatorModuleTest.testRebuildAbortsWhenPreviousCoordinatorStopFails` — implementer claim of tests "in ModuleBuilderControllerModuleTest" is inaccurate but coverage exists.
- Callers: `CoreStarterModule.java:260` (assemble during bootstrap), `ShutdownControllerModule.java:159-164` (perfModule.stop() during shutdown) — lifecycle calls are effectively single-threaded in the current call graph.
- `ModuleManager.getModule` (`ModuleManager.java:476-478`) → `RegistryManagerModule` `REGISTRIES_LOCK`; registry reads under `LIFECYCLE_LOCK` acquire `REGISTRIES_LOCK` (ordering LIFECYCLE_LOCK → REGISTRIES_LOCK). No reverse path found (registry ops never call perf lifecycle), so no deadlock cycle; research doc explicitly sanctioned "collect engines under lock".
- Plan/evidence: `plan/audit-remediation-c/PLAN.md` (step table line 61-63, constraints §3), `research/verify-perf-lifecycle.md` (F32/F34/F35 fix sketches).
- Reviewer-run verification: `mvn -B -ntp -f core/pom.xml test -Dtest='PerfCoordinatorModuleTest,GcControllerModuleTest,GcMonitorModuleTest,ModuleBuilderControllerModuleTest' -DfailIfNoTests=false` → **BUILD SUCCESS, Tests run: 40, Failures: 0, Errors: 0** (PerfCoordinatorModuleTest 12, GcControllerModuleTest 24, ModuleBuilderControllerModuleTest 4). `GcMonitorModuleTest` does not exist; GC-monitor coverage is inside `GcControllerModuleTest` — acceptable.

## Acceptance criteria check

1. **No consumer SPI inside LIFECYCLE_LOCK — PASS.** `start()`: lock section (lines 111-137) contains only `fetchEngine`/`isEngineEnabled` registry reads, `STARTED_ENGINES` bookkeeping; `((LxStartableInt) engine).start()` at line 153 runs outside. `stop()`: snapshot+clear+`ACTIVE=false` under lock (188-193); `engine.stop()` at line 206 outside. Per-engine `ProcessingResult` honored in both directions; stop returns ERROR when any engine fails (218-219) after stopping the rest; WARNING per failure (214).
2. **Rebuild aborts before engine swap — PASS.** `ModuleBuilderControllerModule.assemblePerfModuleWithResult` lines 142-149: old coordinator `stop()` moved to the top, null/failure → error return before any `upsertTypedModule`. This also fixes the deeper F34 defect: previously all four engine slots were swapped *before* `existingPerfModule.stop()`, so live-resolution stop() would have stopped the new never-started engines while old engines kept running. Test `testRebuildAbortsWhenPreviousCoordinatorStopFails` proves sentinel slots untouched.
3. **GC per-bean isolation + propagation — PASS.** `GcMonitorModule.unregisterNotifications` (145-178): per-bean try/catch inside loop, `failureCount`, continues past failures, ERROR result on partial failure. `registerNotifications` (102-140) got the same treatment (slight scope extension beyond F35's "removal only" note, but same structural defect — acceptable). `GcControllerModule.stop()` (170-178): unregister result checked; scheduler drain (`shutdownControllerScheduler`) always runs first regardless of unregister outcome — ordering is correct (listeners removed before drain completes; housekeeping tick only prunes the event ring and does not depend on notifications). Unregister is invoked unconditionally even when `PERF_GC_NOTIFICATION_ENABLED=false` skipped registration — `removeNotificationListener` on an absent listener is a no-op for standard emitters; pre-existing behavior.
4. **ProcessingResult discipline / style — PASS.** No `ProcessingResult` constructed inside `LIFECYCLE_LOCK` or `EVENT_LOCK`; all public methods wrapped in try/catch returning `ProcessingResult.error(LogStatus.EXCEPTION, ...)`; per-engine SPI exceptions caught and converted at the call site (start 152-157, stop 205-210); indexed for-loops, no streams/lambdas/var; `catch` on new line; `EngineStartRequest` holder follows UPPER_SNAKE field convention.

## Findings (blocking)

### B1 — No concurrency test for the new `STARTED_ENGINES` reservation logic

The entire correctness argument of the perf-1 `start()` rewrite is the up-front reservation (lines 131-135): "reserve the slot before the unlocked start() call so a concurrent start() cannot pick the same engine up twice". PLAN.md §3 mandates: "Concurrency tests mandatory for lock/shared-state changes." This change introduces precisely such shared-state logic and ships only single-threaded tests (`PerfCoordinatorModuleTest` has no `Thread`/`Executor`/latch usage — verified by grep). A regression that removes the reservation (or moves it outside the lock) would pass the entire current suite while reintroducing double engine start.

**Required:** add a concurrency test proving two concurrent `coordinator.start()` calls invoke each engine's `start()` exactly once (e.g., a `FakeEngine.start()` gated on a `CountDownLatch` so both coordinator calls overlap inside the unlocked section; assert per-engine start count == 1 and both results consistent). A start-vs-stop interleaving test is NOT required here — that semantic is owned by perf-2 (see O1).

## Non-blocking observations

- **O1 — start-vs-stop race window (deferred to perf-2, must not be lost).** New code admits an interleaving the old fully-locked version could not: `stop()` snapshots+clears `STARTED_ENGINES`/`ACTIVE=false` under the lock (188-193) while a concurrent `start()` is mid-flight in the unlocked engine-start loop; the in-flight `engine.start()` then runs concurrently with `engine.stop()` on the same instance, and the trailing `synchronized { ACTIVE = true; }` (170-172) can republish `ACTIVE=true` after stop. Two concurrent `start()` calls ARE safe (second sees reservations, skips). This is the coordinator-side instance of finding F36, which PLAN.md step `perf-2` explicitly owns ("STOPPING tri-state prevents start-during-drain in all engines+coordinator", line 68). Current call graph (bootstrap `CoreStarterModule:260`, shutdown `ShutdownControllerModule:159`) is single-threaded, so exposure is latent. **perf-2 must deliver the coordinator STOPPING guard + concurrency tests; orchestrator should verify it does.**
- **O2 — `ACTIVE=true` published even on partial start failure.** Line 170-172 sets `ACTIVE` unconditionally before the `allEnginesWereStarted` check (174); a coordinator that returns ERROR still reports `isActive()==true` with successfully-started engines in `STARTED_ENGINES`. Identical to pre-change semantics — noted for completeness, not a regression.
- **O3 — Failed-stop engines are not re-tracked.** `stop()` clears `STARTED_ENGINES` before invoking engine stops; an engine whose `stop()` fails is not re-added, so a later `start()` will call `engine.start()` on a possibly still-running engine. Same as pre-change behavior.
- **O4 — Re-entrant engine SPI.** Class comment acknowledges engines "may block or re-enter the coordinator". An engine `start()` that re-enters `coordinator.stop()` would see its own reservation in `STARTED_ENGINES` and get `stop()` called mid-start. Pathological; no guard exists or is required by the plan.
- **O5 — Implementer report inaccuracy.** Claim "Tests in ... ModuleBuilderControllerModuleTest" — that file is unmodified; the coverage is in `PerfCoordinatorModuleTest`. Cosmetic.
- **O6 — `fetchEngineName` best-effort naming.** Correctly degrades to `"UNKNOWN"` for swapped-out engines; called outside locks; fine.

## Re-review requirement

Yes — after B1 is addressed (concurrency test added and green), a focused re-review of the test only is sufficient; production code needs no further changes for this verdict.
