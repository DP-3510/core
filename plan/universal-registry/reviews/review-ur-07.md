# Review ur-07 — Terminal command registry + SecretManagerModule onto universal registry

- step: ur-07
- reviewer: independent (post-implementation)
- branch: dev (all initiative work is uncommitted in the working tree; reviewed via `git diff HEAD` + `git show HEAD:`)
- verdict: **CHANGES-NEEDED**

## What was verified

### 1. Public API stability — PASS

- `TerminalModule.placeCommand/replaceCommand/removeCommand/fetchCommand` signatures and contracts are unchanged (`git diff HEAD` shows only the store swap + `getRegistryStore()` addition). `$ help` override path (`CommandSetterModule` -> `placeCommand("$ help", ...)`, `setters/CommandSetterModule.java:83`) is untouched; `TerminalModuleTest` (14 tests, unmodified) still passes against the real setter path.
- `LxSecretStoreInt` diff vs HEAD is Javadoc-only; all six methods (`put/exist/get/remove/keySet/clear/use/useAndClear`) keep signatures. `SecretManagerModule` still returns `ProcessingResult`/`boolean`/`Set`/`void` exactly as before.
- Old-vs-new semantics mapped against `git show HEAD:`:
  - `placeCommand`: CHM `putIfAbsent` -> `exists()` pre-check + `register()`. Winner-keeps semantics preserved; the exists/register race degrades to the store's WARNING rejection + unconditional success — identical in shape to the ur-05 O6 accepted deviation. `register()` rejects only ACTIVE duplicates, so a lost race can never overwrite.
  - `replaceCommand`: CHM `replace` (absent -> noop) -> `exists()` guard + upsert `replace()`. Absent -> nothing stored, success still reported — matches old exactly.
  - `removeCommand`: CHM `remove` (silent absent) -> `exists()` guard + `remove()`. Matches.
  - `fetchCommand`: plain keyed `get(key, LxCommandInt.class)`; type-checked read, no registration needed.

### 2. Secret zero-discipline — FAIL (one real hole)

All fetch-or-mutate sequences ARE inside `SECRET_LOCK` (`SecretManagerModule.java:70-75, 119-123, 150-156, 183-192, 211-217, 243-251`); `get`/`use` copy under the lock so no array is zeroed mid-copy, and `put`/`remove`/`useAndClear`/`clear` all zero the displaced `char[]` before release. Tombstones retain only the already-zeroed reference — the RAM note is accurate.

**F1 (blocking): store-op results are ignored on every mutation path.** `SECRET_STORE.replace(...)` (`:72`), `SECRET_STORE.remove(...)` (`:153, :189, :248`) return `ProcessingResult` that is discarded, and the `Arrays.fill` + success result run unconditionally:

- If the store is LOCKED, `replace`/`remove` reject (WARNING) — yet `put` still zeroes `replacedSecret`, which is **still the ACTIVE stored array**: the live secret is destroyed in place while the entry remains registered, the new secret is never stored, and `put` reports `success=true`. `remove`/`useAndClear`/`clear` zero arrays whose removal was rejected the same way. The old CHM path had no failure mode here — `ConcurrentHashMap.put/remove` cannot reject.
- LOCKED is reachable: these are NON-ROOT stores whose `requestLock()` is unprivileged by contract, and `getRegistryStore()` is public (`:44`). The "never LOCKed" invariant in the class comment is a convention, not enforced.
- Secondary edge: `put("", secret)` — old CHM stored the empty-string key; the keyed ops reject empty keys, the rejection is swallowed, and `put` reports success while storing nothing.

Required fix (small): capture the `ProcessingResult` of each store mutation; only zero the displaced array and report success when the op succeeded, and propagate the failure otherwise (the arrays are already fetched inside `SECRET_LOCK`, so the check is local). Same treatment for the empty-key case or an explicit `key.isEmpty()` validation up front.

### 3. `registerConsumerRegistryStore` — PASS with notes

`ModuleManager.registerConsumerRegistryStore` (`ModuleManager.java:~101-131`): null/root-flag guard, manager-absent no-op, `synchronized(registryStore)` check+register. `RegistryModule` never synchronizes on `this` (uses `MUTATION_LOCK`), so the outer monitor cannot deadlock; `RegistryManagerModule` duplicate rejection covers the cross-store same-id race; lock order store-monitor -> `REGISTRIES_LOCK` never cycles (manager never calls back into a registry instance monitor). Idempotent and safe from multiple module constructors.

