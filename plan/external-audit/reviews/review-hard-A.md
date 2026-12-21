# Review: hard-A — execution engine hardening (unregister TOCTOU, nanoTime throttle, permit-leak, R-2/#32 docs)

**Verdict: PASS** — all five claimed changes verified against current `dev`-branch source; targeted and full suites green (160/160 and 1211/1211). Two informational notes only (see Findings 1–2); no blocking issues.

## Scope reviewed

- `core/src/main/java/io/github/dp3510/core/execution/ExecutionManagerModule.java` — `admissionGate` field :116/:138, `unregisterWorkload` gated section :295-309, `runWorkload` admission re-validation :562-575, rejection unwind :570-577, `discardUnadmittedRun` :1246+, `rollbackEscapedRun` :1201+, `tryReserveInFlightSlot` :1171+, R-2 comment :1095-1105.
- `core/src/main/java/io/github/dp3510/core/execution/ExecutionWorkerPoolModule.java` — `acquirePermitUnits` :351-435 (Throwable release :371-390), `createWorkerPermit` factory :443-448, `WorkerPermit` widened :659-680, #32 demand comment :120-128.
- `core/src/main/java/io/github/dp3510/core/execution/ExecutionMetricsRegistryModule.java` — nanoTime throttle :77-81/:494-502, renamed field/getter :81/:108/:114.
- Tests: `ExecutionManagerModuleTest.testUnregisterDuringRunPreparationDiscardsRun` :754 + `BlockingFetchWorkload` :1383; `ExecutionWorkerPoolErrorPathTest.testPermitConstructionErrorReleasesAcquiredUnits` :126; `ExecutionMetricsRegistryModuleTest` getter/throttle updates :219-262.
- Cross-checked `RegistryModule` lock discipline (`MUTATION_LOCK` private :57, DeferredResult pattern — results built after monitor release) and `RegisteredWorkload` (`core/execution/models/RegisteredWorkload.java:16`, fresh instance per `registerWorkload` :244).

## Claim-by-claim verification

### 1. B-UNREGISTER-TOCTOU — VERIFIED FIXED

