# UR acceptance evidence — Part XV sweep (ur-20)

- Step: `ur-20` (universal-registry wave D — final gate)
- Date: 2026-12-16
- Tree: `dev` branch of `DP-3510/core`, universal-registry wave A–D landed uncommitted
  (ur-01..ur-19 APPROVED/IMPLEMENTED per `plan/universal-registry/STATUS.md`)
- **Caveat**: the source "Core 2.0" spec text is not stored in this repository (PLAN.md
  intake note). Part XV criterion wording is therefore reconstructed from the spec-part
  mapping in `sections/01-architecture-plan.md` (PART XIV's 10 stages) plus the global
  invariants and per-step acceptance criteria that encode the requirements. Each criterion
  below is phrased as the requirement the plan derived; every artifact cited was verified
  to exist on disk at sweep time — nothing is "claimed" without a checkable pointer.

## A. Verification commands run at sweep time

| Command | Result |
| --- | --- |
| `mvn -B -ntp -f core/pom.xml clean verify` | **BUILD SUCCESS** — `Tests run: 1135, Failures: 0, Errors: 0, Skipped: 0` (147 test source files compiled, 338 main sources); JaCoCo + CycloneDX BOM green |
| japicmp (bound to `verify`, `japicmp-compat-report`) | Report generated: `core/target/japicmp/japicmp-compat-report.{diff,md,xml,html}` — advisory only (`breakBuildOn*` all `false`, core/pom.xml:283-292); baseline built from `HEAD~1` detached worktree |
| `bash tools/docs/check-docs.sh` (ur-19, re-confirmed by reviewer) | Green: markdownlint 0 issues / links OK / 5 mermaid blocks OK |

## B. Criterion → evidence map

### Registry core (spec Parts III–V, stages 2–5)

| # | Criterion (reconstructed) | Evidence |
| --- | --- | --- |
| C1 | Universal registry contract: typed+keyed register/replace/get/remove/require, entry metadata (id/owner/registeredAt/state), lock-state query + transition request | `interfaces/registry/` — `LxRegistryInt.java`, `LxRegistryEntryInt.java`, `LxRegistryManagerInt.java`, `RegistryLockState.java`, `RegistryEntryState.java`, `RegistryBootstrapPhase.java`; impl `core/registry/RegistryModule.java` + `RegistryEntryModule.java`; tests `registry/RegistryModuleTest.java`, `registry/RegistryManagerModuleTest.java`; reviews `reviews/review-ur-01.md`, `review-ur-02.md` (+r1 fixes) |
| C2 | Registry-of-registries + bootstrap phase (§16) | `LxRegistryManagerInt` + `core/registry/RegistryManagerModule.java` (`createWithRootRegistry`, `completeBootstrap`); `core/core/RegistryBootstrapModule.java` wired into `CoreStarterModule.processing()`; tests `core/RegistryBootstrapModuleTest.java`, `registry/RegistryManagerModuleTest.java`; reviews `review-ur-02/03` |
| C3 | Per-registry LOCK/UNLOCK: atomic, idempotent transitions; all mutations gated while LOCKED | `RegistryModule` single `MUTATION_LOCK` monitor, DeferredResult-based transitions (T-0002); tests `registry/RegistryProtectionTest.java` (8), `registry/RegistryModuleTest.java` lock-gate cases; concurrency proof `registry/RegistryConcurrencyTest.java` (lock-window + TOCTOU tests); `research/concurrency-model.md` §registry level |
| C4 | Root registry protection: LOCKED default after bootstrap; UNLOCK privilege model; atomic UNLOCK→mutate→LOCK; rejections via `ProcessingResult` WARNING only (no exceptions, D-UR-2) | `core/registry/RegistryUnlockToken.java` (capability, package-private ctor), `RegistryModule.mutateUnlocked`/`RegistryMutationBatch.java`, `RegistryBootstrapModule.completeBootstrap()` LOCK-before-phase + `issueRootUnlockToken`; tests `registry/RegistryProtectionTest.java` (privilege matrix, token binding, 200-op batch atomicity, rollback), `core/RegistryBootstrapModuleTest.java` (LOCKED-after-bootstrap); review `review-ur-04.md` + fix-cycle r1; ur-18 TOCTOU race test in `RegistryConcurrencyTest` |
| C5 | Post-bootstrap root unregister gated on root lock state (no parallel gate) | `RegistryManagerModule.applyUnregisterRegistry` + `RegistryModule.lockIfUnlocked()` (atomic UNLOCKED-consume, removed root ends LOCKED); tests in `RegistryManagerModuleTest` + `RegistryConcurrencyTest` root-unregister race asserting both legal branches; review `review-ur-04.md` F-fixes |

### Core self-migration (spec §11 / Part XIV stage 9)

| # | Criterion | Evidence |
| --- | --- | --- |
| C6 | Core's own registries run ON the universal system — no parallel registry left standing | `ModuleManagerModule`/`BuilderRegistry`/`ModuleFactoryRegistry` delegate to NON-ROOT stores `core-module-registry`/`core-builder-registry`/`core-module-factory-registry`; `TerminalModule`→`core-terminal-command-registry`; `SecretManagerModule`→`core-secret-registry`; `ExecutionManagerModule`→`core-execution-workload-registry`; full inventory verdicts `research/stage1-inventory.md` §3 (23 table lines, KEEP/REPLACE/NEW) + `research/ur-08-disposition.md` (ur-08a/b/c NOT-A-REGISTRY dispositions with reasons); store table in `docs/core/universal-registry.md`; reviews ur-05..ur-08c |
| C7 | Fixed-root type↔key correspondence invariant (DEV-002) | `ModuleManagerModule.FIXED_ROOT_PAIRS` pair table + `isFixedRootPair` validator; atomic dual-write via single `RegistryMutationBatch`; tests `ModuleManagerModuleTest` +3 (mismatch rejection, all-pairs acceptance, concurrent atomicity probe); CHANGELOG Changed bullet; review `review-ur-06.md` |
| C8 | Secondary registries migrated with public API signatures unchanged | `LxTerminalInt`/`LxSecretStoreInt`/`LxModuleRegistryInt` signatures unchanged (verified in ur-test-evidence §inventory); `ModuleManager.registerConsumerRegistryStore` lazy self-registration; secret copy/zero discipline under `SECRET_LOCK` with honest store-result propagation; tests `SecretManagerModuleTest` (+3 locked-store regressions), `TerminalModuleTest`, `RegistryBootstrapModuleTest.testConsumerStoresSelfRegisterWithManager`; reviews `review-ur-07.md`, `review-ur-08a/b/c.md` |

### Concurrency model (spec Part VI / §20, stage 6)

| # | Criterion | Evidence |
| --- | --- | --- |
| C9 | Concurrency model defined/audited at every Core level | `research/concurrency-model.md` (469 lines): 6 levels, lock inventory, happens-before edges, lock-order graph + deadlock analysis, 8 forbidden patterns (incl. T-0002, tombstone-retention, capability-by-obscurity, consumer-UNLOCKED, lazy-self-registration, getRegistryStore-dangerous-use), 11 accepted non-atomic edges, §11 accepted-edge list, §12 test pointers; comment-only lock-discipline pointers at `LogOutputModule.java:23`, `ExecutionWorkerPoolModule.java:334`, `PerfMetricsRegistryModule.java:67`; review `review-ur-09.md` (+r1 F1 graph fix) |
| C10 | Deterministic concurrency tests for documented guarantees | `registry/RegistryConcurrencyTest.java` (7 tests, latch-orchestrated, bounded joins, zero sleeps), `tools/debugging/LogEventPipelineConcurrencyTest.java` (3), `execution/ExecutionWorkloadRegistryStoreTest.java` (2 — review-ur-08a O4); ur-18 found+fixed a real `LogEventPipelineModule.emit()` AIOOBE race (toArray snapshot); 12/12 green x2 + 261 adjacent regression tests; review `review-ur-18` status IMPLEMENTED per STATUS.md |

### Logging interception (spec Parts VII–X, stages 7–8)

| # | Criterion | Evidence |
| --- | --- | --- |
| C11 | Generation/interception/processing/routing separation + SPI contracts | `interfaces/logging/`: `LxLogEventGeneratorInt`, `LxLogInterceptorInt`, `LxLogProcessorInt`, `LxLogRouterInt` (+ `LogEvent<T>` model in `tools/debugging`); impls `LogEventGeneratorModule`/`LogEventProcessorModule`/`LogEventRouterModule`/`LogEventPipelineModule` hosted by `LogOutputModule.emitEvent`/`registerLogInterceptor`/`unregisterLogInterceptor`; tests `tools/debugging/LogEventPipelineModuleTest.java`, `LogEventPipelineContractsTest.java`, `LogEventTest.java`, `ProcessingResultEventPipelineTest.java`, `LogEventPipelineConcurrencyTest.java`; reviews `review-ur-10.md`, `review-ur-11.md` (+r1 F1 console-sink failure fix, F2 concurrency-model edge) |
| C12 | Log channel inventory + disposition of every emission site | `research/log-channel-inventory.md` (201 lines): 29 emission sites / 10 files canonically enumerated + stream-wrap machinery; ur-12 final dispositions — 0 migrated, 24 STREAM-LEVEL-ONLY, 4 SINK-INTERNAL, 1 FORBIDDEN (`RuntimeDegradedModeModule` OOM last-resort); `ur-12` comments at each kept site; 546 targeted tests green; STATUS ur-12 APPROVED |
| C13 | Structured registry-operation log events (Part IX) | `core/registry/`: `RegistryOperationEvent.java` (payload, never carries entry object), `RegistryOperationKind.java` (12 kinds), `RegistryOperationEventEmitter.java`; exactly one `LogEvent` per mutation entry point incl. pre-lock rejections and EXCEPTION paths; deliberate non-emissions documented (applySeedBatch recursion hazard, clearForTests, lockIfUnlocked, reads); tests `registry/RegistryOperationEventTest.java` (10) + event-count assertions in `RegistryConcurrencyTest`; CHANGELOG Added bullet; review `review-ur-13` status IMPLEMENTED |
| C14 | WARNING-via-ProcessingResult global invariant on all registry paths | Every rejection/transition returns `ProcessingResult.error(LogStatus.WARNING, ...)` gated by `DebugGING_MODULE_WARNING_OUT_PUT`; zero `System.out`/`System.err` on registry/log-pipeline paths (ur-12 disposition proves site-level); asserted in `RegistryProtectionTest`, `RegistryModuleTest`, `ExecutionWorkloadRegistryStoreTest` (WARNING propagation); T-0002 DeferredResult discipline documented in `concurrency-model.md` §8 + code comments |

### Defects, policy, inventory, docs (Parts XI–XIII, XIV stage 10)

| # | Criterion | Evidence |
| --- | --- | --- |
| C15 | DEV-001 partial task submission — regression evidence | `execution/ExecutionManagerDispatchFailureRegressionTest.java` (3 tests: zero-dispatch failAllTaskRuns, selective-reject WARNING/aggregation, sequential reject → exactly-once terminal FAILED); verdict ALREADY-FIXED @4d3e154 in `research/dev-defects-verification.md`; STATUS ur-14 IMPLEMENTED (3/3 + 145 execution tests green) |
| C16 | DEV-003 aggregate HTTP response-body budget | `tools/network/HttpResponseBodyBudgetModule.java` (shared reservation counter), `HttpResponseBodyReaderModule` per-chunk acquire/release, `ClientsModule.HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES` (default 1 GiB = D-UR-4), env builder `ClientsModuleBuilder`; tests `HttpResponseBodyReaderModuleTest.java` (aggregate section ~:20,:94,:241), `NetworkRequestSenderModuleTest.java` (:191-:234 `aggregate-body-budget` cause + WARNING/retryable), `ModulesDefaultsTest`; CHANGELOG Added bullet; review `review-ur-15.md` APPROVED |
| C17 | DEV-004 compatibility policy + break inventory + release notes | `research/break-inventory.md` (204 lines: §B 9 divergences B1–B9, §C non-divergences, §D pre-existing residuals, §E docs/2.0.0 frozen-snapshot ruling); `CHANGELOG.md` `[2.0.0-beta-01]` Breaking/Added/Changed/Fixed sections carry ur-* entries (7 Changed bullets verified in review-ur-16-r2); policy resolved by user 2026-12-16 (STATUS evidence log); reviews `review-ur-16.md` + `review-ur-16-r2.md` APPROVED |
| C18 | Function inventory + test evidence extension (Part XI) | `research/ur-test-evidence.md` (169 lines): 35 public-surface items (12 contracts URC-*, 16 impls URG-*, 7 pipeline URL-*), 31 covered / 4 partial rows / 3 root causes (G-1 spans URL-04+URL-10, G-2=URG-04, G-3=URG-11) / 0 none; 9 new test classes / 67 tests mapped; fallback-mode merge delta for mat-02/mat-04 recorded; reviews `review-ur-17.md` + r2 fixes; gaps G-1..G-3 handed to ur-18/mat-07/08 |
| C19 | Documentation + Mermaid diagrams (Part XIII) | `docs/core/universal-registry.md` (new subsystem page per doc-02 IA/doc-03a layout: contracts, 8-store inventory, usage, behavior notes, 4 mermaid diagrams — architecture, state machine, log pipeline, migration map); `docs/core/README.md` index row; `docs/api/interfaces/registry.md` + `docs/api/README.md` pointers; verification draft `research/diagrams.md` with file:line anchors per diagram; `check-docs.sh` green; review status IMPLEMENTED per STATUS ur-19 |
| C20 | Full build green on dev | This sweep: `mvn -B -ntp -f core/pom.xml clean verify` — BUILD SUCCESS, 1135 tests / 0 failures (first full compile+test of the entire UR+ki-+mat-+doc wave together — the ur-14-noted `NetworkRequestFailureClassificationTest`/`ClientsModule` arity break is resolved in the current tree) |

## C. DECISION NEEDED resolution check

All five decisions resolved by user 2026-12-16 and recorded in
`sections/01-architecture-plan.md` "DECISION NEEDED" table + STATUS.md evidence log:

| # | Decision | Resolution | Recorded at |
| --- | --- | --- | --- |
| D-UR-1 | DEV-004 compat policy | NO backward compatibility; breaks documented in CHANGELOG/migration notes | plan table; STATUS evidence log 2026-12-16; implemented ur-16 |
| D-UR-2 | UNLOCK privilege model | No exceptions — every root modification requires explicit UNLOCK (capability token) | plan table; implemented ur-04 |
| D-UR-3 | ur-08 split | SPLIT approved → ur-08a/b/c | plan table; STATUS rows ur-08a/b/c |
| D-UR-4 | Aggregate HTTP budget default | 1 GiB, configurable via env | plan table; implemented ur-15 (`HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES`) |
| D-UR-5 | Contracts package location | New `interfaces/registry/` subpackage | plan table; implemented ur-01 |

No DECISION NEEDED item remains open; no deferral-with-rationale outstanding.

## D. Residual gaps / hand-offs (non-blocking, already tracked)

- **G-1..G-3** (ur-test-evidence §4): URL-04+URL-10, URG-04, URG-11 partial coverage
  rows — assigned to ur-18/mat-07/mat-08 owners; ur-18 closed the concurrency-test
  portion. Not acceptance blockers (Part XV requires evidence mapping, which exists).
- **`getRegistryStore()` widened surface**: concrete-store accessors bypass facade
  guards — documented dangerous-use contract on `SecretManagerModule`/`TerminalModule`;
  hardening candidate for a future step (recorded in break-inventory §D / CHANGELOG).
- **Tombstone RAM growth**: unbounded REMOVED-tombstone retention is a documented
  accepted trade-off (concurrency-model §8 forbidden-pattern analysis is exactly why
  hot-path maps were kept OFF the registry); revisit only if profiling demands.
- **Source-doc fidelity**: Part XV wording reconstructed (see header caveat); if the
  original spec surfaces later, re-diff criterion phrasing — artifact coverage is
  unaffected.

## E. Publication checklist (recorded — NOT executed)

Per repo rule (`AGENTS.md`: public GPLv2 repo — `dev` first, `main` only after green CI
on `dev`) and pipeline Close-stage convention:

1. [ ] **User approval required** — commit the uncommitted ur-*/ki-*/mat-*/doc-* wave on
   `dev` (currently ~300 modified/untracked files per `git status`; split into logical
   commits per global git-workflow rule: core implementation / integration-refactor /
   tests / docs / config — NEVER sweep unrelated user work into one commit).
2. [ ] Push `dev` to origin (explicit user request only).
3. [ ] Wait for GitHub CI run on `dev` to go green (`.github/workflows/ci.yml`).
4. [ ] Only after green CI: promote/merge `dev` → `main` (separate explicit user request).
5. [ ] Tag/release `2.0.0-beta-01` per release process after promotion.

No commit, push, branch, PR, or merge was performed by ur-20.
