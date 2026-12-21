# Artifact: verify-perf-lifecycle — findings F32–F37

## 1. Mandate and scope

Verify audit findings F32–F37 (perf-module lifecycle, all P1) against actual code in `core/src/main/java/io/github/dp3510/core/modules/perf/` and `core/src/main/java/io/github/dp3510/core/builders/ModuleBuilderControllerModule.java`. All file:line refs are dev working tree.

## 2. Findings

### F32 — External SPI calls under `LIFECYCLE_LOCK` in PerfCoordinatorModule — CONFIRMED

- `PerfCoordinatorModule.java`: `start()` `synchronized(LIFECYCLE_LOCK)` at :103; `((LxStartableInt) engine).start()` inside lock at :125. `stop()` lock at :150; `engine.stop()` inside at :158.
- Engines resolved live via `ModuleManager.getModule(...)` (:75–98, fetchEngine :173–183) — consumer-supplied `LxPerfModuleInt` engines possible; blocking/re-entrant engine stop holds LIFECYCLE_LOCK for whole call.
- `stop()` also ignores each engine's stop() result (:158 discards ProcessingResult) and always returns success (:164) — fold into same step.
- Fix sketch: snapshot STARTED_ENGINES into local list, flip ACTIVE/STARTED_ENGINES under lock; invoke engine.stop() OUTSIDE synchronized (same pattern GcControllerModule.stop() :159–173 already uses). start(): collect engines under lock, start outside, add successes back. No signature change → no BC.

### F33 — AdaptivePolicyEngineModule.stop() never awaits in-flight tick — CONFIRMED

- `AdaptivePolicyEngineModule.java` stop() :129–150: ACTIVE=false + null scheduler inside lock (:137–139), then only `schedulerSnapshot.shutdown()` at :143. No awaitTermination/shutdownNow.
- engineTick() (:212–265) checks ACTIVE at :214 then calls memoryManagement.fetchLatestSample(), gcMonitoring.fetchGcStatsSnapshot(), ENGINE.evaluate(...), pushDirective(...) (consumer SPI :360) — potentially slow. stop() returns success (:145) while tick still mutates DIRECTIVE_REGISTRY.
- Contrast: GcControllerModule (:356–386 shutdownControllerScheduler/awaitSchedulerTermination, consts :48–49) and MemoryManagerModule (:558–588, consts :55–56) already implement bounded-drain (shutdown → awaitTermination(1000) → shutdownNow → awaitTermination(1000)). AdaptivePolicy is the outlier.
- Fix sketch: copy the existing bounded-drain helper pattern verbatim into AdaptivePolicyEngineModule. No BC.

### F34 — Perf rebuild ignores `existingPerfModule.stop()` result — CONFIRMED

- `ModuleBuilderControllerModule.assemblePerfModuleWithResult()` :180–183: `existingPerfModule.stop();` result discarded.
- Worse: four new engine instances swapped into typed-module slots via upsertTypedModule/replaceModule (:149–178) BEFORE old coordinator stopped. If old stop fails or engine stop leaves scheduler alive (F33), old+new schedulers run simultaneously, no error surfaced.
- Fix sketch: capture `ProcessingResult<Boolean> existingStopResult`; on !getSuccess() return ProcessingResult.error(..."previous perf coordinator was not stopped"); consider stopping old coordinator BEFORE registering replacements. No BC.

### F35 — GcMonitorModule.unregisterNotifications() aborts on first exception — CONFIRMED

- `GcMonitorModule.java` unregisterNotifications() :130–147: single try around whole for-loop — one ListenerNotFoundException/RuntimeException on bean i exits loop, beans i+1..n keep listener (JVM-level leak; notifications keep firing after "shutdown").
- Caller `GcControllerModule.stop()` :170 discards returned ProcessingResult — partial-removal failure never propagated.
- registerNotifications() (:102–128) same structural issue (audit scoped removal only).
- Fix sketch: per-bean try/catch inside loop, count failures, continue; return ProcessingResult.error on any failure; GcControllerModule.stop() checks result. No BC.

