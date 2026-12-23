# ExecutionProfileResolverModule

`io.github.dp3510.core.execution.ExecutionProfileResolverModule` — resolves the effective
`LxExecutionProfileInt` for a task run. Implements the `ConfigurationResolverInt` SPI and is
exposed as `ModuleManager.getExecutionResolver()` / `initExecutionResolver()`.

## Contract highlights

- `resolve(...)` → `ProcessingResult<LxExecutionProfileInt>` — applies the resolution chain
  task > workload > `ExecutionDefaults` > global clamps documented in
  [configuration.md](configuration.md), including the composed
  concurrency `min()` formula and live tighten-only perf-module ceiling re-reads.
- Adaptive `BATCH_SIZE` (adaptive-policy-targets s10): each resolution performs one
  quiet, fail-safe `ModuleManager.getAdaptiveRuntimeState()` read and min-clamps the
  resolved `batchSize` — configured `0` (unbounded) takes the applied directive,
  configured `> 0` takes `min(configured, directive)`; `<=0`/absent module/getter
  failure means no directive. Baked into the immutable profile → subsequent
  resolutions only. This is the single pinned ambient `ModuleManager` read in the
  otherwise pure resolver (same class as the worker pool's `resolveLiveCeiling()`).
- `UnconstrainedPerformanceConstraints` — fallback `LxPerformanceConstraintsInt` used when the
  perf module is absent (all ceilings `0` = unconstrained).

Consumers never call the resolver directly; `ExecutionManagerModule` / `CycleControllerModule`
resolve profiles internally at run time.

**Last verified:** 2.0.0 — 2026-12-23
