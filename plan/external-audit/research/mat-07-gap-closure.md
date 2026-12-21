# mat-07 — Concurrency/state-machine/lifecycle test expansion: gap-closure evidence

Step: `mat-07` (sections/04-maturity-program.md). Tests only — no production code touched by this step.
Date: 2026-12-16/17. Branch: `dev`. No commits.

## Gap sources consumed

- `research/feature-test-matrix.md` gap backlog — 4 `none` + 23 `partial` rows; mat-07 owns the
  concurrency/lifecycle/config/negative slice.
- `plan/universal-registry/research/ur-test-evidence.md` §5 — gaps G-1, G-2, G-3.
- `sections/03-hardening-backlog.md` B-TEST-GAPS — concurrent workload admission, worker-pool
  shutdown mid-execution, exactly-once under concurrent failure, repeated shutdown,
  partial bootstrap failure, ModuleManager concurrent access.

## Tests added (28 new @Test methods, 9 files)

### Execution domain (`core/execution/`)

`ExecutionWorkerPoolAndSchedulerTest.java` (+3):

- `shutdownAbortsWaitingPermitAcquisition` — shutdown while a task waits on the worker permit
  gate resolves the waiter instead of leaking it (worker-pool shutdown mid-execution).
- `shutdownForceStopDiscardsQueuedTaskAndInterruptsWorker` — force-stop discards the queued
  task and interrupts the in-flight worker deterministically.
- `concurrentSubmitAndShutdownResolvesEveryCall` — racing submit() vs shutdown() resolves every
  call to a defined outcome; no hung futures.

`ExecutionManagerDispatchFailureRegressionTest.java` (+1 new test, helpers `newExecutionModule(int,int)`
maxWorkloads overload, `newTrackedPool`, `newManager`):

- `testConcurrentScheduleFailuresEachNotifyExactlyOnceAndReleaseSlots` — 4 concurrent
  `runWorkload` calls all hitting zero-dispatch scheduler failure: each listener sees exactly
  one FAILED notification per run, zero active runs remain, and a follow-up "slot-release probe
  wave" of 4 more runs proves no admission slot leaked (exactly-once under concurrent failure +
  post-fix-01 admission invariants). Sibling tests in the same file
  (`testScheduleFailureWithZeroDispatchFailsAllSlots`, `testPartialDispatchAggregatesThroughListeners`,
  `testSequentialDispatchRejectionFailsEverySlotExactlyOnce`) cover the sequential legs.

### Registry / UR gaps (`core/registry/`, `tools/debugging/`, `core/`)

`RegistryModuleTest.java` (+3) — UR **G-2** `RegistryMutationBatch` remove-op dispatch legs:

- `testMutationBatchRemoveOpsApplyAtomically` — `addTypedRemove`/`addKeyedRemove` ops apply
  inside the batch and are visible after commit.
- `testMutationBatchFailingRemoveRollsBackEarlierOps` — a failing remove op rolls back earlier
  batch mutations (TYPED_REMOVE/KEYED_REMOVE dispatch exercised).
- `testMutationBatchRemoveThenRegisterAndLockedStatePreserved` — remove-then-register ordering
  and LOCKED-state semantics inside a batch.

`LogEventRouterModuleTest.java` (new file, 5 tests) — UR **G-1** residual named-route functional
coverage (the concurrency leg was already closed by ur-18's
`LogEventPipelineConcurrencyTest.testConcurrentEmitAndRouteTableMutation`):

- `testRegisteredRouteReceivesFormattedLineWithErrorStreamDerivation`
- `testUnregisterRouteStopsDeliveryAndIsIdempotent`
- `testDuplicateRouteKeyReplacesPreviousSink`
- `testFailingRouteSinkDoesNotBreakDispatch`
- `testRouteKeyAndSinkValidation`

`ModuleManagerRuntimeTest.java` (+2) — UR **G-3** `registerConsumerRegistryStore` no-op branches:

- `testRegisterConsumerRegistryStoreNoOpBranches` — null arg, `isRoot()` store, manager-not-open,
  already-registered skip, exception swallow.
- `testRegisterConsumerRegistryStoreAfterBootstrapCompletion` — registration attempted after the
  bootstrap window closed is a no-op.

`ModuleManagerModuleTest.java` (+2) — ModuleManager concurrent keyed-store access (B-TEST-GAPS):

- `testKeyedAdditionalModuleConcurrentAddAndRemoveHaveSingleWinners`
- `testKeyedAdditionalModuleConcurrentRemoveHasSingleWinner`

`CoreStarterSeededModulesTest.java` (+1) — partial bootstrap failure (B-TEST-GAPS):

- `testLateBootstrapFailureLeavesFailedStateAndOpenRegistryWindow` — a seeded module failing at
  a late bootstrap step leaves `CoreLifecycleState.FAILED` and the registry bootstrap window
  open for inspection; a subsequent clean bootstrap still succeeds.

