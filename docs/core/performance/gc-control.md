# GC control

`GcControllerModule` (`core/modules/perf/GcControllerModule.java`, contract
`LxGcMonitoringInt`) owns GC monitoring and the explicit-GC request policy.
It starts only when `PERF_GC_MONITOR_ENABLED=true` (default). Internals:
`GcMonitorModule` (MXBean counters + notification listener + rolling stats)
and the policy evaluator on the controller itself.

Daemon thread: `perf-gc-controller`. The GC notification listener is
event-driven, not a scheduler — MXBean notifications arrive on the MXBean
server thread and append to a bounded ring buffer under a short lock (no
`ProcessingResult` construction inside the lock).

## Monitoring surface

JVM-wide only — **GC events cannot be attributed to a task or workload**.
Correlation with workloads is temporal hint data (see
[metrics-and-persistence.md](metrics-and-persistence.md#workload-metric-series)).

| Source | Data |
|--------|------|
| `GarbageCollectorMXBean` (all collectors) | collection count, collection time per collector (young/old/full split by name) |
| `GarbageCollectionNotificationInfo` (when `PERF_GC_NOTIFICATION_ENABLED=true`) | per-event pause timestamps, `GcInfo` memory before/after per pool → `GcEventSummary` ring (bounded, default 100 events) |
| `MemoryPoolMXBean` deltas | per-pool reclaimed-bytes estimate around collections |

`fetchGcStatsSnapshot()` returns an immutable `GcStatsSnapshot`
(`modules/perf/models/GcStatsSnapshot.java`):

- `totalCollections`, `totalCollectionTimeMillis`;
- `collectionsPerMinute`, `averagePauseMillis`, `maxPauseMillis`;
- `reclaimedBytesEstimate`, `gcTimeShare` (GC time / wall time);
- `collectionsByCollector`, `collectionTimeMillisByCollector`;
- `recentEvents` — bounded ring of `GcEventSummary` (pause kind
  young/old/full/other via `GcPauseKind`, duration, pool deltas).

`PERF_GC_PAUSE_WARNING_MS` (>0) warns on pauses longer than the threshold.
`PERF_GC_NOTIFICATION_ENABLED=false` keeps counter-based monitoring but
registers no listeners — recent-event detail is then unavailable.

## Explicit-GC request policy

`evaluateGcRequest(GcRequestContext)` decides allow/deny for every request;
each decision (with reason) is logged and metered. Gates, evaluated in order:

1. `PERF_EXPLICIT_GC_ENABLED` must be `true` — the master permit for
   policy-driven `System.gc()`.
2. `context.isAutomatic()` requests additionally need
   `PERF_GC_AUTO_REQUEST_ENABLED=true`; manual/operator requests skip this
   gate.
3. JVM `-XX:+DisableExplicitGC` detection (`isExplicitGcDisabled()`,
   populated from the memory engine's `RuntimeMXBean` scan) denies the
   request.
4. **Rate limits**: `PERF_GC_REQUEST_COOLDOWN_MS` between allowed requests;
   `PERF_GC_REQUEST_MAX_PER_WINDOW` per rolling window — window =
   `PERF_MONITOR_INTERVAL_MS × 60` floored at 60 s. The cooldown check, window
   prune/size check, trigger verdict, and the allow-time recording all happen
   inside **one** `POLICY_LOCK` critical section, so concurrent
   `evaluateGcRequest` callers cannot exceed the window limit or slip past
   the cooldown — at most `PERF_GC_REQUEST_MAX_PER_WINDOW` requests are
   allowed per window no matter how many evaluators race.
5. **Automatic triggers** (manual requests skip): a cleanup point present,
   heap % ≥ `PERF_GC_AUTO_REQUEST_HEAP_PERCENT`, or allocation rate > 2×
   `PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC` ("sustained" tracking is the
   caller's responsibility — the context carries a single reading).

Consumers: the memory cleanup pipeline
(`MemoryManagerModule.requestCleanup`, see
[memory-management.md](memory-management.md#cleanup-points)) is the only
in-module caller today. The interactive **`$ gc`** command
(`terminal/available_commands/main/GcCommand.java`) calls `System.gc()`
directly with before/after heap reporting — it is an unconditional operator
override that bypasses this policy entirely.

## JVM-wide honesty notes

- GC statistics are JVM-wide; a workload active during a pause *may* have
  caused it — surfaced only as the `gcCorrelation` hint / `GC_PAUSES`
  column, never as fact.
- `System.gc()` requests are synchronous cooperative pause points; the
  cleanup caller blocks for the pause.
- Detection of `DisableExplicitGC` covers the command-line flag via
  `RuntimeMXBean.getInputArguments()`; exotic mechanisms (agents, runtime
  flag changes) are a documented limitation.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
