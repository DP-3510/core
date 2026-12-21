# Review: hard-C — perf/tools resources hardening (B-STOP-NO-AWAIT, B-NO-RSS-METRIC, B-SCOPE-REGISTRY-LEAK)

**Verdict: APPROVED** — all three claimed changes verified in source; targeted and full suites green (1211/0). Minor nits and one out-of-lane residual noted below; none blocking.

## Scope reviewed

- `core/src/main/java/io/github/dp3510/core/modules/perf/PerfMetricsRegistryModule.java` (bounded sampler shutdown :220-222, helpers :971-1005, `fetchProcessRssBytes` :955-966, RSS wiring :625)
- `core/src/main/java/io/github/dp3510/core/tools/performance/PerformanceMonitorModule.java` (bounded refresh shutdown :319, helpers :327-362)
- `core/src/main/java/io/github/dp3510/core/tools/performance/PerformanceMetrics.java` (`PROCESS_RSS_BYTES` :55, capture in both ctors :124/:187, `captureProcessRssBytes` :236-249)
- `core/src/main/java/io/github/dp3510/core/modules/perf/models/PerfSample.java` (`processRssBytes` field/ctor/getter/toString)
- `core/src/main/java/io/github/dp3510/core/modules/perf/MemoryScopeRegistry.java` (Javadoc :17-29)
- Tests: `PerfMetricsRegistryModuleTest` (+224), `PerformanceMonitorModuleTest` (+104), `PerformanceMetricsTest` (+10)
- Reference: `ExecutionWorkerPoolModule.shutdown` (:243-272)

## 1. B-STOP-NO-AWAIT — PASS

- **Ordering**: both sites now run `shutdown()` → `awaitTermination(1000ms)` → on timeout WARNING + `shutdownNow()` → second bounded `awaitTermination(1000ms)`. Constants `SCHEDULER_SHUTDOWN_DRAIN_MS`/`SCHEDULER_SHUTDOWN_FORCE_AWAIT_MS` = 1000 ms each in both modules. Mirrors `ExecutionWorkerPoolModule.shutdown` (:250-258) faithfully.
- **InterruptedException**: handled inside `awaitSchedulerTermination` — restores the interrupt flag via `Thread.currentThread().interrupt()`, calls `shutdownNow()`, returns `false`. The caller then logs WARNING, calls `shutdownNow()` again (idempotent no-op) and enters a second await; because the interrupt flag is still set, `awaitTermination` throws `InterruptedException` immediately (`lockInterruptibly`), which is caught again — so the interrupt path exits in ~0 ms, fully bounded, flag preserved. No thread is left un-interrupted; no unbounded wait remains on any path.
- **Prior semantics preserved**: `PerfMetricsRegistryModule.stop()` still guards on `ACTIVE` under `LIFECYCLE_LOCK` and returns `ProcessingResult` (:208-231); `PerformanceMonitorModule.stopMonitorInternal()` still guards on `active` under `MONITOR_LOCK` and returns `boolean` (:301-324). Idempotent re-stop behavior unchanged.
- **Nit (non-blocking)**: on the interrupt path the WARNING says "did not drain within [1000] ms" although the real cause was interruption — mildly misleading log text only.

## 2. B-NO-RSS-METRIC — PASS with one minor gap

- **instanceof guard**: `fetchProcessRssBytes` (registry :955-966) and `captureProcessRssBytes` (PerformanceMetrics :236-249) both guard `instanceof com.sun.management.OperatingSystemMXBean` before casting; a plain `java.lang.management.OperatingSystemMXBean` (non-HotSpot shape) or `null` degrades to `-1`. Verified `getCommittedVirtualMemorySize()` exists on the `com.sun.management.OperatingSystemMXBean` interface on this JDK 21 (`javap` → `public abstract long getCommittedVirtualMemorySize()`).
- **Sentinel**: `-1L` consistent with the pre-existing `UNAVAILABLE` (:76) and `UNAVAILABLE_BYTES` (:23) conventions; documented as "committed virtual memory size … closest portable reading to process RSS" — honest proxy naming.
- **Perf cost**: one native call per sample tick (default 1 s) plus once per `PerformanceMetrics.capture()` — negligible.
- **Minor gap (non-blocking)**: the new metric has **no operator-visible surface**. `PROCESS_RSS_BYTES` is populated on `PerformanceMetrics` but is not rendered by `PerformanceLineBuilderModule` (footer, :87-115) nor listed in `PerfStatsCommand`'s System rows (:106-110) or LATEST_SAMPLE rows (:186-224); `PerfMetricsPersistenceModule.buildSampleLine` (:325-350) does not write `processRss` either. The metric is reachable only programmatically via `PerfSample.getProcessRssBytes()` / `PerformanceMetrics.PROCESS_RSS_BYTES`. The audit item ("consider OS-level metric … additive") is arguably satisfied, but the stated motivation — container OOM-kill visibility — is not observable through `$ perf-stats` or the session file. Recommend a follow-up to surface it in the System stats rows and/or the persisted sample line.

