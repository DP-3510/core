# Review — ur-09 (spec §20 concurrency model doc)

**Verdict: CHANGES-NEEDED** — one localized defect in the §9 lock-order
graph (a lock edge that does not exist in code, contradicting the doc's
own T-0002/leaf-lock claims). Everything else verified accurate.

## Scope reviewed

- `plan/universal-registry/research/concurrency-model.md` (415 lines,
  read in full)
- Pointer comments: `LogOutputModule.java:23`,
  `ExecutionWorkerPoolModule.java:334`, `PerfMetricsRegistryModule.java:67`
- `STATUS.md` ur-09 entries; spec `01-architecture-plan.md` ur-09
  (~lines 296-315)
- Cross-checked against source: `registry/RegistryModule.java`,
  `registry/RegistryManagerModule.java`, `core/RegistryBootstrapModule.java`,
  `core/ModuleManager.java`, `core/ModuleManagerModule.java`,
  `secrets/SecretManagerModule.java`, `terminal/TerminalModule.java`,
  `tools/debugging/LogOutputModule.java`,
  `execution/ExecutionWorkerPoolModule.java`,
  `execution/ExecutionSchedulerModule.java`,
  `modules/perf/PerfMetricsRegistryModule.java`,
  `tools/progress/TerminalProgressControllerModule.java`
- `mvn -B -ntp -q -f core/pom.xml compile` — green (re-run by reviewer).

## Required fix

### F1 — §9 lock-order graph asserts a non-existent `MUTATION_LOCK → OUTPUT_LOCK` edge

The diagram (`concurrency-model.md:296-306`) draws:

```
ModuleManager.class ──► MUTATION_LOCK ──► OUTPUT_LOCK
store-instance mon. ──► REGISTRIES_LOCK ──► MUTATION_LOCK
SECRET_LOCK ──────────► MUTATION_LOCK ──► OUTPUT_LOCK
```

Under the doc's own edge definition ("may acquire while holding"),
`MUTATION_LOCK → OUTPUT_LOCK` does **not** exist. Verified in source:
every registry op uses the DeferredResult pattern — the critical section
under `synchronized (this.MUTATION_LOCK)` only mutates state / completes
a `DeferredResult`, and `toResult(result)` (which constructs the
`ProcessingResult` that prints through `OUTPUT_LOCK`) is invoked
**after** monitor release:

- `RegistryModule.require()` — sync block ends before the
  `ProcessingResult.error/success` calls (`RegistryModule.java:399-411`);
  same shape for `register`/`replace`/`mutateUnlocked` (:285-258).
- `RegistryManagerModule.unregisterRegistry` —
  `synchronized (REGISTRIES_LOCK) { applyUnregisterRegistry(...) }`
  then `toResult(result)` outside (:88-97).
- `DeferredResult` is a plain inner class (`RegistryModule.java:1220`);
  `toResult` is a static helper (:1205) — no logging inside the monitor.

