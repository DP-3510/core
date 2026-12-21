# review-ur-04-r2 — Root registry protection (D-UR-2), fix-cycle verification

Verdict: **APPROVED**

Scope: re-verify r1 findings F1 (post-COMPLETED UNLOCKED window), F2 (mid-batch exception leaves root UNLOCKED + partial batch), F4 (live op-list CME), F3 (doc caveat), plus the two new tests. Files reviewed in full: `core/src/main/java/io/github/dp3510/core/core/RegistryBootstrapModule.java`, `core/src/main/java/io/github/dp3510/core/registry/RegistryModule.java`, `core/src/main/java/io/github/dp3510/core/registry/RegistryManagerModule.java`, `core/src/test/java/io/github/dp3510/core/registry/RegistryProtectionTest.java`, `core/src/test/java/io/github/dp3510/core/core/RegistryBootstrapModuleTest.java`, `plan/universal-registry/sections/01-architecture-plan.md`.

## F1 — LOCK-before-phase ordering: FIXED

`RegistryBootstrapModule.completeBootstrap()` (`RegistryBootstrapModule.java:93-112`) now calls `rootRegistry.requestLock()` (line 103) BEFORE `registryManager.completeBootstrap()` (line 107). On LOCK failure it returns `ProcessingResult.error(lockResult.getLogStatus(), ...)` while the phase is still `IN_PROGRESS` — retryable, never COMPLETED-but-UNLOCKED. `requestLock()` is unprivileged and idempotent (`applyLockTransition`, `RegistryModule.java:699-712`: same-state -> success WARNING), so repeated starter runs stay safe. Null-manager and null-root guards precede the lock (lines 96-101). The returned result remains the phase result, preserving the ur-03 double-completion WARNING contract.

## F2/F4 — batch rollback on unexpected throwables: FIXED

`RegistryModule.applyUnlockedBatch` (`RegistryModule.java:730-798`):

- Op loop is inside `try { ... } catch (Throwable t) { ... }` (lines 753-797); the catch covers the defensive copy, the UNLOCK flip, and the entire op loop.
- `rollbackMutationBatch` (lines 804-817) restores ALL THREE stores (`ENTRIES`, `TYPED_INDEX`, `KEYED_INDEX` — the complete mutation surface) plus `priorState`. `RegistryEntryModule` is immutable so shallow `LinkedHashMap` snapshots suffice.
- Failure ordering is correct: rollback runs FIRST (line 791), then `if (t instanceof Error) throw (Error) t;` (lines 793-794), then `result.reject(LogStatus.EXCEPTION, ..., t)` (line 796). Errors are neither swallowed nor rethrown before rollback; non-Error throwables become an EXCEPTION result carrying the cause.
- `DeferredResult.reject(LogStatus, String, Throwable)` (lines 1203-1210) attaches the cause; `toResult` (lines 1157-1167) forwards it to `ProcessingResult.error(status, message, cause)` — cause plumbing correct, result still built outside MUTATION_LOCK.
- Op list is defensively copied inside the lock: `new ArrayList<>(mutations.getMutations())` (line 758) — a concurrent `addX` during iteration can no longer tear the loop (F4).
- The op-rejection path shares `rollbackMutationBatch` (line 775), so both failure shapes restore identically.
- T-0002 still honored: no `ProcessingResult` is constructed inside MUTATION_LOCK; `isMutationArgsValid` is pure (lines 853-878); `DeferredResult` is the only carrier.

## F3 — doc caveat: PRESENT

`plan/universal-registry/sections/01-architecture-plan.md` (~lines 172-177) now states the enforcement caveat: D-UR-2 is "explicit UNLOCK + WARNING audit", NOT prevention — capability-by-obscurity consistent with `storeFixedRootModule`; ur-09 must carry the caveat. Matches the r1 non-blocking note.

## Edge cases r1 did not cover — assessed

