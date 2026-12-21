# Section 08 — MemoryManager, GCController, AdaptivePolicyEngine

Detailed responsibilities of the three perf-module policy engines introduced in section 07. Naming per section 07 resolved decisions: config POJO = `modules/PerformanceTuningModule`, engines = `MemoryManagerModule`, `GcControllerModule`, `AdaptivePolicyEngineModule`, umbrella = `PerfCoordinatorModule` (`LxPerfModuleInt`). All are concrete `*Module` classes implementing the `Lx...Int` contracts; Core never implements their logic. JVM constraints are stated honestly where the platform limits what is measurable or controllable.

## 1. MemoryManagerModule (`LxMemoryManagementInt`)

### 1.1 Monitoring surface (MXBeans)

| Source | Data | Status today |
|---|---|---|
| `MemoryMXBean` (`java.lang:type=Memory`) | heap used/committed/max, non-heap used/committed, `isVerbose` | used by `PerformanceMetrics.capture()` (research/performance-current.md §1) |
| `BufferPoolMXBean` (`java.nio:type=BufferPool,name=*`) | direct/mapped buffer count + capacity (used/total) | **unused today** — new |
| `MemoryPoolMXBean` per pool (`java.lang:type=MemoryPool,name=*`) | per-pool usage (eden/old-gen/survivor/metaspace/code-cache) via `MemoryUsage` | **unused today** — new; enables heap breakdown the snapshot lacks |
| `ThreadMXBean` (`java.lang:type=Threading`) | `getThreadAllocatedBytes(threadId)` per-thread allocation counters (Java 16+; guarded by `isThreadAllocatedMemorySupported`/`isThreadAllocatedMemoryEnabled`) | **unused today** — new; basis for allocation rate + per-worker attribution |
| `OperatingSystemMXBean` (`com.sun.management`) | process/system CPU load | already captured |

`PerformanceMetrics.capture()` stays the display snapshot; MemoryManager keeps its own sampled history (section 09 registry) because `capture()` is instantaneous with no deltas (research gap table).

### 1.2 Allocation pressure

- Every `PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS`, sample: heap used %, non-heap committed, direct-buffer used, and **allocation rate** = ΔΣ`ThreadMXBean.getThreadAllocatedBytes` over Δt (bytes/sec). ThreadMXBean allocation counters are JVM-wide cumulative; summing per-thread deltas approximates app allocation rate. Disabled gracefully when `isThreadAllocatedMemorySupported()==false` (log WARNING once).
- Allocation-rate ceiling from `PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC` feeds the pressure state machine.

### 1.3 Per-workload/task usage (what is honestly measurable)

JVM gives **no per-arbitrary-workload heap attribution**. Measurable approximations:

- **Worker-thread attribution**: execution-engine worker threads are named (`execution-worker-*` per EXE-07 `ExecutionWorkerPoolModule`). MemoryManager samples `ThreadMXBean.getThreadAllocatedBytes` per registered worker thread; delta between task start/end markers ≈ task allocation. Requires the engine to call `LxMemoryManagementInt.beginScope(scopeId, threadId)` / `endScope(scopeId)` around task execution (**depends_on EXE-11** — `ExecutionManagerModule` task orchestration emits scope markers; PERF-10 facade exposes them).
- **Scope registry**: `Map<scopeId, ScopeSample>` — cumulative allocated bytes, sample count, last-sample timestamp, peak concurrent scopes. Scoped usage is *advisory* (GC moves objects; counters are allocation not retention) — document as allocation, not live-heap.
- Anything beyond this (retained-size estimation) is out of scope: would need profiling agents.

### 1.4 Pressure state machine

States: `NORMAL → WARNING → CRITICAL` (+ hysteresis back down). Transitions evaluated each sample against §3.2 thresholds; every transition emits a `ProcessingResult` (WARNING/ERROR) and a metric event (section 09). CRITICAL pressure is the trigger input to AdaptivePolicyEngine and to cleanup evaluation.

### 1.5 Temp-resource lifecycle

- `TempResourceRegistry` (inner module or sibling — **[open naming]**): `registerTempResource(resourceId, ownerScopeId, estimatedBytes, releasableSupplier)`; `releaseTempResource(resourceId)`; `sweepTempResources(scopeId?)`.
- Consumers (execution engine tasks, loaders) register temp resources (buffers, temp files, decoded frames); cleanup points may sweep unreferenced/expired entries. Sweep gated by `PERF_TEMP_RESOURCE_SWEEP_ENABLED`.
- Registry holds weak/soft accounting only — it tracks *estimates*, actual freeing is the owner's `releasableSupplier`/`Runnable`. TTL field `expiresAtNanos` optional.

