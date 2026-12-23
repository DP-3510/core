# Adaptive policy engine

`AdaptivePolicyEngineModule`
(`core/modules/perf/AdaptivePolicyEngineModule.java`, contract
`LxAdaptivePolicyInt`) emits bounded runtime-adjustment **directives** driven
by perf-module's own metrics. It is **default OFF** — the coordinator starts
it only when `PERF_ADAPTIVE_ENABLED=true`. Daemon thread:
`perf-adaptive-engine`, ticking every `PERF_ADAPTIVE_CHECK_INTERVAL_MS`
(default 10000 ms).

Core-orchestrates/perf-policies split: the engine **never mutates execution
internals**. It produces `AdaptiveDirective` value objects, stores them in a
bounded registry keyed `"TARGET|scopeId"` (latest-wins per key), and pushes
each emitted directive to the single registered
`LxAdaptiveDirectiveConsumerInt` callback (invoked on the engine thread —
implementations must return quickly; consumer failures are isolated and the
directive stays in the registry). The push path is the production channel;
`fetchActiveDirectives(scopeId)` remains the pull surface for stats and
diagnostics (`$ prf-stats` reads it).

The registered consumer is `AdaptiveDirectiveApplierModule`
(`core/execution/AdaptiveDirectiveApplierModule.java`, registered by
`ModuleManager.initWorkerPool` under both `LxAdaptiveRuntimeStateInt` and its
concrete class). It is the **sole writer** of applied-directive state: it
validates each pushed directive (null/expired/scoped directives are
rejected), clamps `suggestedValue` into the per-target apply table, and
stores one immutable slot per `AdaptiveDirectiveTarget` ordinal —
`O(5)` bounded state, no queues or histories. Every effect path then reads
the applied values live through the read-only `LxAdaptiveRuntimeStateInt`
contract (`ModuleManager.getAdaptiveRuntimeState()` / quiet
`getModule(LxAdaptiveRuntimeStateInt.class)` lookups):

- the **worker pool** (`ExecutionWorkerPoolModule`) re-reads the applied
  concurrency ceiling on every permit acquisition, stamps the applied
  worker-priority level (or an explicit `ExecutionTask.priorityHint`) into
  the bounded `PriorityAwareWorkerQueue` at submit time, and parks each
  dequeued task for the applied scheduling delay before permit acquisition;
- the **memory manager** (`MemoryManagerModule.sampleTick`) consults the
  applied memory threshold every sample and reports breaches into the
  lifecycle-hardening degraded-mode controller (`LxDegradedModeInt`.
  `reportMemoryPressure`) — see
  [memory-management.md](memory-management.md);
- the **profile resolver** (`ExecutionProfileResolverModule`) reads the
  applied batch size once per profile resolution (quiet, fail-safe —
  absent module/`<=0`/getter failure all mean "no directive") and
  min-clamps the resolved `ExecutionProfile.batchSize`: configured `0`
  (unbounded / no per-cycle cap) takes the directive verbatim,
  configured `> 0` takes `min(configured, directive)` — a REDUCE
  directive shrinks the batch size, a RELAX directive can never raise it
  above the configured bound. The value is baked into the immutable
  profile, so a directive change affects only subsequently resolved
  profiles.

Fail-safe by construction: applier absent → every consumer reads the
unconstrained sentinels (`<= 0` = no constraint); engine dead → every
applied slot expires at its TTL → unconstrained. The system can never get
stuck in an adaptive value.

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

`AdaptiveDirectiveTarget` is **append-only** — the applier stores applied
state in an `AtomicReferenceArray` indexed by `target.ordinal()`, so
reordering or inserting constants would corrupt applied state. The engine
drives **all five** targets:

