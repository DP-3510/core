# Review ur-06 — DEV-002 closure: fixed-root pair table + atomic dual-entry store

- reviewer: independent (post-implementation)
- date: 2026-12-16
- verdict: **APPROVED**
- scope reviewed: `core/core/ModuleManagerModule.java` (FIXED_ROOT_PAIRS, isFixedRootType derivation, isFixedRootPair, 3-arg storeFixedRootModule), `core/core/ModuleManagerModuleTest.java` (+3 tests), all `storeFixedRootModule`/`storeModule`/`addModule` call sites in main and test code, `core/registry/RegistryModule.java` (`getEntries`, `mutateUnlocked`, `applySeedBatch`), `core/TestSupport.java`, `core/core/RegistryBootstrapModule.java`

## Verification summary

1. **Pair table correctness.** `FIXED_ROOT_PAIRS` (`ModuleManagerModule.java:67-72`) declares exactly the four legitimate pairs and nothing else:
   - `ModuleManagerModule.class -> MODULE_REGISTRY_KEY` (self-registration, seeded in `seedDefaults` :598-599)
   - `TerminalModule.class -> TERMINAL_KEY` (ModuleManager.java:917, :936)
   - `LxProgressControllerInt.class -> TERMINAL_PROGRESS_CONTROLLER_KEY` (ModuleManager.java:546, :559)
   - `LxNetworkClientInt.class -> NETWORK_REQUEST_SENDER_KEY` (ModuleManager.java:442, :456)
   Every production call site matches a declared pair; `ModuleManager.java` is unmodified for ur-06 (signatures still `void`, call sites compile unchanged).

2. **`isFixedRootType` derivation is behavior-identical.** Compared against `git show HEAD:` — the old hardcoded check was `type == ModuleManagerModule.class || type == TerminalModule.class || type == LxNetworkClientInt.class || type == LxProgressControllerInt.class`, i.e. exactly `FIXED_ROOT_PAIRS.keySet()`. All three callers (`replaceModule` :217, `removeModule` :260, `storeModule` :503) see the identical type set. `REGISTRY_MANAGER_KEY` correctly has NO pair entry — it is a keyed-only fixed root with no typed counterpart, matching ur-03/ur-05 design.

3. **`isFixedRootPair` logic exact.** `:125-139` requires non-null type, non-null key, `containsKey(type)`, and `FIXED_ROOT_PAIRS.get(type).equals(key)` — exact-match correspondence, no subset/superset semantics. `Map.of` guarantees one key per type so no ambiguity. Wrapped in try/catch returning false per validator convention.

4. **WARNING path + null handling preserved.** 3-arg store (`:442-470`): silent return on null type/key (unchanged), pair-mismatch -> `LogStatus.WARNING` reject before any write (new, correct), null module -> WARNING "cannot be cleared" (unchanged semantics; for a mismatched pair + null module the pair WARNING now fires first — both reject, only the message differs, acceptable). Valid pair writes ONE `RegistryMutationBatch` (`addTypedReplace` + `addKeyedReplace`) via `mutateUnlocked(null, batch)` — atomicity kept exactly as ur-05 delivered it; the batch is well-formed by construction and the store is NON-ROOT/UNLOCKED so the null token is accepted per `isUnlockTokenApplicable`.

5. **REGISTRY_MANAGER_KEY exclusion verified.** No path can now store a typed entry for it: the 3-arg store requires a declared pair (none exists for it), `storeModule`/`addModule`/`replaceModule`/`removeModule` typed paths have no registry-manager type. The keyed-only 2-arg overload (`:475-495`) still works for it — `isFixedRootKey` true, `MODULE_REGISTRY_KEY` exclusion does not apply — and is the path `RegistryBootstrapModule.java:70` uses. `RegistryBootstrapModuleTest:315` exercises it.

6. **Other fixed-root writes audited for pair bypass:**
   - `seedDefaults` (:582-602): writes `ModuleManagerModule + MODULE_REGISTRY_KEY` — a declared pair, correct; uses `applySeedBatch` (log-free, ctor-safe) — unchanged.
   - `storeModule(Class,T)` (:498-520): silently skips all four fixed-root types — unchanged, cannot write pair entries.
   - `addModule(Class,T)` (:188-207): has NO fixed-root-type guard — relies on `exists()` putIfAbsent semantics. Pre-existing (identical in `git show HEAD:`); a typed fixed-root entry could only be inserted while the pair is absent (lazy roots), and the next legitimate `storeFixedRootModule` replaces it atomically. Not a ur-06 regression; noted as O2.
   - 2-arg keyed `storeFixedRootModule` (`:475-495`): still accepts `TERMINAL_KEY`, `TERMINAL_PROGRESS_CONTROLLER_KEY`, `NETWORK_REQUEST_SENDER_KEY` in addition to `REGISTRY_MANAGER_KEY` — a keyed-only write to a paired key can diverge the keyed entry from its typed counterpart (no typed write, no atomicity). This is the documented asymmetric keyed-only path (DEV-002 explicitly noted it "asymmetric by design"), unchanged by ur-06, and no production caller uses it for the paired keys — only `REGISTRY_MANAGER_KEY`. Noted as O1.