### F36 — ACTIVE=false published before scheduler termination; start-during-stop → second scheduler — CONFIRMED (bounded window)

- All four engines: inside LIFECYCLE_LOCK set ACTIVE=false + null scheduler; outside lock shut snapshot down. start() re-acquires lock, sees ACTIVE==false, creates fresh scheduler while old drain/shutdownNow still in progress.
- MemoryManagerModule: flag :156, drain :161–162 + :558–588 (~2s worst; old in-flight sampleTick gates on ACTIVE :405 — new start sets ACTIVE=true so old tick can overlap new scheduler's ticks → real overlap).
- AdaptivePolicyEngineModule: flag :137, bare shutdown() :143 — unbounded window for long tick (combines F33).
- GcControllerModule: flag :165, bounded drain :172–173/:356–386.
- PerfMetricsRegistryModule: flag :214, bounded drain :219–220 + PERSISTENCE.stop() :224 — old in-flight sampleTick can race PERSISTENCE.stop()/flushIfDue.
- PerfCoordinatorModule sets ACTIVE under its lock (:135/:162) but holds lock across engine calls (F32) — its flag defect is separable via F32 fix.
- Fix sketch: STOPPING tri-state (volatile boolean STOPPING set under LIFECYCLE_LOCK while ACTIVE stays true until drain completes; start() rejects while STOPPING) in all four engines + coordinator. Honest invariant: "start() may not proceed while a stop drain is outstanding" (fail start WARNING) — cannot guarantee zero tick overlap without blocking stop indefinitely; document semantic. Internal-only → no BC.

### F37 — MemoryScopeRegistry retention PARTIALLY-CONFIRMED; SPI under REGISTRY_LOCK CONFIRMED

- `MemoryScopeRegistry.java`: SCOPES (LinkedHashMap :35) only put (:93)/get — endScope (:117–153) marks closed, never removes; no removal API → unbounded growth. BUT class comment (:20–28) documents deliberate: beginScope has no production caller today; comment prescribes bounded retention API "when a production beginScope caller appears". Defect real but DORMANT.
- ALLOCATION_PROBE.fetchAllocatedBytes(threadId) called inside synchronized(REGISTRY_LOCK) at :97 (beginScope) and :137 (endScope). MemoryAllocationProbeInt is public SPI injectable via MemoryManagerModule ctor (:95); blocking probe stalls all scope ops. Comment :78–80 acknowledges in-lock read as deliberate for consistent bracket.
- Fix sketch: retention — add removeScope/clearScopes API (BC-safe addition) but auto-eviction changes fetchScopeAllocatedBytes semantics → user decision (document-only disposition defensible while dormant). Probe-under-lock — bracket must stay atomic; document probe contract "must return quickly, non-blocking". Disposition = user decision.

## 3. Implementation implications

- One shared pattern fixes F33+F36: bounded-drain helper into AdaptivePolicyEngineModule + STOPPING tri-state in all four engines + coordinator. Concurrency tests mandatory (jcstress where repo has them).
- F32 = move SPI calls out of LIFECYCLE_LOCK in PerfCoordinatorModule + honor per-engine stop() results.
- F34 = two-line fix + optional reorder in ModuleBuilderControllerModule.
- F35 = per-bean try/catch + result check in GcControllerModule.stop().
- F37: retention dormant-by-design (user decision); probe-under-lock needs contract doc or accept.
- All internal-behavior fixes; no public signature changes except optional removeScope/clearScopes (BC-safe addition).

## 4. Contradictions / open questions

- F37 retention and probe-under-lock are documented deliberate choices; audit treats as defects → explicit user disposition needed (BC veto if auto-eviction proposed).
- F36 "old+new run simultaneously" cannot be fully eliminated for in-flight tick — only start-during-stop window closes. Define guarantee precisely.
- PerfCoordinatorModule.stop() silently drops engine stop failures (:158) — adjacent defect folded into F32 step.
