# Review — exec-1 (round 1)

- Step: `exec-1` — Execution locking & admission (F31, F38, F42)
- Stage: implementation review
- Date: 2026-12-18
- Verdict: **APPROVED**

## Evidence inspected

- `git diff` of `core/src/main/java/io/github/dp3510/core/execution/ExecutionWorkerPoolModule.java` and `core/src/main/java/io/github/dp3510/core/execution/ExecutionManagerModule.java` (full diffs, uncommitted on `dev`).
- Full reads of `ExecutionWorkerPoolModule.java` (lines 40–739) and the relevant `ExecutionManagerModule.java` regions (registration 218–345, `runWorkload` 349–692, `requestGlobalShutdown` 774–841, finalization/rollback/discard 1280–1452, owner-token unregister 2040–2050).
- Test diffs: `ExecutionWorkerPoolAndSchedulerTest.java` (`ownerTokenDoubleRegistrationIsRejected`), `ExecutionManagerModuleTest.java` (`testGlobalShutdownRejectsRunAdmittedDuringPreparation` + lifecycle-status save/restore), `jcstress/WorkerPoolPermitStressTest.java` (`OwnerTokenRegistrationRace` + `JcstressCancellationToken`).
- Plan: `plan/audit-remediation-c/PLAN.md` step exec-1; research `plan/audit-remediation-c/research/verify-execution.md` (F31/F38/F42 dispositions).
- Reviewer-run verification: `mvn -B -ntp -f core/pom.xml test -Dtest='ExecutionWorkerPoolAndSchedulerTest,ExecutionManagerModuleTest' -DfailIfNoTests=false` → **BUILD SUCCESS**, 39 tests, 0 failures/errors (ExecutionWorkerPoolAndSchedulerTest 15, ExecutionManagerModuleTest 24). Jacoco "class files do not match" warnings are parallel-build noise from other agents' in-flight edits — not related to this step.

## Acceptance criteria check

1. **No consumer SPI under permitGate (F31)** — PASS. `synchronized (this.permitGate)` exists exactly once (`ExecutionWorkerPoolModule.java:391`); its body contains only `heldUnits` read, grant math, `permits.tryAcquire(grant, 0, MS)` and `createWorkerPermit` (plain `new WorkerPermit`, constructor at 697–707 touches only pool fields/`permitSequence` — no SPI). `resolveLiveCeiling()` (545–554) and `fetchPerformanceConstraints()` (620–630) are now invoked at line 386, before gate entry, on every loop attempt. `resolvePoolCeiling` runs only in the constructor (line 84). The thread factory's `getDefaultWorkerPriority()` call (line 651) executes on executor thread creation during `submit`, never under `permitGate`. Grep confirms no other `synchronized` block in the file.
2. **Shutdown flag set+checked under same gate as publication (F38)** — PASS. `shutdownInitiated` has exactly one write site: inside `synchronized (this.admissionGate)` at `ExecutionManagerModule.java:794–796`. The only `activeRuns.put` (line 597) is inside the same gate at 593–600 and re-reads the flag first (594). Serialization argument is sound: a run whose admission section precedes the flag-set is already in `activeRuns` (CHM publication) and is caught by the post-gate snapshot at 799; a run arriving after sees the flag and is discarded via `discardUnadmittedRun(activeRun, "global-shutdown")` (603) before `scheduleWorkload` (635) can run. No publication can slip between flag-set and snapshot — the snapshot itself is outside the gate but every possible publisher is gated.
3. **registerOwnerToken rejects different-token overwrite; same-instance idempotent (F42)** — PASS. `ExecutionWorkerPoolModule.java:319–324`: `putIfAbsent` (atomic, no check-then-act), `existing != null && existing != token` → `LogStatus.SECURITY` error and rejection; same instance falls through to success. `ownerTokens` has no other write site (`remove` at 342, `get` at 432 only). Substitution is impossible: the live binding can never be silently replaced.
4. **Concurrency tests** — PASS. `ownerTokenDoubleRegistrationIsRejected` proves the original token still drives the permit wait loop after a rejected second registration (not just the return value). `testGlobalShutdownRejectsRunAdmittedDuringPreparation` parks `runWorkload` inside `fetchTasks`, lands `requestGlobalShutdown`, and asserts rejection, zero active runs, exactly one FAILED `onWorkloadFinished` with `"global-shutdown"`, zero task finishes. `OwnerTokenRegistrationRace` jcstress scenario: two actors race different token instances; arbiter requires exactly one success (`r2 + r3 == 1` → outcome 0 ACCEPTABLE, else ACCEPTABLE_INTERESTING). Sane and correctly shaped.

## Hole hunt (all clear)

- **Other permitGate SPI callers:** none — single synchronized block verified by grep; `resolveLiveCeiling` has a single call site outside the gate.
- **Other admission paths:** `activeRuns.put` appears once (597); `scheduleWorkload` called once (635); `runWorkloadSync` delegates to `runWorkload`. No bypass.
- **discardUnadmittedRun unwind (603–605):** claims the finalized CAS (1394), requests token cancellation, emits LOG-06 finish, notifies listeners exactly once via `tryClaimFinishedNotification`, drives lifecycle FAILED, releases shared data + scheduler bookkeeping; caller then decrements `inFlightRuns` and counts down the latch — identical to the pre-existing ceiling-rejection path (566–567). `registerOwnerToken` (614) sits after the rejection return, so a shutdown-discarded run never leaks a pool owner token.
- **unregisterOwnerToken races:** unconditional `remove(ownerId)`; ownerIds are unique runIds (`wrun-<id>-<seq>`), and unregister only runs from `unregisterPoolOwnerQuietly` at finalization (2045). A racing unregister+register leaves a brief unbound window — pre-existing semantics, unchanged, and putIfAbsent still prevents substitution.
- **Lock ordering:** `admissionGate` sections contain only `AtomicBoolean` ops, `activeRuns` CHM ops, and `workloadRegistry.get/remove` (store's `MUTATION_LOCK`) — established `admissionGate → MUTATION_LOCK` order; the store never calls back. `requestGlobalShutdown`'s gate body is a single flag write; nothing inside any gate section acquires a lock a gate-holder needs. No deadlock cycle.
- **Happens-before:** flag write/read and `activeRuns` put all occur under the same monitor; CHM gives the post-gate snapshot visibility of pre-flag publications. Sound.

## Non-blocking observations

1. `ExecutionManagerModule.java:614` ignores the `registerOwnerToken` result (pre-existing pattern). With unique runIds a rejection is practically unreachable, but if it ever fired the run would dispatch with permit waits bound to a stale/absent token. Consider logging the failure in a follow-up; not required by this step's acceptance.
2. Hoisting `resolveLiveCeiling` means the ceiling is sampled microseconds before gate entry; a consumer tightening landing in that window applies one grant late. Bounded by the `permits` semaphore (total held ≤ `poolCeiling` always) and corrected on the next attempt; the in-lock read had no stronger happens-before guarantee against unsynchronized consumer getters anyway. Documented tradeoff in the code comment — acceptable.
3. `registerWorkload`'s shutdown check (line 245) remains advisory: post-shutdown registrations can accumulate inert entries that can never be admitted. Explicitly documented in the new comment; consistent with the plan's "authoritative enforcement at admission" disposition.
4. `rejectedByShutdown` takes reporting precedence over `workload-unregistered` when both hold (594–599) — reasonable; either reason discards identically.

## Re-review required?

No. All acceptance criteria are met with reviewer-produced test evidence; findings are non-blocking observations only.
