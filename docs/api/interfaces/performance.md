# Performance contracts

**Source:** `io.github.dp3510.core.interfaces.performance`
**Audience:** perf-module consumers; mostly engine-facing
**Built-in implementations:** `PerfCoordinatorModule` (umbrella),
`MemoryManagerModule`, `GcControllerModule`, `AdaptivePolicyEngineModule`,
`PerfMetricsRegistryModule`/`NullPerfMetrics`, `PerformanceConstraintsModule`,
`PerformanceMonitorModule`, `WorkloadPerformanceProfile`

Memory/GC **policy** lives in this package — never in the execution config
plane (Core orchestrates, perf-module owns policies). Obtain the umbrella via
`ModuleManager.getPerfModule()`; sub-engines via its accessors (each may
return `null` until the coordinator has assembled its engines) or directly via
`ModuleManager.getModule(<Contract>.class)`.

## `LxPerfModuleInt` — umbrella

```java
public interface LxPerfModuleInt extends LxStartableInt, LxStoppableInt {
    public boolean isActive();
    public LxMemoryManagementInt getMemoryManagement();       // null when not assembled
    public LxGcMonitoringInt getGcMonitoring();               // null when not assembled
    public LxAdaptivePolicyInt getAdaptivePolicy();           // null when not assembled
    public LxPerfMetricsInt getPerfMetrics();                 // null when not assembled
    public LxPerformanceConstraintsInt getPerformanceConstraints(); // null when not assembled
}
```

Owns the lifecycle of the perf runtime engines in dependency order;
consumers fetch sub-components through the accessors.

## `LxPerformanceConstraintsInt` — live ceilings

```java
public interface LxPerformanceConstraintsInt {
    public int getMaxWorkerThreads();      // 0 = unconstrained
    public int getMaxRealCores();          // 0 = unconstrained
    public int getReservedCores();         // cores reserved for non-engine work
    public int getDefaultWorkerPriority(); // scheduling priority hint for worker threads
}
```

Cross-module ceiling contract consumed by the execution resolver (explicit
parameter, never via `ModuleManager` inside `resolve`) and the worker pool
(live re-read at permit acquisition, tighten-only). Implemented by
`PerformanceConstraintsModule` delegating to `PerformanceTuningModule`;
`0` means unconstrained/unlimited. When the perf module is absent, consumers
pass an `UnconstrainedPerformanceConstraints` sentinel (0 on every getter).

**Usage** — the worker pool's live re-read
(`execution/ExecutionWorkerPoolModule.java`):

```java
private static LxPerformanceConstraintsInt fetchPerformanceConstraints() {
    if (!ModuleManager.existModule(LxPerformanceConstraintsInt.class))
        return UNCONSTRAINED_PERFORMANCE_CONSTRAINTS;
    return ModuleManager.getModule(LxPerformanceConstraintsInt.class);
}
```

## `LxMemoryManagementInt` — memory domain

```java
public interface LxMemoryManagementInt {
    public ProcessingResult<MemoryPressureState> fetchPressureState();
    public ProcessingResult<MemorySample> fetchLatestSample();   // quiet-path read; error until first sample
    public boolean isExplicitGcDisabled();                       // -XX:+DisableExplicitGC detected at startup
    public ProcessingResult<Boolean> beginScope(String scopeId, long threadId);
    public ProcessingResult<Boolean> endScope(String scopeId);   // unknown scopeIds -> error, never thrown
    public ProcessingResult<Boolean> requestCleanup(CleanupPoint cleanupPoint, String scopeId); // scopeId may be null
    public ProcessingResult<Boolean> registerTempResource(String resourceId, String ownerScopeId, long estimatedBytes, Runnable releasableAction);
    public ProcessingResult<Boolean> releaseTempResource(String resourceId);
    public ProcessingResult<Boolean> sweepTempResources();
    public ProcessingResult<Boolean> sweepTempResources(String scopeId);
    public boolean isActive();
}
```

Implemented by `MemoryManagerModule`. The temp-resource registry tracks
*estimates only* — the `releasableAction` is invoked by sweeps; the registry
never frees memory itself. `requestCleanup` applies the `PERF_CLEANUP_*` gates
and degrades to sweep+report when explicit GC is not permitted.

## `LxGcMonitoringInt` — GC domain

