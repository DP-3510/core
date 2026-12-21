# ur-08 disposition table — stage1-inventory §1 mechanisms

Per-store share of the ur-08 output required by
`sections/01-architecture-plan.md` ur-08 ("every inventory §1 mechanism →
MIGRATED / ADAPTED / NOT-A-REGISTRY(reason)"). ur-08 was split per D-UR-3:
each sibling appends its OWN marked section below; do not edit another
sibling's section.

Legend: MIGRATED = storage/locking now delegated to a non-root
`RegistryModule` store; ADAPTED = still consumer-side but re-shaped onto
registry semantics; NOT-A-REGISTRY = concurrency structure, stays as-is
(CHM+locks are correct for hot paths and are not registries in the spec's
sense — ur-08 goal text).

---

## ur-08b — worker-pool ownerTokens + perf/execution metrics series

Scope: `execution/ExecutionWorkerPoolModule.java` (`ownerTokens`),
`modules/perf/PerfMetricsRegistryModule.java` (`SERIES`, `HISTORY`),
`execution/ExecutionMetricsRegistryModule.java` (`seriesByScope`,
`scopeOrder`). Covers stage1-inventory §1.7 (perf metrics) and the
worker-pool row of §1.9; scheduler/manager bookkeeping (§1.9 rest) is
ur-08a, progress sessions (§1.6) is ur-08c.

| Inventory mechanism | Disposition | Reason / lock-discipline note |
|---|---|---|
| `ExecutionWorkerPoolModule.ownerTokens` (`ConcurrentHashMap<String,LxCancellationTokenInt>`, :55,:96) | NOT-A-REGISTRY | Hot-path concurrency structure: `ownerTokens.get(ownerId)` runs inside the permit wait loop on every ≤50 ms slice per waiting acquirer — a lock-free CHM read is correct; a `RegistryModule` store would serialize all waiters of the pool on one `MUTATION_LOCK` monitor. register/unregister are run-scoped engine wiring, not managed named entries (no metadata/lifecycle need). `registerOwnerToken`/`unregisterOwnerToken` keep silent CHM put/remove semantics; store `register`/`remove` reject-absent/present semantics would need exists-pre-checks for zero behavioral gain. |
| `ExecutionWorkerPoolModule` `permitGate` + `Semaphore permits` + `AtomicBoolean shutdownFlag` + `AtomicLong permitSequence` | NOT-A-REGISTRY | Concurrency primitives, not a registry: `synchronized(permitGate)` check-and-acquire + `tryAcquire` grant math is the live-ceiling atomicity mechanism (T-0002: no ProcessingResult inside the monitor); Semaphore/atomics have no registry analogue. PRESERVED unchanged (incl. ki-10 OOM shed, ki-11 abandon watchdog, ki-16 permit-Error handling — zero diff on those paths). |
| `PerfMetricsRegistryModule.SERIES` (`LinkedHashMap<String,WorkloadMetricSeries>` + `SERIES_LOCK`, :81,:126) | NOT-A-REGISTRY | Hot-path quiet-path store: every `record*` method is called per task/batch and must stay silent — `RegistryModule.register/replace` always construct a `ProcessingResult` (log per new scope = per taskRun scope key → log spam, contract violation). LinkedHashMap insertion order is observable via `fetchAllSeriesSnapshots`; `closeScope` requires value-conditional remove `SERIES.remove(key, series)` (:458) which `RegistryModule.remove(key)` cannot express (would evict a late-recreated open series — behavioral change). `SERIES_LOCK` discipline PRESERVED: all map access stays inside `synchronized(SERIES_LOCK)`; every ProcessingResult still constructed after monitor release. |
| `PerfMetricsRegistryModule.HISTORY` (`ArrayDeque<PerfSample>` + `HISTORY_LOCK`, :82,:127) | NOT-A-REGISTRY | Bounded rolling window (pollFirst/addLast under `HISTORY_LOCK`, :620-625) — a time-series buffer, not a named registry; no keyed-entry semantics. `HISTORY_LOCK` discipline PRESERVED. |
| `PerfMetricsRegistryModule` sampler scheduler / `LAST_SAMPLE` / `ACTIVE` / GC delta fields | NOT-A-REGISTRY | Single-threaded sampler state (`scheduleAtFixedRate` daemon, volatile flags) — lifecycle/concurrency state, not a registry. Unchanged. |
| `ExecutionMetricsRegistryModule.seriesByScope` (`ConcurrentHashMap<String,ExecutionMetricSeries>` + `scopeOrder` FIFO queue, :69-70,:88-89) | NOT-A-REGISTRY | Hot-path quiet-path store: `seriesFor` get-or-create (`putIfAbsent`) runs on EVERY metric write (`recordTaskCompletion`, scoped handles) — store mutations would emit per-scope logs, breaking the "never emit a log record per metric write" contract (:40-42). FIFO eviction at `MAX_TRACKED_SCOPES` via `scopeOrder` (:617-626) has no store equivalent. `throttleLock` (:71,:479) guards the throttled file-line check-and-set — a throttle primitive, not a registry. All unchanged. |
| `ExecutionMetricsRegistryModule` volatile config fields (`metricsEnabled`, `metricsLogIntervalMs`, `lastMetricsFileWriteAtMs`) | NOT-A-REGISTRY | Volatile scalars — concurrency state, not a registry. Unchanged. |
| stage1-inventory §1.7 sibling perf modules (`MemoryScopeRegistry`, `TempResourceRegistry`, `AdaptivePolicyEngine(Module)`, `GcMonitorModule`, `MemoryManagerModule`, `PerfCoordinatorModule`, `PerformanceConstraintsModule`) | OUT-OF-SCOPE (typed modules) | Registered as typed modules, not §1 store mechanisms; no store fields owned by the three ur-08b files. |
| stage1-inventory §3 concurrency rows — worker pool / perf metrics | KEEP | `permitGate`+Semaphore, `SERIES_LOCK`/`HISTORY_LOCK`, `throttleLock`, CHM `ownerTokens`/`seriesByScope` all preserved verbatim; zero hot-path behavioral change (comment-only diffs). Feeds ur-09 concurrency-model.md. |

Net ur-08b result: **0 stores migrated, 0 behavioral changes** — every
mechanism in scope is a documented NOT-A-REGISTRY concurrency structure.
Code documentation added at the structure sites (comment-only diffs in the
three module files); no `RegistryBootstrapModule.java` edit, no
`ModuleManager.registerConsumerRegistryStore` call site needed (no new
stores exist to self-register).

---

## ur-08c — progress sessions (`tools/progress/`)

Scope: `tools/progress/TerminalProgressControllerModule.java` (`SESSIONS`,
`CONTROLLER_LOCK`), `TerminalProgressModule.java` (`STATE_LOCK`,
`RENDER_LOCK`, volatile fields), `TerminalProgressState`, the renderer
chain (`TerminalProgressRendererResolverModule` + Nested/PreTerminal/
Interactive/Simple renderers + `TransientProgressFooterControllerModule`
+ `TerminalProgressDisplayControllerModule`). Covers stage1-inventory
§1.6 in full.

| Inventory mechanism | Disposition | Reason / lock-discipline note |
|---|---|---|
| `TerminalProgressControllerModule.SESSIONS` (ordered `List<ProgressSession>` under `CONTROLLER_LOCK`) | NOT-A-REGISTRY | Ordered live-session stack, not a named-key store: sessions resolve by object identity (`fetchSessionByProgressUnsafe`) and max-depth/latest-wins (`fetchInnermostSessionUnsafe`) — neither maps onto keyed/typed registry ops. `RegistryModule.remove()` leaves a REMOVED tombstone retaining the entry payload for the registry lifetime; session churn on the hot path would leak one tombstone+session per completed progress (the existing lazy purge exists precisely to avoid this). Purge + parent-resolution + depth computation + display-session registration + `SESSIONS.add` must stay inside ONE `CONTROLLER_LOCK` hold (`startProgressInternal`); a registry would add `MUTATION_LOCK` inside it for zero semantic gain plus per-op `ProcessingResult` logging on the hottest path in the subsystem. |
| `TerminalProgressControllerModule.CONTROLLER_LOCK` critical sections | KEEP (concurrency lock) | All SESSIONS access serialized on one monitor; preserved verbatim — feeds ur-09 concurrency model. |
| `TerminalProgressModule.STATE_LOCK` (state transitions) + `RENDER_LOCK` (frame writes) + volatile `state`/`frontierCellFilled` | NOT-A-REGISTRY | Per-session concurrency locks guarding mutable render state — primitives, not registries. Preserved unchanged (ki-14 async sink + ki-15 status flips untouched). |
| `TerminalProgressState` | NOT-A-REGISTRY | Immutable-ish per-session state object carried by value — data, not a store. |
| Renderer chain (`TerminalProgressRendererResolverModule` → Nested/PreTerminal/Interactive/Simple renderers) + `TransientProgressFooterControllerModule` + `TerminalProgressDisplayControllerModule` | NOT-A-REGISTRY (typed modules / stateless strategies) | Resolver + renderers are typed modules selected per session mode; footer/display controllers are lifecycle/concurrency helpers, not named-key stores. No registry semantics apply. |
| stage1-inventory §3 concurrency rows — progress sessions | KEEP | `CONTROLLER_LOCK`, `STATE_LOCK`, `RENDER_LOCK` all preserved verbatim; zero behavioral change (comment-only diff). Feeds ur-09 concurrency-model.md (nested-session semantics + lock ordering notes recorded here for that step). |

Net ur-08c result: **0 stores migrated, 0 behavioral changes** — SESSIONS
and all progress machinery are documented NOT-A-REGISTRY concurrency
structures. Code documentation added as a comment block on the `SESSIONS`
field; no `RegistryBootstrapModule.java` edit, no
`registerConsumerRegistryStore` call site (no store exists to register).

## ur-08a — scheduler + execution-manager bookkeeping (`execution/ExecutionSchedulerModule.java`, `execution/ExecutionManagerModule.java`)

Scope: stage1-inventory §1.9 entries owned by these two files. Verdict:
**1 store MIGRATED** (`registeredWorkloads` -> `core-execution-workload-registry`,
consumer-owned NON-ROOT `RegistryModule`, UNLOCKED lock domain, lazy
self-registration via `ModuleManager.registerConsumerRegistryStore` on first
use — ur-07 pattern). **4 mechanisms NOT-A-REGISTRY** (documented below and
in code comments).

| inventory entry | mechanism | disposition | reason |
|---|---|---|---|
| §1.9 `ExecutionManagerModule.registeredWorkloads` | `ConcurrentHashMap<String, RegisteredWorkload>` workload-id -> registration record | **MIGRATED** | True named registry: long-lived named entries registered once and removed only by explicit `unregisterWorkload` — the same lifetime profile as the ur-07 terminal-command/secret stores. Ops mapped: `containsKey`/`get` -> `exists`/`get(key, RegisteredWorkload.class)`; `putIfAbsent` -> `register(owner, key, entry)` (atomic reject-on-ACTIVE under `MUTATION_LOCK` = the putIfAbsent race-loser path, remapped to the same "already registered" error, with a non-duplicate store rejection reported under the store's own LogStatus); `remove(key)` returning payload -> fetch-then-`remove` (universal remove rejects absent entries and returns no payload; a concurrent removal between fetch and remove still yields the correct end state and reports success, a still-present entry makes the rejection a real failure). `getRegisteredWorkloadCount` -> `getRegisteredKeys().size()`. Store id `core-execution-workload-registry`, owner `execution-manager-module`, accessor `getRegistryStore()` with the ur-07 DANGEROUS-USE contract note. Tombstone cost: one REMOVED tombstone per explicit unregister — rare administrative churn, same accepted class as `removeCommand`. |
| §1.9 `ExecutionManagerModule.activeRuns` | `ConcurrentHashMap<String, ActiveWorkloadRun>` run-id -> live run record | NOT-A-REGISTRY | Run-churn lifecycle store, not a lookup registry: every finalized run would leave a REMOVED tombstone retaining the entire `ActiveWorkloadRun` graph (latches, listener lists, per-task lifecycle/progress maps, contexts) for the registry lifetime — unbounded RAM growth on exactly the path ki-* hardened, where `activeRuns.remove` currently frees the whole graph. It also participates in the admission/finalization concurrency protocol with `inFlightRuns`: atomic conditional `remove(runId, activeRun)` at both finalization exits, `get(runId) == activeRun` identity checks in `rollbackEscapedRun`, and live `values()` sweeps in `requestGlobalShutdown`/`awaitTermination`/`fetchWorkloadStates`/`onAppActivityChanged`/the abandon watchdog — `RegistryModule` offers no conditional remove and only key-snapshot iteration, so migration would add a second lock domain inside the drain loops for zero semantic gain. CHM is the correct structure; documented on the field. |
| §1.9 `ExecutionManagerModule` admission/coordination atomics (`inFlightRuns`, `runSequence`, `shutdownInitiated`, `appActivitySubscribed`, `shutdownHookRegistered`, `abandonWatchdogRunning`, `abandonWatchdogThread`) | `AtomicInteger`/`AtomicLong`/`AtomicBoolean`/`volatile Thread` | NOT-A-REGISTRY | Counters and once-only transition flags, not entry stores — no keys, no metadata, no lookup. `inFlightRuns` is the CAS-guarded admission ceiling (`tryReserveInFlightSlot`) coordinated with `activeRuns` registration/finalization; CAS semantics have no registry analogue. All ki-09/10/11/12/15/16 behavior preserved verbatim — zero diff on lifecycle/cancellation/state logic. |
| §1.9 `ExecutionSchedulerModule.taskRunStates` / `taskRunWorkloads` / `scheduledRuns` | three `ConcurrentHashMap`s — taskRunId->state, taskRunId->workloadRunId, runId->Boolean | NOT-A-REGISTRY | One diagnostic bookkeeping unit (ki-12: "DIAGNOSTIC PROJECTION only … no production consumers"), not a named registry: written per task-run transition on the terminal-event hot path via `SchedulerBookkeepingListener`, read only through the `mark*`/`fetch*` SPI. A registry store would (a) leave REMOVED tombstones per task run — the highest-churn profile in the subsystem — defeating the lazy `releaseWorkload` purge that exists to free exactly this state; (b) emit a `ProcessingResult` log line per mark/put/remove on the per-task hot path; (c) break the cross-map consistency unit — `taskRunStates`+`taskRunWorkloads` share `taskRunId` keys and `scheduledRuns.putIfAbsent` is the exactly-once listener-attach guard, none of which maps onto independent keyed entries. Documented on the fields; zero code change. |
| §1.9 per-run local `taskLifecycles` (`HashMap<String, LifecycleControllerInt>` in `runWorkload`) | run-scoped local map | NOT-A-REGISTRY | Method-local build-phase scratch map, never shared or looked up by key across calls — not a registry of any kind. Untouched. |
| §1.9 `RunAggregationListener` / `SchedulerBookkeepingListener` / `ActiveWorkloadRun` internals | listener objects and per-run record fields | NOT-A-REGISTRY | Behavioral collaborators/state holders, not stores (`ActiveWorkloadRun` lives in `execution/models/` — ki-* owned, out of ur-08a scope regardless). |

Notes for ur-09 (concurrency model) and reviewers:

- Lock ordering on the migrated path: `workloadRegistry.MUTATION_LOCK` is a
  leaf lock — `RegistryModule` ops construct their `ProcessingResult` after
  releasing it, and the manager never calls back into the store while
  holding another monitor, so no new edge enters the lock graph.
- `registerConsumerRegistryStore` is invoked lazily inside
  `registerWorkload`/`unregisterWorkload`/`runWorkload`/`addRunListener`
  via `ensureWorkloadRegistryRegistered()`; it is a no-op while the
  bootstrap registry manager is absent, so unit tests constructing the
  manager directly are unaffected.
- ki-* wave preservation: the diff touches ONLY the `registeredWorkloads`
  store swap + lazy-registration helper + `getRegistryStore()` accessor +
  documenting comments. `activeRuns`/`inFlightRuns`/lifecycle/cancellation/
  abandon-watchdog/force-finalize code is byte-identical; all CAS claims,
  rollback paths (`discardUnadmittedRun`/`rollbackEscapedRun`), and
  `activeRuns.remove(runId, activeRun)` conditional removes are unchanged.
- `RegistryBootstrapModule.java` NOT edited (sibling steps own it); the
  store self-registers lazily per the ur-07 contract.