## 3. B-SCOPE-REGISTRY-LEAK — PASS (document-only, accurate)

- Grep confirms `MemoryScopeRegistry.beginScope` has no production caller: only the contract surface `MemoryManagerModule.beginScope` (:228-233) and `PerfMetricsFacade.beginScope` (:205-215) delegate to it, and nothing in `src/main` invokes those. `TempResourceRegistry` reads only `isScopeOpen`/`fetchScopeSample`. Javadoc (:17-29) accurately states cumulative-by-design retention, no removal API, and the requirement that a `removeScope`/`clearScopes` API accompany the first real caller.

## 4. Tests — PASS (deterministic)

- `testStopInterruptsHungSamplerTickAndDrainsScheduler` (PerfMetricsRegistryModuleTest): `Proxy` `com.sun.management.OperatingSystemMXBean` parks `getSystemLoadAverage` on a `CountDownLatch(1).await()` — interruptible, released by `shutdownNow`. Entry is latch-synchronized (`tickEntered.await(5000)`); thread-count assertions poll `countNamedThreadsAlive` against a pre-test baseline — no fixed sleeps for synchronization. Worst-case stop ~2 s vs asserted `<15000` ms.
- `testStopInterruptsHungRefreshTickAndDrainsScheduler` (PerformanceMonitorModuleTest): `GatedLineBuilder` parks the refresh tick the same way; same baseline-count pattern.
- RSS tests: canned-value proxy (`4321L`), plain anonymous `OperatingSystemMXBean` (with `getObjectName()` — needed for the interface), `-1` assertion. Deterministic.
- **Nit (non-blocking)**: `isNamedThreadAlive` helper (PerfMetricsRegistryModuleTest :579-588) is defined but never called — dead test code.

## Residual outside hard-C's lane — CONFIRMED STILL UNFIXED

- `core/src/main/java/io/github/dp3510/core/modules/perf/MemoryManagerModule.java:160` still calls bare `schedulerSnapshot.shutdown()` in `stop()` with no `awaitTermination`/`shutdownNow` — the same B-STOP-NO-AWAIT gap the lane fixed in the two sibling modules. Left for its owning lane; recommend a follow-up item.

## Verification runs (this worktree)

- `mvn -B -ntp -f core/pom.xml test -Dtest='*Performance*,*Perf*,*Memory*'` → first attempt: **Tests run: 120, Failures: 0, Errors: 0** but BUILD FAILURE at JaCoCo report (`EOFException` — known sibling-worktree `target/` flake); retry → **BUILD SUCCESS**, 120/0.
- `mvn -B -ntp -f core/pom.xml test` (full suite) → **BUILD SUCCESS, Tests run: 1211, Failures: 0, Errors: 0, Skipped: 0** (47.4 s). No `NoClassDefFoundError` flake this run.

## Findings summary

1. **[minor]** `PROCESS_RSS_BYTES` has no display/persistence surface — not in footer, `$ perf-stats` System rows, or the persisted sample line; only programmatic access. Follow-up recommended.
2. **[nit]** Interrupt path logs "did not drain within [1000] ms" — slightly misleading message.
3. **[nit]** Unused `isNamedThreadAlive` helper in `PerfMetricsRegistryModuleTest`.
4. **[residual/out-of-lane]** `MemoryManagerModule.java:160` bare `shutdown()` gap still unfixed — needs its own follow-up.
