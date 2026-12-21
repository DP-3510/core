# Diagram catalog — universal-registry docs (ur-19)

Durable record of the Mermaid diagrams delivered by ur-19, where they live,
and the file:line evidence each was verified against. Paths are relative to
`core/src/main/java/io/github/dp3510/core/` unless noted. The shipped pages
are `docs/core/universal-registry.md` (all four diagrams) — this file is the
verification draft the spec's "file:line anchors in the draft" acceptance
refers to.

## D1 — Architecture overview

Location: `docs/core/universal-registry.md` §"Architecture overview".

Verified wiring:

- `RegistryBootstrapModule` created and `processing()` invoked inside
  `CoreStarterModule.processing()` — `core/core/CoreStarterModule.java:95-96`;
  `completeBootstrap()` on both success exits — `:160` (basic path) and
  `:275` (final path before `STARTED`).
- Manager creation via `RegistryManagerModule.createWithRootRegistry` —
  `core/registry/RegistryManagerModule.java:252`; root self-registration
  inside the factory (`:262`).
- Module-registry stores registered at bootstrap open —
  `core/core/RegistryBootstrapModule.java:167-197`
  (`registerModuleRegistryStores` collects `getRegistryStore()` from
  `ModuleManagerModule`, `BuilderRegistry`, `ModuleFactoryRegistry`).
- Store ids/owners: `core-module-registry` `core/core/ModuleManagerModule.java:49,80`;
  `core-builder-registry` `core/core/BuilderRegistry.java:27,34`;
  `core-module-factory-registry` `core/core/ModuleFactoryRegistry.java:27,34`.
- Consumer lazy self-registration — `core/core/ModuleManager.java:111-131`
  (`registerConsumerRegistryStore`: no-op while manager absent / store isRoot /
  already registered; check+register under the store monitor); call sites
  `terminal/TerminalModule.java:137,162,187`,
  `secrets/SecretManagerModule.java:324`,
  `execution/ExecutionManagerModule.java:1359`.
- `LxRegistryInt`/`LxRegistryManagerInt` are the only contracts;
  `RegistryModule`/`RegistryManagerModule` the sole implementations —
  `interfaces/registry/LxRegistryInt.java:31`,
  `interfaces/registry/LxRegistryManagerInt.java:36`.

## D2 — Registry state machine (lock states + bootstrap phases)

Location: `docs/core/universal-registry.md` §"Registry state machine".

Verified transitions:

- Default `LOCK_STATE = UNLOCKED` — `core/registry/RegistryModule.java:84`
  (two-arg ctor delegates with `RegistryLockState.UNLOCKED`, `:72`).
- `requestLock()` -> `applyLockTransition(LOCKED)` under `MUTATION_LOCK` —
  `:212-220`; idempotent same-state short-circuit at `:753-754`.
- `requestUnlock()` no-arg: ROOT always `WARNING`-rejected
  (`:169-170`); non-root and token paths transition via
  `applyLockTransition(UNLOCKED)` — `:175,201`.
- `requestUnlock(token)` overload — `:191-204`; token bound to registry id.
- `mutateUnlocked(token, batch)` — `:237-258`; `applyUnlockedBatch`
  snapshots prior `LOCK_STATE`/`ENTRIES`/indexes and restores them
  (`:793,:808-830,:864`) — the self-loop edge.
- LOCKED mutation rejection — per-op guards e.g. `:954` (typed register),
  `:996`, `:1032`, `:1079`, `:1119`, `:1152`.
- `lockIfUnlocked()` atomic UNLOCKED-consume — `:264-270`; used by
  `RegistryManagerModule.applyUnregisterRegistry` —
  `core/registry/RegistryManagerModule.java:325-330`.
- Bootstrap phase: `BOOTSTRAP_PHASE` starts `IN_PROGRESS`
  (`RegistryManagerModule.java:42`); `completeBootstrap()` flips to
  `COMPLETED` once under `REGISTRIES_LOCK`, repeated call `WARNING`-rejected
  (`:189-200`).
- Ordering invariant LOCK-before-phase —
  `core/core/RegistryBootstrapModule.java:113-135` (`completeBootstrap`
  calls `rootRegistry.requestLock()` first, returns ERROR leaving phase
  `IN_PROGRESS` on failure).
- Root register gate after COMPLETED —
  `RegistryManagerModule.java:286-293`.

## D3 — Logging interception pipeline

Location: `docs/core/universal-registry.md` §"Logging interception pipeline".

Verified flow:

- `ProcessingResult` ctor calls `emitLogEvent()` —
  `tools/debugging/ProcessingResult.java:127`; `emitLogEvent` builds
  `LogEvent` with the result's own `createdAt` and calls
  `LogOutputModule.getInstance().emitEvent(event)` — `:303-307`.
