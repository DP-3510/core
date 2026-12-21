# Review — sec-mgr-2 (round 1)

- Step: sec-mgr-2 — registry-manager ABA closure (registration generations) + javadoc contract fixes + deterministic race tests
- Stage: implementation review
- Review round: 1
- Date: 2026-12-18
- Reviewer: independent subagent (did not write the code)
- Repo: `/home/main/Projects/Repositories/own/sdks/core`, branch `dev`, uncommitted changes (sec-mgr-1 + sec-mgr-2 combined working diff vs HEAD)

## Verdict: APPROVED

## Evidence inspected

- `git status` / `git diff` of all four modified files plus the new test file (full diff read, not sampled).
- `core/src/main/java/io/github/dp3510/core/registry/RegistryManagerModule.java` — full read of the changed regions (lines 41-72, 92-187, 245-259, 412-555) plus a grep audit of every `REGISTRIES.` mutation site.
- `core/src/test/java/io/github/dp3510/core/registry/RegistryManagerForeignSpiTest.java` — all 857 lines read critically (16 tests).
- `core/src/main/java/io/github/dp3510/core/registry/RegistryModule.java` — verified default `LOCK_STATE` is `UNLOCKED` (line ~144) so the subclass-root two-phase test expectation is consistent.
- Research basis: `plan/audit-remediation-c/research/verify-sec-mgr-1-atomicity.md` (§ABA finding, lines 15, 33, 39) and prior verdict `reviews/review-sec-mgr-1-r2.md` (APPROVED).
- Commands run by this reviewer (own evidence, not reused):
  - `mvn -B -ntp -f core/pom.xml test -Dtest='RegistryManagerForeignSpiTest,RegistryManagerModuleTest,RegistryModuleTest,RegistryReadAuthorizationTest' -DfailIfNoTests=false` → **Tests run: 44, Failures: 0, Errors: 0 — BUILD SUCCESS**.
  - `mvn -B -ntp -f core/pom.xml test -Dtest='Registry*Test' -Dtest.excluded.groups='' -DfailIfNoTests=false` → **Tests run: 117, Failures: 0, Errors: 0 — BUILD SUCCESS**, including `RegistryConcurrencyTest` (8 tests, `@Tag("concurrency")`) and `RegistryManagerForeignSpiTest` (16 tests).

## Checklist results

1. **Generation design — correct.**
   - `REGISTRY_GENERATIONS.put(registryId, ++NEXT_REGISTRY_GENERATION)` executes at `RegistryManagerModule.java:450`, immediately after `REGISTRIES.put` at :449, inside `applyRegisterRegistry` — reached only after every reject path (`:423` reserved-id, `:428` duplicate, `:434`/`:443` root gates) has returned. Generation is stored on EVERY successful put for EVERY id regardless of registry type. ✓
   - Removed on both unregister paths: exact-type `applyUnregisterRegistryModule` :489 and foreign `applyUnregisterRegistryForeign` :539, each paired with `REGISTRIES.remove`. ✓
   - Phase-1 captures handle AND generation in the same `REGISTRIES_LOCK` hold (:145-161). ✓
   - Phase-2 foreign path requires BOTH `current == registry` identity AND `expectedGeneration.equals(REGISTRY_GENERATIONS.get(registryId))` (:516-522). ✓
   - No leak/orphan path: grep audit shows `REGISTRIES` is mutated only at :449 (put), :488/:538 (remove); there is no clear-all/wipe path (`completeBootstrap` touches only `BOOTSTRAP_PHASE`, :291). Generations map size therefore always equals registry count. A registration that fails never reaches the put, so no orphan generation can exist. ✓
   - Exact-type path is unaffected functionally; it still removes the generation entry so the map stays coherent. ✓

2. **ABA closure — verified by trace and test.** Reported interleaving (research verify-sec-mgr-1-atomicity.md:15): U1 parks in foreign `isRoot()`; U2 unregisters H; R re-registers the SAME instance H → `REGISTRIES.put` bumps the generation; U1 resumes → phase-2 sees `current == H` (identity passes) but generation mismatch → `WARNING "changed while its unregistration was evaluated"` (:520-522) and the live registration is preserved. Generation cannot coincidentally match: the counter only increments, is `long` (wraparound practically unreachable), and a remove+re-add always produces a strictly larger generation — reuse is impossible. `testForeignUnregisterSameInstanceReRegisteredAba` (test :352-378) exercises exactly this and is non-vacuous: on identity-only recheck code it would observe `getSuccess()==true` and `getRegistry()==null`, failing both assertions.