| Target | Unit | Emission seed / ceiling | Landed effect |
|--------|------|-------------------------|---------------|
| `CONCURRENCY` | worker/permit units | seed = composed perf ceiling (`min(PERF_MAX_WORKER_THREADS, PERF_MAX_REAL_CORES − PERF_RESERVED_CORES)`, sanity-bounded by `availableProcessors()`, floor 1); floor 1 | live ceiling re-read inside `resolveLiveCeiling()` — `min()` against the static ceilings, **tighten-only for held permits** (permits already granted are never revoked; a RELAX directive can raise the bound back toward the static ceilings) |
| `BATCH_SIZE` | items per batch | seed = engine-internal baseline 1024; ceiling = baseline (no perf-plane batch ceiling exists) | resolution-time min-clamp in `ExecutionProfileResolverModule`: configured `0` (unbounded) takes the directive, configured `> 0` takes `min(configured, directive)` — directives tighten, never raise the configured bound; baked into the immutable `ExecutionProfile` so it applies to subsequently resolved profiles only |
| `WORKER_PRIORITY` | scheduling precedence level 1..10 (higher = sooner pickup — queue ordering, **not** the JVM thread priority) | seed 5; ceiling 10 | `PriorityAwareWorkerQueue` lane ordering + time-based aging; starvation bound ≈ 9 × `EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS` (default 500 ms → ~4.5 s) |
| `MEMORY_THRESHOLD` | heap-used % trigger | seed = `PERF_HEAP_WARNING_PERCENT`; ceiling = `PERF_HEAP_CRITICAL_PERCENT` (read live off the tuning module per emission) | additional **PRESSURE**-only trigger inside `MemoryManagerModule.sampleTick`: observed heap % ≥ threshold → `LxDegradedModeInt.reportMemoryPressure` → c-03 admission shedding. Never pushes EMERGENCY; never replaces `PERF_HEAP_*` or configured memory budgets |
| `SCHEDULING_DELAY` | milliseconds added per scheduled task — the **only direction-inverted target**: REDUCE pressure *grows* the delay | seed 100 ms; ceiling = `PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS` (default 30000, read live per emission; builder gate `>= 100`) | per-task preamble delay in `runSubmittedTask` — post-dequeue, pre-permit, in ≤ 50 ms slices, cancel/shutdown-aware, fail-open; bounded by the live K2 ceiling via `LxPerformanceConstraintsInt.getAdaptiveMaxSchedulingDelayMillis()` |

- Steps are multiplicative: `floor(current × (100 − step%)/100)` on REDUCE,
  `ceil(current × (100 + step%)/100)` on RELAX, capped by
  `PERF_ADAPTIVE_MAX_STEP_PERCENT` (default 25 %). `SCHEDULING_DELAY` inverts
  the step direction inside value mapping only — the raw policy direction
  still drives reasons and the oscillation guard, and RELAX only shrinks the
  delay asymptotically toward 1 ms (it never fully disarms).
- **Pre-clamp**: every `suggestedValue` passes
  `WorkloadPerformanceProfile.applyComposedClamp` —
  `min(executionCeiling=unspecified, perfCeiling, request)`; the applier's
  apply table is the enforcement-side re-clamp (see below).
- **Cooldown**: `PERF_ADAPTIVE_COOLDOWN_MS` (default 30000) per target —
  minimum interval between emissions for the same `(target, scopeId)`.
- **Expiry / TTL**: each directive carries `expiresAtNanos` =
  `max(PERF_ADAPTIVE_COOLDOWN_MS, 2 × PERF_ADAPTIVE_CHECK_INTERVAL_MS)`,
  floored at 1000 ms — long enough that a persistent condition never leaves
  an applied-value gap, short enough that stale directives self-disarm.
  `fetchActiveDirectives` never returns expired entries and lazily purges
  them; the applier evaluates expiry **at read time** (expired slots yield
  the unconstrained sentinel and are overwritten by the next accepted
  directive).
- **Scope**: `scopeId` is always `null` (global scope) today — per-workload
  attribution arrives with engine scope markers. The applier **rejects**
  any directive with a non-empty `scopeId`: global-scope-only is enforced,
  not just assumed.

## Apply-side determinism

`AdaptiveDirectiveApplierModule.onAdaptiveDirective` runs on the
`perf-adaptive-engine` tick thread: it returns quickly, never throws,
holds no locks and no monitors — one `AtomicReferenceArray.set` per
accepted directive. Determinism rules:

- **Last push wins**: the engine emits on a single thread (a total
  order); a newer accepted directive overwrites the slot for its target.
- **Stale-at-birth rejected**: a directive already expired on arrival is
  rejected with an error result; expired-in-flight directives are filtered
  at every read.
