# UR test evidence — function inventory + traceability extension (ur-17)

- Step: `ur-17` (universal-registry wave D — "Extend mat-02/mat-04 coverage to the universal-registry surface")
- Date: 2026-12-16
- Tree: `dev` branch of `DP-3510/core`, universal-registry wave A–C landed uncommitted (ur-01..ur-13 APPROVED per `plan/universal-registry/STATUS.md`)
- Mode: **fallback / merge-delta** — mat-02 (`plan/external-audit/research/feature-inventory.md`) and mat-04 (`plan/external-audit/research/feature-test-matrix.md`) are APPROVED artifacts owned by the external-audit initiative. Per the ur-17 spec fallback, this initiative-local artifact carries the complete ur-* inventory delta + traceability delta in mat-02/mat-04 row format so the external-audit owner (or a later doc-* step) can merge the rows verbatim. The external-audit files were NOT edited (cross-initiative ownership; avoids clobbering an approved baseline).
- Method: mechanical enumeration of the uncommitted ur-* surface (`git status` untracked + diff-scoped public API), every public method mapped to covering test classes by grep over `core/src/test/java`; status legend identical to mat-04 (`covered` / `partial` / `none`).

## 1. New-surface inventory delta (for mat-02 merge)

Stable IDs use the `URC-` (contract) / `URG-` (engine impl) / `URL-` (logging pipeline) prefixes so they cannot collide with mat-02 `IFC-*`/`MOD-*` IDs.

### 1.1 `interfaces/registry/` — 6 files (all NEW, ur-01)

| ID | Public type | Kind | Responsibility |
| --- | --- | --- | --- |
| URC-01 | `LxRegistryInt` | contract | Universal registry: typed + keyed entry stores under one lock domain, ACTIVE/REMOVED tombstones, lock-state gate, metadata snapshots. ~20 public methods (§2.1). |
| URC-02 | `LxRegistryManagerInt` | contract | Registry-of-registries: register/unregister/enumerate, root accessor, bootstrap-phase marker, `completeBootstrap()`. 8 methods (§2.2). |
| URC-03 | `LxRegistryEntryInt` | contract | Immutable entry metadata snapshot: entryId, registryId, type, key, entry, owner, registeredAtMicros, state. 8 getters. |
| URC-04 | `RegistryBootstrapPhase` | enum | `IN_PROGRESS` / `COMPLETED` bootstrap marker. |
| URC-05 | `RegistryEntryState` | enum | `ACTIVE` / `REMOVED` tombstone states. |
| URC-06 | `RegistryLockState` | enum | `UNLOCKED` / `LOCKED` gate states. |

### 1.2 `interfaces/logging/` — 4 NEW contracts + 2 doc-only touches (ur-10/ur-11)

| ID | Public type | Kind | Responsibility |
| --- | --- | --- | --- |
| URL-01 | `LxLogEventGeneratorInt` | contract | Pipeline stage: raw log fields -> `LogEvent<T>` (generation, timestamp stamping). |
| URL-02 | `LxLogInterceptorInt` | contract | Pipeline stage: inspect/transform/drop `LogEvent<?>` before processing; `getInterceptorId()` + `intercept()`. |
| URL-03 | `LxLogProcessorInt` | contract | Pipeline stage: emit/no-emit policy (console/file output toggles). |
| URL-04 | `LxLogRouterInt` | contract | Pipeline stage: route a processed event to sinks; `registerRoute`/`unregisterRoute`/`route`. |
| URL-05 | `LxLogSinkInt` | contract (modified) | Javadoc added; the status-aware default `print(output, errorStream, logStatus)` overload **pre-existed at HEAD** — no signature delta (same kind of change as URL-06). |
| URL-06 | `LxLoggerInt` | contract (modified) | Javadoc-only change — zero new/changed methods (verified via `git diff`: 0 added `public` signatures). |

### 1.3 `core/registry/` — 8 files (all NEW; `RegistryOperationEventEmitter` package-private)