### 1.6 Configurable cleanup points

`requestCleanup(CleanupPoint point, String scopeId)` on `LxMemoryManagementInt`; `CleanupPoint` enum: `AFTER_BATCH`, `AFTER_TASK`, `AFTER_CYCLE`, `MANUAL`, `PRESSURE` (engine may also trigger on pressure). Evaluation order per request:

1. Gate: matching `PERF_CLEANUP_AFTER_*` enabled AND heap% ≥ `PERF_CLEANUP_HEAP_PERCENT_THRESHOLD` (PRESSURE bypasses the threshold since pressure already breached).
2. Actions (each independently gated, all `ProcessingResult`-logged):
   - temp-resource sweep (`PERF_TEMP_RESOURCE_SWEEP_ENABLED`);
   - explicit GC request via GCController policy verdict (§2.4) — requires `PERF_EXPLICIT_GC_ENABLED` + `PERF_GC_AUTO_REQUEST_ENABLED` as applicable;
   - emit `CleanupReport` metric event (section 09) with before/after heap.
3. Never blocks the caller beyond the GC pause itself; `System.gc()` is synchronous — document that cleanup points are cooperative pause points, and when `PERF_EXPLICIT_GC_ENABLED=false` the request degrades to sweep+report only.

### 1.7 Explicit GC under JVM constraints

- Detect `-XX:+DisableExplicitGC` once at startup (ManagementFactory `HotSpotDiagnosticMXBean`/`jcmd VM.flags` is fragile — pragmatic approach: attempt is logged; better: read `RuntimeMXBean.getInputArguments()` for `DisableExplicitGC` — covers the common case; **[open question]** for non-flag mechanisms like agents).
- When disabled-by-JVM and policy requests GC: log WARNING once per cooldown, skip `System.gc()`, record `gcRequestDenied` metric. `$ gc` command keeps working interactively regardless (operator override, existing behavior `GcCommand.java`).

## 2. GcControllerModule (`LxGcMonitoringInt`)

### 2.1 Monitoring (JVM-wide — NOT per-task)

- `GarbageCollectorMXBean`s: collection count, collection time (ms), per-collector name (young/old split), computed **frequency** = Δcount/Δt and **avg/max pause** from notification timestamps.
- Memory-pool deltas around collections via `MemoryPoolMXBean`/`GarbageCollectionNotificationInfo.getGcInfo().getMemoryUsageBefore/After()` — gives per-pool before/after for each GC event.
- `GarbageCollectionNotificationInfo` listener registered on every `GarbageCollectorMXBean`'s `NotificationEmitter` (`com.sun.management` cast, guarded) when `PERF_GC_NOTIFICATION_ENABLED`. Listener thread safety: MXBean notifications arrive on the MXBean server's thread — handler must be short, non-blocking, lock-free append to a bounded ring buffer (**T-0002 lock-audit rules apply: never construct `ProcessingResult` inside registry locks**).
- Rolling window stats (config `PERF_METRICS_HISTORY_WINDOW`): collections/min, avg pause, max pause, heap-reclaimed-per-collection estimate. Exposed via `fetchGcStatsSnapshot()` → immutable `GcStatsSnapshot`.

### 2.2 Explicit GC request policies

Decision function `ProcessingResult<GcRequestDecision> evaluateGcRequest(GcRequestContext ctx)` consumed by MemoryManager cleanup and (optionally) the execution engine:

- Gates: `PERF_EXPLICIT_GC_ENABLED` AND (`PERF_GC_AUTO_REQUEST_ENABLED` for automatic triggers) AND not `DisableExplicitGC`.
- Triggers: heap% ≥ `PERF_GC_AUTO_REQUEST_HEAP_PERCENT`; allocation-rate spike (>2× warning ceiling sustained); post-cleanup-point request.
- Rate limits: `PERF_GC_REQUEST_COOLDOWN_MS` between requests; `PERF_GC_REQUEST_MAX_PER_WINDOW` per rolling window (window = `PERF_MONITOR_INTERVAL_MS × 60` or fixed 5 min — **[open question]**).
- Every decision (allow/deny+reason) is logged and metered.

### 2.3 GC behavior analysis

- Pause classification: young vs old vs full (from notification `GcInfo.getName()`/memory-pool deltas); rising old-gen frequency = promotion pressure signal fed to AdaptivePolicyEngine.
- `GcStatsSnapshot` includes: per-collector counts/times, last-N event summaries (bounded ring, default 100), reclaimed-bytes estimate, throughput estimate (allocated bytes / GC time).

### 2.4 JVM-wide honesty note

GC events cannot be attributed to a specific task/workload. Correlation is temporal only: a workload scope active during a GC pause *may* have triggered it — surfaced as a `gcCorrelation` hint in metrics (section 09), never as fact. Document in docs.