- **Clamp table, never reject**: structurally invalid directives
  (null target, expired, scoped) are rejected; out-of-range *values* are
  clamped and applied — directives are hints, the safe failure mode is the
  bound, not a dropped signal. Bounds: `CONCURRENCY`/`BATCH_SIZE` ≥ 1;
  `WORKER_PRIORITY` 1..10; `MEMORY_THRESHOLD` 1..100 heap %;
  `SCHEDULING_DELAY` 0..`min(live K2 ceiling, Integer.MAX_VALUE)` where the
  live ceiling comes from
  `LxPerformanceConstraintsInt.getAdaptiveMaxSchedulingDelayMillis()`
  (`PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS`; `<= 0`/absent contract →
  the built-in 30 000 ms cap — absent perf plane means the built-in cap,
  **not** unbounded). The same live ceiling clamps the read path
  (`min(stored, K2)`), so lowering K2 tightens an already-applied delay
  immediately without rewriting the stored slot.
- **Sentinels**: every `LxAdaptiveRuntimeStateInt` getter returns `<= 0`
  for "unconstrained/disarmed"; reads are single volatile/atomic ops —
  allocation-free, safe on the ~50 ms permit-wait loop and on
  `MemoryManagerModule.sampleTick`. There is exactly one writer, so
  readers need no locking.
- **Sole-consumer invariant**: at most ONE consumer may register on
  `LxAdaptivePolicyInt` — the applier. The engine's
  `registerDirectiveConsumer` is an unconditional volatile set; a foreign
  consumer overwriting the registration on the SAME policy instance is
  unrecoverable by design (the applier self-heals only across
  policy-INSTANCE changes, i.e. module rebuilds). Embedders must not
  register a competing consumer.

## Damping stack (why adaptive values cannot flap)

Three independent layers compose for `MEMORY_THRESHOLD` (and analogously
for the other targets):

1. **Engine-side**: hysteresis band + stabilization streaks delay any
   direction change; per-target cooldown spaces emissions; the oscillation
   freeze halts adjustments for a full window after >3 reversals/5 min.
2. **Directive TTL**: every applied value self-disarms at expiry even if
   the engine dies mid-condition.
3. **Consumer-side**: the memory consult dedups repeat reports (the c-01
   `reportMemoryPressure` is not same-state idempotent — each call bumps
   the recovery epoch), and recovery is entirely the c-01 probe's
   epoch-guarded streak; the consult can only push the runtime INTO
   PRESSURE, never EMERGENCY, and adds no recovery logic of its own.

## Known limitations

- **`BATCH_SIZE` reaches only subsequently resolved profiles** — the
  clamp is baked into the immutable `ExecutionProfile` at resolution
  time (resolver runs once per task per run), so a directive change
  takes effect on a running task only at its next profile resolution,
  never mid-run. There is no live per-cycle re-read of
  `getBatchSizeItems()` — unlike `CONCURRENCY`'s `resolveLiveCeiling()`
  permit-loop re-read, batch sizing is a resolution-time input only.
- **`WORKER_PRIORITY` is queue ordering only** — never JVM
  `Thread.setPriority` and never permit-grant ordering; already-queued
  entries keep their enqueue-stamped level (directive changes affect only
  subsequently submitted tasks). `ExecutionTask.priorityHint` (> 0) wins
  over the directive but is a forward seam — no producer sets it yet.
- **`SCHEDULING_DELAY` is global, not per-workload** — every dequeued task
  pays the same delay, including high-priority ones (priority only orders
  dequeue). The delay occupies the worker thread *before* permit
  acquisition, so delayed tasks hold no permit units.
- **`CONCURRENCY` cannot revoke held permits** — tighten-only mid-run;
  in-flight work finishes under its grant.
- **`MEMORY_THRESHOLD` only ever pushes PRESSURE** — it is an additional
  observed-heap-% trigger layered on the c-01 probe, not a replacement for
  `PERF_HEAP_*` thresholds or the dormant configured memory budgets
  (`getMemoryBudgetBytes`/`maxHeapPercent`/`maxDirectMemoryMb` are never
  consulted by the consult path).
- **Reload semantics differ per knob**: `PERF_ADAPTIVE_*` values are
  build-time latches — an env edit reaches the engine only after a
  `$ rb-modules` rebuild *and* perf-plane re-assembly (the engine latches
  its tuning module at assembly); see
  [configuration.md](configuration.md) for the per-variable gates.

**Last verified:** 2.0.0 — 2026-12-23
