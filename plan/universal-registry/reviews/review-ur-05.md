# Review ur-05 — Core self-migration onto the universal registry

- reviewer: independent (post-implementation)
- date: 2026-12-16
- verdict: **APPROVED**
- scope reviewed: `core/core/ModuleManagerModule.java` (full rewrite), `core/core/BuilderRegistry.java`, `core/core/ModuleFactoryRegistry.java`, `core/core/ModuleManager.java`, `core/interfaces/modules/LxModuleRegistryInt.java`, `core/registry/RegistryModule.java` (`applySeedBatch`, `clearForTests`, `mutateUnlocked`), `core/core/RegistryBootstrapModule.java`, `core/TestSupport.java`, `core/core/ModuleManagerModuleTest.java`, `core/core/RegistryBootstrapModuleTest.java`

## Verification summary

1. **Facade stability.** `git diff HEAD` on `ModuleManager.java` shows zero removed lines — the only delta is the ur-03 `getRegistryManager()` addition (attributed to ur-03, not ur-05). `LxModuleRegistryInt.java` diff is Javadoc-only (0 removed lines, signatures identical). No `TYPED_MODULES`/`ADDITIONAL_MODULES`/`BUILDERS` field references remain in main or test code (only comments and unrelated `ModuleManager` log strings).

2. **ModuleManagerModule rewrite vs old semantics** (`git show HEAD:` comparison, line-by-line):
   - Typed/keyed add: `exists()` pre-check + `register()` preserves putIfAbsent (absent→register, present→false).
   - Typed/keyed replace: `exists()` pre-check + `replace()` preserves update-only-false-on-absent; keyed variant keeps the old WARNING-on-absent branch verbatim.
   - Typed/keyed remove: fixed-root guards identical (4 fixed-root types, 5 fixed-root keys incl. ur-03 `REGISTRY_MANAGER_KEY`), `exists()` pre-check preserves silent-absent, `remove()` tombstones read as absent via index removal (`applyTypedRemove`/`applyKeyedRemove` delete the index entry — verified `exists()` is ACTIVE-only).
   - `getModule`/`existModule`/`getTypedModuleTypes`/`getModuleKeys`/`requireModule` overloads all preserved; `type.cast` mismatch path behaves identically (EXCEPTION log + null/false).
   - `storeModule(Class,T)`: fixed-root silent skip, null→exists-gated remove, non-null→replace upsert — equivalent to old put/remove.
   - `storeFixedRootModule` 3-arg: same guards (fixed type AND fixed key, non-null module), now one atomic `RegistryMutationBatch` (TYPED_REPLACE+KEYED_REPLACE) via `mutateUnlocked(null, batch)` — strictly stronger than the old non-atomic dual `put`; upsert-replace matches old unconditional `put`. 2-arg keyed overload: `MODULE_REGISTRY_KEY` exclusion + fixed-key check + `replace` upsert = old `ADDITIONAL_MODULES.put`. Correct.
   - `seedDefaults`/`resetForTests`: same 10 typed seeds + self-registration pair; reset now `clearForTests()`×3 + re-seed — fully restores post-seed state (tombstones wiped too, matching CHM `clear()`).

3. **Non-root UNLOCKED-store design.** Each store is `new RegistryModule(id, false)` → UNLOCKED for process lifetime, which is required since module registration legitimately continues post-bootstrap. Consumer-owned lock domain is coherent: the facade guards (fixed-root, validation, silent-absent) live on `ModuleManagerModule`, the store supplies locking/metadata/tombstones. Reads DO serialize on the single `MUTATION_LOCK` monitor (every `get`/`exists`/`getRegistered*` synchronizes) — this replaces CHM fine-grained concurrency. Acceptable: module-registry writes are rare (bootstrap-time), reads are one uncontended monitor acquisition; recorded as observation O2 for the ur-09 concurrency document.

4. **`applySeedBatch` (SOE fix genuine).** `RegistryModule.applySeedBatch` fills a `DeferredResult` inside `MUTATION_LOCK` via the shared `applyUnlockedBatch` and discards it — no `ProcessingResult` is constructed in-lock or at all on the seed path. Verified every in-lock callee (`apply*`, `isMutationArgsValid`, `RegistryEntryModule` ctor, `currentTimeMicros`) is log-free. `ModuleManagerModule`'s constructor now emits zero log writes, breaking the `seedDefaults → ProcessingResult → getDebuggingModule → registry() → ctor` recursion. The outer `catch` constructs `ProcessingResult.error` outside the monitor — reachable only on a non-Error throwable inside the batch (practically unreachable; pure map ops), noted as O4.

5. **`storeFixedRootModule` atomicity.** `mutateUnlocked` → `applyUnlockedBatch` runs both ops inside ONE `MUTATION_LOCK` hold with pre-batch snapshots of all three stores (`ENTRIES`/`TYPED_INDEX`/`KEYED_INDEX`) + prior lock state; op rejection AND unexpected-throwable paths both roll back fully (verified `rollbackMutationBatch`). Non-root + null token accepted per `isUnlockTokenApplicable`. Typed+keyed pair is now genuinely atomic — an observer cannot see one without the other.

