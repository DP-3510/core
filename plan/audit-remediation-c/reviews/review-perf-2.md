# Review — perf-2 (Engine drain & lifecycle state, F33/F36/F37-partial + review-perf-1 O1)

- Step: perf-2, stage: implementation review, round: 1
- Date: 2026-12-18
- Verdict: **APPROVED**

## Evidence inspected

- `git diff` of `core/src/main/java/io/github/dp3510/core/modules/perf/` (all 8 touched files: AdaptivePolicyEngineModule, GcControllerModule, GcMonitorModule, MemoryAllocationProbeInt, MemoryManagerModule, MemoryScopeRegistry, PerfCoordinatorModule, PerfMetricsRegistryModule).
- New/changed tests: AdaptivePolicyEngineModuleTest (`testStopDrainsInFlightTickAndRejectsStartDuringDrain`), GcControllerModuleTest (`testStartRejectedWhileStopDrainIsOutstanding`, `testStopSurfacesUnregisterFailure`, per-bean register/unregister tests), MemoryManagerModuleTest (`testStartRejectedWhileStopDrainIsOutstanding`, `testScopeRegistryRemoveScopeAndClearScopesBoundRetention`, `testModuleScopeRetentionPassthroughs`), PerfCoordinatorModuleTest (`testStartRejectedWhileStopDrainIsOutstanding`, `testInFlightStartDoesNotRepublishActiveDuringStop`, `testStopPropagatesEngineStopFailureAndStopsTheRest`, `testStartPropagatesEngineStartFailureAndRetriesOnNextStart`, `testRebuildAbortsWhenPreviousCoordinatorStopFails`, `testConcurrentStartCallsStartEachEngineExactlyOnce`), PerfMetricsRegistryModuleTest (`testStartRejectedWhileStopDrainIsOutstanding`).
- Reviewer-run: `mvn -B -ntp -f core/pom.xml test -Dtest='*Perf*Test,*Gc*Test,*Memory*Test,*Adaptive*Test' -DfailIfNoTests=false` → first run 1 error (`NoClassDefFoundError AdaptivePolicyEngineModuleTest$1`, transient incremental-compile noise from concurrent agents); retry → **BUILD SUCCESS, 175 tests, 0 failures, 0 errors**.

## Findings by severity

No blocking findings.

## Concurrency analysis (per assignment)

1. **STOPPING tri-state — all 5 classes verified.** In each of AdaptivePolicyEngineModule, MemoryManagerModule, GcControllerModule, PerfMetricsRegistryModule, PerfCoordinatorModule: `STOPPING` is `volatile`, set inside `LIFECYCLE_LOCK` in `stop()` only after the ACTIVE check passes, and cleared in a `finally` under `LIFECYCLE_LOCK` on every path (the inner try wraps only the drain; drain helpers catch their own exceptions; an exception escaping still hits `finally` then the outer `catch`). `start()` rejection is checked under the same `LIFECYCLE_LOCK`. No stuck-true path: `STOPPING` is only set when `ACTIVE` was true, and the `finally` is unconditional. Second `stop()` during a drain is rejected in the coordinator (explicit `STOPPING` check) and reports "not active" in the engines — both tested.
2. **Coordinator lock ordering — no deadlock.** `ENGINE_CALL_LOCK` is never acquired while holding `LIFECYCLE_LOCK` (phase-1 lock is released before the SPI loops; inner `LIFECYCLE_LOCK` acquisitions at PerfCoordinatorModule.java:213,223,187 happen either outside or INSIDE `ENGINE_CALL_LOCK`, i.e. consistent ENGINE→LIFECYCLE order; `stop()`'s `finally` re-acquires `LIFECYCLE_LOCK` only after `ENGINE_CALL_LOCK` is released). Engine SPI calls run under `ENGINE_CALL_LOCK` only; a same-thread re-entrant coordinator call would see `STOPPING`/reservations and reject safely; a different-thread callback blocks only for the duration of one engine call.
3. **O1 race closed.** `ACTIVE` republish and `STARTED_ENGINES` re-track happen only under `LIFECYCLE_LOCK` guarded by `!STOPPING` (lines 223–247); the stop snapshot (line 273) contains every reserved engine, so an in-flight start's engines are still drained. Verified by `testInFlightStartDoesNotRepublishActiveDuringStop` (latch-gated, asserts exactly-once start/stop per engine and `isActive()==false`). `enginesToStart.isEmpty()` correctly skips `ENGINE_CALL_LOCK` and republishes `ACTIVE` only when `!STOPPING`.
4. **AdaptivePolicy drain (F33).** `shutdownEngineScheduler`/`awaitSchedulerTermination` (lines ~505–540) are a faithful copy of the sibling pattern (GcControllerModule:393+, MemoryManagerModule:613+, PerfMetricsRegistryModule:1004+): `shutdown()` → 1000 ms drain await → WARNING + `shutdownNow()` → 1000 ms force await; `InterruptedException` restores the interrupt flag and calls `shutdownNow()`. `engineTick()` checks `ACTIVE` at entry (line 252); the residual — a tick already past the check, or one ignoring interrupts, may outlive the bounded wait — is explicitly documented in the class header comment.
5. **F37.** `MemoryScopeRegistry.removeScope` rejects null/empty, unknown, and still-OPEN scopes (open check before removal keeps `openScopeCount`/`peakConcurrentScopes` consistent); `clearScopes` removes only CLOSED samples and keeps OPEN ones; both construct `ProcessingResult`s outside `REGISTRY_LOCK` (T-0002 honored). `MemoryManagerModule` passthroughs delegate and wrap exceptions per convention. `MemoryAllocationProbeInt` javadoc now documents the inside-`REGISTRY_LOCK` non-blocking contract.

## Non-blocking observations

- O-a: Narrow coordinator race residue — if `start()` has reserved engines (added to `STARTED_ENGINES` + `enginesToStart` under `LIFECYCLE_LOCK`) but not yet run the SPI loop, and `stop()` wins `ENGINE_CALL_LOCK` first, `engine.stop()` on never-started engines returns "not active" → coordinator `stop()` reports ERROR "stopped with one or more engine failures" while the concurrent `start()` then succeeds and leaves engines running with `ACTIVE=true`. Symmetrically, an in-flight `start()` can return SUCCESS after the drain stopped its engines (the new test asserts exactly this). Both outcomes are consistent end-states and honestly reported; requires concurrent start+stop. Document for docs-1 if lifecycle semantics are documented there.
- O-b: `LxMemoryManagementInt` does NOT declare `removeScope`/`clearScopes` — they exist only on the concrete `MemoryManagerModule`. This is the BC-safe choice (adding to the interface would break external implementers), but production callers must hold the concrete module; flag for docs-1.
- O-c: `MemoryScopeRegistry.clearScopes` uses an enhanced-for over `entrySet()` (line 218). The style rule prefers indexed loops, but identical map-iteration idiom already exists in this package (GcMonitorModule:437,467; AdaptivePolicyEngineModule:419) — consistent with local convention; not blocking.
- O-d: Package-private `isStopping()` test seams on all 5 classes — documented as test seams, not contract; acceptable.

## Verification evidence produced by this reviewer

- Maven test run above: 175 tests, 0 failures (retry after one transient `NoClassDefFoundError` caused by concurrent-agent compilation noise).

## Recommendation

Approve. No re-review required unless a blocking finding is raised against the observations above (none rise to that level).
