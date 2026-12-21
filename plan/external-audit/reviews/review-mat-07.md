# Review — mat-07 (concurrency/state-machine/lifecycle test expansion)

Reviewer: independent subagent. Date: 2026-12-17. Branch: `dev`. Scope: tests-only claim,
real-vs-vacuous test quality, concurrency determinism, deferred-verdict honesty,
touches deviation, spot-run verification, matrix/evidence consistency.

## Verdict: APPROVED (with two LOW notes)

## What was verified

### 1. Tests are real, not tautological

Read in full:

- `core/src/test/java/io/github/dp3510/core/execution/ExecutionWorkerPoolAndSchedulerTest.java`
  (diff, +274 lines): `shutdownAbortsWaitingPermitAcquisition` asserts the racing
  `acquirePermit` resolves `WARNING` with no permit granted; `shutdownForceStopDiscardsQueuedTaskAndInterruptsWorker`
  asserts the queued task never runs AND the in-flight worker observes `InterruptedException`;
  `concurrentSubmitAndShutdownResolvesEveryCall` asserts every submission resolves to
  exactly one of {accepted-INFO, rejected-WARNING}, zero ERROR/EXCEPTION, and post-shutdown
  rejection. All assert concrete postconditions on production-observable state.
- `ExecutionManagerDispatchFailureRegressionTest.java` (untracked file; ur-14 created it
  with 3 sibling tests, mat-07 added `testConcurrentScheduleFailuresEachNotifyExactlyOnceAndReleaseSlots`
  + `newExecutionModule(int,int)`/`newTrackedPool`/`newManager` helpers): 4 racing
  `runWorkload` calls on a `FailingScheduler` (zero-dispatch error) → each per-workload
  `FakeListener` sees exactly 2 `onTaskRunFinished` + 1 `onWorkloadFinished(FAILED)`;
  `getActiveRunCount()==0`; then a 4-wide "slot-release probe wave" must all reach dispatch
  (message contains "could not be dispatched", NOT the admission-ceiling message) — this
  genuinely proves no admission slot leaked, since a leak would flip the probe failures to
  the ceiling path. Exactly-once under contention is proven per-listener with atomic
  counters; the test is non-vacuous (asserts reason strings, outcome counts, task
  `processCalls==0`).
- `registry/RegistryModuleTest.java` +3 (UR G-2): batch TYPED/KEYED_REMOVE legs assert
  removal from all read paths, REMOVED tombstones, rollback of earlier ops on a failing
  remove, remove+re-register ordering, and LOCKED-state preservation. Real assertions.
- `tools/debugging/LogEventRouterModuleTest.java` (new, 5 tests): register/unregister/
  idempotent/duplicate-key-replaces/failing-sink-isolation/validation — each asserts sink
  line counts, error-stream derivation per LogStatus, and console fan-out unaffected.
  Non-vacuous.
- `ModuleManagerRuntimeTest.java` +2 (UR G-3): exercises null arg, `isRoot()` store,
  missing manager, already-registered skip (asserts `getRegistryIds().size()==1`),
  exception-swallow via an `isRoot()`-throwing anonymous subclass, and post-bootstrap
  self-registration. Real.
- `ModuleManagerModuleTest.java` +2 (mat-07 keyed-store tests; the fixed-root-pair tests
  in the same diff belong to ur-05/ur-06): 6-thread add race asserts exactly 1 winner and
  stored marker is a contender's; 6-thread remove race asserts exactly 1 winner and key
  absent. Deterministic given the registry's MUTATION_LOCK serialization.
- `CoreStarterSeededModulesTest.java` +1: invalid `TLS_VERSION` fails at "building
  additional modules" (AFTER basic modules — genuinely the late-step leg the existing
  tests missed), asserts `CoreLifecycleState.FAILED` + `RegistryBootstrapPhase.IN_PROGRESS`,
  then `resetForTests` + clean retry asserts `STARTED`/`COMPLETED`. Real.
