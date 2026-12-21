# Research: verify-registry-security — registry authorization audit findings F26, F27, F30, F39, F40, F41, F48

## 1. Mandate and scope

Verify seven P0 security-audit findings against actual `dev`-branch code in `/home/main/Projects/Repositories/own/sdks/core` (`core/core/src/main/java/io/github/dp3510/core/...`). For each: verdict, file:line evidence, current behavior, backward-compatibility impact, minimal DP-3510-style fix sketch.

## 2. Architecture facts (all confirmed by source)

- `SecurityOperationKind` has **6 kinds**: `READ, WRITE, LOCK, UNLOCK, PROTECT, UNPROTECT` — `interfaces/security/SecurityOperationKind.java:18-48`. `READ` exists.
- `LxSecurityPolicyInt.authorize(operation, target, authorization)` accepts any kind incl. READ — `interfaces/security/LxSecurityPolicyInt.java:45-49`.
- `RegistryModule` gates ONLY 4 call sites through `checkPermission`: `requestUnlock()`→UNLOCK (`RegistryModule.java:257`), `requestUnlock(token)`→UNLOCK (`:290`), `requestLock()`→LOCK (`:313`), `mutateUnlocked`→WRITE (`:349`). No read method, no direct register/replace/remove, and **`applySeedBatch` calls NO checkPermission at all** (`:826-848`).
- Root id constant: `RegistryBootstrapModule.ROOT_REGISTRY_ID = "core-root"` (`core/RegistryBootstrapModule.java:56`). The module store `MODULE_STORE` is **non-root**: `new RegistryModule(MODULE_STORE_ID /* "core-module-registry" */, false)` (`core/ModuleManagerModule.java:82,152`).
- Secret store: `new RegistryModule("core-secret-registry", false)` (`secrets/SecretManagerModule.java:28,36`), self-registered into the manager via `ModuleManager.registerConsumerRegistryStore(this.SECRET_STORE)` (`:324`). Token store: `"core-token-registry"` non-root (`security/TokenManagerModule.java:72,96`), self-registered at `:1337`.

## 3. Findings

### F26 — CONFIRMED (with design nuance)

- `mutateUnlocked(token, batch)` exists (`RegistryModule.java:341`). It DOES call `checkPermission(WRITE, unlockToken)` (`:349`) — so a restrictive injected policy still runs. But the structural gate `isUnlockTokenApplicable` treats **null token as universally acceptable on non-root registries**: `return unlockToken == null || isTokenApplicableToRegistry(...)` (`:1094`). Root requires a privileged `TokenModule` (`:1089-1092`, `isPrivilegedTypeTokenAuthorized :1112`).
- `applySeedBatch(batch)` (`:826`) takes **no token and skips `checkPermission` entirely**, calling `applyUnlockedBatch(null, tokenApplicable, ...)` (`:839-842`). On non-root it always proceeds — including internally toggling `LOCKED→UNLOCKED→restore` (`:947-969`), i.e., it bypasses the LOCK state too. It is **public**.
- Net: any code holding a non-root `RegistryModule` reference (e.g. `"core-secret-registry"`, `"core-module-registry"`, `"core-token-registry"`) can apply arbitrary batches with `mutateUnlocked(null, batch)` or `applySeedBatch(batch)` regardless of lock state. The non-root-null-token acceptance is a **documented design choice** ("Non-root registries keep the unprivileged contract transition: their LOCK/UNLOCK is a consumer-owned coordination domain" — class header `:44-46`, `:1075-1078`), so F26 is confirmed as a capability gap, not a bug per the current spec.
- Sanctioned bootstrap path exists: `ModuleManagerModule.storeFixedRootModule` uses `mutateUnlocked(null, batch)` on MODULE_STORE (`ModuleManagerModule.java:595-637`); `seedDefaults()` uses `applySeedBatch` deliberately to avoid constructor-time logging recursion (`:754-787`, `RegistryModule.java:814-825`).
- **BC impact**: restricting non-root null-token `mutateUnlocked`/`requestUnlock(token=null)` or narrowing `applySeedBatch` visibility **breaks backward compatibility** — `storeFixedRootModule`, `seedDefaults`, `resetForTests`, tests (`RegistryMutateUnlockedTokenApplicabilityTest`), and L1/L2 consumers rely on null-token non-root mutation. Public method `applySeedBatch` is callable ecosystem-wide.
- **Fix sketch (minimal, spec-preserving)**: (a) reduce `applySeedBatch` to package-private or add a `validateSeedCaller`-style guard so only the owning module's construction path can invoke it; or accept a required non-null `ownerTag`/capability object. (b) Keep `mutateUnlocked` public (contract) but route its policy decision through an operation-kind-aware policy and let consumers attach restrictive policies via the existing ctor overload (`:119-145`) instead of changing the null-token rule — this is additive and BC-safe.