## 3. AdaptivePolicyEngineModule (`LxAdaptivePolicyInt`)

### 3.1 Role

Runtime adjustment of execution parameters **within Core constraints**, driven by metrics. perf-module emits **directives**; the execution engine (EXE-07 scheduler / EXE-11 manager) applies them. perf-module never mutates engine internals — replaceable without Core redesign (user requirement).

### 3.2 Directive model

`AdaptiveDirective` (immutable): `target` enum (`BATCH_SIZE`, `CONCURRENCY`, `WORKER_PRIORITY`, `MEMORY_THRESHOLD`, `SCHEDULING_DELAY`), `scopeId` (workload/task/global), `suggestedValue`, `reason`, `expiresAtNanos`, `priority` (directive precedence). Delivered via:

- pull: `fetchActiveDirectives(scopeId)` polled by engine per cycle; and/or
- push: `LxAdaptiveDirectiveConsumerInt` callback registered by the engine — contract defined by perf-module in PERF-02, registered/consumed by `ExecutionManagerModule`/`ExecutionSchedulerModule` (**depends_on EXE-07, EXE-11**).

### 3.3 Inputs (all from perf-module's own metrics — no engine internals needed)

heap% trend, non-heap/direct usage, allocation rate, GC frequency/pause stats, memory-pressure state, per-scope allocation counters.

### 3.4 Adjustment rules (bounded, hysteresis, cooldown)

- Evaluate every `PERF_ADAPTIVE_CHECK_INTERVAL_MS`; act only when heap% outside `[PERF_ADAPTIVE_HEAP_LOW_PERCENT, PERF_ADAPTIVE_HEAP_HIGH_PERCENT]` band for `PERF_ADAPTIVE_STABILIZATION_SAMPLES` consecutive samples.
- Adjustments are multiplicative steps capped at `PERF_ADAPTIVE_MAX_STEP_PERCENT`, toward the nearest bound of the band; directive `suggestedValue`s are themselves clamped by the composed formula `min(executionCeiling, perfCeiling, request)` from section 07 §4 — the engine reads perf bounds via **`LxPerformanceConstraintsInt`** (served by `PerformanceConstraintsModule`) and the EXE-05 resolver re-clamps at apply time (**enforcement point = execution resolver, never perf-module alone**; critic B4 + round-2 contract reconciliation).
- Cooldown `PERF_ADAPTIVE_COOLDOWN_MS` per (target, scopeId); directive `expiresAtNanos` prevents stale directives surviving state recovery.
- Oscillation guard: max N reversals per window → emit WARNING + freeze adjustments for the window (**[open question]**: N default 3?).

### 3.5 Scheduling priority adjustments

`SCHEDULING_DELAY`/`WORKER_PRIORITY` directives are *hints* translated by the engine to `Thread` priority or queue delay — JVM priority is advisory only; document that real CPU ceilings (`PERF_MAX_REAL_CORES` via `LxPerformanceConstraintsInt.getMaxRealCores()`, composed with `EXECUTION_MAX_CONCURRENCY` per section 07 §4) take effect through worker-count limits enforced by the execution resolver/pool (`acquirePermit` live read, tighten-only mid-run), not priorities.

## 4. Threading model for the three modules

- One daemon scheduler per module, named `perf-memory-manager`, `perf-gc-controller`, `perf-adaptive-engine` (mirrors `perf-monitor-refresh` precedent, research/performance-current.md §1). All `Executors.newSingleThreadScheduledExecutor`, daemon threads, `ProcessingResult`-wrapped tick bodies, `stop()` → `shutdown()` under a `MONITOR_LOCK`-style lock (PerformanceMonitor pattern, `PerformanceMonitor.java:247-271`).
- GC notification listener is NOT a scheduler thread — event-driven; handler appends to bounded ring under a short lock, no `ProcessingResult` construction inside locks.
- All three honor `ModuleManager.getMainConfigurations().IS_APP_ACTIVE`? — **no**: metrics/policy collection should continue while app is stopped-but-alive for diagnostics; only full module `stop()` (shutdown) halts them. **[open question]** for orchestrator confirmation.

## 5. Steps (this section)

