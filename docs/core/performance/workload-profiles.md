# Per-workload runtime performance profiles

perf-module configuration is two-level (sections/07 §4):

1. **App-level** — `PerformanceTuningModule` env vars (see
   [configuration.md](configuration.md)): JVM/app-wide ceilings and
   policies.
2. **Per-workload runtime** — `WorkloadPerformanceProfile` objects
   (`modules/perf/models/WorkloadPerformanceProfile.java`, contract
   `LxWorkloadPerformanceProfileInt`): immutable value objects carrying
   performance **intent** — hints, never policy.

Env vars cannot express per-workload configuration; profiles are
programmatic by design. Consumers may implement `LxWorkloadPerformanceProfileInt`
themselves — the contract is the interchange point.

## Profile fields

| Field | Type | Meaning |
|-------|------|---------|
| `workloadId` | String | unique workload id the profile scopes to (kebab/dot id convention) |
| `taskId` | String | optional task scoping — `null` = workload-wide |
| `displayName` | String | human-readable name; `null` → consumers fall back to the id |
| `requestedBatchSize` | int | preferred batch size hint — `0` = unspecified |
| `requestedConcurrency` | int | preferred concurrency hint — `0` = unspecified |
| `requestedWorkerPriority` | int | JVM thread-priority hint (1..10) — `0` = unspecified |
| `memoryBudgetBytes` | long | optional soft memory budget — `0` = none declared |
| `expectedElementsPerCycle` | long | expected elements/cycle for rate baselines — `0` = unspecified |
| `metricLabels` | `Map<String,String>` | tags attached to the workload's metrics series; never null, unmodifiable |

`WorkloadPerformanceProfile.defaults(workloadId[, taskId])` builds the
all-unspecified fallback profile.

## Resolution order and the composed clamp

Per key, resolution falls through:

```text
task profile  →  workload profile  →  WorkloadPerformanceProfile.defaults()  →  app-level ceilings
```

Every limit-type value then resolves through the composed clamp — the
strictest plane wins:

```text
effective = min( executionCeiling, perfCeiling, workloadRequest )
```

implemented by `WorkloadPerformanceProfile.applyComposedClamp(int|long,
int|long, int|long)` — non-positive inputs normalize to `MAX_VALUE`, so
app-level ceilings always cap profile hints and no plane can raise another's
ceiling. The **enforcement point is the execution resolver**
(`ExecutionProfileResolverModule`, which never reads `ModuleManager` — perf
ceilings arrive via the injected `LxPerformanceConstraintsInt`); perf-module
supplies ceilings and profile defaults only. See
[perf-module.md](perf-module.md#composed-clamp-core-orchestrates-perf-supplies-ceilings).

## Registration and metrics attribution

Profiles are registered through the metrics surface —
`LxPerfMetricsInt.registerWorkloadProfile(profile)` /
`unregisterWorkloadProfile(workloadId)`, or the convenience
`PerfMetricsFacade.registerWorkloadProfile` — which stores them on the
matching `WorkloadMetricSeries`: `metricLabels` tag the series and
`expectedElementsPerCycle` feeds rate baselines. Registration is
quiet-path and degrades to `NullPerfMetrics` no-ops when the perf plane is
absent.

Scope-key convention is `workloadId[/taskId]`; the series parser splits on
the first `/`, so a `taskId`-scoped profile attributes metrics to the task
series while a workload-wide profile covers `workloadId` scopes.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
