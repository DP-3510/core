# Memory management

`MemoryManagerModule` (`core/modules/perf/MemoryManagerModule.java`,
contract `LxMemoryManagementInt`) is the memory-policy engine of the
perf-module. It has **no enable flag** — `PerfCoordinatorModule` always
starts it — because memory sampling is the cheapest always-on diagnostic.
Its daemon thread is `perf-memory-manager`, ticking every
`PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS` (default 5000 ms).

Internals: `MemoryCaptureModule` (MXBean reads), `MemoryPressureMachine`
(state machine), `MemoryScopeRegistry` (per-workload allocation
attribution), `TempResourceRegistry` (releasable-resource accounting), and
`ThreadAllocationProbeModule` (allocation-rate probe).

## Capture surface

Each tick produces an immutable `MemorySample`
(`modules/perf/models/MemorySample.java`):

| Source | Data |
|--------|------|
| `MemoryMXBean` | heap used/committed/max %, non-heap used/committed |
| `BufferPoolMXBean` (`java.nio:type=BufferPool`) | direct/mapped buffer count, used and total capacity — **new**, absent on some JVMs (WARNING once, field reads `-1`) |
| `MemoryPoolMXBean` per pool | per-pool usage (eden/old-gen/survivor/metaspace/code-cache) — **new** heap breakdown |
| `ThreadMXBean.getThreadAllocatedBytes` | allocation rate = ΔΣper-thread counters / Δt (bytes/sec); disabled gracefully with one WARNING when `isThreadAllocatedMemorySupported()==false` |
| `OperatingSystemMXBean` (com.sun.management) | process/system CPU — non-HotSpot JVMs degrade to `-1` |

`fetchLatestSample()` exposes the newest sample; the metrics registry
(`PerfMetricsRegistryModule`) pulls sibling-engine readings each of its own
ticks, so a missing engine degrades that field group instead of failing.

## Pressure state machine

`MemoryPressureMachine` evaluates every sample against the §memory-threshold
variables and moves `NORMAL → WARNING → CRITICAL`
(`modules/perf/models/MemoryPressureState.java`). Every transition emits a
`ProcessingResult` — WARNING for `→WARNING`, ERROR for `→CRITICAL`, INFO for
recovery.

- **WARNING inputs** (any breach): heap-used % ≥ `PERF_HEAP_WARNING_PERCENT`;
  non-heap committed ≥ `PERF_NON_HEAP_WARNING_BYTES` (>0 enables);
  direct-buffer used ≥ `PERF_DIRECT_MEMORY_WARNING_BYTES` (>0 enables);
  allocation rate ≥ `PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC` (>0 enables).
- **CRITICAL input**: heap-used % ≥ `PERF_HEAP_CRITICAL_PERCENT` only.
  CRITICAL is the trigger input to the adaptive engine and to PRESSURE
  cleanup evaluation.
- **Hysteresis**: escalation is immediate; de-escalation requires every
  contributing input to fall below its threshold minus a margin — 5
  percentage points for percent inputs, 5% of the threshold for byte/rate
  inputs (module constants). WARNING steps down one level per evaluation;
  CRITICAL may drop straight to NORMAL once every input is released.
- Unavailable readings (`-1`) never breach.

Entering CRITICAL fires one `requestCleanup(CleanupPoint.PRESSURE, null)`
per escalation; the cleanup gates and the GC-controller rate limits decide
what actually runs.

## Scope registry (per-workload allocation attribution)

The JVM offers **no per-arbitrary-workload heap attribution**, so the scope
registry (`MemoryScopeRegistry`) measures the honest approximation:
allocation, not retention.

- `beginScope(scopeId, threadId)` / `endScope(scopeId)` bracket task
  execution; the engine emits these markers around tasks (via
  `ExecutionTaskLogSupport` / the PERF-10 facade).
- Each scope accumulates allocated bytes from `ThreadMXBean` per-thread
  counters, sample count, last-sample timestamp and peak concurrency.
- `fetchScopeAllocatedBytes(scopeId)` (module-class read used by the
  metrics persistence) reports the cumulative figure; `-1` when the scope or
  engine is absent.
- Counters measure **allocation**, not live heap — objects move under GC and
  retention cannot be derived. Documented as advisory data.

## Temp-resource registry

`TempResourceRegistry` tracks releasable temporary resources (buffers, temp
files, decoded frames) with **estimate-only** accounting — it never frees
memory itself:

```java
registerTempResource(resourceId, ownerScopeId, estimatedBytes, releasableAction)
releaseTempResource(resourceId)
sweepTempResources()          // global
sweepTempResources(scopeId)   // scoped
```

Entries may carry an optional `expiresAtNanos` TTL (module-class overload;
the `LxMemoryManagementInt` contract carries none). A sweep invokes each
entry's `releasableAction` — freeing is the owner's responsibility. Sweeps
are gated by `PERF_TEMP_RESOURCE_SWEEP_ENABLED` (default `true`); explicit
`releaseTempResource` is not gated.

## Cleanup points

`requestCleanup(CleanupPoint cleanupPoint, String scopeId)` runs a gated,
independently-actioned pipeline. `CleanupPoint`
(`modules/perf/models/CleanupPoint.java`): `AFTER_BATCH`, `AFTER_TASK`,
`AFTER_CYCLE`, `MANUAL`, `PRESSURE`.

1. **Gate 1 — point flag.** `AFTER_*` points require their
   `PERF_CLEANUP_AFTER_*` flag; `MANUAL` (operator point) and `PRESSURE`
   (engine-triggered on breach) have no flag and always pass.
2. **Gate 2 — heap threshold.** Non-PRESSURE points require the latest
   sample's heap % ≥ `PERF_CLEANUP_HEAP_PERCENT_THRESHOLD` (default 80);
   `PRESSURE` bypasses it because pressure already breached. No sample yet →
   skip.
3. **Actions** (each independently gated):
   - temp-resource sweep when `PERF_TEMP_RESOURCE_SWEEP_ENABLED`;
   - explicit GC: when `PERF_EXPLICIT_GC_ENABLED`, a `GcRequestContext` is
     evaluated through `LxGcMonitoringInt.evaluateGcRequest` — `MANUAL`
     cleanups pass `automatic=false` (operator-initiated, skips automatic
     triggers), every other point is `automatic=true`. An allowed verdict
     executes `System.gc()` synchronously.
   - a report `ProcessingResult` with before/after heap %.

Cleanup points are **cooperative pause points**: `System.gc()` is
synchronous, so the caller blocks for the pause itself. With
`PERF_EXPLICIT_GC_ENABLED=false` the request degrades to sweep + report.
GC requests remain subject to the GC-controller policy — cooldown, per-window
limit and the `-XX:+DisableExplicitGC` detection (see
[gc-control.md](gc-control.md)).

## Explicit-GC JVM constraint

`isExplicitGcDisabled()` reports whether the JVM was started with
`-XX:+DisableExplicitGC`, detected once at startup from
`RuntimeMXBean.getInputArguments()` (covers the common flag case; agent-based
mechanisms are a documented limitation). When disabled, policy requests are
denied with a logged reason — the interactive `$ gc` command remains an
unconditional operator override regardless.

Known limitation: core has only a minimal OOM cut — first-detection flag
(`ModuleManager.isOutOfMemoryDetected()`), one bounded emergency report, and
observability shed guards; there is still no memory reserve, admission freeze, or
per-module shed policy, and under true heap exhaustion even the bounded report path
can fail. See [operations/known-issues.md](../../operations/known-issues.md#runtime-resilience) and
[operations/platform-support.md](../../operations/platform-support.md#out-of-memory-behavior).

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
