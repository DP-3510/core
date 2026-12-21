# Concurrency model — per-level contract (spec §20 / ur-09)

Durable record of the FINAL concurrency model after waves A+B
(ur-01..ur-08). Documents, per level: the lock objects, the
happens-before edges, the atomicity guarantees and the forbidden
patterns. Code comments at existing lock-discipline sites point back
here; this file is the source the ur-18 test plan and the doc-*
program consume (reference, don't duplicate).

Sources: stage1-inventory.md §3 (per-level table — every row has a
verdict in §7 below), ur-08-disposition.md (per-store NOT-A-REGISTRY
reasoning), reviews review-ur-04..ur-08c (non-blocking observations
folded into §5), and the lock sites cited inline.

## 1. Registry management level

Owned by `core/registry/RegistryModule.java`,
`core/registry/RegistryManagerModule.java`,
`core/core/RegistryBootstrapModule.java`,
`core/core/ModuleManager.java:registerConsumerRegistryStore`.

### Lock objects

- `RegistryModule.MUTATION_LOCK` — one monitor per registry instance.
  Guards `LOCK_STATE`, `ENTRIES`, `TYPED_INDEX`, `KEYED_INDEX` (all
  three stores are mutated/restored together). Every op — reads
  included — serializes on this single monitor; there is no
  fine-grained CHM concurrency inside a registry anymore.
  `RegistryModule.java:57,101,174,200,216,247,266`.
- `RegistryManagerModule.REGISTRIES_LOCK` — one monitor guarding the
  `LinkedHashMap<String,LxRegistryInt> REGISTRIES` and
  `BOOTSTRAP_PHASE`. `RegistryManagerModule.java:20-31`.
- Store-instance monitor — used ONLY by
  `ModuleManager.registerConsumerRegistryStore`
  (`ModuleManager.java:122`) to serialize the check+register pair of
  lazy self-registration. `RegistryModule` never synchronizes on `this`
  (it uses `MUTATION_LOCK`), so this monitor cannot deadlock.
- `ModuleManager.class` monitor — DCL for the facade singleton
  (`ModuleManager.java:66`) and the lazy-init store sites; see §2.
- `RegistryUnlockToken` — capability object, package-private
  constructor, minted only via
  `RegistryManagerModule.issueUnlockToken` / composition-root
  `RegistryBootstrapModule.issueRootUnlockToken`. NOT a lock; the
  privilege boundary for root UNLOCK.

### States and transitions

- `RegistryLockState` ∈ {UNLOCKED, LOCKED}
  (`interfaces/registry/RegistryLockState.java`). Mutations reject
  while LOCKED.
- Root registry `core-root`: LOCKED after
  `RegistryBootstrapModule.completeBootstrap()` — the LOCK is
  re-asserted BEFORE the phase flip (review-ur-04 F1 ordering
  invariant, `RegistryBootstrapModule.java` completeBootstrap
  comment). Root no-arg `requestUnlock()` is always WARNING-rejected
  (D-UR-2, no exceptions); UNLOCK requires a bound
  `RegistryUnlockToken` (`requestUnlock(token)` /
  `mutateUnlocked(token, batch)`).
- Non-root consumer stores: UNLOCKED for the process lifetime —
  module/secret/command/workload registration legitimately continues
  post-bootstrap. Their LOCK/UNLOCK is a consumer-owned coordination
  domain, not the protected boundary.
- `mutateUnlocked(token, batch)` — UNLOCK -> ops -> restore inside ONE
  `MUTATION_LOCK` hold; the temporary UNLOCKED is unobservable;
  all-or-nothing via pre-batch snapshots of ENTRIES/TYPED_INDEX/
  KEYED_INDEX + prior LOCK_STATE, covering BOTH op rejections and
  unexpected exceptions (review-ur-04 F2/F4: ops list defensively
  copied inside the lock; build the batch fully before handing it
  over).
- `lockIfUnlocked()` — atomic UNLOCKED-consume (UNLOCKED->LOCKED under
  MUTATION_LOCK) used by `RegistryManagerModule` root-unregister gate;
  a removed root is left LOCKED so stale references cannot mutate it.
- Tombstones: `remove`/`unregisterRegistry` leave a REMOVED entry
  retaining the payload for the registry lifetime; no eviction exists
  except test-scoped `clearForTests()`. See §4 forbidden patterns.

### Capability-token trust model (D-UR-2 caveat — review-ur-04 F3)

UNLOCK privilege is capability-by-obscurity, NOT access control:
`issueRootUnlockToken()` is public and unauthenticated; any in-process
caller holding the concrete `RegistryManagerModule` +
`RegistryModule` casts can unlock and mutate the root. Enforcement is
"explicit UNLOCK + WARNING audit events", not prevention of a
determined in-process caller — same trust model as the
`storeFixedRootModule` bypass. Single-JVM framework code has no
stronger boundary; recorded here so no reader mistakes WARNING events
for a security wall.

## 2. Module registry level

Owned by `core/core/ModuleManagerModule.java` (facade,
`LxModuleRegistryInt`), `core/core/ModuleManager.java` (static facade),
`core/core/BuilderRegistry.java`, `core/core/ModuleFactoryRegistry.java`,
wired by `core/core/RegistryBootstrapModule.java`.

- Storage moved off CHM onto three NON-ROOT `RegistryModule` stores
  (ur-05): `core-module-registry` (typed+keyed module entries),
  `core-builder-registry`, `core-module-factory-registry` — all
  consumer-owned, UNLOCKED for process lifetime. All ops serialize on
  each store's `MUTATION_LOCK`.
- Fixed-root guards live on the FACADE, not the store:
  `FIXED_ROOT_KEYS` (5 keys incl. keyed-only `REGISTRY_MANAGER_KEY`)
  and `FIXED_ROOT_PAIRS` (ur-06 type<->key correspondence table;
  `isFixedRootPair` gates the 3-arg `storeFixedRootModule`).
- Atomicity: 3-arg `storeFixedRootModule` writes the typed+keyed pair
  as ONE `RegistryMutationBatch` via `mutateUnlocked` — an observer can
  never see typed-without-keyed (the pre-ur-05 two-CHM-put dual-write
  was non-atomic; now closed).
- Lazy init (`ModuleManager.initX`): construct OUTSIDE
  `synchronized(ModuleManager.class)`, store INSIDE the monitor
  (T-0002 comment at ModuleManager.java:638-646 region). Verified safe
  post-ur-05: `storeFixedRootModule` -> `mutateUnlocked` acquires only
  leaf locks (`MUTATION_LOCK`, then `OUTPUT_LOCK` during result
  construction) — neither ever acquires `ModuleManager.class`.
- Reads serialize on the store's single `MUTATION_LOCK` — the CHM
  fine-grained read concurrency is gone (review-ur-05 O2). Acceptable:
  module-registry writes are bootstrap-time/rare; reads pay one
  uncontended monitor acquisition.
- Known non-atomic edge (accepted): `exists()`->`replace()`
  check-then-act can resurrect a concurrently removed entry because
  universal `replace` is upsert where CHM `replace` returned false on
  absent (review-ur-05 O1). The keyed-only 2-arg
  `storeFixedRootModule` still accepts the three PAIRED fixed-root keys
  and can diverge keyed from typed (review-ur-06 O1 — asymmetric by
  design, production callers use it only for `REGISTRY_MANAGER_KEY`).
  Typed `addModule(Class,T)` has no fixed-root-type guard
  (pre-existing, review-ur-06 O2 — entry only insertable while pair
  absent; next legitimate fixed-root store replaces atomically).

## 3. Invocation level

Owned by `terminal/TerminalModule.java` +
`terminal/available_commands/**` setters.

- Command entries live in NON-ROOT keyed store
  `core-terminal-command-registry` (ur-07, owner `terminal-module`,
  UNLOCKED). place/replace/remove map to exists-pre-check +
  register/replace/remove; `LxTerminalInt` signatures unchanged.
- `TerminalModule.start()` remains `synchronized` (dispatch thread
  start is once-only; unchanged).
- Self-registration is lazy: `ModuleManager.registerConsumerRegistryStore`
  on first place/replace/remove — no-op while the bootstrap manager is
  absent (TerminalModule is created post-bootstrap via `initTerminal`).

## 4. Lifecycle level

Owned by `lifecycle/`, `execution/ExecutionManagerModule.java`
(admission), `core/CoreStarterModule` ordering.

- `CoreLifecycleStatus` — immutable value object stored as a TYPED
  module entry; replacement is a single `storeModule` put (now a store
  op under MUTATION_LOCK). `CoreLifecycleState` enum unchanged.
- `ShutdownControllerModule.SHUTDOWN_LOCK` — static monitor
  serializing the whole shutdown sequence; leaf lock, preserved.
- Execution admission is NOT a registry: `inFlightRuns`
  AtomicInteger CAS ceiling (`tryReserveInFlightSlot`),
  `runSequence`/`shutdownInitiated`/flag atomics, `activeRuns` CHM —
  run-churn lifecycle store + CAS protocol (ur-08a NOT-A-REGISTRY;
  see ur-08-disposition.md). `registeredWorkloads` alone migrated to
  `core-execution-workload-registry`.
- Bootstrap ordering invariant (ur-04 F1): root LOCK before phase
  COMPLETED; a failed LOCK leaves phase IN_PROGRESS/retryable.

## 5. Logging level

Owned by `tools/debugging/LogOutputModule.java` + sinks +
`tools/debugging/{FileLoggingControllerModule,TaskLogSessionControllerModule,
TerminalSessionCaptureControllerModule}.java`.

- `OUTPUT_LOCK` serializes ALL sink writes (console `SINK` then
  `FILE_SINK`); `SINK`/`FILE_SINK` are bare `volatile` swaps
  (`setSink`/`setFileSink`/`resetSink`) — a sink swap can interleave
  with an in-flight print; accepted (stage1-inventory §3 gap note c).
  ur-11: `OUTPUT_LOCK` additionally acquires `ROUTES_LOCK` — but only
  inside `LogEventRouterModule.route()` for the additional-routes
  snapshot (taken while holding `OUTPUT_LOCK`, lock order
  `OUTPUT_LOCK -> ROUTES_LOCK`); `ROUTES_LOCK` itself is a leaf and is
  never acquired under any other lock, so no cycle is created.
- `ProcessingResult` construction prints through `OUTPUT_LOCK` — this
  is why T-0002 exists: no `ProcessingResult` (and therefore no
  `LogOutputModule.print`) may be constructed inside any other held
  lock, or an ABBA cycle against a concurrent logging producer is
  possible.
- Stream-failure path deliberately bypasses the whole chain:
  `STREAM_FAILURE_QUEUE` + `FAILURE_REPORTER_LOCK` + dedicated daemon
  `log-output-stream-failure-reporter` holds NO application lock while
  writing `System.err` (LogOutputModule:15-23 comment); `ThreadLocal`
  reentrancy guard. Failure reports are never part of a lock-ordering
  cycle BY CONSTRUCTION.
- `printCommandOutput` — `System.out.print` under `OUTPUT_LOCK`,
  console-only by design (never reaches file sink).
- `FileLogSinkModule` — `synchronized(this)` per write.
- `FileLoggingControllerModule.LIFECYCLE_LOCK`,
  `TaskLogSessionControllerModule.TASK_LOG_LOCK`,
  `TerminalSessionCaptureControllerModule.CAPTURE_LOCK` (+ volatile
  `ACTIVE_CONTROLLER`/`SHUTDOWN_HOOK`) — all preserved leaf monitors.
- Capture wraps `System.out`/`System.err` via `System.setOut/setErr`;
  session-scoped, restores on close. The 41 direct `System.*` sites
  (stage1-inventory §2.4) are interceptable ONLY while capture is
  active — ur-12 owns their disposition.

## 6. Execution level

Owned by `execution/` + `modules/perf/` + `tools/progress/` +
`secrets/SecretManagerModule.java`.

- Worker pool (`ExecutionWorkerPoolModule`): `ThreadPoolExecutor` +
  bounded queue; `synchronized(permitGate)` check-and-acquire +
  `Semaphore` + `AtomicBoolean shutdownFlag`/`AtomicLong
  permitSequence`; `ownerTokens` lock-free CHM read inside the ≤50 ms
  permit wait loop (ur-08b NOT-A-REGISTRY). T-0002 comment at
  :326-333 — ONLY quiet live-ceiling read + grant math + tryAcquire
  inside the monitor; every ProcessingResult after release.
- Perf metrics (`PerfMetricsRegistryModule`): `SERIES_LOCK` guards the
  LinkedHashMap (insertion order observable), `HISTORY_LOCK` the
  bounded ArrayDeque, `throttleLock` in `ExecutionMetricsRegistryModule`
  the throttled file write; `seriesByScope` lock-free CHM. All hot-path
  quiet — store mutations would emit a ProcessingResult per task/batch
  (log spam) and cannot express value-conditional remove
  (`SERIES.remove(key, series)`) or FIFO eviction. Lock-discipline
  comment at :59-70.
- Scheduler bookkeeping (`ExecutionSchedulerModule`): three CHMs
  (`taskRunStates`/`taskRunWorkloads`/`scheduledRuns`) — ki-12
  diagnostic projection, per-task-run tombstone churn would defeat the
  `releaseWorkload` purge; cross-map consistency unit. NOT-A-REGISTRY.
- Progress sessions (`tools/progress/`): `CONTROLLER_LOCK` serializes
  the ENTIRE `startProgressInternal` critical section — lazy purge →
  parent resolution → id increment → session construction → display
  registration → `SESSIONS.add` — plus every read path (purge+scan).
  `STATE_LOCK`/`RENDER_LOCK` per session; volatile state fields.
  Nested-session rule: inner actions attach to the innermost live
  session; resolution is max-depth/latest-wins by object identity.
  Moving storage into a registry would nest `MUTATION_LOCK` inside
  `CONTROLLER_LOCK` (ABBA exposure — ur-08c review) and cannot express
  the compound critical section; `mutateUnlocked` batches registry ops
  but cannot include display registration or the read-modify-write.
- Secrets (`SecretManagerModule`): secrets live in NON-ROOT store
  `core-secret-registry`; consumer-side `SECRET_LOCK` serializes every
  fetch-or-mutate sequence touching a stored `char[]` (copy-on-read,
  zero-on-replace/remove). Store-op `ProcessingResult`s are honored
  INSIDE `SECRET_LOCK` (ur-07 r1 F1): a LOCKED-store rejection
  propagates and never zeroes a still-ACTIVE array. Lock order is
  consistently `SECRET_LOCK -> MUTATION_LOCK`; no reverse path exists.

## 7. Stage-1 inventory §3 verdicts (acceptance: every row)

| §3 row | Verdict | Now |
|---|---|---|
| Registry creation — DCL on `ModuleManager.class` | KEEP | unchanged (`ModuleManager.java:61-74`) |
| Registry init — construct outside monitor, store inside | KEEP | unchanged; now also covers `storeFixedRootModule`→`mutateUnlocked` (leaf locks only, verified ur-05) |
| Typed/keyed module CRUD — CHM, no registry-wide lock | REPLACE | `core-module-registry` store, single `MUTATION_LOCK` per op |
| Fixed-root store — two CHM puts, non-atomic | REPLACE | one `RegistryMutationBatch` under one `MUTATION_LOCK` hold (`ModuleManagerModule.storeFixedRootModule`) |
| Builder/factory registries — CHM per-key | REPLACE | `core-builder-registry` / `core-module-factory-registry` NON-ROOT stores |
| Terminal commands — CHM + synchronized start() | REPLACE + KEEP | entries in `core-terminal-command-registry`; `start()` still synchronized |
| Invocation/execution admission — atomics + CHMs | KEEP (store part REPLACE) | `registeredWorkloads`→`core-execution-workload-registry`; `activeRuns`/`inFlightRuns`/flags stay CHM+atomics |
| Worker pool — permitGate/Semaphore/atomics/ownerTokens | KEEP | unchanged (ur-08b) |
| Scheduler bookkeeping — 3 CHMs | KEEP | unchanged (ur-08a, ki-12 diagnostic) |
| Task outcome claims — atomic first-wins | KEEP | unchanged |
| Lifecycle — `SHUTDOWN_LOCK`, immutable status module | KEEP | status now a store entry replace; shutdown lock unchanged |
| Logging — `OUTPUT_LOCK`, volatile sinks, reporter thread | KEEP | unchanged; ur-11 rewired the ProcessingResult funnel through the event pipeline — `OUTPUT_LOCK` now also acquires `ROUTES_LOCK` (leaf) inside `route()` (§5/§9) |
| File sink — `synchronized(this)` | KEEP | unchanged |
| Task log sessions — `TASK_LOG_LOCK` | KEEP | unchanged |
| Session capture — `CAPTURE_LOCK` + stream wrap | KEEP | unchanged |
| Progress sessions — `CONTROLLER_LOCK`/`STATE_LOCK`/`RENDER_LOCK` | KEEP | unchanged (ur-08c) |
| Perf metrics — `SERIES_LOCK`/`HISTORY_LOCK`/`throttleLock`/CHM | KEEP | unchanged (ur-08b) |
| Secrets — `synchronized(SECRETS)` map monitor | REPLACE | `SECRET_LOCK` consumer monitor + `core-secret-registry` `MUTATION_LOCK` |
| Environment — immutable `with()` + typed re-store | KEEP | unchanged (re-store is now a store op) |
| — NEW: `RegistryModule.MUTATION_LOCK` | NEW | per-registry single monitor; all entry ops + lock transitions |
| — NEW: `RegistryManagerModule.REGISTRIES_LOCK` | NEW | registry-of-registries map + bootstrap phase |
| — NEW: store-instance monitor in `registerConsumerRegistryStore` | NEW | lazy self-registration check+register serialization |
| — NEW: `RegistryUnlockToken` + `mutateUnlocked`/`lockIfUnlocked` | NEW | root UNLOCK privilege + atomic batch transitions |

## 8. Happens-before edges

- `MUTATION_LOCK` release → subsequent acquire on the SAME registry:
  all entry/metadata/lock-state writes are visible (single monitor,
  no volatile needed inside).
- `REGISTRIES_LOCK` release → registry map + phase visible; manager→
  registry direction only (`getLockState` read under
  `REGISTRIES_LOCK`; a registry NEVER calls back into the manager).
- Store-instance monitor release → `registerConsumerRegistryStore`
  return: the check+register pair is atomic w.r.t. other first-uses;
  a lost race degrades to the manager's duplicate rejection log.
- `ModuleManager.class` monitor release → DCL singleton + stored
  modules visible; construction happened-before via program order +
  monitor release.
- `OUTPUT_LOCK` release → sink writes visible; `volatile SINK`/
  `FILE_SINK` publication for swaps (no ordering vs. in-flight print —
  accepted, §5).
- `volatile` fields (`shutdownFlag`, `permitSequence`, lifecycle
  flags, `ACTIVE`, capture statics) — single-writer/multi-reader
  publication only, no compound invariants.
- `ProcessingResult` construction AFTER leaf-monitor release — the
  DeferredResult-release invariant: every registry op fills a
  `DeferredResult` inside `synchronized (MUTATION_LOCK)` /
  `synchronized (REGISTRIES_LOCK)` and calls `toResult()` only after
  the monitor exits (`RegistryModule.java:247-251,1205-1215`;
  `RegistryManagerModule.java:90-94`). `toResult` constructs the
  `ProcessingResult`, whose log write acquires `OUTPUT_LOCK`, so
  `OUTPUT_LOCK` is only ever acquired by whatever CALLER lock is still
  held at that point — never by `MUTATION_LOCK`/`REGISTRIES_LOCK`
  themselves, and never the reverse (nothing under `OUTPUT_LOCK`
  acquires a caller or leaf lock). This is exactly why T-0002 holds:
  the leaf locks are leaves w.r.t. `OUTPUT_LOCK`.

## 9. Lock-order graph and deadlock analysis

Edges (outer → inner, i.e. may acquire while holding):

```
ModuleManager.class ──► MUTATION_LOCK   (lazy-init storeModule /
                                        storeFixedRootModule calls
                                        inside synchronized(ModuleManager.class)
                                        blocks, ModuleManager.java:452-460 et al.)
ModuleManager.class ──► OUTPUT_LOCK     (ProcessingResult built by those
                                        store calls after leaf release but
                                        still under the class monitor;
                                        also synchronized setEnvironment /
                                        setEnvironmentVariable, :170,:194)
store-instance mon. ──► REGISTRIES_LOCK (registerConsumerRegistryStore
                                        check+register, ModuleManager.java:122-127)
store-instance mon. ──► OUTPUT_LOCK     (registerRegistry's ProcessingResult
                                        is built while the store monitor is held)
REGISTRIES_LOCK ──────► MUTATION_LOCK   (lockIfUnlocked inside
                                        applyUnregisterRegistry,
                                        RegistryManagerModule.java:90-94,:328)
SECRET_LOCK ──────────► MUTATION_LOCK   (SECRET_STORE ops invoked inside
                                        SECRET_LOCK, SecretManagerModule.java:88-93)
SECRET_LOCK ──────────► OUTPUT_LOCK     (store-op ProcessingResult honored
                                        inside SECRET_LOCK, ur-07 r1 F1)
caller locks (any) ───► OUTPUT_LOCK     (via ProcessingResult built while the
                                        caller lock is still held)
CONTROLLER_LOCK / STATE_LOCK / RENDER_LOCK / TASK_LOG_LOCK /
CAPTURE_LOCK / LIFECYCLE_LOCK / SHUTDOWN_LOCK / permitGate /
SERIES_LOCK / HISTORY_LOCK / throttleLock / FAILURE_REPORTER_LOCK /
ROUTES_LOCK = LEAVES (no further lock acquired inside;
                          ProcessingResult built after release)
```

ur-11 addition: `OUTPUT_LOCK ──► ROUTES_LOCK` — `LogEventRouterModule.
route()` synchronizes on `logOutput.getOutputLock()` and then calls
`fetchAdditionalSinks()`, which takes `ROUTES_LOCK` only to snapshot
the route table (`LogEventRouterModule.java:128-143,:215-219`).
`ROUTES_LOCK` is a leaf (register/unregister take it alone and build
their results after release), so this edge cannot close a cycle;
nothing acquires `OUTPUT_LOCK` while holding `ROUTES_LOCK`.

DeferredResult-release invariant (the edge that does NOT exist): there
is no `MUTATION_LOCK → OUTPUT_LOCK` and no `REGISTRIES_LOCK →
OUTPUT_LOCK` edge. Every registry op completes a `DeferredResult`
inside the monitor and builds the `ProcessingResult` (which prints
through `OUTPUT_LOCK`) only AFTER monitor release; `OUTPUT_LOCK` is
therefore acquired solely under whatever caller lock is still held —
all `OUTPUT_LOCK` edges above fan out from caller locks, never from a
leaf lock. This is why T-0002 is load-bearing: keeping `ProcessingResult`
construction outside the leaf monitors is what keeps the leaf locks
leaf.

- `MUTATION_LOCK` and `REGISTRIES_LOCK` are LEAF locks w.r.t. the
  rest of the system: registry ops never acquire another application
  lock inside the monitor (DeferredResult pattern — outcome computed
  inside, `ProcessingResult` built after release, T-0002).
- No edge leads BACK into `ModuleManager.class`, `SECRET_LOCK`,
  the store-instance monitor, `CONTROLLER_LOCK`, or any leaf — and
  `OUTPUT_LOCK` acquires only `ROUTES_LOCK` (inside
  `LogEventRouterModule.route()`, ur-11; `ROUTES_LOCK` is a leaf and
  is never acquired under any other lock) — so no cycle exists
  in the current graph.
- The one structural hazard is caller-discipline: any NEW code that
  constructs a `ProcessingResult` (or calls `LogOutputModule.print`)
  while holding a lock creates a `caller → OUTPUT_LOCK` edge; if that
  caller lock is ever acquired under `OUTPUT_LOCK` elsewhere, ABBA.
  The stream-failure reporter exists precisely to keep failure reports
  out of this graph.
- `CONTROLLER_LOCK` must never gain a `MUTATION_LOCK` edge
  (progress storage stays NOT-A-REGISTRY for this reason, ur-08c).

## 10. Forbidden patterns (pinned)

1. **T-0002 — no `ProcessingResult` inside a lock.** Critical
   sections compute a `DeferredResult`/plain outcome; the
   `ProcessingResult` (which prints through `OUTPUT_LOCK`) is
   constructed after monitor release. Applies to MUTATION_LOCK,
   REGISTRIES_LOCK, SECRET_LOCK, OUTPUT_LOCK's callers, permitGate,
   SERIES/HISTORY/throttle/STATE/RENDER/TASK_LOG/CAPTURE/LIFECYCLE/
   SHUTDOWN locks. `applySeedBatch`/`clearForTests` exist because even
   seed-time logging recurses through `ModuleManager.registry()`.
2. **Tombstone retention is unbounded.** `remove` leaves a REMOVED
   tombstone retaining the payload for the registry lifetime; only
   test-scoped `clearForTests()` purges. NEVER migrate a high-churn or
   large-payload store (run records, sessions, per-task state,
   metrics series) onto a `RegistryModule` — that is the recorded
   NOT-A-REGISTRY criterion (ur-08-disposition.md).
3. **Capability-by-obscurity is not prevention.** Root UNLOCK requires
   an explicit token + WARNING audit events; a determined in-process
   caller can still mint one (§1). Do not describe D-UR-2 as access
   control in docs or reviews.
4. **Consumer-owned stores stay UNLOCKED.** NON-ROOT stores created
   via `new RegistryModule(id, false)` are consumer lock domains kept
   UNLOCKED for the process lifetime; LOCKing one is a consumer-side
   coordination choice (e.g. tests via `getRegistryStore().requestLock()`),
   never a bootstrap concern.
5. **Lazy self-registration is the only path.** Consumer stores call
   `ModuleManager.registerConsumerRegistryStore(store)` on first use —
   never register eagerly in `RegistryBootstrapModule` for stores whose
   owners are constructed inside AND after the window (ur-07/ur-08a).
   Duplicate store ids are rejected by the manager (WARNING); a lost
   registration race degrades to that rejection, never a wrong store.
6. **`getRegistryStore()` is dangerous-use.** It exposes the raw
   `RegistryModule`: `get(key)` returns LIVE payloads (e.g. stored
   `char[]` with no copy) and direct mutations bypass consumer locks
   (`SECRET_LOCK`). Test/bootstrap inspection only — documented on
   `SecretManagerModule`, `TerminalModule`,
   `ModuleManagerModule`, `ExecutionManagerModule` accessors; ur-16
   hardening inventory owns any API restriction.
7. **No `ProcessingResult`-free reads assumption.** Every registry op
   emits a `ProcessingResult` (log line). Do not put registry ops on
   per-item hot paths — that is why execution/perf/progress stores
   stayed NOT-A-REGISTRY.
8. **Check-then-act is the accepted mapping, with known races.**
   exists→register/replace/remove preserves CHM silent-absent
   semantics but admits the §5-documented narrow races
   (exists→replace resurrection, fetch-then-remove TOCTOU,
   duplicate-registration double-log). Do not "fix" them by adding
   locks inside consumer critical sections — the end state is already
   correct; record, don't serialize.

## 11. Accepted non-atomic edges (do not re-litigate)

- `exists()`→`replace()` upsert race (review-ur-05 O1).
- Module-registry reads serialize on one monitor — CHM fine-grained
  concurrency gone (review-ur-05 O2).
- Keyed-only 2-arg `storeFixedRootModule` divergence surface
  (review-ur-06 O1); typed `addModule` missing fixed-root guard
  (review-ur-06 O2) — both pre-existing, listed for ur-16.
- `getRegistryStore()` live-payload exposure (review-ur-07 §5).
- Duplicate store-id rejection is the cross-store same-id guard
  (review-ur-07); two log lines on duplicate workload registration
  (review-ur-08a O1).
- Concurrent double-`unregisterWorkload` can report success for both
  callers — fetch-then-remove TOCTOU, end-state correct
  (review-ur-08a O2); narrow register-rejection-vs-unregister race
  reports the store message instead of "already registered"
  (review-ur-08a O3).
- `SINK`/`FILE_SINK` volatile swap vs in-flight print (stage1 §3 gap c).
- Foreign `LxRegistryInt` impls keep a best-effort `getLockState`
  check in root-unregister — residual TOCTOU window documented
  (ur-04).

## 12. Test pointers (feeds ur-18)

- `RegistryModuleTest`, `RegistryManagerModuleTest`,
  `RegistryProtectionTest` (8 — privilege matrix, token binding, batch
  atomicity under 200-op contender, rollback, WARNING status),
  `RegistryBootstrapModuleTest` (incl. LOCK-before-phase, consumer
  self-registration count=6), `ModuleManagerModuleTest`
  (fixed-root pair table, concurrent store/snapshot atomicity probe),
  `SecretManagerModuleTest` (LOCKED-store rejection keeps active
  secret), `TerminalModuleTest`, `io.github.dp3510.core.execution.**`
  (140 — ki-* preservation).
- ur-18 should add: concurrent `mutateUnlocked` vs `requestLock`
  interleavings, consumer-store LOCKED rejection propagation per
  migrated module, and a lock-order regression probe asserting no
  `MUTATION_LOCK` acquisition under `CONTROLLER_LOCK`/`SECRET_LOCK`
  reverse order.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16 (waves A+B
complete through ur-08c; wave C ur-09..ur-13 pending — §5 logging
funnel will change under ur-11, revisit then).