| ID | Public type | Kind | Responsibility |
| --- | --- | --- | --- |
| URG-01 | `RegistryModule` | impl | Sole `LxRegistryInt` implementation: typed+keyed stores, `RegistryEntryModule` metadata, tombstones, `MUTATION_LOCK`, DeferredResult-based lock transitions, impl-only `requestUnlock(token)`, `mutateUnlocked(token,batch)`, `lockIfUnlocked()`, `applySeedBatch`, `clearForTests`. |
| URG-02 | `RegistryManagerModule` | impl | Sole `LxRegistryManagerInt` implementation: registry-of-registries under `REGISTRIES_LOCK`, bootstrap phase, root gate, `issueUnlockToken`, `createWithRootRegistry` factory. |
| URG-03 | `RegistryEntryModule` | impl | `LxRegistryEntryInt` immutable metadata carrier. |
| URG-04 | `RegistryMutationBatch` | impl | Plain-data batch of typed/keyed register/replace/remove ops consumed atomically by `mutateUnlocked`/`applySeedBatch`. 6 `add*` builders + package-private `getMutations()`. |
| URG-05 | `RegistryOperationEvent` | impl | Public immutable structured payload for registry-operation log events (registryId, kind, entryId, owner, entryState, lockState, detail, success, logStatus). 10 getters. Never carries the entry object. |
| URG-06 | `RegistryOperationKind` | enum | 12 operation kinds covering every mutation entry point. |
| URG-07 | `RegistryUnlockToken` | impl | Capability token (package-private ctor — minted only inside `core.registry`); `getRegistryId()` only. Trust model = capability-by-obscurity per ur-04 F3 / concurrency-model §8. |
| URG-08 | `RegistryOperationEventEmitter` | impl (package-private `final class`) | Builds `LogEvent<RegistryOperationEvent>` -> `LogOutputModule.emitEvent`; degrades emission failure to quiet EXCEPTION report. Not public API — inventoried for completeness. |

### 1.4 `core/core/` + `core/core/ModuleManager*` migration surface (ur-03/ur-05/ur-06/ur-07)

| ID | Public type / member | Kind | Responsibility |
| --- | --- | --- | --- |
| URG-09 | `RegistryBootstrapModule` (`core.core`) | impl | Opens/closes the registry bootstrap window inside `CoreStarterModule.processing()`; stores manager under reserved key `REGISTRY_MANAGER_KEY`; `completeBootstrap()` LOCKs root before phase flip; `issueRootUnlockToken()` composition-root path. Public members: `processing()`, `completeBootstrap()`, `issueRootUnlockToken()`, constants `REGISTRY_MANAGER_KEY`/`ROOT_REGISTRY_ID`. |
| URG-10 | `ModuleManager.getRegistryManager()` | facade (new static) | Typed accessor for the `LxRegistryManagerInt` stored under `REGISTRY_MANAGER_KEY`; null before bootstrap open. |
| URG-11 | `ModuleManager.registerConsumerRegistryStore(LxRegistryInt)` | facade (new static) | Lazy idempotent self-registration of consumer NON-ROOT stores with the registry-of-registries; no-op while manager not open / store isRoot / already registered. |
| URG-12 | `ModuleManagerModule.REGISTRY_MANAGER_KEY` + `FIXED_ROOT_PAIRS` + `getRegistryStore()` | impl (modified) | `registry-manager` reserved fixed-root key; declared (type,key) pair table replaces `isFixedRootType` ad-hoc check; module store now backed by NON-ROOT `RegistryModule` (`core-module-registry`); `applySeedBatch`/`clearForTests` impl-only store ops. |
| URG-13 | `BuilderRegistry.getRegistryStore()` / `ModuleFactoryRegistry.getRegistryStore()` | impl (modified) | Concrete `RegistryModule` accessors (`core-builder-registry`, `core-module-factory-registry`); public add/replace/remove/get/exist/require signatures unchanged. |
| URG-14 | `TerminalModule.getRegistryStore()` | impl (modified) | Command store accessor (`core-terminal-command-registry`); `LxTerminalInt` unchanged. |
| URG-15 | `SecretManagerModule.getRegistryStore()` | impl (modified) | Secret store accessor (`core-secret-registry`); `LxSecretStoreInt` unchanged; `SECRET_LOCK` discipline preserved. |
| URG-16 | `ExecutionManagerModule.getRegistryStore()` + `getRegisteredWorkloadCount()` | impl (modified, ur-08a) | `registeredWorkloads` migrated to NON-ROOT `core-execution-workload-registry`; public workload API unchanged. |