### F27 + F40 — CONFIRMED (same defect, report together)

- `applyRegisterRegistry` (`RegistryManagerModule.java:322-348`) enforces: id uniqueness (`:327`), root-flag rejected after COMPLETED (`:333`), only one root at a time (`:338-342`). It **never checks that id `"core-root"` implies `isRoot()==true`**, nor any reserved-id binding.
- `applyUnregisterRegistry` (`:350-388`): during `IN_PROGRESS` the root may be removed freely; after COMPLETED root removal requires `lockIfUnlocked()` (`:372-383`). In either case a subsequent `registerRegistry(new RegistryModule("core-root", false))` succeeds — a **non-root impostor holding the root id**.
- Consequence: post-hijack, the impostor's `isUnlockTokenApplicable` takes the non-root branch → null token opens the `"core-root"` id for mutation, and `getRegistry("core-root")` resolves to attacker code. Tokens scoped to `"core-root"` validate against a store that no longer enforces root semantics.
- **BC impact**: LOW. Adding a reserved-id check in `applyRegisterRegistry` (reject non-root registrations whose id equals a reserved root id, e.g. `RegistryBootstrapModule.ROOT_REGISTRY_ID` — or better, reject non-root registration of the id that belongs to the currently-or-ever-registered root) is behavior-additive; only code exploiting the gap breaks. Public signatures unchanged.
- **Fix sketch**: in `applyRegisterRegistry`, after the `containsKey` check add a reserved-id invariant: `id == core-root => isRoot() == true` (and arguably the reverse for the reserved id). Avoid core→bootstrap dependency by moving `ROOT_REGISTRY_ID` into `interfaces/registry` or duplicating the constant.

### F30 — CONFIRMED

- `RegistryManagerModule.getRegistry(id)` (`:105-120`) returns the raw `LxRegistryInt` — full live store reference, no policy check. `getRegistryIds()`, `getRootRegistry()`, `requireRegistry()` likewise ungated (`:123-169`).
- Once `SecretManagerModule` self-registers (`SecretManagerModule.java:324`), `ModuleManager.getRegistryManager().getRegistry("core-secret-registry").get(key)` returns the **live `char[]` secret** — no copy, no wipe, no `SECRET_LOCK` — bypassing the entire `LxSecretStoreInt` zero-discipline (documented danger at `SecretManagerModule.java:41-49`). Same for `"core-token-registry"` (raw `TokenRecordModule` objects including secret material) and `"core-module-registry"`.
- Compounding: `SecretManagerModule.getRegistryStore()` and `TokenManagerModule.getRegistryStore()` are public anyway (`SecretManagerModule.java:49`, `TokenManagerModule.java:111`), so `getRegistry` is not the sole leak — remediation must cover both surfaces.
- **BC impact**: keeping `getRegistry` signature but gating reads requires an authorization argument — signature change on `LxRegistryManagerInt.getRegistry` (public interface) = BC break. BC-safe alternative: keep `getRegistry` but install a restrictive `LxSecurityPolicyInt` on the sensitive stores (`SECRET_STORE`, `TOKEN_STORE`) via the existing `RegistryModule(id, root, policy)` ctor so reads/writes through ANY reference (manager or direct getter) are gated once F48 lands.
- **Fix sketch**: (a) attach a dedicated restrictive security policy to SECRET_STORE and TOKEN_STORE at construction so all mutation/read paths enforce it; (b) add manager-side `checkPermission` on register/unregister/replace using existing `RegistryOperationKind` where possible without signature changes; new authorization-accepting overloads are additive/BC-safe.

### F39 — CONFIRMED

- `ModuleManager.registerConsumerRegistryStore` (`core/ModuleManager.java:125-146`): `if (registryManager.getRegistry(registryStore.getRegistryId()) != null) return;` — silent no-op on id collision; the *different* pre-existing object stays registered and the caller's store is silently dropped (or vice versa, a malicious unregister+register swaps contents under a trusted id). `unregisterRegistry`+`registerRegistry` performs no identity/ownership check (`RegistryManagerModule.java:84-102`, `applyUnregisterRegistry:350`).
- Same silent-skip pattern in `RegistryBootstrapModule.registerModuleRegistryStores` (`RegistryBootstrapModule.java:499-500`: `if (getRegistry(id) != null) continue;`).
- **BC impact**: making the collision visible (ERROR `ProcessingResult` log instead of silent return) is behavior-additive if signature stays `void`; changing return type to `ProcessingResult<Boolean>` IS a signature change. Keep `void`, emit `ProcessingResult.error(LogStatus.SECURITY, ...)` on collision; in `applyRegisterRegistry` reject re-registration under an id whose previously-registered instance differs (`!=`) unless explicitly authorized.
- **Fix sketch**: (a) `registerConsumerRegistryStore`: on `existing != null && existing != registryStore` log `ProcessingResult.error(LogStatus.SECURITY, "Registry id [...] collision...")`; (b) optionally retain removed-id instance tombstones to detect swaps (planner decision).