- `modules/perf/ThreadAllocationProbeModuleTest.java` (new, 3): null-MXBean degrade
  (`isSupported/isEnabled` false, fetches −1), platform probe support→enabled→value ladder
  with `total >= thread` invariant, contract check. The `instanceof` test is thin but the
  other two carry the weight; acceptable.
- `terminal/tools/TerminalWidthProbeModuleTest.java` (new, 5): stubbed
  `SttyCommandExecutorModule.processing()` seam — valid "24 80"→80, executor failure,
  malformed "80", non-numeric "24 abc", non-positive "24 0"/"24 -5" rejections. Fully
  deterministic, no real `stty`/tty dependency.

### 2. Concurrency determinism

- Orchestration is `CountDownLatch`/`AtomicInteger`/`Future.get(timeout)` throughout; no
  `Thread.sleep` used as synchronization anywhere in the new code (grep-verified by read).
- `shutdownForceStopDiscardsQueuedTaskAndInterruptsWorker`'s `pool.shutdown(50L)` looks like
  a timing assumption but is not: the active worker is parked on `releaseWorker.await()`
  which is never counted down before shutdown, so the drain window deterministically
  expires and the force-stop path is guaranteed.
- `concurrentSubmitAndShutdownResolvesEveryCall` is a bounded stress loop (6×400 submits)
  explicitly labeled as such in the comment — spec permits labeled bounded stress loops.
- The concurrent exactly-once test gates all callers on one `CountDownLatch`, collects via
  `Future.get(30s)`, and the probe wave re-proves admission capacity — the strongest of the
  new tests.