### 1.5 `tools/debugging/` log-event pipeline (ur-11, all NEW)

| ID | Public type | Kind | Responsibility |
| --- | --- | --- | --- |
| URL-07 | `LogEvent<T>` | impl | Immutable structured log-event model (createdAt, logStatus, success, message, callerContext, data, stackTrace, dataOutput); timestamp = result construction time. 8 getters + 2 ctors. |
| URL-08 | `LogEventGeneratorModule` | impl | `LxLogEventGeneratorInt` — raw fields -> `LogEvent`. |
| URL-09 | `LogEventProcessorModule` | impl | `LxLogProcessorInt` — emit/no-emit policy; static `isConsoleOutputEnabled`/`isFileOutputEnabled` shared with router. |
| URL-10 | `LogEventRouterModule` | impl | `LxLogRouterInt` — byte-identical line formatting, error-stream derivation, OUTPUT_LOCK-serialized console/file fan-out, named-route table (`registerRoute`/`unregisterRoute`). |
| URL-11 | `LogEventPipelineModule` | impl | Orchestrator: interceptors (registration order, CopyOnWriteArrayList) -> processor -> router; `emit(LogEvent)` + `emitRaw(...)`; `registerInterceptor`/`unregisterInterceptor`. |
| URL-12 | `LogOutputModule` (modified) | impl | Owns the pipeline instance; new `emitEvent`, `registerLogInterceptor`, `unregisterLogInterceptor`; package-private `getOutputLock`/`dispatchLocked` for the router. `ProcessingResult` emission rewired through it (ur-11). |
| URL-13 | `ProcessingResult` (modified) | impl | tryOutPut/printOutput/isOutPutEnabled/isFileOutPutEnabled removed; constructor emits ONE `LogEvent` via `LogOutputModule.emitEvent`; `*WithoutOutput` fabrics never enter the pipeline. |

## 2. Method-level mapping — registry contracts (mat-04 acceptance: every public method -> tests)

Test abbreviations: `RMT` = `core/registry/RegistryModuleTest` (8 tests), `RMeT` = `RegistryManagerModuleTest` (7), `RPT` = `RegistryProtectionTest` (9), `ROET` = `RegistryOperationEventTest` (10), `RBMT` = `core/core/RegistryBootstrapModuleTest` (12), `MMMT` = `core/core/ModuleManagerModuleTest` (13), `SMT` = `secrets/SecretManagerModuleTest`, `TMT` = `terminal/TerminalModuleTest`, `EMMT` = `execution/ExecutionManagerModuleTest` (22).

### 2.1 `LxRegistryInt` / `RegistryModule` (URG-01)

