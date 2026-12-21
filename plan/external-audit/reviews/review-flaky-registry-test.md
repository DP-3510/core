# Review — flaky-test fix: `RegistryProtectionTest.testAtomicWindowRejectsInterleavedMutation`

- Date: 2026-12-16
- Scope: `core/src/test/java/io/github/dp3510/core/registry/RegistryProtectionTest.java` (:218-295) + production audit of `core/src/main/java/io/github/dp3510/core/registry/RegistryModule.java`
- Evidence: `plan/external-audit/STATUS.md` flake entry (CI run 49914080547, `AssertionFailedError: The contender must have been rejected by the LOCKED gate`)

## Verdict: APPROVED — the fix is deterministic; no residual timing hole in the asserted invariant

The rewritten test removes the scheduling dependency that caused the flake. `contenderRejected > 0` is now guaranteed by construction, not by timing.

## Determinism analysis (the crux)

Old shape: contender ran on a spawned thread gated only by `contenderReady`; under load it could be descheduled and exit `run()` having executed zero `while (batchDone.getCount() > 0)` iterations → `contenderRejected == 0`.

New shape (RegistryProtectionTest.java:244-280):

- The BATCH runs on `batchWorker`; the TEST thread is the contender.
- `batchStarted.await()` (:261) only orders the contender *after* the worker is about to call `mutateUnlocked` — it does not need to order anything else.
- The contender loop is a `do { ... } while (batchDone.getCount() > 0)` (:270-280): **at least one iteration is unconditional**, and `batchDone` is counted down only in the worker's `finally` (:254-256), i.e. strictly after `mutateUnlocked` returns. So the contender keeps attempting for the entire batch window and beyond.

Why `contenderRejected >= 1` is now unconditional:

1. Every contender `register` call (:274) acquires `MUTATION_LOCK` (RegistryModule.java:442) before reading `LOCK_STATE`.
2. `LOCK_STATE` is `UNLOCKED` only inside `applyUnlockedBatch` (RegistryModule.java:808-809), which holds `MUTATION_LOCK` for the whole window and restores `priorState` before monitor release on every exit path (:830 success, :823 op-reject rollback, :839/:864 exception rollback).
3. Therefore a contender `register` can only ever acquire the monitor while the state is `LOCKED` (before the batch, or after it) → `applyKeyedRegister` rejects with `LogStatus.WARNING` (RegistryModule.java:1079-1081) → `contenderRejected` increments (:277-278). `contenderApplied` and `unlockedObserved` remain provably 0 for the same reason (`getLockState` also synchronizes on `MUTATION_LOCK`, :99-109).
4. The contender's args (`"intruded-" + System.nanoTime()`, `"v"`) always pass `validateKeyedMutationArgs`, so no ERROR/EXCEPTION path can skip the WARNING count in practice.

Answering the review question directly: **no — the contender cannot "exhaust its attempts before the batch locks" in a way that yields `contenderRejected == 0`.** Even in the extreme case where the worker is descheduled before acquiring `MUTATION_LOCK`, the registry sits in its initial `LOCKED` state (:229 constructor arg), so every contender attempt is still WARNING-rejected. The loop bound (`batchDone`) cannot release the contender early, because `batchDone` fires only after the batch fully completes.

## Production claim — VERIFIED

- `mutateUnlocked` wraps the entire batch in one `synchronized (this.MUTATION_LOCK)` hold (RegistryModule.java:247-249 → `applyUnlockedBatch` :778-846).
- `LOCKED → UNLOCKED → ops → restore` all happen inside that single monitor hold; prior state restored on success (:830), op-rejection (:823 via `rollbackMutationBatch` :852-865), and unexpected-throwable (:839, Error rethrown after rollback :841-842) paths.
- `register`, `getLockState`, `requestUnlock`/`requestLock`, `lockIfUnlocked` all synchronize on the same `MUTATION_LOCK` — the UNLOCKED window is genuinely unobservable and no mutation can interleave. The production audit conclusion (test-side scheduling race, not a production race) is correct.

## Verification runs (this review)

- `mvn -B -ntp -f core/pom.xml test -Dtest='RegistryProtectionTest'` ×3 → BUILD SUCCESS each; surefire: 9 tests, 0 failures/errors.
- `mvn -B -ntp -f core/pom.xml test` (full suite, first attempt, quiet window) → BUILD SUCCESS, **Tests run: 1216, Failures: 0, Errors: 0, Skipped: 0** (44.9 s). No sibling-flake retry needed.

## Minor observations (non-blocking)

- The contender `do-while` has no iteration cap and no timeout: if the worker thread were starved indefinitely, the test thread would spin (burning CPU on `getLockState`/`register` monitor acquisitions) rather than fail fast. Practically unreachable — the worker is a plain started thread and `batchStarted.await()` already proved it reached `run()` — but a bounded loop or `assertTimeoutPreemptively` would make the worst case a clean failure instead of a hang. Not a flake vector for the asserted invariant.
- `batchStarted.await()` / `batchWorker.join(60s)` use no explicit timeout on `await()`; the join is bounded and `isAlive` is asserted (:284), so a stuck worker fails cleanly after the loop — acceptable.
- Test-only change; no production edits, no commits — consistent with the claim.

## Files inspected

- `core/src/test/java/io/github/dp3510/core/registry/RegistryProtectionTest.java` (:218-295 rewritten test)
- `core/src/main/java/io/github/dp3510/core/registry/RegistryModule.java` (:99-109, :237-256, :264-278, :431-451, :762-846, :1073-1090, :1211-1237)
- `plan/external-audit/STATUS.md` (flake-fix entry + verification follow-up)