- **Lock pairing is real**: `unregisterWorkload` runs the `activeRuns.values()` scan AND the keyed `get`+`remove` inside ONE `synchronized (admissionGate)` (:295-309); `runWorkload` re-validates `workloadRegistry.get(workloadId, ...) == registered` and `activeRuns.put(runId, activeRun)` inside the SAME monitor (:563-567). The put is the only `activeRuns.put` in the file (grep: :565 sole insertion; removals at :1147/:2227 are finalize paths).
- **TOCTOU actually closed — traced both interleavings**: (a) unregister's gate section first → entry removed → admission `get` returns null or a different `RegisteredWorkload` instance (remove+re-register yields a new instance, `new RegisteredWorkload(workload)` at :244) → `admissionRejected` → discarded. (b) admission first → run visible in `activeRuns` → unregister's scan finds `workloadId` match → refuses with WARNING. The scan-then-remove window no longer exists. `registerWorkload` needs no gate participation: its `exists` check cannot observe "absent" until unregister's `remove` completes (entry present throughout the gate section), so a racing re-register can only land after the removal — no lost update.
- **Lock ordering — no deadlock cycle**: order is always `admissionGate → MUTATION_LOCK` (registry ops inside the gate acquire/release the store's own monitor transiently). `MUTATION_LOCK` is `private final` to `RegistryModule` (:57) — `ExecutionManagerModule` cannot take it directly, and `RegistryModule` never calls back into the manager (its operation events emit after lock release, `RegistryOperationEventEmitter` contract). No reverse edge exists.
- **T-0002 — see Finding 1** (claim wording slightly overstated; substance holds).
- **Rejection unwind is exactly-once and releases the slot**: `discardUnadmittedRun` CAS-claims `finalized` first (:1258), emits LOG-06 finish brackets, drives lifecycle FAILED, notifies consumer listeners once via the shared `tryClaimFinishedNotification` CAS (:1282), releases shared data. Caller then does `inFlightRuns.decrementAndGet()` + `completionLatch.countDown()` exactly once (:572-574) — the decrement is unconditional and correct because the slot reservation is unconditionally this call's. The `Throwable` escape path (`rollbackEscapedRun` :1201) covers exceptions between reservation and admission via the same discard + decrement + latch sequence, guarded by the finalized CAS against double-count.
- **New test is deterministic**: `BlockingFetchWorkload.fetchTasks` blocks on `fetchRelease` CountDownLatch and signals `fetchEntered` — the unregister is guaranteed to land inside the preparation window, no sleeps for synchronization (the 20 s `await` is only a failure bound). `MAX_WORKLOADS=1` + follow-up `runWorkloadSync` proves the slot was released. Asserts FAILED outcome, `"workload-unregistered"` reason, exactly one listener notification, zero task finishes.

### 2. B-WALL-CLOCK-WINDOWS — VERIFIED FIXED

- `System.nanoTime()` at :494; field renamed `lastMetricsFileWriteAtNanos` (:81, init :108), getter `getLastMetricsFileWriteAtNanos()` (:114). `grep` confirms zero remaining references to `lastMetricsFileWriteAtMs`/`getLastMetricsFileWriteAtMs` and zero `currentTimeMillis` left in `core/execution/`.
- **Sentinel/overflow math correct**: `!= 0L` init check preserves emit-immediately; `nowNanos - lastMetricsFileWriteAtNanos < intervalNanos` is wraparound-safe (nanoTime deltas are correct across the arbitrary origin for any interval ≪ 2⁶³ ns). Negative nanoTime values work identically since only the difference matters. Residual: a literal `nanoTime()==0` return would collide with the sentinel and bypass one throttle window — probability ~0, consequence is one extra emit (fail-open in the safe direction).
- Timestamp is stamped inside `throttleLock` before the line build — a `buildMetricsFileLine()==null` early return still consumes the window; same semantics as the old wall-clock version, not a regression.

### 3. R-4 WorkerPermit OOM unit leak — VERIFIED FIXED

- `acquirePermitUnits` wraps `createWorkerPermit(ownerId, grant)` in `catch (Throwable t) { this.permits.release(grant); throw t; }` (:375-390), inside `permitGate` immediately after successful `tryAcquire`. `release(grant)` cannot itself throw; the rethrow propagates the Error past both `catch (Exception)` layers to the worker body's Throwable isolation — matching the documented contract.
- **No double-release**: on ctor failure no `WorkerPermit` object exists, so the `releasePermit` path (:162, `permits.release(maxConcurrency)` behind the `released` AtomicBoolean) can never see it. `tryAcquire` is atomic — a throw from it cannot leave partial units.
- `WorkerPermit` widened `private` → package-private `static final class` + package-private ctor (:659-680); `createWorkerPermit` is the package-private factory seam (:443). `grep` confirms no other `WorkerPermit` consumers outside the file.
- **Test deterministic**: anonymous-pool override throws `StackOverflowError` once via `failOnce` AtomicBoolean; asserts `availablePermits()==ceiling` via reflection and gate recovery with a real acquisition. No sleeps.

### 4. R-2 documented-kept — VERIFIED

- Comment block at :1095-1105 records the audit rationale: aggregation before the `trySetTerminalOutcome` loop is deliberate — swapping is count-neutral but would stamp FAILED+reason onto stragglers first and mask genuine per-task `errorMessage`s (first non-null wins, index order). Matches the code at :1080-1105.

### 5. #32 demand bounded — VERIFIED

- `Integer.MAX_VALUE` demand for `maxConcurrency <= 0` (:126-128) is bounded by `grant = Math.min(demand, allowed)` inside `permitGate` (:368-370) where `allowed = liveCeiling - heldUnits <= poolCeiling`. Semaphore fairness untouched. Comment documents the bound.

## Findings

1. **[informational] STATUS claim "no ProcessingResult built inside the monitor" is literally inaccurate.** Inside `synchronized (admissionGate)`, `unregisterWorkload` calls `workloadRegistry.remove(workloadId)` (:305), which constructs its `ProcessingResult<Boolean>` (RegistryModule builds results after releasing `MUTATION_LOCK`, but the construction still executes while `admissionGate` is held → a transient `admissionGate → OUTPUT_LOCK` edge). This does NOT violate T-0002's actual rule — that prohibition targets `MUTATION_LOCK → OUTPUT_LOCK` ABBA, and no path holds `OUTPUT_LOCK` while acquiring `admissionGate` (logging never calls back into the manager; `MUTATION_LOCK` is private to `RegistryModule`). Deadlock-free as implemented; only the claim wording overstates. Same pattern already exists in the pool's `permitGate` comment (:344-347) which correctly scopes the discipline to "ProcessingResult constructed AFTER the monitor" for *its own* results.
2. **[informational] nanoTime sentinel `!= 0L`** can theoretically collide with a real `nanoTime()==0` reading, yielding one unthrottled emit. Fail-open, ~zero probability — acceptable; a `Long.MIN_VALUE`-style dedicated sentinel or a `boolean` flag would be marginally cleaner but is not required.
3. **[note] Out-of-scope sibling flag confirmed**: `GcControllerModule.java:201` still uses `System.currentTimeMillis()` for the same throttle pattern — correctly flagged by the implementer as belonging to the perf lane, not hard-A. Not a finding against this change.

## Verification runs (this review, shared worktree)

- `mvn -B -ntp -f core/pom.xml test -Dtest='*Execution*,*WorkerPool*,*Scheduler*,*Metrics*'` → **BUILD SUCCESS, Tests run: 160, Failures: 0, Errors: 0** (includes the new `testUnregisterDuringRunPreparationDiscardsRun`, `testPermitConstructionErrorReleasesAcquiredUnits`, updated metrics throttle test; the previously-flaky `PerfMetricsRegistryModuleTest.testStopInterruptsHungSamplerTickAndDrainsScheduler` passed this run).
- `mvn -B -ntp -f core/pom.xml test` (full suite) → **BUILD SUCCESS, Tests run: 1211, Failures: 0, Errors: 0, Skipped: 0** in 47.3 s — matches expected count; no `NoClassDefFoundError`/`ClassFormatError` sibling noise this run.
- `git status` shows sibling lanes' modifications in perf/terminal/network/vault packages — none intersect the hard-A files reviewed; the execution-package diffs match the claimed change set exactly.

## Conclusion

All five claims hold against current source. The TOCTOU fix is a genuine linearization (single monitor pairing scan+remove with identity re-validation+publish), the R-4 release covers every `Throwable` from permit construction with no double-release path, and nanoTime throttle math is correct. Ship it; the two informational notes can be folded into a future comment-touch pass if desired.