7. **Tests non-vacuous.**
   - `testStoreFixedRootModuleRejectsMismatchedFixedRootPair` (:139-165): would FAIL pre-fix — old code checked only independent membership, so `TerminalModule + NETWORK_REQUEST_SENDER_KEY` passed and overwrote the keyed entry; the `assertSame(networkSenderBefore, ...)` assertions catch exactly that. Covers primary mismatch, swapped pair, and fixed-type-on-keyed-only (`REGISTRY_MANAGER_KEY`) — all three DEV-002 hole shapes.
   - `testStoreFixedRootModuleAcceptsAllDeclaredPairs` (:167-175): all four pairs store and are visible under both keys; restores prior state via the public API / `TestSupport.uninstallFixedRootModule`.
   - `testFixedRootPairStoreIsAtomicUnderConcurrency` (:177-273): 5 writers x20 stores vs 4 readers polling `RegistryModule.getEntries()`. Verified `getEntries()` (`RegistryModule.java:683-693`) copies `ENTRIES.values()` inside `synchronized(MUTATION_LOCK)` — a genuinely single-lock-consistent snapshot, and `mutateUnlocked` holds the same monitor for the whole batch, so a non-atomic dual write WOULD expose divergence windows. Readers also require typed/keyed entries to reference the SAME module instance, covering the replace-divergence case, not just presence. `firstPass` guarantees >=1 snapshot even if writers finish instantly; `snapshotsObserved > 0` asserted. Starts from the absent state via `uninstallFixedRootModule` to cover the absent->present transition. Sound.
   - Existing `testStoreFixedRootModuleRejectsNonFixedRootArgs` (:120-136) and `testStoreFixedRootModuleRejectsNullClearing` (:276-288) still cover the non-pair and null-clear rejections.

8. **Test run (executed by reviewer).** `mvn -B -ntp -f core/pom.xml test -Dtest='ModuleManagerModuleTest,ModuleManagerRuntimeTest,CoreStarterSeededModulesTest,RegistryBootstrapModuleTest,RegistryProtectionTest'`:
   - Run 1: 48/49 green, 1 error — `RegistryBootstrapModuleTest.testConsumerStoresSelfRegisterWithManager:160` NPE (`getEntry("$ ur-07-command").getData()` null on a `new TerminalModule()`'s command store).
   - Runs 2 and 3: **49/49 green, BUILD SUCCESS** (run twice consecutively).
   - The flake is in ur-07 consumer-store territory (TerminalModule command store / SecretManagerModule), which ur-06 does not touch — no ur-06 code path is exercised by that test. Intermittent, not attributable to this step; flagged as O3 for the parent to track (possibly a pre-existing ur-07 race worth a known-issue note).

9. **Style / T-0002.** DP-3510 conventions held: validator in VALIDATORS section, UPPER_SNAKE constants, `Map.of` immutable table, try/catch + `ProcessingResult` throughout, no lambdas/streams/`var` in production code, one-param-per-line signatures, explanatory comments record the implementer choice (single `RegistryMutationBatch` under one `MUTATION_LOCK` hold). T-0002 respected: `mutateUnlocked` fills `DeferredResult` inside the lock; `ProcessingResult` constructed after release; no `ModuleManager.class` acquisition added.

## Findings (non-blocking)

- **O1 (low):** the keyed-only 2-arg `storeFixedRootModule` still accepts the three PAIRED fixed-root keys (`TERMINAL_KEY`, `TERMINAL_PROGRESS_CONTROLLER_KEY`, `NETWORK_REQUEST_SENDER_KEY`), allowing a keyed-only write that diverges from the typed pair entry. Pre-existing asymmetric design (DEV-002 documented it; ur-05 review accepted it), production callers use it only for `REGISTRY_MANAGER_KEY`. Recommend either restricting it to `REGISTRY_MANAGER_KEY` or recording the residual keyed-only divergence surface in the ur-16 hardening inventory.
- **O2 (low):** typed `addModule(Class,T)` has no fixed-root-type guard (pre-existing, identical at HEAD); a typed fixed-root entry can be inserted while its pair is absent. Recommend listing in ur-16 alongside O3 of review-ur-05 (widened `getRegistryStore()` surface).
- **O3 (info):** one intermittent failure observed in `RegistryBootstrapModuleTest.testConsumerStoresSelfRegisterWithManager` (ur-07 territory, unrelated to ur-06 code paths); green on two immediate reruns. Suggest the parent note it for the ur-07 review or known-issues.

## Commands run

- `git status`, `git log`, `git show HEAD:...ModuleManagerModule.java` (pre-initiative baseline for isFixedRootType/storeFixedRootModule comparison)
- Full read of `ModuleManagerModule.java`, `ModuleManagerModuleTest.java`; targeted greps of all `storeFixedRootModule`/`storeModule`/`REGISTRY_MANAGER_KEY` call sites; `RegistryModule.getEntries`/`mutateUnlocked`/`applySeedBatch` lock inspection; `TestSupport.uninstallFixedRootModule`
- `mvn -B -ntp -f core/pom.xml test -Dtest='ModuleManagerModuleTest,ModuleManagerRuntimeTest,CoreStarterSeededModulesTest,RegistryBootstrapModuleTest,RegistryProtectionTest'` x3 (1 flake, then 2x 49/49 green) and `-Dtest='RegistryBootstrapModuleTest'` alone (green)

No files modified by this review other than this report. No commits made.