### F41 — CONFIRMED (paired with F26)

- `mutateUnlocked(null, batch)` on non-root: null token → `tokenApplicable=true` (`:1094`) → batch applies over a temporarily-unlocked registry even when `LOCKED` (`:947-948`). It is a **universal lock bypass for every non-root registry** reachable by reference — including the secret, token, and module stores.
- Sanctioned path exists and is legitimate: `ModuleManagerModule.storeFixedRootModule(Class,String,T)` (`:595-637`) → `MODULE_STORE.mutateUnlocked(null, batch)` (`:632`) restricted by `isFixedRootPair` (`:604`); keyed overload `storeFixedRootModule(String,Object)` (`:642-676`) uses plain `replace` (`:671`).
- Same BC/fix notes as F26: practical minimal fix is **policy injection on the sensitive stores** rather than changing the null-token contract.

### F48 — CONFIRMED

- Read methods with NO `checkPermission(READ, ...)`: `get(Class)` `:447`, `get(String)` `:596`, `get(String,Class)` `:618`, `exists(Class)` `:494`, `exists(String)` `:666`, `require(Class)` `:512`, `require(String)` `:684`, `require(String,Class)` `:708`, `getRegisteredTypes()` `:536`, `getRegisteredKeys()` `:739`, `getEntry(Class)` `:756`, `getEntry(String)` `:779`, `getEntries()` `:802`. Also `getLockState()` `:155`, `getRegistryId()`, `isRoot()`.
- The enum kind `READ` exists and `RootRegistrySecurityPolicyModule` already **denies null-credential READ** (`RootRegistrySecurityPolicyModule.java:97-107` — null auth permitted only for LOCK), so wiring READ checks would immediately make root-registry reads token-gated; `OpenSecurityPolicyModule` permits all (no-op for unprotected stores).
- **BC impact**: signatures can stay unchanged (reads return raw types; on denial return `null`/`false`/empty + log `LogStatus.SECURITY`) — but **behavior changes**: every current call site on a policy-restricted registry (root!) that reads without a credential would start failing. Root-registry reads today are open; gating them would break internal reads — exempt `getLockState`/`getRegistryId`/`isRoot` (metadata/discovery). Tests using `RootRegistrySecurityPolicyModule` roots would need token-scoped reads. This is an **API-behavior change requiring explicit user approval per the pipeline's API-compat gate**.
- **Fix sketch**: add a private `isReadPermitted(Object authorization)` resolved **before** `MUTATION_LOCK` (T-0002 deadlock lesson — `authorize` constructs `ProcessingResult`, forbidden inside the monitor); on denial log `ProcessingResult.error(LogStatus.SECURITY, "Access denied.")` and return `null`/`false`/empty. Keep metadata getters ungated. Since `LxRegistryInt` read signatures take no authorization param, options: (a) gate with `null` authorization only (restrictive policies deny → affects only policy-injected registries), or (b) add impl-only overloads `get(Class, LxTokenInt)` — additive, BC-safe.

## 4. Contradictions / open questions

- The null-token non-root bypass is *documented intentional design* (consumer-owned coordination domain) — the audit treats it as a vulnerability; remediation requires a **user decision** on whether the sec-contract changes (BC-sensitive).
- F30 remediation conflicts with F48 effort: `SecretManagerModule.getRegistryStore()` public getter leaks the raw store regardless of manager gating — planners must decide whether to deprecate/restrict it (BC break) or rely on store-level policy injection.
- Root-id reservation needs a canonical constant accessible from `registry` package — recommend moving `ROOT_REGISTRY_ID` into `interfaces/registry` or a registry constants holder.
- `SecurityContractsTest.java:34` already enumerates `READ` in contract surface — tests partially anticipate READ gating.

## 5. Sources inspected

`registry/RegistryModule.java` (full), `registry/RegistryManagerModule.java` (1-450), `core/ModuleManager.java:95-164`, `core/ModuleManagerModule.java:580-799`, `core/RegistryBootstrapModule.java:45-150,470-529`, `interfaces/security/SecurityOperationKind.java`, `interfaces/security/LxSecurityPolicyInt.java`, `security/RootRegistrySecurityPolicyModule.java` (full), `secrets/SecretManagerModule.java:20-99,324`, `security/TokenManagerModule.java`, `terminal/TerminalModule.java`, `execution/ExecutionManagerModule.java`, registry+security test dir.
