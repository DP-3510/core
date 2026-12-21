# sec-mgr-1 pre-commit verification — unregister two-phase atomicity

Researcher: subagent_explore (read-only), 2026-12-18. Working tree = uncommitted sec-mgr-1 (RegistryManagerModule.java 677 lines, RegistryManagerForeignSpiTest.java 658 lines, RegistryModule.java greps).

## 1. Write-map of shared state (all under REGISTRIES_LOCK)
- `REGISTRIES.put` — applyRegisterRegistry :432; `ROOT_REGISTRY`/`ROOT_REGISTRY_ID` set :435-436 (same critical section).
- `REGISTRIES.remove` — applyUnregisterRegistryModule :470; applyUnregisterRegistryForeign :514 (second hold).
- cache clear — clearRegisteredRoot :526-529, keyed on `registryId.equals(ROOT_REGISTRY_ID)` — clears iff removed entry was cached root.
- `BOOTSTRAP_PHASE` :274; `PROTECTION_MODE` :554 (volatile, lock-free reads :321/:344 safe — phase monotonic, mode unselectable after COMPLETED :539-542).
- **Invariant holds:** `ROOT_REGISTRY != null` ⟺ `REGISTRIES.get(ROOT_REGISTRY_ID) == ROOT_REGISTRY`. Cache set/clear always paired with put/remove in same critical section. **No reachable map/cache divergence.** No clearForTests/applySeedBatch/reset on the manager.

## 2. Interleaving analysis
- unregister(A) vs unregister(A): phase-2 serializes; loser sees null → ERROR "unknown" (:491-494). No double removal. Cosmetic: loser gets ERROR not WARNING.
- unregister(id) vs register(sameId, differentInstance): cannot remove new instance — duplicates rejected (:411-413), new instance enters only after removal; stale unregister hits identity re-check (:496) → WARNING "changed while its unregistration was evaluated" (:497). Correct.
- **ABA — REAL residual race:** U1 fetches foreign H phase-1, parks in foreign isRoot() (:157). U2 unregisters H; R re-registers SAME instance H under same id (allowed — map no longer contains it). U1 resumes; `REGISTRIES.get(id) == H` identity passes → removes it. **U1 silently undoes R's successful registration.** Identity equality cannot distinguish original registration from removed+re-registered same instance. Map/cache consistency preserved, but unintended removal of a live registry is reachable. Fix: per-entry generation/version token, or document accepted-by-design.
- unregister(rootId) vs register(new root): serialized correctly under monitor; single-root check (:426) + cache clear atomic. No half-state.
- Two unregisters different ids: clearRegisteredRoot guarded no-op for non-root (:526); root clear+remove atomic in one hold; double-clear impossible (ROOT_REGISTRY_ID null → equals fails).
- Stale foreign-handle: replaced entry → identity check rejects. Only surviving stale observations: ABA same-instance + stale attribute samples.

## 3. Root-unregister gate: foreign vs exact RegistryModule
- Exact: atomic — `lockIfUnlocked()` (RegistryManagerModule:464 → RegistryModule.java:431, synchronized MUTATION_LOCK :433) checks UNLOCKED + consumes (sets LOCKED) in one hold; removed root left LOCKED.
- Foreign: NOT atomic, no consume. getLockState() sampled outside monitor (:160), rechecked vs current phase :507-512. Reachable violation: foreign root UNLOCKED at sample → LOCKED before phase 2 → manager removes currently-LOCKED root. Documented in-code (:151-156, :501-506) as "acknowledged residual window" — unavoidable without foreign-facing atomic consume (foreign lock transitions never sync on REGISTRIES_LOCK). Weaker than D-UR-2 atomic path; needs explicit spec sign-off as best-effort gate.

## 4. Read paths
getRegistry :182, requireRegistry :201, getRegistryIds :218 (copy under lock), getRootRegistry :234, getBootstrapPhase :254 — all under monitor, no torn reads. getProtectionMode volatile lock-free :321; isRootTokenIssuancePermitted :333-344 safe (monotonic phase). No harmful stale reads.

## 5. Test coverage gap
RegistryManagerForeignSpiTest covers blocking non-parking, reentrancy, root gate LOCKED/UNLOCKED, bootstrap window, SPI exceptions, subclass dispatch. **Zero tests cover unregister↔register/unregister races** — two-phase re-verification itself untested.

## Recommended deterministic tests
1. testConcurrentForeignUnregisterSameIdExactlyOneSucceeds — latch-park T1 isRoot; T2 unregister completes; release; assert one success + one ERROR "unknown", map empty.
2. testForeignUnregisterDoesNotRemoveReplacementInstance — inside isRoot callback run nested unregister + register DIFFERENT instance same id; outer → WARNING, replacement still registered.
3. testForeignUnregisterSameInstanceReRegisteredAba — same but SAME instance; pin current behavior (removal succeeds) OR expect WARNING after generation-token fix — spec decision.
4. testForeignRootLockedTransitionDuringEvaluation — getLockState UNLOCKED→LOCKED flip before phase 2; pin/document residual TOCTOU.
5. testConcurrentUnregisterRootAndNonRootPreservesCache — latch/barrier; assert map empty + getRootRegistry()==null.
6. testForeignUnregisterPhase2VerifiesCurrentBootstrapPhase — foreign root LOCKED, unregister during IN_PROGRESS, completeBootstrap mid-park → WARNING rejection proving phase re-read :508.

## Defect summary
- REAL residual race (ABA): same-instance remove+re-register during evaluation silently undone (:489-517). Generation counter closes it manager-side.
- Documented weakness: foreign root LOCKED-after-sample removal — intentional, weaker than exact-type guarantee.
- No inconsistency defects reachable.
- Cosmetic: double-unregister loser gets ERROR/"unknown" not WARNING.