### Step PERF-04a — MemoryManagerModule capture layer
- id: PERF-04a
- stage: implementation
- title: MXBean capture layer + allocation rate + DisableExplicitGC detection
- goal: `LxMemoryManagementInt` read side per §1.1–1.2: sampled heap/non-heap/**direct (BufferPoolMXBean)**/per-pool breakdown, ThreadMXBean allocation-rate computation, interval sampler daemon, `DisableExplicitGC` detection shared with GcController.
- depends_on: [PERF-02, PERF-03]
- touches: `modules/perf/` memory capture component(s) + MXBean snapshot models, `interfaces/` memory read contracts
- inputs: section 08 §1.1–1.2, §1.7; research/performance-current.md §2, §6
- outputs: capture/sampler module, `MemorySample`/`MemoryPressureReading` models, `isExplicitGcDisabled()` flag, unit tests (MXBean fakes via `ManagementFactory` injection seam — **[open question]**: inject MXBeans for testability)
- acceptance:
  - sampler produces heap/non-heap/direct/per-pool/allocation-rate fields each interval; BufferPoolMXBean absence tolerated (WARNING once)
  - allocation rate = ΔΣThreadAllocatedBytes/Δt; disabled gracefully when unsupported
  - DisableExplicitGC detected from `RuntimeMXBean.getInputArguments()`; non-flag mechanisms documented as limitation
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: one concern (capture layer only — no policy)

### Step PERF-04b — MemoryManagerModule policy layer
- id: PERF-04b
- stage: implementation
- title: Pressure state machine + temp-resource registry + gated cleanup points
- goal: `LxMemoryManagementInt` policy side per §1.3–1.6: scope registry (`beginScope`/`endScope`), NORMAL/WARNING/CRITICAL pressure machine with hysteresis, `TempResourceRegistry`, `requestCleanup(CleanupPoint, scopeId)` gated action pipeline.
- depends_on: [PERF-04a, PERF-05]   // cleanup may invoke GCController verdict → PERF-05; scope markers contract finalized with EXE-11
- touches: `modules/perf/` memory policy component + temp-resource registry, `interfaces/` scope/cleanup-point contracts
- inputs: section 08 §1.3–1.6; section 07 §3.2–3.3 thresholds; EXE-11 scope-marker call sites (contract stable via PERF-10 facade)
- outputs: pressure machine, scope registry, TempResourceRegistry, cleanup pipeline, policy tests
- acceptance:
  - pressure transitions WARNING/CRITICAL verified by injected-reading test with hysteresis
  - cleanup respects `PERF_CLEANUP_*` gates + heap threshold; sweep calls registered releasers; PRESSURE point bypasses threshold
  - scope begin/end produces per-scope allocation deltas from ThreadMXBean counters
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: one concern (policy layer) — depends_on PERF-05 only for the GC-verdict call; may implement cleanup with a `LxGcMonitoringInt` null-tolerant lookup so PERF-05 ordering stays soft

### Step PERF-05 — GcControllerModule
- id: PERF-05
- stage: implementation
- title: GC monitoring, notification listener, explicit-GC request policy
- goal: `LxGcMonitoringInt` impl per §2: per-collector stats, notification ring buffer, rolling stats, `evaluateGcRequest` policy with cooldown/window limits; consumes `isExplicitGcDisabled()` from PERF-04a.
- depends_on: [PERF-02, PERF-03, PERF-04a]
- touches: `modules/perf/` gc controller, `interfaces/` gc contracts
- inputs: section 08 §2; research/performance-current.md §2 (`$ gc` exists — keep as operator override)
- outputs: GcControllerModule, GcStatsSnapshot, notification listener, policy tests
- acceptance:
  - listener registers on all `GarbageCollectorMXBean` emitters when enabled; absent on JVMs without `com.sun.management` (guarded, WARNING once)
  - auto-request policy denies within cooldown and beyond max-per-window; allows otherwise; respects DisableExplicitGC flag from PERF-04a
  - stats snapshot exposes counts/durations/frequency/pauses
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: one module boundary

### Step PERF-06 — AdaptivePolicyEngineModule
- id: PERF-06
- stage: implementation
- title: Metric-driven bounded adjustment directives
- goal: `LxAdaptivePolicyInt` impl per §3: sampling, hysteresis band, stabilization counter, cooldown, directive expiry, oscillation freeze; suggestedValues pre-clamped by perf ceilings (final clamp re-applied by EXE-05 resolver).
- depends_on: [PERF-04b, PERF-05, PERF-02]   // consumes pressure state (04b) + GC stats (05); profile/ceiling contracts (02)
- touches: `modules/perf/` adaptive engine, `interfaces/` directive + consumer contracts
- inputs: section 08 §3; section 07 §3.5, §4 composed-clamp formula
- outputs: AdaptivePolicyEngineModule, AdaptiveDirective model, directive tests
- acceptance:
  - no directive emitted inside hysteresis band or during cooldown/stabilization
  - directive suggestedValues respect `min(execution, perf, request)` bounds; expiry honored by `fetchActiveDirectives`
  - oscillation freeze verified by synthetic metric sequence test
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: one module boundary