- D22 check: no JCStress/property tests added; consistent with spec ("OUT of scope here —
  gated on D22"). No flakiness evidence was ignored — the implementer re-ran concurrency
  classes ×2 and reports stable; my spot re-run is also green.

### 3. No src/main changes attributable to mat-07

The working tree carries the whole uncommitted UR/ki wave, so `git status` alone cannot
isolate mat-07. Timestamp forensics: last `core/src/main` modification is
`tools/debugging/LogEventPipelineModule.java` @ 2026-12-16 18:50; all nine mat-07 test
files are stamped 19:23–19:27 (the final batch). Every src/main delta belongs to earlier
approved steps (ur-05..ur-20 registry/logging/network work, ki-16 permit-Error fix —
confirmed via `plan/universal-registry/STATUS.md` and `plan/external-audit/STATUS.md`
ki-16 entry which already credits `permitGateErrorStillRunsTaskAndConsumesSlot`). mat-07's
"tests only" claim holds.

### 4. Deferred verdicts — verified honest

- `LxSubtaskInt`: `grep -rn 'LxSubtaskInt' core/src` → only its own declaration file;
  `processSubtask` appears only in `LxExecutionContextInt` javadoc-style comment and the
  interface itself. Zero call sites confirmed.
- `LxBatchGeneratorInt`: only its declaration + one comment mention in
  `BatchDistributionStrategyModule.java:29`. Zero call sites confirmed.
- Both are consumer-facing SPI contracts; deferring as "nothing core-side to test" and
  escalating the dead-API question is the correct call. The escalation is already logged
  in `plan/external-audit/STATUS.md:96`.
- Lifecycle marker partials deferred per the matrix's own "dedicated contract tests
  optional" note — reasonable; loader/builder/command partials correctly punted to mat-08.

### 5. TOUCHES deviation — justified

Spec `touches` listed `{execution,lifecycle,core,secrets,modules/perf}` but the step also
touched `registry/`, `tools/debugging/`, `terminal/tools/` test dirs. Justified: the spec
goal is "close the highest-value coverage gaps from the traceability matrix," and UR gaps
G-1/G-2/G-3 live in `tools/debugging/` + `registry/` + `core/`, while MOD-TTL-06 lives in
`terminal/tools/`. The touches list is indicative, not exhaustive; the deviation is
requirement-driven, not scope creep. (Note: `secrets/` and `lifecycle/` test dirs were in
the spec list but needed no new tests — already-covered items were verified instead, which
the evidence doc documents.)

### 6. Spot-run verification (this reviewer, fresh run)

- `mvn -B -ntp -f core/pom.xml test -Dtest='LogEventRouterModuleTest,TerminalWidthProbeModuleTest,ThreadAllocationProbeModuleTest'`
  → **13/13 green**, BUILD SUCCESS.
- `mvn -B -ntp -f core/pom.xml test -Dtest='ExecutionManagerDispatchFailureRegressionTest,ModuleManagerModuleTest,ExecutionWorkerPoolAndSchedulerTest,ModuleManagerRuntimeTest,CoreStarterSeededModulesTest,RegistryModuleTest'`
  → **62/62 green**, BUILD SUCCESS.

### 7. Matrix / evidence consistency

- `feature-test-matrix.md`: MOD-PRF-06 and MOD-TTL-06 → `covered` with correct test
  citations; IFC-EXE-04/IFC-EXE-10 annotated DEFERRED in both the feature rows and the
  gap-backlog section; totals row = 229 / 204 covered / 23 partial / 2 deferred-none —
  internally consistent with the STATUS.md claim.
- `research/mat-07-gap-closure.md` accurately describes every test I read; the
  "already-covered, not duplicated" section correctly cites pre-existing admission-ceiling,
  shutdown-idempotency, lifecycle-table, and secret-race tests.

## Notes (LOW, non-blocking)

1. **Count discrepancy**: headline says "28 new @Test methods" but the per-file breakdown
   sums to **25** (3+1+3+5+2+2+1+3+5). The implementer's own STATUS evidence-log footer says
   "+25 net". The 28 figure appears to count the 3 ur-14 sibling tests in the untracked
   `ExecutionManagerDispatchFailureRegressionTest` file (created by ur-14, +1 by mat-07).
   Cosmetic reporting inaccuracy; the actual coverage delivered matches the spec.
   Recommend the orchestrator correct "28" → "25" in STATUS.md:57 or annotate the
   attribution.

2. **Uncommitted-wave attribution**: because the entire UR/ki wave is uncommitted, per-step
   file attribution relies on timestamps and step notes rather than git history. Not a
   mat-07 defect, but the orchestrator should ensure the eventual commit splitting assigns
   ur-14's 3 sibling tests and ki-16's `permitGateErrorStillRunsTaskAndConsumesSlot` to
   their own steps, not mat-07.

## Files reviewed

- `plan/external-audit/research/mat-07-gap-closure.md`
- `plan/external-audit/sections/04-maturity-program.md` (mat-07 spec, ~L105-120)
- `core/src/test/java/io/github/dp3510/core/execution/ExecutionWorkerPoolAndSchedulerTest.java` (diff)
- `core/src/test/java/io/github/dp3510/core/execution/ExecutionManagerDispatchFailureRegressionTest.java` (full)
- `core/src/test/java/io/github/dp3510/core/registry/RegistryModuleTest.java` (L430-568)
- `core/src/test/java/io/github/dp3510/core/tools/debugging/LogEventRouterModuleTest.java` (full)
- `core/src/test/java/io/github/dp3510/core/ModuleManagerRuntimeTest.java` (diff)
- `core/src/test/java/io/github/dp3510/core/core/ModuleManagerModuleTest.java` (diff)
- `core/src/test/java/io/github/dp3510/core/core/CoreStarterSeededModulesTest.java` (diff)
- `core/src/test/java/io/github/dp3510/core/modules/perf/ThreadAllocationProbeModuleTest.java` (full)
- `core/src/test/java/io/github/dp3510/core/terminal/tools/TerminalWidthProbeModuleTest.java` (full)
- `plan/external-audit/research/feature-test-matrix.md` (row + totals verification)
- `plan/external-audit/STATUS.md` (mat-07 row + evidence log + ki-16 cross-ref)
- `plan/universal-registry/STATUS.md` (ur-14 file-ownership cross-check)