### mat-04 `none` items (`modules/perf/`, `terminal/tools/`)

`ThreadAllocationProbeModuleTest.java` (new file, 3 tests) — MOD-PRF-06:

- `testNullBeanDegradesToUnsupported`, `testPlatformProbeHonoursSupportEnabledValueLadder`,
  `testProbeImplementsAllocationProbeContract` — real `ThreadMXBean` probe incl. null/degrade
  paths that `MemoryManagerModuleTest`'s `FakeAllocationProbe` never exercised.

`TerminalWidthProbeModuleTest.java` (new file, 5 tests) — MOD-TTL-06:

- Valid `stty size` parse plus executor-failure, malformed-output, non-numeric-width and
  non-positive-width rejections via a stubbed `SttyCommandExecutorModule` (deterministic — no
  real `stty`/tty dependency). Module is live code: instantiated by
  `TerminalProgressRendererResolverModule`.

## Deferred verdicts (explicit, per mat-07 acceptance)

- **IFC-EXE-04 `LxSubtaskInt`** — DEFERRED. Zero test references AND zero engine call sites; it is
  a consumer-facing contract (`processSubtask` is invoked by consumer task code, not the engine).
  No core-side behavior exists to test. The reserved/dead-API question is a doc/API decision —
  flagged for the parent/orchestrator, not a test gap.
- **IFC-EXE-10 `LxBatchGeneratorInt`** — DEFERRED. Same shape: consumer-facing batch-pull contract,
  referenced only in a `BatchDistributionStrategyModule` comment; batch distribution itself is
  covered via `BatchDistributorInt`/strategy tests.
- **Lifecycle contract-marker partials** (IFC-LFC-01 `LxInitializableInt`, IFC-LFC-04
  `LxExecutableInt`, IFC-LFC-07 `LxAppStarterInt`, plus the other §1 marker partials) — DEFERRED
  per the matrix's own note ("dedicated contract tests optional"): marker roles are exercised
  transitively by `CoreStarterSeededModulesTest`, `ShutdownControllerModuleTest`,
  `NetworkSecretsLoaderModuleTest`, command tests, etc. No dedicated contract suite added.
- **Loader/adapter signature-only partials** (MOD-LDR-01..03, MOD-TOOL-02), **builder
  parse-failure partials** (BLD-02/03/05/06/12), **command partials** (Start/Stop/Terminate/
  Interrupt/Clear), **MOD-SET-01/MOD-DBG-02** — owned by mat-08 per the matrix update note
  ("mat-08 owns the builder parse-failure sweep"); not mat-07 scope.

## Already-covered items verified, not duplicated

- Concurrent workload admission ceiling: `ExecutionManagerModuleTest`
  (`testConcurrentRunWorkloadNeverExceedsMaxWorkloadsCeiling`,
  `testNonPositiveMaxWorkloadsMeansUnlimited`, `testScheduleEscapeRollsBackActiveRunSlot`,
  `testAdmissionCeilingRejectionNotifiesListenersOnce`).
- Repeated/idempotent shutdown: `ShutdownControllerModuleTest`
  (`testConcurrentShutdownCallsExecuteSequenceOnce` + stored-result re-entry),
  `testRequestGlobalShutdownDrainsAndIsIdempotent`.
- Lifecycle illegal-transition table + concurrent single-winner:
  `LifecycleControllerModuleTest` (full table already present).
- Secret-store concurrent clear race: `SecretManagerModuleTest`
  (`testConcurrentRemoveDuringGetNeverReturnsPartiallyClearedCopy`).
- UR G-1 concurrency leg: ur-18 `LogEventPipelineConcurrencyTest`.

## Determinism

All new tests use CountDownLatch/Atomic*/stub-seam orchestration per existing style — no
sleeps-as-synchronization; the only timing element is the pre-existing 5 s `stty` process timeout
inside `SttyCommandExecutorModule`, which the probe tests bypass entirely via the stub seam.
No JCStress/property-based tests (gated on D22, out of scope per spec).

## Verification

- `mvn -B -ntp -f core/pom.xml test -Dtest=<8 touched classes>` → Tests run: 70, Failures: 0,
  Errors: 0 (run twice for the concurrency classes — stable, no flakes).
- `mvn -B -ntp -f core/pom.xml test -Dtest=TerminalWidthProbeModuleTest` → 5/5 green.
- `mvn -B -ntp -f core/pom.xml clean verify` → see STATUS evidence-log entry for final counts.

## Matrix updates applied

`feature-test-matrix.md`: MOD-PRF-06 and MOD-TTL-06 rows → `covered` with covering-test citations;
IFC-EXE-04/IFC-EXE-10 rows + gap-backlog `none` section annotated with the deferred verdicts;
subtotals/summary recomputed (229 rows: 204 covered / 23 partial / 2 deferred-none).
