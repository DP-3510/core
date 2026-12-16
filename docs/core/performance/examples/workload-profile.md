# Example: per-workload performance profile

A consumer registers a `WorkloadPerformanceProfile` (or any
`LxWorkloadPerformanceProfileInt`) through the metrics surface to attach
performance intent and metric labels to a workload:

```java
import io.github.dp3510.core.modules.perf.models.WorkloadPerformanceProfile;
import io.github.dp3510.core.modules.perf.PerfMetricsFacade;

PerfMetricsFacade perfMetrics = new PerfMetricsFacade();

Map<String, String> labels = new LinkedHashMap<>();
labels.put("strategy", "batch-reload");
labels.put("owner", "market-data");

WorkloadPerformanceProfile profile = new WorkloadPerformanceProfile(
    "market-data-klines",   // workloadId
    null,                   // taskId — null = workload-wide
    "Market data klines",   // displayName
    2048,                   // requestedBatchSize hint
    4,                      // requestedConcurrency hint
    0,                      // requestedWorkerPriority — JVM default
    0L,                     // memoryBudgetBytes — no soft budget
    100000L,                // expectedElementsPerCycle for rate baselines
    labels
);

perfMetrics.registerWorkloadProfile(profile);
```

What happens:

- The profile is stored on the workload's `WorkloadMetricSeries`; its
  `metricLabels` tag every metric and `expectedElementsPerCycle` feeds rate
  baselines (see [metrics-and-persistence.md](../metrics-and-persistence.md)).
- The hints participate in resolution as the *request* plane of the
  composed clamp: `min(executionCeiling, perfCeiling, request)` — so
  `requestedConcurrency=4` can never exceed `PERF_MAX_WORKER_THREADS` or the
  execution ceiling, and `0` means "unspecified, fall through" (see
  [workload-profiles.md](../workload-profiles.md)).
- With no perf plane assembled, `registerWorkloadProfile` degrades to a
  `NullPerfMetrics` no-op — registration is always safe.

Unregister when the workload is retired:

```java
perfMetrics.unregisterWorkloadProfile("market-data-klines");
```

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