6. **T-0002 lock-ordering claim — VERIFIED, not just asserted.** Traced all new call paths:
   - `synchronized(ModuleManager.class)` → `storeFixedRootModule` → `mutateUnlocked`: acquires `MUTATION_LOCK`, releases it, THEN `toResult`→`ProcessingResult`→`getDebuggingModule`/`getFileLoggingModule`→`MODULE_STORE.get` (brief `MUTATION_LOCK`)→`LogOutputModule.print` (`OUTPUT_LOCK`). Locks are acquired sequentially under `ModuleManager.class`, never nested `MUTATION_LOCK`→`OUTPUT_LOCK`.
   - Every `RegistryModule`/`RegistryManagerModule` critical section fills `DeferredResult` only — no `ProcessingResult`, no `ModuleManager` calls inside `MUTATION_LOCK`/`REGISTRIES_LOCK` (grep-verified).
   - `OUTPUT_LOCK` sinks (`ConsoleLogSinkModule`, `AsyncFileLogSinkModule`, `LogOutputModule`) contain zero `ModuleManager` references — no `OUTPUT_LOCK`→`ModuleManager.class`/`MUTATION_LOCK` edge.
   - `registry()` acquires `ModuleManager.class` only when `REGISTRY==null`; the constructor path now emits no `ProcessingResult`, so no `ModuleManager.class`→`OUTPUT_LOCK` edge exists during construction either. No ABBA cycle.

7. **Registry-of-registries.** `RegistryBootstrapModule.registerModuleRegistryStores` registers all three stores (ids `core-module-registry`, `core-builder-registry`, `core-module-factory-registry`), skips already-registered ids (idempotent across repeated `processing()` and post-reset re-opens), runs on every open including post-`COMPLETED` — permitted because `applyRegisterRegistry` gates only root-flagged registries post-bootstrap. Failure aborts the open with the manager's error propagated; retry-safe.

8. **Tests.** Ran the targeted suite myself: `mvn -B -ntp -f core/pom.xml test -Dtest='ModuleManagerModuleTest,ModuleManagerRuntimeTest,CoreStarterSeededModulesTest,CoreBootstrapModuleTest,RegistryModuleTest,RegistryManagerModuleTest,RegistryProtectionTest,RegistryBootstrapModuleTest'` → **63 tests, 0 failures** (matches claim). The 2 new tests are meaningful: `testModuleStoreIsBackedByUniversalRegistry` asserts non-root/UNLOCKED/ACTIVE metadata/owner/timestamp on real seeded entries; `testModuleRegistryStoresAreRegisteredWithManager` asserts all 3 stores registered, reopen idempotent, exactly 4 registries total.

9. **ur-13 SPI.** Absent (wave C) — ops emit plain `ProcessingResult` per the spec's documented fallback. Acceptable.

10. **Style.** DP-3510 conventions held: `ProcessingResult` returns, validators-first layout, UPPER_SNAKE fields, section comments, no lambdas/streams/`var`, parameters one-per-line. Javadoc on the rewritten public contracts matches the precedent set by the approved ur-01..ur-04 `interfaces/registry/` files (the "no Javadoc" style rule is already bent for contract docs in this wave — consistent, not a new deviation).

## Findings (non-blocking)

- **O1 (low):** check-then-act `exists()`→`replace()` can resurrect a concurrently removed entry — universal `replace` is upsert where CHM `replace` returned false on absent. Narrow race (concurrent remove+replace on the same key), explicitly documented in code comments; module-registry mutations are effectively bootstrap-time/single-threaded. Acceptable; record in ur-09 concurrency doc.
- **O2 (low):** all registry reads now serialize on one `MUTATION_LOCK` monitor per store (CHM fine-grained concurrency gone). Hot-path `getModule` pays one uncontended monitor acquisition; writes are rare post-bootstrap. Acceptable; ur-09 should record the single-monitor read model.
- **O3 (low):** `getRegistryStore()`/`BuilderRegistry.getRegistryStore()`/`ModuleFactoryRegistry.getRegistryStore()` are `public` and expose the concrete `RegistryModule` — any caller can `requestLock()`/`requestUnlock()`/mutate directly, bypassing every facade guard (fixed-root protection, arg validation, silent-absent contracts) and able to self-DoS the module registry by locking it. Previously this required reflection (cf. old `TestSupport`). Consistent with the D-UR-2 in-process trust precedent (`storeFixedRootModule` was already a public bypass), but recommend listing the widened surface in the ur-16 break/hardening inventory.
- **O4 (info):** `applySeedBatch`'s outer `catch` still constructs `ProcessingResult.error` — during construction `REGISTRY==null`, so a throwable inside the batch would recurse through `registry()` (bounded, practically unreachable since batch ops are pure map writes and `Error`s propagate). The SOE fix covers the real path; noted for completeness.
- **O5 (info):** REMOVED tombstones retain entry payloads for the registry lifetime (documented in `RegistryModule`; bounded-tombstone policy already deferred to a later step).
- **O6 (info):** duplicate-register race now surfaces the store's WARNING rejection log where CHM `putIfAbsent` was silent — only inside the exists/register race window; the common duplicate path is still silent via the `exists()` pre-check.

## Commands run

- `git diff HEAD` / `git show HEAD:` on all touched files; full read of `ModuleManagerModule`, `RegistryModule`, `RegistryMutationBatch`, `RegistryBootstrapModule`, `BuilderRegistry`, `ModuleFactoryRegistry`, `RegistryManagerModule` (gate + lock sections), `ProcessingResult`, `LogOutputModule`, sink files.
- `mvn -B -ntp -f core/pom.xml test -Dtest='ModuleManagerModuleTest,ModuleManagerRuntimeTest,CoreStarterSeededModulesTest,CoreBootstrapModuleTest,RegistryModuleTest,RegistryManagerModuleTest,RegistryProtectionTest,RegistryBootstrapModuleTest'` → BUILD SUCCESS, 63/63 green.

No files modified by this review other than this report. No commits made.