- **N1 (info):** two live instances of `SecretManagerModule`/`TerminalModule` share the fixed store id (`core-secret-registry` / `core-terminal-command-registry`); only the first registers with the manager — the second's store stays functional but untracked. Observability-only mismatch; acceptable, worth a comment.
- `resetForTests`: `MODULE_STORE.clearForTests()` wipes the `REGISTRY_MANAGER_KEY` entry, so each bootstrap `processing()` after a reset builds a FRESH `RegistryManagerModule` (old consumer registrations dropped; consumer stores re-register lazily on next use). No stale LOCKED state can leak — `clearForTests` never touches lock state and consumer stores are per-instance. PASS.

### 4. Log noise — ACCEPTABLE (minor)

~30 extra INFO lines at terminal construction (one `register()` result per `placeCommand`, on top of the existing "was placed" line). This matches the established convention — every `ProcessingResult` construction logs, and ur-05's own post-bootstrap ops (`storeFixedRootModule` -> `mutateUnlocked` -> `toResult`) log per-op the same way; `applySeedBatch` exists only for the construction-window SOE case and doesn't fit per-command placement. Not a regression vs house rules; noted for the record.

### 5. Encapsulation exposure — CONCERN (non-blocking but should be documented/enforced)

`getRegistryStore()` is public and returns the raw `RegistryModule`: any caller can `get(key)` the **live `char[]`** (no copy — the copy discipline lives only in `SecretManagerModule`'s own methods) or `replace`/`remove` directly, bypassing `SECRET_LOCK` entirely. Old code made this impossible (`SECRETS` was a private CHM). The ur-07 test itself relies on the live-ref read. Recommend at minimum an explicit "test/bootstrap inspection only — mutating through this store voids the zero-discipline" contract note on both `getRegistryStore()` methods; ideally the secret store accessor is test-scoped.

### 6. Tests — PASS (with a coverage note)

- `mvn -B -ntp -f core/pom.xml test -Dtest='SecretManagerModuleTest,TerminalModuleTest,RegistryBootstrapModuleTest,RegistryModuleTest,RegistryManagerModuleTest,RegistryProtectionTest,ModuleManagerModuleTest,ModuleManagerRuntimeTest'` -> **81 tests, 0 failures** (9+14+12+7+8+9+9+13).
- `testConsumerStoresSelfRegisterWithManager` is non-vacuous: asserts NON-ROOT/UNLOCKED/owner/ACTIVE metadata and the exact count of 6 (root + 3 module stores + 2 consumer stores). Deterministic because `resetForTests` in `@BeforeEach`/`@AfterEach` yields a fresh manager per test.
- `testPutZeroesReplacedSecret` rewritten onto `getRegistryStore().get("key")` — still asserts the displaced array is zeroed; non-vacuous.
- **N2 (info):** no test pins the replace-absent-noop / duplicate-placeCommand semantics on the new store, and none exercises a LOCKED consumer store — the F1 hole is exactly the untested path. Add a regression test with the fix.

## Required changes

1. **F1:** honor `ProcessingResult` of `SECRET_STORE.replace/remove` in `SecretManagerModule` — zero displaced arrays and report success only on success; propagate rejection (covers LOCKED store and empty-key put). Mirror the same guard reasoning in `TerminalModule` only if trivial (its unconditional success matches old API shape; the exists-guard already preserves absent-noop — a LOCKED store there degrades to success-without-effect, same class of issue, lower stakes since commands carry no secret material).
2. Document (or restrict) the live-`char[]` exposure through `SecretManagerModule.getRegistryStore()`.
3. Add a regression test covering store-op rejection (e.g., `getRegistryStore().requestLock()` then `put`/`remove`) asserting no zeroing of still-active secrets and failure propagation.

## Files reviewed

- `core/src/main/java/io/github/dp3510/core/terminal/TerminalModule.java` (diff vs HEAD)
- `core/src/main/java/io/github/dp3510/core/secrets/SecretManagerModule.java` (full file + `git show HEAD:` old version)
- `core/src/main/java/io/github/dp3510/core/core/ModuleManager.java` (`registerConsumerRegistryStore`, `getRegistryManager`)
- `core/src/main/java/io/github/dp3510/core/registry/RegistryModule.java` (full — keyed op semantics, tombstones, LOCK gate)
- `core/src/main/java/io/github/dp3510/core/registry/RegistryManagerModule.java` (register/unregister gates)
- `core/src/main/java/io/github/dp3510/core/core/RegistryBootstrapModule.java`, `ModuleManagerModule.java` (`resetForTests`, `seedDefaults`)
- Tests: `SecretManagerModuleTest`, `RegistryBootstrapModuleTest`, `ModuleManagerModuleTest`, `TestSupport`, `TerminalModuleTest` (unchanged)
- Spec: `plan/universal-registry/sections/01-architecture-plan.md` ur-07; `plan/universal-registry/reviews/review-ur-05.md` (O6 precedent)