| Method group | Methods | Covering tests | Status |
| --- | --- | --- | --- |
| Identity | `getRegistryId`, `isRoot`, `getLockState` | RMT (all), RPT, RBMT, ROET | covered |
| Lock transitions | `requestUnlock()`, `requestUnlock(token)` (impl-only), `requestLock()` | RMT `testLockGateBlocksEveryMutation`, RPT privilege matrix (9), RBMT `testBootstrapCompletionLocksRootRegistry`, ROET `testLockTransitionsEmitStructuredEvents` | covered |
| Typed mutations | `register(T)`, `replace(T)`, `remove(T)` | RMT lifecycle/duplicate/absent tests, ROET `testTypedEntryMutationsEmitStructuredEvents`, RMT `testLockedMutationWarningRespectsWarningOutPut` | covered |
| Typed reads | `get(T)`, `require(T)`, `exists(T)`, `getRegisteredTypes`, `getEntry(Class)` | RMT `testTypedEntryLifecycle`, `testDuplicateMissingAndAbsentOutcomes`, `testNullAndInvalidArgs` | covered |
| Keyed mutations | `register(key)`, `replace(key)`, `remove(key)` | RMT `testKeyedEntryLifecycle`, ROET `testKeyedEntryMutationsEmitStructuredEvents` | covered |
| Keyed reads | `get(key)`, `get(key,type)`, `require(key)`, `require(key,type)`, `exists(key)`, `getRegisteredKeys`, `getEntry(key)` x2, `getEntries` | RMT keyed lifecycle + tombstone assertions (`getEntries` retains REMOVED), ROET `testReadOperationsDoNotEmitOperationEvents` | covered |
| Atomic batch | `mutateUnlocked(token,batch)` | RPT (6 batch tests: apply/restore, missing privilege, empty batch, rollback on failure, rollback on exception, interleaved-mutation rejection under 200-op contender), ROET `testMutationBatchEmitsSingleStructuredEvent` | covered |
| Impl-only store ops | `lockIfUnlocked`, `applySeedBatch`, `clearForTests` | Indirect: `lockIfUnlocked` via RMeT `testNonRootUnregisterAfterBootstrap` + RBMT post-unregister LOCKED assert; `applySeedBatch`/`clearForTests` via MMMT `testResetForTestsRestoresPostSeedState`, `testModuleStoreIsBackedByUniversalRegistry`, `CoreStarterSeededModulesTest` | covered (indirect — no dedicated unit test; acceptable per mat-04 `covered` definition) |

### 2.2 `LxRegistryManagerInt` / `RegistryManagerModule` (URG-02)

| Method | Covering tests | Status |
| --- | --- | --- |
| `registerRegistry` | RMeT registration/enumeration, RBMT window tests, ROET `testManagerMutationsEmitStructuredEvents` | covered |
| `unregisterRegistry` | RMeT `testNonRootUnregisterAfterBootstrap` (incl. `lockIfUnlocked` LOCKED assert), `testRootUnregisterAllowedDuringBootstrapWindow`, RBMT `testBootstrapWindowAllowsRegistrationsAndPostBootstrapGatesActivate` | covered |
| `getRegistry`, `requireRegistry`, `getRegistryIds`, `getRootRegistry` | RMeT `testRegistryRegistrationEnumerationAndRequire`, `testNullRegistryArgs`, `testCreateWithRootRegistryValidation`, RBMT | covered |
| `getBootstrapPhase`, `completeBootstrap` | RMeT `testBootstrapPhaseTransitionsExactlyOnce`, RBMT `testCompleteBootstrapRequiresOpenedManager`, `testCompleteBootstrapLocksRootBeforeFlippingPhase`, `testRepeatedStarterRunsKeepCompletedPhase` | covered |
| `issueUnlockToken` (impl-only), `createWithRootRegistry` | RPT token-binding tests, RBMT `testIssueRootUnlockTokenRequiresOpenedManager`, RMeT `testCreateWithRootRegistryValidation`, ROET `testManagerDeniedMutationsEmitWarningOperationEvents` | covered |

### 2.3 Remaining registry surface

| Type | Covering tests | Status |
| --- | --- | --- |
| `LxRegistryEntryInt` / `RegistryEntryModule` (URG-03) | RMT entry assertions (entryId/state/owner/registeredAtMicros via `getEntry`/`getEntries`), RBMT metadata asserts, MMMT | covered (indirect — no direct ctor test; immutable snapshot exercised through store reads) |
| `RegistryMutationBatch` (URG-04) | RPT batch tests + ROET single-event test | **partial** — see gap G-2: `addTypedRemove`/`addKeyedRemove` never invoked anywhere |
| `RegistryOperationEvent` + `RegistryOperationKind` (URG-05/06) | ROET (10 tests: per-kind field assertions, exactly-one-event, WARNING gating, reads emit nothing) | covered |
| `RegistryUnlockToken` (URG-07) | RPT binding/denial matrix, RMeT, RBMT | covered |
| `RegistryBootstrapPhase`/`RegistryEntryState`/`RegistryLockState` (URC-04..06) | RMT/RMeT/RPT/RBMT/ROET state assertions | covered |

