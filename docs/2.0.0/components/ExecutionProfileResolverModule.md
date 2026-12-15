# ExecutionProfileResolverModule

`io.github.dp3510.core.execution.ExecutionProfileResolverModule` — resolves the effective
`LxExecutionProfileInt` for a task run. Implements the `ConfigurationResolverInt` SPI and is
exposed as `ModuleManager.getExecutionResolver()` / `initExecutionResolver()`.

## Contract highlights

- `resolve(...)` → `ProcessingResult<LxExecutionProfileInt>` — applies the resolution chain
  task > workload > `ExecutionDefaults` > global clamps documented in
  [../execution/configuration.md](../execution/configuration.md), including the composed
  concurrency `min()` formula and live tighten-only perf-module ceiling re-reads.
- `UnconstrainedPerformanceConstraints` — fallback `LxPerformanceConstraintsInt` used when the
  perf module is absent (all ceilings `0` = unconstrained).

Consumers never call the resolver directly; `ExecutionManagerModule` / `CycleControllerModule`
resolve profiles internally at run time.
