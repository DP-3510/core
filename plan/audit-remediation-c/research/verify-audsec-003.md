# AUD-SEC-003 residual verification — Registry foreign SPI under locks

Researcher: subagent_explore (read-only), 2026-12-18. No files modified.

## Verdict summary

| Area | Verdict |
|---|---|
| `RegistryModule` — foreign SPI under `MUTATION_LOCK` | **CLEAN** (remediation complete) |
| `RegistryModule` — `ProcessingResult` under `MUTATION_LOCK` (T-0002) | **CLEAN** |
| `RegistryModule` — lock release / `IN_PRIVILEGED_BATCH` clearing | **CLEAN** |
| `RegistryManagerModule` — foreign `LxRegistryInt` SPI under `REGISTRIES_LOCK` | **RESIDUAL-RISK** (the audit's "foreign handles" remainder) |

## RegistryModule findings (CLEAN)

1. **All 28 `synchronized (MUTATION_LOCK)` blocks inspected** (RegistryModule.java lines 157, 266, 299, 335, 367, 414, 433, 484, 524, 563, 606, 639, 675, 706, 746, 786, 819, 857, 900, 933, 966, 1009, 1043, 1080, 1116, 1146, 1211, 1249). Invocations inside monitor: own-class final-field getters (`RegistryEntryModule`, `RegistryMutationBatch`, `DeferredResult`), JDK-only calls on caller objects (`Class.getName/cast/isInstance`, `String.isEmpty`), map ops on `String`/`Class` keys (no caller-overridable equals/hashCode reachable). Foreign `entry` objects stored but **no method ever invoked on them inside the monitor** (`entry.getClass()` at :1018 runs outside). **No user-controlled code executes under MUTATION_LOCK.**
2. **All SPI pre-lock:** `checkPermission` → `SECURITY_POLICY.authorize(...)` (:239) called before every synchronized block (~27 sites). `isUnlockTokenApplicable`/`isTokenApplicableToRegistry` foreign `LxTokenInt.getScope()`/`LxTokenScopeInt.permits()` (:1520-1532) and `instanceof TokenModule`/`isPrivilegedTypeToken()` (:1504-1514) resolved before monitor at :410 and :1209, boolean passed into `applyUnlockedBatch` (:1302).
3. **Read-authorization outside lock:** all 13 READ paths call `checkPermission(READ)` before synchronized and return denial without entering monitor. Commit c2d8324 fully applied — zero SPI inside read-path monitor.
4. **No ProcessingResult under lock:** critical sections fill `DeferredResult` only; `RegistryOperationEventEmitter.emit` (constructs LogEvent+ProcessingResult, :52-94) runs after release. `isMutationArgsValid` (:1435-1460) deliberately log-free (T-0002 comment).
5. **Exception/lock release:** `applyUnlockedBatch` catches Throwable (:1365), restores stores+lock state via `rollbackMutationBatch` (:1386-1399), rethrows Error (:1372-1373), clears `IN_PRIVILEGED_BATCH` in finally (:1377-1379). Correct on all paths.
6. **Reentrancy/lock ordering:** RegistryModule has no reference to RegistryManagerModule — MUTATION_LOCK is leaf. Manager→registry ordering documented (`REGISTRIES_LOCK → MUTATION_LOCK (leaf)`, RegistryManagerModule :22-29); `applyUnregisterRegistry`:391 calls `lockIfUnlocked()` under REGISTRIES_LOCK. `TOKEN_LOCK → MUTATION_LOCK` fixed order documented (TokenManagerModule :33-37); checkPermission→policy→validateToken acquires TOKEN_LOCK only before MUTATION_LOCK — no ABBA cycle.
7. **Existing tests pin remediation:** `RegistryConcurrencyTest.testForeignTokenScopeDoesNotSerializeMutateUnlocked` (:668-728), `RegistryMutateUnlockedTokenApplicabilityTest`, `RegistryReadAuthorizationTest`, `RootProtectionTokenTest`.

## RegistryManagerModule RESIDUAL-RISK

`RegistryManagerModule` stores caller-registered `LxRegistryInt` handles and **invokes their methods inside `REGISTRIES_LOCK`**:

- `applyRegisterRegistry` (under lock at :80):
  - `registry.isRoot()` — :338 and :348.
  - `findRootRegistry()` → `registries[i].isRoot()` — :436 (called from :169 and :354, both under lock).
  - `existingRoot.getRegistryId()` — :356 (message construction inside lock).
- `applyUnregisterRegistry` (under lock at :101):
  - `registry.isRoot()` — :388.
  - `registry.getLockState()` — :393 — the **foreign-implementation fallback** acknowledged in comment (:385-387). A non-`RegistryModule` `LxRegistryInt` runs arbitrary code here under `REGISTRIES_LOCK`.

**Impact:** `LxRegistryInt` is public SPI — any module can `registerRegistry` a foreign impl. A hostile/buggy `isRoot()`/`getLockState()`/`getRegistryId()` that blocks parks every manager operation (registration, unregistration, enumeration, bootstrap completion, protection-mode selection); one acquiring another monitor creates a potential ABBA edge the fixed ordering cannot govern for foreign code. Same-thread reentrancy safe (monitor reentrant); cross-lock reentrancy unbounded.

**Minimal-fix recommendation:** hoist foreign reads before the monitor — capture `boolean isRoot = registry.isRoot()` (and `String id`) on entry (line 73 already reads `getRegistryId()` pre-lock), pass into `applyRegisterRegistry`/`applyUnregisterRegistry`, precompute `findRootRegistry()`/lock-state read. For unregister: fetch handle under brief hold, evaluate `isRoot()`/`getLockState()`/`lockIfUnlocked()` outside `REGISTRIES_LOCK`, re-acquire and re-verify identity before `REGISTRIES.remove` — documented TOCTOU trade-off, or restrict atomic path to `RegistryModule` instances (line 390 already does this; pre-lock foreign path closes the hole at the cost of the acknowledged residual window).

## Post-verification update (2026-12-18, sec-mgr-1/sec-mgr-2)

The RegistryManagerModule RESIDUAL-RISK identified above was remediated (uncommitted on `dev`):

- All foreign `LxRegistryInt` SPI (`isRoot()`/`getLockState()`/`getRegistryId()`) hoisted out of `REGISTRIES_LOCK`; `ROOT_REGISTRY`/`ROOT_REGISTRY_ID` cache replaces the under-lock `findRootRegistry()` scan.
- Unregister is two-phase for foreign handles: brief hold → foreign sampling outside lock → second hold with identity **and registration-generation** re-verification (ABA closed). Exact-type `getClass() == RegistryModule.class` keeps the atomic `lockIfUnlocked` path.
- Contract documented: `LxRegistryInt` javadoc now states `isRoot()`/`getRegistryId()` stability is sampled once at registration; `RegistryModule`/`LxRegistryManagerInt` document the subclass/foreign two-phase posture and best-effort vs atomic UNLOCKED gating.
- Remaining documented residuals: foreign root UNLOCKED-sample non-atomicity (no foreign-facing consume possible); double-unregister loser reports ERROR/"unknown".
- Reviews: `reviews/review-sec-mgr-1.md` → r2 APPROVED; `reviews/review-sec-mgr-2.md` APPROVED. Tests: `RegistryManagerForeignSpiTest` 16 tests incl. deterministic latch/callback races. Details: `research/verify-sec-mgr-1-contracts.md`, `research/verify-sec-mgr-1-atomicity.md`, TRACEABILITY.md §3.

## Notes

- No jcstress module in repo; concurrency evidence is latch/executor-based tests.
