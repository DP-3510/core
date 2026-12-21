# PERF-09 review — display integration (PerformanceMonitor/PerfStatsCommand read from registry)

- Step: PERF-09
- Stage: implementation, review round 1
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

Files read in full:

- `core/src/main/java/io/github/dp3510/core/tools/performance/PerformanceMetrics.java` (239 lines)
- `core/src/main/java/io/github/dp3510/core/tools/performance/PerformanceLineBuilderModule.java` (257 lines)
- `core/src/main/java/io/github/dp3510/core/tools/performance/PerformanceMonitorModule.java` (352 lines)
- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/status/PerfStatsCommand.java` (522 lines)
- `core/src/main/java/io/github/dp3510/core/tools/Output.java` (formatTable/formatTableCell/printTable/printSection)
- `core/src/main/java/io/github/dp3510/core/interfaces/LxPerfMetricsInt.java`, `LxGcMonitoringInt.java`, `LxAdaptivePolicyInt.java`
- `core/src/main/java/io/github/dp3510/core/modules/perf/PerfMetricsRegistryModule.java` (query API surface), `MemoryCaptureModule.java`, `MemorySample.java`, `WorkloadMetricSnapshot.java`, `GcStatsSnapshot.java`, `BufferPoolSample.java`
- `core/src/main/java/io/github/dp3510/core/core/ModuleManagerModule.java` (getModule/storeModule/removeModule), `ModuleManager.java` (static facade), `builders/ModuleBuilderControllerModule.java` (perf engine registration under interface keys)
- Tests: `PerformanceMetricsTest` (5 @Test), `PerformanceLineBuilderModuleTest` (11), `PerformanceMonitorModuleTest` (14), `PerfStatsCommandTest` (6)
- Plan: `sections/09-perf-monitoring-integration.md` §3 + PERF-09 step block; `STATUS.md` PERF-09 row + implementer notes (5 judgment calls)

Reviewer-produced verification (own evidence, not reused):

- `git status`/`git log`: HEAD `295d4cd` unchanged, no commits; working tree is the whole uncommitted 2.0.0-beta-01 refactor — PERF-09 files are within declared scope (`tools/performance/`, `terminal/available_commands/status/PerfStatsCommand.java`, tests, STATUS.md).
- `mvn -B -ntp -f core/pom.xml test -Dtest='PerformanceMetricsTest,PerformanceLineBuilderModuleTest,PerformanceMonitorModuleTest,PerfStatsCommandTest'` → **36/36 green**, BUILD SUCCESS.
- `mvn -B -ntp -f core/pom.xml clean verify` → **868 tests, 1 failure** = `LifecycleControllerModuleTest.testConcurrentTransitionsHaveExactlyOneWinner` (known timing flake, assignment-documented); same test standalone → **8/8 green**. The clean verify also proves the mid-step "Unresolved compilation problem" javac artifact is gone — full compile is clean.

## Acceptance criteria check (sections/09 PERF-09 block)

1. **Footer renders new segments width-safely; existing tests updated/green** — PASS. `[alloc <rate>/s]` + `[direct <bytes>]` segments added after `[nonheap]` (`PerformanceLineBuilderModule.java:107-108`); `assembleColoredText` truncates each segment at the visible-width budget and `plainText` is hard-truncated to `terminalWidth` (`:60-70, 152-169`) — width-safe by the existing mechanism. `formatAllocationRateText` human-suffixes B/K/M/G per second, `n/a` on negative/NaN (`:210-226`); `formatBytesText` renders `-1` as `n/a` (`:195-196`).
2. **`$ prf-stats` one-shot section shows perf-module state when active, graceful MISSING rows when not** — PASS. `PerfStatsCommand.printStatsSection` (`:77-131`) is console-free: `processing()` already falls back to it when no interactive console (`:40-43`); `AllStatusCommand:22` calls the same method so `$ all-stats` inherits. All four lookups degrade: registry MISSING (`:174-177`), INACTIVE early-return (`:181-183`), non-registry impl → `LATEST_SAMPLE=UNSUPPORTED` (`:184-187`), no sample → `NONE` (`:192-195`); GC/adaptive → `MISSING`/`INACTIVE`/`UNAVAILABLE`/`NONE` rows (`:237-241, 274-278, 281-284, 293-296`). Verified by `testPrintStatsSectionDegradesToMissingRowsWithoutPerfEngines` (all four typed modules removed → MISSING/UNAVAILABLE output asserted).
3. **Headless `printStatsSection` unaffected by console absence** — PASS. The method touches only `ModuleManager` typed lookups + `Output.print*`; no `Terminal`/`ConsoleController` fetch on this path (console check lives only in `processing()`).
4. **`mvn clean verify` green** — PASS modulo the documented `LifecycleControllerModuleTest` flake (reproduced: fails in-suite, 8/8 standalone — identical signature to prior steps' notes).

## Independent verification of claimed details

- **PerformanceMetrics extension** — confirmed: `UNAVAILABLE_BYTES=-1L`/`UNAVAILABLE_RATE=-1.0` (`:23-24`); `DIRECT_BUFFER_USED_BYTES` summed across all `BufferPoolMXBean`s with try/catch → `-1` (`:207-229`), semantics identical to `MemoryCaptureModule`'s direct-buffer sum (`MemoryCaptureModule.java:88-117`, same `-1` sentinel); `ALLOCATION_RATE_BYTES_PER_SEC=UNAVAILABLE_RATE` on plain capture (honest — a single snapshot cannot derive a rate). `fromPerfSample` (`:195-202`): null → `capture()`; private `PerfSample` ctor (`:129-185`) null-`MemorySample` → heap group zeroed (`HEAP_MAX_BYTES=0` → builder `n/a` path at `PerformanceLineBuilderModule.java:97-100`), direct/alloc → UNAVAILABLE constants; `START_TIME_MS = max(0, capturedAt−uptime)` (`:174-177`). No NPE path.
- **PerformanceMonitorModule.captureMetrics()** (`:200-223`) — confirmed: quiet `ModuleManager.getModule(LxPerfMetricsInt.class)` → `instanceof PerfMetricsRegistryModule` gate (short-circuit safe on null) → `isActive()` → `fetchLatestSample()` null/success/data triple-check → `fromPerfSample`; every failure path returns `PerformanceMetrics.capture()` inside try/catch. Used by both `refreshTick` (`:172`) and `fetchMetricsRow` (`:151`).
- **instanceof bridge (deviation #1)** — ACCEPTED. `LxPerfMetricsInt` is the frozen PERF-02/07 contract (record* methods + `isActive()` only); the snapshot query API is deliberately module-class public on `PerfMetricsRegistryModule` (`fetchLatestSample:347`, `fetchSampleHistory:361`, `fetchAllSeriesSnapshots:400`). A future `NullPerfMetrics` (PERF-10) cannot satisfy `instanceof` → degrades to `capture()` in the monitor and MISSING/UNSUPPORTED/UNAVAILABLE rows in stats. No NPE, no behavioral break — the bridge is the only workable reading until PERF-10 decides whether the query API joins the interface. Recommend PERF-10 either keep `NullPerfMetrics.isActive()` false or revisit.
- **No new `$` command (deviation #2)** — CONFIRMED. `grep` shows only pre-existing `$ prf-stats`/`$ all-stats` help entries (`HelpCommand.java:34,43`); no new command registration. §3 explicitly leaves per-workload-table naming an open question owned by REN-04/section-14 — folding the table into `printStatsSection` is a legitimate resolution.
- **Workload table** — CONFIRMED: 12 headers (`:343-355`), `Output.printTable` 3-arg overload per convention (`Output.java:102-108`), cap `MAX_WORKLOAD_TABLE_ROWS=25` with `...`/`+N more` row in the STATE column (`:357-370`); null cells safe via `formatTableCell` null→`" "` (`Output.java:768-769`); outcome counts summed null-safely (`:402-417`); model getters verified non-null (`WorkloadMetricSnapshot` maps are unmodifiable-wrapped, `:89-90`).
- **Sibling live readings** — `LxGcMonitoringInt.fetchGcStatsSnapshot` / `LxAdaptivePolicyInt.fetchActiveDirectives(null)` signatures verified (`LxGcMonitoringInt.java:18`, `LxAdaptivePolicyInt.java:19`); `GcStatsSnapshot` collections/recentEvents/maps all null-safe (`GcStatsSnapshot.java:48-55`). Engines register under interface keys in `ModuleBuilderControllerModule.assemblePerfModuleWithResult` (`:147-175`) — the same `ModuleManager.getModule(Class)` path the command uses.
- **Scope/no-commit** — HEAD `295d4cd` unchanged; no new files outside tools/performance + status command + tests + plan docs.

## Findings

Blocking: none.

Non-blocking observations:

1. `PerfStatsCommand.printStatsSection` builds its "Performance" section from `PerformanceMetrics.capture()` (`:79`), not the registry-aware path — so `ALLOCATION_RATE_BYTES_PER_SEC` always prints the raw `-1.0` sentinel there even when the registry holds a real rate (the formatted rate does appear in the "Perf module" section). Cosmetic redundancy, not a correctness defect; a follow-up could route the section snapshot through `fromPerfSample(fetchLatestSample)` for consistency.
2. `buildMetricsRegistryRows` calls `ModuleManager.getModule` twice per print (once directly `:171`, once via `resolveMetricsRegistry` `:172`) and `printWorkloadMetricsTable` resolves again (`:321-322`) — trivial duplicate lookups, harmless.
3. `DIRECT_BUFFER_*` naming sums direct+mapped pools (same in `MemoryCaptureModule` and `PerformanceMetrics.captureDirectBufferUsedBytes`) — consistent semantics, pre-existing naming quirk, not introduced here.
4. Workload-table cell redaction (`redactSensitiveCells=true`) could theoretically redact a scopeKey containing "token"/"secret"-like substrings — edge case, acceptable.

## Deviations accepted

All five judgment calls in the implementer notes accepted: (a) no `$ prf-workloads` — open question legitimately resolved by folding into existing stats output; (b) per-pool breakdown in section rows not the footer — width-correct; (c) non-registry `LxPerfMetricsInt` impls degrade gracefully — flagged for PERF-10; (d) memory/pressure via embedded `PerfSample.MemorySample` — no duplicate live pull; (e) no progress bars — instant display output, correct per the progress-bars rule (no observable long-running action).

## Follow-up for orchestrator

- PERF-10 (in flight): when `NullPerfMetrics` lands, confirm `isActive()` semantics so the stats section shows a sensible state (INACTIVE or MISSING rather than ACTIVE+UNSUPPORTED). Optionally promote the snapshot query API onto `LxPerfMetricsInt` to retire the `instanceof` bridge.
- No further review pass required for PERF-09.