## 3. Traceability matrix — logging pipeline + bootstrap + migrated stores (mat-04-format delta rows)

| ID | Public type | Covering tests | Status |
| --- | --- | --- | --- |
| URL-01 | `LxLogEventGeneratorInt` | `LogEventPipelineModuleTest` (emitRaw->router metadata intact), `LogEventPipelineContractsTest` | covered |
| URL-02 | `LxLogInterceptorInt` | `LogEventPipelineModuleTest` (registration order, error-drop, replacement), `ProcessingResultEventPipelineTest.testInterceptorReceivesProcessingResultEvents`, ROET (WARNING gating via interceptor observation) | covered |
| URL-03 | `LxLogProcessorInt` | `LogEventPipelineModuleTest` (`testProcessorSuppressesEventWhenAllOutputsDisabled`, `testProcessorPassesEventWhenOnlyFileOutputEnabled`) | covered |
| URL-04 | `LxLogRouterInt` | `LogEventPipelineModuleTest` `RecordingRouter` (contract shape), `ProcessingResultEventPipelineTest` (E2E via built-in router: byte-identity, error stream, file route, sink failures) | **partial** — see gap G-1: `registerRoute`/`unregisterRoute` named-route API of the built-in `LogEventRouterModule` has zero callers and zero tests |
| URL-05 | `LxLogSinkInt` (3-arg default) | `AsyncFileLogSinkModuleTest`, `FileLogSinkModuleTest`, `FileLoggingIntegrationTest` (override/exercise status-aware overload) | covered |
| URL-06 | `LxLoggerInt` (javadoc-only) | existing `LogOutputModule` consumers unchanged; `ProcessingResultEventPipelineTest` | covered |
| URL-07 | `LogEvent<T>` | `LogEventTest` (4: fields, null defaults, status derivation, timestamp fallback), pipeline tests | covered |
| URL-08 | `LogEventGeneratorModule` | `LogEventPipelineModuleTest` | covered |
| URL-09 | `LogEventProcessorModule` | `LogEventPipelineModuleTest` (suppress/pass), `ProcessingResultEventPipelineTest` (`testWarningStatusIsSuppressedWhenAllOutputsDisabled`) | covered |
| URL-10 | `LogEventRouterModule` | `ProcessingResultEventPipelineTest` (9 E2E: byte-identical line, error-stream derivation, dataOutput block, console/file toggles, sink-failure bypass, interceptor receipt) | covered for `route()`/formatting; **partial** for named-route table (G-1) |
| URL-11 | `LogEventPipelineModule` | `LogEventPipelineModuleTest` (6: generation->routing, order, drop, replacement, suppress, file-only) | covered |
| URL-12 | `LogOutputModule` emit/interceptor pass-throughs | `ProcessingResultEventPipelineTest` (`registerLogInterceptor`/`unregisterLogInterceptor` exercised), ROET sink observation | covered |
| URL-13 | `ProcessingResult` pipeline emission | `ProcessingResultEventPipelineTest` (9), ROET, plus entire pre-existing `ProcessingResult` consumer suite (regression) | covered |
| URG-09 | `RegistryBootstrapModule` | RBMT (12: idempotent open, protected key, store registration, consumer self-registration, phase gates, both starter paths, LOCK ordering, token issuance, repeated runs) | covered |
| URG-10 | `ModuleManager.getRegistryManager()` | RBMT (every test resolves the manager through the facade) | covered |
| URG-11 | `ModuleManager.registerConsumerRegistryStore` | Indirect: RBMT `testConsumerStoresSelfRegisterWithManager` + `testModuleRegistryStoresAreRegisteredWithManager` trigger it via SecretManagerModule/TerminalModule/ExecutionManagerModule first-use; no direct unit test of the no-op branches (null/root/already-registered/manager-closed) | **partial** — see gap G-3 |
| URG-12 | `ModuleManagerModule` pair table + store | MMMT (13: pair accept/reject, atomic pair store under concurrency, null-clearing reject, reset, typed/keyed backing) | covered |
| URG-13 | `BuilderRegistry`/`ModuleFactoryRegistry` stores | MMMT `testBuilderAndFactoryRegistrySlotsExist`, `testModuleStoreIsBackedByUniversalRegistry`, RBMT store-registration asserts | covered (indirect — public builder/factory APIs unchanged and pre-covered) |
| URG-14 | `TerminalModule` command store | TMT (command place/replace/remove/fetch suite), RBMT `testConsumerStoresSelfRegisterWithManager` | covered |
| URG-15 | `SecretManagerModule` secret store | SMT (incl. `testLockedStorePutKeepsActiveSecretAndFails`, `testLockedStoreRemoveUseAndClearKeepActiveSecret`, `testEmptyKeyIsRejected`, concurrency zeroing test), RBMT | covered |
| URG-16 | `ExecutionManagerModule` workload store | EMMT (22 workload lifecycle/admission tests exercise register/unregister/get/exists through the migrated store) | covered (indirect — no test asserts the store identity `core-execution-workload-registry` directly; ur-18 candidate) |