3. **Foreign SPI still never under `REGISTRIES_LOCK` — no regression.** `registerRegistry` samples `getRegistryId()` (:100) and `isRoot()` (:108) before the monitor. `unregisterRegistry` phase-1 does only map reads (:146-160); foreign `isRoot()`/`getLockState()` run at :174-177 between the two holds. `getRootRegistry()` (:251-253) now returns the cached `ROOT_REGISTRY` — this actually REMOVES the last in-lock foreign `isRoot()` scan (`findRootRegistry` deleted). `applyUnregisterRegistryModule` calls `isRoot()`/`lockIfUnlocked()` under the lock only after `getClass() == RegistryModule.class` dispatch (:151-152), which is the documented manager→registry ordering for own code. Generation-map reads are own-map ops. ✓

4. **Javadoc changes — accurate.** `LxRegistryInt` now states the manager samples `getRegistryId()`/`isRoot()` once at registration and that lifetime stability underwrites single-root and reserved-id guarantees — matches code (:100, :108, :423, :443). `LxRegistryManagerInt` correctly documents the exact-type atomic UNLOCKED-consume vs foreign best-effort gate. `RegistryModule` comment correctly describes exact-type dispatch and the two-phase path for subclasses/foreign code. No behavior change, no broken `{@link}` references (`RegistryLockState`, `LxRegistryInt` resolve). ✓

5. **Tests non-vacuous, no self-races.** ABA and swap tests are single-threaded deterministic (callback guarded by `AtomicBoolean`, reentrant unregister+register inside `isRoot()`). `testForeignUnregisterDoesNotRemoveReplacementInstance` (:324-349) pins the identity-mismatch branch; the ABA test pins the generation-mismatch branch specifically — the two branches are independently covered. `testConcurrentForeignUnregisterSameIdExactlyOneSucceeds` uses a shared release latch (CountDownLatch releases all waiters on one countDown) and asserts exactly one success — deterministic outcome, 10s timeouts everywhere. `testForeignUnregisterPhase2VerifiesCurrentBootstrapPhase` (:437-469) proves phase is re-read in hold 2, not snapshotted. Executors are `shutdownNow()` in `finally` with `releaseIsRoot()`/`releaseRegistryId()` also in `finally`; the SPI stubs catch `InterruptedException` and restore the interrupt, so no thread leak or hang on failure paths. Foreign stub's `getLockState()` captures state BEFORE running the callback (:641-646), correctly modeling the documented stale-sample residual window. ✓

6. **Style** — conforms: UPPER_SNAKE fields, params one-per-line, section comments, `DeferredResult` fill-then-construct-outside-lock pattern preserved, no streams/lambdas/`var` in production code, English messages end with periods. Test file uses the repo's test conventions. ✓

7. **BC** — no signature changes: only javadoc edits on the two interfaces, private fields/methods added or reshaped in `RegistryManagerModule` (`applyRegisterRegistry` gained a private param; `applyUnregisterRegistry` split into two private methods; `findRootRegistry` removed — all private). Public surface of `LxRegistryManagerInt`/`RegistryManagerModule` unchanged. ✓

## Findings

None blocking.

## Non-blocking observations

1. `RegistryManagerModule.java:33` (class header) and `:140-141` (method comment) still say the second-hold re-verification is "by identity" — the generation check is an additional conjunct documented inside `applyUnregisterRegistryForeign` (:495-502) but not echoed in the header prose. Cosmetic only; behavior and the method-level javadoc are correct.
2. `testConcurrentForeignUnregisterSameIdExactlyOneSucceeds` would also pass on pre-sec-mgr-2 code (it pins the exactly-one-winner invariant, not the generation mechanism) — acceptable, since the ABA and replacement tests carry the regression weight for this step.
3. `STATUS.md` has no sec-mgr-2 entry yet (last entry covers sec-mgr-1); orchestrator should record this verdict and the test evidence there.

## Another review pass required?

No — unless the orchestrator folds in the cosmetic comment nit above, which is not worth a round-trip.