1. **Rollback itself throws**: `rollbackMutationBatch` is four `clear()`/`putAll()` calls on `LinkedHashMap` — no realistic non-catastrophic failure mode. In the pathological case (e.g. OOM), the exception escapes the `catch (Throwable)` block, the monitor is released by `synchronized` exit, `mutateUnlocked`'s outer `catch (Exception)` returns EXCEPTION, and `LOCK_STATE` could remain UNLOCKED. Residual risk is limited to JVM-fatal conditions; acceptable, noted for the record only.
2. **requestLock succeeds but phase flip throws**: `RegistryManagerModule.completeBootstrap()` (`RegistryManagerModule.java:189-208`) flips `BOOTSTRAP_PHASE` under `REGISTRIES_LOCK` inside a DeferredResult pattern; a throw leaves phase `IN_PROGRESS` with root LOCKED. Retry is safe: `requestLock` on LOCKED returns success(WARNING), then the flip retries. The intermediate state is strictly MORE restricted (root mutations gated), never less — safe direction, no UNLOCKED window.
3. **Double-completion WARNING contract**: holds — on a second call `requestLock` emits an idempotent success(WARNING) log, then `manager.completeBootstrap()` rejects with WARNING. Verified by `testRepeatedStarterRunsKeepCompletedPhase` and `testBootstrapWindowAllowsRegistrationsAndPostBootstrapGatesActivate` (second completion -> WARNING). Cosmetic note: the lock re-assert adds one extra WARNING log line on repeat runs; harmless.
4. **Non-atomicity between requestLock and phase flip**: two concurrent `completeBootstrap()` callers can both pass `requestLock` (idempotent) and race into `manager.completeBootstrap()` — the manager's own monitor serializes the flip; loser gets WARNING. Correct.

## Test non-vacuity

- `testMutateUnlockedRollsBackAndRestoresLockOnUnexpectedException` (`RegistryProtectionTest.java:180-215`): pollutes the caller-owned op list via raw-type cast (`rawOps.set(1, new Object())`), so `ops.get(1)` throws `ClassCastException` AFTER op 0 was applied inside the window. On pre-fix code the exception would escape without rollback — `get("applied-then-rolled-back")` non-null and `LOCK_STATE == UNLOCKED` — so all three assertions (EXCEPTION status, null entries, LOCKED restored) fail. Non-vacuous. The subsequent clean-batch reuse proves full recovery.
- `testCompleteBootstrapLocksRootBeforeFlippingPhase` (`RegistryBootstrapModuleTest.java:219-259`): anonymous `RegistryModule` subclass injects a one-shot `requestLock` failure. On pre-fix (phase-first) ordering `getBootstrapPhase()` would be COMPLETED at the first assertion — test fails. Verifies ERROR + IN_PROGRESS + UNLOCKED on failure, then COMPLETED + LOCKED on retry. Non-vacuous.

## Test run

`mvn -B -ntp -f core/pom.xml test -Dtest='RegistryModuleTest,RegistryManagerModuleTest,RegistryProtectionTest,RegistryBootstrapModuleTest'` — **34 tests, 0 failures, 0 errors, 0 skipped** (RegistryManagerModuleTest 7, RegistryModuleTest 8, RegistryProtectionTest 9, RegistryBootstrapModuleTest 10). Matches the claimed 34/0/0.

## Contract / style check

- No contract changes: `LxRegistryInt`/`LxRegistryManagerInt` untouched; all new surface (`mutateUnlocked`, `requestUnlock(token)`, `issueUnlockToken`) remains impl-only on concrete classes, requiring the documented cast — the second half of the privilege boundary.
- Style: try/catch wrapping, DeferredResult-inside-monitor / ProcessingResult-outside, multi-param-per-line formatting, section comments, English messages with periods — all conform. `catch (Throwable t)` deviates from the `catch (Exception e)` convention but is deliberate, documented inline, and required to rethrow Errors after rollback.
- No commits made; files remain uncommitted on `dev` per repo rules.

## Verdict

**APPROVED** — all r1 findings (F1, F2, F3, F4) are correctly fixed, edge cases assessed as safe-direction or negligible, tests are non-vacuous, targeted suite green (34/0/0), no contract or style regressions.