## 4. Coverage numbers

| Bucket | Items | covered | partial | none |
| --- | --- | --- | --- | --- |
| New `interfaces/` contracts (URC-01..06, URL-01..06) | 12 | 11 | 1 (URL-04 named-route leg) | 0 |
| New `core/registry/` + `core/core/` impls (URG-01..16, minus package-private emitter counted inside URG-08 row) | 16 | 14 | 2 (URG-04 batch remove-ops leg, URG-11 no-op branches) | 0 |
| New `tools/debugging/` pipeline (URL-07..13) | 7 | 6 | 1 (URL-10 named-route leg — same root cause as URL-04) | 0 |
| **Total distinct public surface items** | **35** | **31** | **4 rows / 3 root causes** (G-1 spans URL-04 + URL-10; G-2 = URG-04; G-3 = URG-11) | **0** |

New dedicated test evidence: **9 test classes, 67 tests** — `RegistryModuleTest` (8), `RegistryManagerModuleTest` (7), `RegistryProtectionTest` (9), `RegistryOperationEventTest` (10), `RegistryBootstrapModuleTest` (12), `LogEventPipelineContractsTest` (2), `LogEventPipelineModuleTest` (6), `LogEventTest` (4), `ProcessingResultEventPipelineTest` (9). All reported green in their step evidence logs (ur-02..ur-13 STATUS rows).

**ur-18 addendum (2026-12-16):** +3 deterministic concurrency test classes / 12 tests — `RegistryConcurrencyTest` (7: root UNLOCK privilege contention, non-root transition+mutation contention, mutateUnlocked batch atomicity under contender+poller, batch-vs-requestLock end-state, root-unregister lockIfUnlocked race, lazy self-registration races, exactly-once operation events under parallel mutations), `LogEventPipelineConcurrencyTest` (3: route-table mutation during active routing, interceptor-chain swap during emits, volatile sink swap line-conservation), `ExecutionWorkloadRegistryStoreTest` (2: LOCKED workload-store rejection propagation per review-ur-08a O4, duplicate-registration single winner). All latch-orchestrated, no sleeps; 12/12 green x2 + 261 adjacent tests green. ur-18 also fixed a real race in `LogEventPipelineModule.emit()` (index iteration of the live CopyOnWriteArrayList -> atomic toArray snapshot) exposed by the interceptor-swap test.

## 5. Explicit gaps (feed ur-18 / mat-07 / mat-08 — not silent debt)