This is exactly T-0002, which the doc itself pins in §10.1 and whose
correctness the §9 bullets state explicitly ("`MUTATION_LOCK` and
`REGISTRIES_LOCK` are LEAF locks … registry ops never acquire another
application lock inside the monitor"). The ASCII graph contradicts both.

The **real** edges (verified) are:

- `ModuleManager.class → MUTATION_LOCK` — `synchronized
  (ModuleManager.class)` init blocks call
  `registry().storeFixedRootModule(...)` → `mutateUnlocked`
  (`ModuleManager.java:452-460` region).
- `ModuleManager.class → OUTPUT_LOCK` — `setEnvironment` /
  `setEnvironmentVariable` are `synchronized` static methods
  (`ModuleManager.java:170,194`) that construct `ProcessingResult`
  (→ `LogOutputModule.print` → `OUTPUT_LOCK`,
  `LogOutputModule.java:194`) while holding the class monitor; also any
  `storeFixedRootModule`→`toResult` result built while the caller still
  holds `ModuleManager.class`.
- `store-instance monitor → REGISTRIES_LOCK` **and** `→ OUTPUT_LOCK` —
  `registerConsumerRegistryStore` (`ModuleManager.java:111-131`) calls
  `getRegistry`/`registerRegistry` (REGISTRIES_LOCK) and the returned
  `ProcessingResult` is built before the store monitor is released.
- `REGISTRIES_LOCK → MUTATION_LOCK` — `applyUnregisterRegistry` calls
  `lockIfUnlocked()`/`getLockState()` under `REGISTRIES_LOCK`
  (`RegistryManagerModule.java:319-330`). Correctly drawn.
- `SECRET_LOCK → MUTATION_LOCK` and `SECRET_LOCK → OUTPUT_LOCK` —
  store-op `ProcessingResult`s are honored *inside* `SECRET_LOCK`
  (ur-07 r1 F1; `SecretManagerModule.java:88-249`). The chained
  `MUTATION_LOCK → OUTPUT_LOCK` tail is again the false edge.
- `caller locks (any) → OUTPUT_LOCK` via `ProcessingResult` — correct
  and the right way to express the general hazard.

Suggested fix: redraw as fan-out edges (e.g.
`ModuleManager.class ──► {MUTATION_LOCK, OUTPUT_LOCK}`,
`store-instance mon. ──► {REGISTRIES_LOCK, OUTPUT_LOCK}`,
`SECRET_LOCK ──► {MUTATION_LOCK, OUTPUT_LOCK}`), or keep chains but
replace the `MUTATION_LOCK ──► OUTPUT_LOCK` segment with an explicit
note that `MUTATION_LOCK`/`REGISTRIES_LOCK` are leaves and the
`OUTPUT_LOCK` acquisition happens only after release under whatever
caller lock is still held. Also tighten §8's last bullet
(`concurrency-model.md:288-290`): "this edge only ever points
leaf-lock → OUTPUT_LOCK" is muddled — after release there is *no*
leaf-lock→OUTPUT_LOCK edge at all; the edge is caller-lock→OUTPUT_LOCK
(and OUTPUT_LOCK never acquires a caller lock, which is the actual
invariant worth stating).

## Verified accurate (no action needed)

- **§1 registry mgmt**: `MUTATION_LOCK` per instance guarding
  LOCK_STATE/ENTRIES/TYPED_INDEX/KEYED_INDEX; `RegistryModule` never
  synchronizes on `this` (all sites are `synchronized
  (this.MUTATION_LOCK)`); `REGISTRIES_LOCK` guards REGISTRIES +
  BOOTSTRAP_PHASE; store-instance monitor only in
  `registerConsumerRegistryStore`; `RegistryUnlockToken` capability
  model; LOCK-before-phase ordering invariant
  (`RegistryBootstrapModule.completeBootstrap` re-asserts
  `requestLock()` before the phase flip — matches review-ur-04 F1 fix);
  `mutateUnlocked` single-hold UNLOCK→ops→restore with snapshot
  rollback; `lockIfUnlocked` atomic consume leaving removed root LOCKED;
  tombstone retention. All confirmed in source.
- **§2 module registry**: three NON-ROOT stores
  (`core-module-registry`, builder/factory stores —
  `ModuleManagerModule.java:49`), `FIXED_ROOT_KEYS`/`FIXED_ROOT_PAIRS`
  (:52-67), 3-arg `storeFixedRootModule` as one `RegistryMutationBatch`
  via `mutateUnlocked(null, batch)` (:442-465), lazy-init
  construct-outside/store-inside monitor, single-monitor read
  serialization (ur-05 O2), exists→replace upsert race (ur-05 O1),
  keyed-only 2-arg divergence (ur-06 O1), `addModule` missing
  fixed-root guard (ur-06 O2). All match reviews and code.
- **§3 invocation**: `core-terminal-command-registry` NON-ROOT keyed
  store (`TerminalModule.java:32,63`), exists-pre-check mapping,
  `synchronized start()` (:239), lazy self-registration. Confirmed.
- **§4 lifecycle**: `SHUTDOWN_LOCK` preserved; execution admission
  atomics/CHM kept (ur-08a NOT-A-REGISTRY); `registeredWorkloads` →
  `core-execution-workload-registry` (`ExecutionManagerModule.java:88`);
  bootstrap ordering. Confirmed.
- **§5 logging**: `OUTPUT_LOCK` serializes sink writes
  (`LogOutputModule.java:194`), volatile `SINK`/`FILE_SINK` (:31-32),
  `STREAM_FAILURE_QUEUE`/`FAILURE_REPORTER_LOCK`/dedicated reporter
  holding no app lock (:26-28,110-157), `printCommandOutput`
  console-only under `OUTPUT_LOCK` (:162-167), preserved leaf monitors,
  honest flag that **ur-11 will rewire the funnel** (§7 Logging row +
  Last-verified note) — good, not a gap; §12 already scopes ur-18
  probes accordingly.
- **§6 execution**: `permitGate`/`Semaphore`/`shutdownFlag`/
  `permitSequence`/lock-free `ownerTokens` CHM
  (`ExecutionWorkerPoolModule.java:52-98`); `SERIES_LOCK`/`HISTORY_LOCK`
  guarding raw collections with `ProcessingResult` after release
  (`PerfMetricsRegistryModule.java:59-126`); three scheduler CHMs
  (`ExecutionSchedulerModule.java:62-64`); `CONTROLLER_LOCK` compound
  critical section + nested-session rule + explicit "never gain a
  MUTATION_LOCK edge" (`TerminalProgressControllerModule.java:17,61`);
  `SECRET_LOCK → MUTATION_LOCK` consistent order, store results honored
  inside the lock. Confirmed.
- **§7 verdict table**: stage1-inventory §3 actually contains **19**
  inventory rows (the "21" in the implementer report/STATUS is a
  miscount — harmless). All 19 rows are verdicted KEEP/REPLACE plus 4
  NEW rows = 23 table lines; acceptance "every §3 row has a verdict" is
  met. Each verdict matches the post-ur-08 code state.
- **§10 forbidden patterns**: all 8 are the right ones and accurately
  stated — T-0002 (verified the DeferredResult discipline holds),
  tombstone retention, capability-by-obscurity (ur-04 F3),
  consumer-owned UNLOCKED stores, lazy self-registration as the only
  path, `getRegistryStore()` dangerous-use (accessors confirmed at
  `SecretManagerModule.java:49`, `TerminalModule.java:91`,
  `ModuleManagerModule.java:94`, `ExecutionManagerModule.java:150`),
  per-op `ProcessingResult` log cost, accepted check-then-act races.
- **§11 accepted non-atomic edges**: all folded caveats present and
  accurately stated — ur-04 F3 (also §1), ur-05 O1/O2, ur-06 O1/O2,
  ur-07 dangerous-use/duplicate-id/TOCTOU, ur-08a O1-O3 (double-log,
  double-unregister TOCTOU, register-rejection race), ur-08c
  nested-session/CONTROLLER_LOCK rule, stage1 §3 gap notes (a)-(d)
  distributed correctly.
- **§12 test pointers**: all named test classes exist
  (`RegistryModuleTest`, `RegistryManagerModuleTest`,
  `RegistryProtectionTest`, `RegistryBootstrapModuleTest`,
  `ModuleManagerModuleTest`, `SecretManagerModuleTest`,
  `TerminalModuleTest`, `io.github.dp3510.core.execution.**`).
- **Pointer comments**: comment-only additions at sensible locations —
  `LogOutputModule.java:23` (inside the stream-failure bypass comment
  block, spec cited :15-23), `ExecutionWorkerPoolModule.java:334`
  (permit-gate T-0002 block, spec cited :326),
  `PerfMetricsRegistryModule.java:67` (lock-discipline header, spec
  cited :59). Each is a two-line `ur-09:` pointer; zero code change.
- **Placement**: `plan/universal-registry/research/` is exactly what the
  spec `touches:` field prescribes (`concurrency-model.md (new)` there,
  plus a docs/ hand-off note for the doc-* program — the doc itself
  states it is the source doc-* consumes, "reference, don't
  duplicate"). Acceptable; no docs/ page required from this step.
- **STATUS.md**: ur-09 row + delivery log entry present and accurate
  (modulo the "21 rows" miscount noted above).

## Summary for parent agent

Deliverable is high quality and ~95% verified against source. One
required fix: the §9 ASCII lock-order graph (and the §8 last bullet)
draw/assert a `MUTATION_LOCK → OUTPUT_LOCK` edge that cannot exist under
T-0002 — redraw as fan-out caller→OUTPUT_LOCK edges and state that
`MUTATION_LOCK`/`REGISTRIES_LOCK` never acquire `OUTPUT_LOCK` inside the
monitor. Small, localized edit to `concurrency-model.md` only; no code
changes needed. After that fix this is approvable.