- `LogOutputModule` owns `LOG_EVENT_PIPELINE` constructed with
  `LogEventGeneratorModule`/`LogEventProcessorModule`/`LogEventRouterModule`
  — `tools/debugging/LogOutputModule.java:40,50-54`; `emitEvent` delegates
  to `LOG_EVENT_PIPELINE.emit` — `:208-212`.
- `LogEventPipelineModule.emit`: null check, interceptor chain iterated over
  an atomic `toArray` snapshot of the `CopyOnWriteArrayList` (ur-18 fix) —
  `tools/debugging/LogEventPipelineModule.java:96-135` (snapshot `:109`);
  interceptor failure/null -> drop with WARNING plumbing result; processor
  failure/null -> suppress; router failure -> WARNING. `emitRaw` generation
  path — `:147-161`.
- Processor gating — `tools/debugging/LogEventProcessorModule.java:27-41`
  (`process`), `isConsoleOutputEnabled` `:49`, `isFileOutputEnabled` `:73`.
- Router — `tools/debugging/LogEventRouterModule.java:111-145` (`route`):
  formats the line, takes `OUTPUT_LOCK` via `logOutput.getOutputLock()`
  (`LogOutputModule.java:232-234`), calls `dispatchLocked`
  (`LogOutputModule.java:238-268`) for console `SINK` + volatile `FILE_SINK`,
  then iterates named-route sinks snapshotted under `ROUTES_LOCK`
  (`LogEventRouterModule.java:55-56,212-219`); sink failures go to
  `printStreamFailure`, never `ProcessingResult`.
- `registerRoute`/`unregisterRoute` — `LogEventRouterModule.java:69-106`.
- Registry-operation events enter the same pipeline —
  `core/registry/RegistryOperationEventEmitter.java:51-75` calls
  `LogOutputModule.getInstance().emitEvent(event)`; payload type
  `RegistryOperationEvent` (`core/registry/RegistryOperationEvent.java`).
- Flattened path preserved: `LogOutputModule.print` —
  `LogOutputModule.java:275-278`; `printCommandOutput` console-only —
  `:178-181`; stream-failure bypass `STREAM_FAILURE_QUEUE` +
  `FAILURE_REPORTER_LOCK` + daemon reporter — `:15-23,43-47`.
- `LogEvent` field set — `tools/debugging/LogEvent.java:42-49`, getters
  `:120-126`.

## D4 — Module migration map

Location: `docs/core/universal-registry.md` §"Module migration map".

Verified migrations (CHM/synchronized -> `RegistryModule` store):

- `ModuleManagerModule` typed+keyed CHMs -> `core-module-registry`
  (`MODULE_STORE = new RegistryModule(MODULE_STORE_ID, false)` —
  `core/core/ModuleManagerModule.java:49,74,80`); ops delegate e.g.
  `:201,:230,:327,:353`; fixed-root pair store is one
  `RegistryMutationBatch` — `:462-463`; seed batch via `applySeedBatch` —
  `:585-601`.
- `BuilderRegistry` -> `core-builder-registry` —
  `core/core/BuilderRegistry.java:27,34` (ops `:81-185` via
  `getRegistryStore()` `:45`).
- `ModuleFactoryRegistry` -> `core-module-factory-registry` —
  `core/core/ModuleFactoryRegistry.java:27,34`.
- `TerminalModule` commands -> `core-terminal-command-registry` —
  `terminal/TerminalModule.java:32,35,63,91`.
- `SecretManagerModule` secrets -> `core-secret-registry` —
  `secrets/SecretManagerModule.java:28,31,36,49`; `SECRET_LOCK`
  `:32,37` preserved (lock order `SECRET_LOCK -> MUTATION_LOCK`).
- `ExecutionManagerModule.registeredWorkloads` ->
  `core-execution-workload-registry` —
  `execution/ExecutionManagerModule.java:88,107,128,150`;
  `activeRuns`/`inFlightRuns`/flags stay CHM+atomics (ur-08a
  NOT-A-REGISTRY).
- NOT-A-REGISTRY set (unchanged concurrency structures): worker pool
  `ownerTokens`/`permitGate`, perf `SERIES`/`HISTORY`/`seriesByScope`,
  scheduler bookkeeping CHMs, progress `SESSIONS`/`CONTROLLER_LOCK` —
  verdicts in `research/ur-08-disposition.md` and
  `research/concurrency-model.md` §7 (local plan artifacts).

## Duplication check (ur-19 acceptance)

`docs/core/module-registry.md` (doc-03a) covers the `ModuleManager`
facade/fixed-root contract from the consumer view; this step's page owns
the universal-registry *subsystem* (contracts, impls, bootstrap wiring,
lock/phase state machines, log pipeline, migration map). No per-subsystem
page content was copied; the new page links to the doc-03a pages instead.