```java
public interface LxGcMonitoringInt {
    public ProcessingResult<GcStatsSnapshot> fetchGcStatsSnapshot();
    public ProcessingResult<GcRequestDecision> evaluateGcRequest(GcRequestContext context);
    public boolean isExplicitGcDisabled();
    public boolean isActive();
}
```

Implemented by `GcControllerModule`. `evaluateGcRequest` applies the
`PERF_EXPLICIT_GC_ENABLED` / `PERF_GC_AUTO_REQUEST_ENABLED` gates,
`DisableExplicitGC` detection, cooldown and max-per-window limits; every
allow/deny decision is logged and metered. GC events are never attributable to
a specific task/workload — consumers get temporal correlation hints only.

## `LxAdaptivePolicyInt` + `LxAdaptiveDirectiveConsumerInt` — adaptive directives

```java
public interface LxAdaptivePolicyInt {
    public ProcessingResult<List<AdaptiveDirective>> fetchActiveDirectives(String scopeId); // null/empty = global scope; expired never returned
    public ProcessingResult<Boolean> registerDirectiveConsumer(LxAdaptiveDirectiveConsumerInt consumer); // null clears; at most one
    public boolean isActive();
}

public interface LxAdaptiveDirectiveConsumerInt {
    public ProcessingResult<Boolean> onAdaptiveDirective(AdaptiveDirective directive);
}
```

Implemented by `AdaptivePolicyEngineModule`. The engine emits bounded
adjustment directives; the execution engine registers itself as the consumer
and **re-clamps `suggestedValue` through the composed formula** before
applying (perf ceilings are pre-clamped, EXE-05 resolver re-clamps at apply
time). The consumer callback runs on the adaptive engine's thread —
implementations must return quickly and isolate their own failures.

## `LxPerfMetricsInt` — headless metrics registry

```java
public interface LxPerfMetricsInt {
    public ProcessingResult<Boolean> registerWorkloadProfile(LxWorkloadPerformanceProfileInt profile);
    public ProcessingResult<Boolean> unregisterWorkloadProfile(String workloadId);
    public ProcessingResult<Boolean> recordTaskLifecycle(String scopeKey, String phase, String outcome);
    public ProcessingResult<Boolean> recordElements(String scopeKey, long count);            // delta may be negative
    public ProcessingResult<Boolean> recordWorkerAllocation(String scopeKey, int allocatedWorkers, int activeWorkers);
    public ProcessingResult<Boolean> closeScope(String scopeKey);                            // unknown scopeKeys -> error
    public boolean isActive();
}
```

Implemented by `PerfMetricsRegistryModule` (with `NullPerfMetrics` as the
absent-perf-module fallback). Recording methods are **high-frequency-safe**:
implementations MUST use quiet-path `ProcessingResult` factories internally
and never log per call — summaries emit on scope close / interval flush only.
`closeScope` removes the series from the registry after aggregation
(evict-on-close, fix-07/D18). The facade signature is frozen for LOG-06
consumption.

## `LxWorkloadPerformanceProfileInt` — workload perf hints

```java
public interface LxWorkloadPerformanceProfileInt {
    public String getWorkloadId();                  // kebab/dot id convention
    public String getTaskId();                      // null = workload-wide
    public String getDisplayName();                 // may be null
    public int getRequestedBatchSize();             // 0 = unspecified
    public int getRequestedConcurrency();           // 0 = unspecified
    public int getRequestedWorkerPriority();        // JVM 1..10; 0 = unspecified
    public long getMemoryBudgetBytes();             // 0 = no budget declared
    public long getExpectedElementsPerCycle();      // 0 = unspecified
    public Map<String, String> getMetricLabels();   // never null; unmodifiable view
}
```

Immutable value object carrying runtime performance intent; hint getters
return `0` when unspecified so resolution falls through (task profile >
workload profile > perf defaults > app-level ceilings, composed via
`WorkloadPerformanceProfile.applyComposedClamp`). Implemented by
`WorkloadPerformanceProfile`; consumers may substitute custom implementations.

## `LxPerformanceMonitorInt` — stats display

```java
public interface LxPerformanceMonitorInt extends LxStartableInt, LxStoppableInt, LxMetricsRowProviderInt {
    public boolean isActive();
}
```

Implemented by `PerformanceMonitorModule` (also `LxTerminalLeaseOwnerInt` for
renderer ownership). Supplies the live metrics footer row via
`fetchMetricsRow` — see [terminal.md](terminal.md).

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
