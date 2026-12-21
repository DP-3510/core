# PERF-05 review — GcControllerModule + GcMonitorModule

- Step: PERF-05 (implementation)
- Review round: 2 (round 1: CHANGES_REQUESTED)
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `plan/execution-management/sections/08-memory-gc-adaptive.md` §1.7, §2.1–2.4, §4, PERF-05 step block.
- `plan/execution-management/STATUS.md` PERF-05 row + implementer notes (2026-12-15 PERF-05 implementer notes).
- Implementation: `core/src/main/java/io/github/dp3510/core/modules/perf/GcControllerModule.java` (427 lines), `GcMonitorModule.java` (460 lines), `modules/perf/models/GcEventSummary.java`, `GcPauseKind.java`, `GcStatsSnapshot.java` (recentEvents ring), `ModuleBuilderControllerModule.java:129-169` (assemblePerfModuleWithResult upserts), `interfaces/LxGcMonitoringInt.java`, `PerfCoordinatorModule.java` (engine slot ENGINE_GC_MONITORING gated by PERF_GC_MONITOR_ENABLED), `modules/PerformanceTuningModule.java` (defaults), `modules/perf/GcControllerModuleTest.java` (17 tests).
- Commands run by reviewer: `git status`/`git log` (no commits; HEAD 295d4cd on `2.0.0-beta-01`); `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS, Tests run: 786, Failures: 0, Errors: 0, Skipped: 0** (~28 s, in-repo, reproduced independently).

## Verified independently

1. **Scope/git**: no commits; PERF-05 files are untracked additions inside the shared working tree (sibling steps in flight — turbulence expected). PERF-05-owned files match claimed scope: modules/perf GC classes + models + GcStatsSnapshot ring + ModuleBuilderControllerModule wiring + test + STATUS.md.
2. **Lifecycle**: `GcControllerModule implements LxGcMonitoringInt, LxStartableInt, LxStoppableInt` — satisfies the PERF-03 coordinator dispatch requirement (`PerfCoordinatorModule` starts it via `instanceof LxStartableInt` under engine slot 2, gated by `PERF_GC_MONITOR_ENABLED`, stopped in reverse order).
3. **Policy chain order** (`evaluateGcRequest`, GcControllerModule.java:187-251): PERF_EXPLICIT_GC_ENABLED gate → PERF_GC_AUTO_REQUEST_ENABLED (automatic only) → DisableExplicitGC flag → cooldown → max-per-window → automatic-trigger check. Matches §2.2. Cooldown uses `lastAllowedRequestTimeMillis`; window limit uses a pruned `ArrayDeque<Long>` of allowed times vs `PERF_GC_REQUEST_MAX_PER_WINDOW` within `resolveRequestWindowMs` = `PERF_MONITOR_INTERVAL_MS×60` floored at 60 s — a reasonable resolution of the §2.2 open question (live-interval variant with sane floor; documented in code).
4. **Dangerous defaults OFF**: `PerformanceTuningModule` defaults `PERF_EXPLICIT_GC_ENABLED=false`, `PERF_GC_AUTO_REQUEST_ENABLED=false` (verified lines 75, 80); `PERF_GC_MONITOR_ENABLED=true` (monitoring only, no GC requests). Confirmed by tests `testPolicyDeniesWhenExplicitGcDisabledByConfig` / `testPolicyDeniesAutomaticRequestWhenAutoRequestDisabled`.
5. **DisableExplicitGC honored**: flag resolved ctor-time via PERF-04a `LxMemoryManagementInt.isExplicitGcDisabled()` first, `MemoryManagerModule.detectDisableExplicitGc(RuntimeMXBean.getInputArguments())` fallback; WARNING once at construction; every request denied with reason.
6. **Triggers**: cleanupPoint != null OR heap% ≥ PERF_GC_AUTO_REQUEST_HEAP_PERCENT OR allocRate > 2×PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC; manual requests (automatic=false, no cleanup point) correctly skip the trigger check. "Sustained" spike delegated to caller — documented, acceptable per §2.2 ambiguity.
7. **System.gc()**: grep over `modules/perf/` — only comments mention `System.gc()`; the module returns allow/deny verdicts only. `$ gc` operator path untouched. PASS.
8. **GcMonitorModule**: registers `NotificationListener` on every `GarbageCollectorMXBean instanceof NotificationEmitter` (guarded; non-emitter/absent → WARNING once via `logEmitterAbsenceOnce`); handler parses `CompositeData → GarbageCollectionNotificationInfo → GcInfo` outside `EVENT_LOCK`, only bounded deque append inside it, no `ProcessingResult` under lock (T-0002 satisfied); bounded ring `HISTORY_CAPACITY = max(ring, window)` with eviction on append and housekeeping prune; `buildSnapshot` aggregates MXBean counters + rolling-window pause/reclaim stats + `recentEvents` slice.
9. **GcStatsSnapshot**: `recentEvents` added as defensive `Collections.unmodifiableList(new ArrayList<>(...))` — immutable, bounded by `EVENT_RING_CAPACITY` at the producer; constructor param appended (sole producer is GcMonitorModule). GcEventSummary/GcPauseKind immutable models match §2.3.
10. **Upsert ordering**: `assemblePerfModuleWithResult` upserts `MemoryManagerModule` (line 140-143) BEFORE `GcControllerModule` (line 149-152) so `resolveExplicitGcDisabled` sees the real memory engine flag; both before coordinator `start()`. Idempotent add-or-replace via `upsertTypedModule`.
11. **Tests**: 17 @Test methods covering config gates, auto-request gate, JVM flag, cooldown, max-per-window, trigger matrix (heap%/cleanupPoint/alloc-spike/mild-rate), null context, snapshot aggregation + ring eviction + empty-beans error, pause classification, reclaimed estimate, listener register/unregister lifecycle, wrong-type/bad-payload ignore, non-emitter degrade.
12. **Style**: DP-3510 conventions observed — ProcessingResult everywhere, `// VARIABLES/CONSTRUCTORS/GETTERS & SETTERS` sections, try/catch bodies, anonymous inner classes instead of lambdas, 4-space indent, values-in-brackets log messages, kebab daemon name `perf-gc-controller`.