| Gap | Surface | Evidence | Suggested owner |
| --- | --- | --- | --- |
| G-1 | `LxLogRouterInt.registerRoute`/`unregisterRoute` + `LogEventRouterModule` named-route fan-out (`ROUTES_LOCK`, per-route console toggle, `printStreamFailure` on route failure) | Zero production call sites (`grep registerRoute` → only the test `RecordingRouter`); no test registers a named route on the built-in router. **ur-18 update:** route-table mutation DURING active routing now covered by `LogEventPipelineConcurrencyTest.testConcurrentEmitAndRouteTableMutation` (real router, 180 emits vs register/unregister race, exact console-line count + unregister-takes-effect) — concurrency leg closed; a functional single-thread named-route delivery test remains for mat-07/08. | mat-07/08 (functional route test) |
| G-2 | `RegistryMutationBatch.addTypedRemove` / `addKeyedRemove` and the `TYPED_REMOVE`/`KEYED_REMOVE` dispatch legs inside `RegistryModule.applyUnlockedBatch` | Zero call sites in `src/main` and `src/test` (verified by grep); only register/replace batch legs are exercised. Rollback semantics for remove-ops inside a batch are untested. **ur-18 update:** still open — batch remove-op legs remain unexercised (ur-18 covered batch atomicity via register legs only). | mat-07/08 small test addition |
| G-3 | `ModuleManager.registerConsumerRegistryStore` no-op branches: null arg, `isRoot()` store, manager-not-open, already-registered idempotent skip, exception swallow path | Only the happy-path self-registration is tested (RBMT). **ur-18 update:** happy-path race coverage added (`RegistryConcurrencyTest.testLazyConsumerStoreSelfRegistrationRace` — same-instance + contested-id parallel first-uses); the defensive no-op branches remain untested. | mat-05 coverage measurement will quantify; mat-07/08 if below threshold |
| G-4 (note, not a gap) | `RegistryOperationEventEmitter`, `RegistryUnlockToken` ctor, `RegistryMutationBatch.getMutations`/`Mutation` — package-private by design | Covered indirectly through public-API tests (ROET/RPT); inventoried for completeness, excluded from public-API gap math. | — |
| G-5 (note) | ur-14/ur-15/ur-16 wave-D steps are still IMPLEMENTING — their surfaces (DEV-001 regression tests, HTTP aggregate budget, break inventory) are out of ur-17 scope; this artifact covers ur-01..ur-13 only. | STATUS.md | ur-14..ur-16 own their evidence |

## 6. Merge instructions for mat-02 / mat-04 owners

- mat-02 (`feature-inventory.md`): append §1.1–1.5 rows verbatim under new subsections `interfaces/registry/` and `interfaces/logging/` additions; add `core/registry/` package row (8 files) and the URG-09..16 modified-type notes to the existing `core/core/*` and migrated-store rows (mark "storage migrated to `RegistryModule` — ur-05/06/07/08a" in the responsibility column). **Column note:** §1 tables use 4 columns (`ID | Public type | Kind | Responsibility`) vs mat-02's 5 (`ID | Public type | Package | Role | Responsibility`) — packages are uniform per subsection (`io.github.dp3510.core.interfaces.registry`, `.interfaces.logging`, `.registry`, `.core`, `.tools.debugging`), so the mat-02 owner supplies the Package value mechanically when merging (or the column is added at merge time).
- mat-04 (`feature-test-matrix.md`): append §2–§3 rows verbatim; update headline counts (measured on this tree: `interfaces/` = **88 files / 84 `Lx*Int`** — +10 files = +7 `Lx*Int` + 3 registry enums, vs mat-02's 78 files / 77 `Lx*Int`; `*Module` classes 86 → **94** (+8 pipeline/registry/bootstrap modules); test classes 118 → **127**, tests 999 → **~1066** — recount mechanically at merge time, numbers above are pre-merge estimates).
- Update both artifacts' "Tree:" headers to note the ur-* wave landed.

## 7. Deviations / decisions

- **Fallback mode used** (spec-sanctioned): initiative-local artifact produced; external-audit files left untouched pending owner merge — recorded here and in STATUS.md.
- No production or test code was added: all gaps are documented for ur-18/mat-07/08 per the step's "identify coverage gaps honestly" rule; the `partial` rows are branch/API-leg-level, not missing-feature gaps.
- `interfaces/logging/LxLoggerInt` verified Javadoc-only (0 signature delta) — inventoried as modified-not-new to keep the delta honest.
