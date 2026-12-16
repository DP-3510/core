# Adaptive policy engine

`AdaptivePolicyEngineModule`
(`core/modules/perf/AdaptivePolicyEngineModule.java`, contract
`LxAdaptivePolicyInt`) emits bounded runtime-adjustment **directives** driven
by perf-module's own metrics. It is **default OFF** — the coordinator starts
it only when `PERF_ADAPTIVE_ENABLED=true`. Daemon thread:
`perf-adaptive-engine`, ticking every `PERF_ADAPTIVE_CHECK_INTERVAL_MS`
(default 10000 ms).

Core-orchestrates/perf-policies split: the engine **never mutates execution
internals**. It produces `AdaptiveDirective` value objects; the execution
engine pulls them (`fetchActiveDirectives(scopeId)`) or receives them via a
single registered `LxAdaptiveDirectiveConsumerInt` push callback (invoked on
the engine thread — implementations must return quickly). Directive
application and final clamping belong to the execution resolver.

## Decision core

`AdaptivePolicyEngine` (`modules/perf/AdaptivePolicyEngine.java`) is a pure
decision core — every input arrives as a parameter, fully unit-testable.
Each tick the module reads the memory engine's latest `MemorySample` +
pressure state (`LxMemoryManagementInt`) and the GC engine's rolling
`GcStatsSnapshot` (`LxGcMonitoringInt`), resolves ceilings through
`LxPerformanceConstraintsInt`, and evaluates:

- **Hysteresis band** `[PERF_ADAPTIVE_HEAP_LOW_PERCENT,
  PERF_ADAPTIVE_HEAP_HIGH_PERCENT]` (default 60–85 %). Heap above the high
  bound — or `CRITICAL` memory pressure regardless of raw heap % — counts as
  above-band; below the low bound counts as below-band; inside the band
  resets both streaks.
- **Stabilization**: the reading must stay out-of-band on the *same* side
  for `PERF_ADAPTIVE_STABILIZATION_SAMPLES` consecutive evaluations
  (default 3; `< 1` clamps to 1) before any directive is considered.
- **Direction**: sustained above-band → `REDUCE`; sustained below-band →
  `RELAX`.
- **Oscillation guard**: more than 3 direction reversals within a 5-minute
  window freezes all adjustments for one window and logs a WARNING
  (reversals are counted once per stabilized decision flip, including
  cooldown-suppressed ticks).

## Directive model

`AdaptiveDirective` (`modules/perf/models/AdaptiveDirective.java`) is
immutable: `target` (`AdaptiveDirectiveTarget`), `scopeId`,
`suggestedValue`, `reason`, `expiresAtNanos`, `priority` (20 under CRITICAL
pressure, else 10).

`AdaptiveDirectiveTarget` declares `BATCH_SIZE`, `CONCURRENCY`,
`WORKER_PRIORITY`, `MEMORY_THRESHOLD`, `SCHEDULING_DELAY` — but the shipped
engine currently drives **two** targets:

| Target | Seed | Bounds |
|--------|------|--------|
| `CONCURRENCY` | composed perf ceiling (`min(PERF_MAX_WORKER_THREADS, PERF_MAX_REAL_CORES − PERF_RESERVED_CORES)`, sanity-bounded by `availableProcessors()`, floor 1) | multiplicative steps of ≤ `PERF_ADAPTIVE_MAX_STEP_PERCENT` % of the tracked value; floor 1 |
| `BATCH_SIZE` | engine-internal baseline 1024 | perf-module holds no batch ceiling, so suggestions never exceed the baseline; relaxation only returns toward it |

- Steps are multiplicative: `floor(current × (100 − step%)/100)` on REDUCE,
  `ceil(current × (100 + step%)/100)` on RELAX, capped by
  `PERF_ADAPTIVE_MAX_STEP_PERCENT` (default 25 %).
- **Pre-clamp**: every `suggestedValue` passes
  `WorkloadPerformanceProfile.applyComposedClamp` —
  `min(executionCeiling=unspecified, perfCeiling, request)`; the EXE-05
  resolver re-applies the full formula at apply time.
- **Cooldown**: `PERF_ADAPTIVE_COOLDOWN_MS` (default 30000) per target —
  minimum interval between emissions for the same `(target, scopeId)`.
- **Expiry**: each directive carries `expiresAtNanos`; `fetchActiveDirectives`
  never returns expired entries and lazily purges them from the registry.
- **Scope**: `scopeId` is always `null` (global scope) today — per-workload
  attribution arrives with engine scope markers.

## Inputs and honesty notes

Inputs are perf-module's own readings only — heap % trend, memory-pressure
state, allocation rate, GC collections/minute (annotates directive reasons).
No engine internals are read.

- `WORKER_PRIORITY`/`SCHEDULING_DELAY`-style hints translate to JVM thread
  priority or queue delay — advisory only. Real CPU ceilings take effect
  through worker-count limits enforced by the execution resolver/pool, not
  priorities.
- `gcCollectionsPerMinute` unavailable (`-1` snapshot) degrades the reason
  text, not the decision.
- A missing memory engine logs WARNING once and evaluations skip.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