## Findings

### Blocking

1. **`PERF_GC_NOTIFICATION_ENABLED` is a dead config — §2.1 gate not implemented.** Section 08 §2.1 states the `GarbageCollectionNotificationInfo` listener is registered "when `PERF_GC_NOTIFICATION_ENABLED`". `PerformanceTuningModule.PERF_GC_NOTIFICATION_ENABLED` exists (default `true`, `PerformanceTuningModule.java:33,79`) and `docs/2.0.0/arguments/perf-module/PERF_GC_NOTIFICATION_ENABLED.md` documents it as "Registers `GarbageCollectionNotificationInfo` listeners on GC notification emitters". However, `GcControllerModule.start()` (lines 128-131) calls `MONITOR.registerNotifications()` unconditionally whenever the engine is started — the flag is never read anywhere in `modules/perf/` (grep confirms zero consumers). With `PERF_GC_MONITOR_ENABLED=true, PERF_GC_NOTIFICATION_ENABLED=false` listeners still register, contradicting the documented contract. Fix: in `start()`, gate `registerNotifications()` on `fetchTuningModule().PERF_GC_NOTIFICATION_ENABLED` (log an INFO when skipped); optionally add a test.

### Non-blocking observations

- §2.2 says every decision is "logged **and metered**". Decisions are logged via the returned `ProcessingResult` (INFO with reason in `GcRequestDecision`), but nothing records a `gcRequestDenied`/`gcRequestAllowed` metric — `LxPerfMetricsInt` has no GC-request event and none is emitted. Acceptable if metering is deferred to PERF-10/§09 wiring; recommend a STATUS.md deviation note so it isn't lost.
- `lastAllowedRequestTimeMillis` (volatile) and `ALLOWED_REQUEST_TIMES_MILLIS` (POLICY_LOCK-guarded) are updated in separate steps; two concurrent `evaluateGcRequest` calls could both pass the cooldown check. Consumers are expected to serialize cleanup requests; low risk, noted for PERF-04b integration.
- `gcTimeShare` = cumulative `getCollectionTime()/elapsed` (pause-time share of wall clock), not the literal §2.3 "allocated bytes / GC time" throughput — implementer flagged this; the throughput reading needs the PERF-04a allocation probe. Reasonable interpretation, documented.
- `fetchGcStatsSnapshot` works pre-start (counters are JVM-global; `monitoringStartNanos=-1` → minimal elapsed). Documented judgment call; acceptable.
- `memoryUsedBefore/AfterBytes` sums all GcInfo pools (heap + non-heap) — documented in `GcEventSummary` class comment; fine for an estimate field.

## Deviations assessment

All implementer-flagged judgment calls are reasonable vs §2: request-window formula (live-interval variant floored at 60 s), sustained-spike delegation to caller, gcTimeShare interpretation, oracle-only design (no self-triggered `System.gc()` tick — consumers execute). The only unflagged deviation is the missing `PERF_GC_NOTIFICATION_ENABLED` gate (finding 1).

## Required after fixes

One review pass (round 2) to verify the `PERF_GC_NOTIFICATION_ENABLED` gate and its test; no re-review of already-verified areas needed unless the fix touches them.

---

## Round 2 — fix-cycle re-review (2026-12-15)

### Fix verified

- `GcControllerModule.start()` (lines 128-138) now gates `MONITOR.registerNotifications()` on `fetchTuningModule().PERF_GC_NOTIFICATION_ENABLED`; the `else` branch logs an INFO skip ("The GC notification listener was skipped because [PERF_GC_NOTIFICATION_ENABLED=false]; monitoring continues on collection counters only."). Registration-failure WARNING path preserved inside the gate.
- New test `testDisabledGcNotificationConfigSkipsListenerRegistration` (GcControllerModuleTest.java:421-448): `PERF_GC_NOTIFICATION_ENABLED=false` → `start()` succeeds, `isActive()` true, `registeredListener` stays null, `removeCalls == 0`, and `fetchGcStatsSnapshot()` still returns counter data (2 collections) — proves counter-only monitoring continues. Correct and minimal fix; no scope creep.

### Round-2 evidence (reviewer-produced)

- `mvn -B -ntp -f core/pom.xml test -Dtest=GcControllerModuleTest` → **Tests run: 18, Failures: 0** (BUILD SUCCESS, 3.5 s).
- `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS, Tests run: 789, Failures: 0, Errors: 0, Skipped: 0** (~27 s, in-repo).

### Round-2 findings

- Blocking finding from round 1: **RESOLVED** — the §2.1 `PERF_GC_NOTIFICATION_ENABLED` gate is implemented and tested.
- Non-blocking observations from round 1 unchanged (decision metering deferred to PERF-10/§09 wiring; non-atomic cooldown bookkeeping; gcTimeShare interpretation; pre-start snapshot) — none block approval.

### Verdict

**APPROVED.** All PERF-05 acceptance criteria satisfied with reproduced evidence: listener registration gated correctly and guarded for non-emitter JVMs; policy denies within cooldown and beyond max-per-window and respects DisableExplicitGC; stats snapshot exposes counts/durations/frequency/pauses/recent events; `mvn clean verify` green (789 tests). No commits; HEAD 295d4cd on `2.0.0-beta-01`.
