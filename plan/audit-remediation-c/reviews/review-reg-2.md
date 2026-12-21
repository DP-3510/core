# Review: reg-2 — Read authorization & sensitive-store policies (F48, F30)

- Step: reg-2 · Stage: implementation review · Round: 1 · Date: 2026-12-18
- Verdict: **CHANGES_REQUESTED**

## 1. Evidence inspected

- `git diff` of `core/src/main/java/io/github/dp3510/core/registry/RegistryModule.java` (+354), `secrets/SecretManagerModule.java` (+52), `security/TokenManagerModule.java` (+183); new `security/OwnerCredentialSecurityPolicyModule.java` (read in full); `interfaces/registry/LxRegistryManagerInt.java` diff (reg-1 constant only — `LxRegistryInt` itself is unchanged).
- Full read of `RegistryModule.java` gating surface (lines 95–2059), `SecurityContractView`, `applySeedBatch`, `clearForTests`, `mutateUnlocked`, `applyUnlockedBatch` call chain.
- `plan/audit-remediation-c/PLAN.md` step reg-2 acceptance; `research/verify-registry-security.md` F48/F30 sections.
- Grep audits: every `SECRET_STORE.`/`TOKEN_STORE.` call site in both owner modules (all credential-threaded — zero uncredentialed internal calls); all `getRegistry(`/`getRootRegistry()` consumers in `core/src/main` (no main-code entry reads through manager-fetched registries); `getRegistryStore()` callers repo-wide.
- Reviewer-run verification: `mvn -B -ntp -f core/pom.xml test -Dtest='*Registry*Test,*Token*Test,*Secret*Test,*Security*Test,*RootProtection*Test' -DfailIfNoTests=false` → **BUILD SUCCESS, 282 tests, 0 failures** (implementer claimed 236; the broader pattern matched more — all green).

## 2. What is correct (verified, not just claimed)

- **F48 read gating is complete on the `LxRegistryInt` surface.** Every contract read — `get(Class)`, `get(String)`, `get(String,Class)`, `exists` x2, `require` x3, `getRegisteredTypes`, `getRegisteredKeys`, `getEntry` x2, `getEntries` — delegates to a credential-carrying impl overload that resolves `checkPermission(READ, authorization)` **before** `synchronized (MUTATION_LOCK)` and returns the documented denial shape (null / false / empty set / quiet `ProcessingResult.errorWithoutOutput` carrying the policy's SECURITY status). Metadata getters (`getRegistryId`, `isRoot`, `getLockState`, `getSecurityContract`) stay ungated per plan.
- **T-0002 holds.** No `checkPermission`/`ProcessingResult` construction inside `MUTATION_LOCK` anywhere in the new code; all policy decisions are hoisted before the monitor, matching the `mutateUnlocked` discipline.
- **F30 policy is real and fail-closed.** `OwnerCredentialSecurityPolicyModule` compares by identity (`==`), denies every `SecurityOperationKind` for null/foreign credentials, and a null bound credential denies everything (tested). Credential is `private final Object`, minted per instance, never logged/serialized; `storeAccessCredential()` is package-private — foreign packages cannot reach it; the policy exposes no credential getter.
- **All ~29 owner call sites threaded.** Zero uncredentialed `SECRET_STORE.`/`TOKEN_STORE.` accesses remain in `SecretManagerModule`/`TokenManagerModule` main code.
- **Root policy-skip on direct mutations is sound.** Non-root-only `checkPermission(WRITE)` pre-lock preserves the rgp-4a structural WARNING contract on root; root mutation remains gated inside `apply*` and root UNLOCK still requires a bound token (`requestUnlock(Object)` rejects non-token credentials on ROOT at RegistryModule.java:330-331).
- **BC preserved.** `LxRegistryInt` signatures untouched; all credential overloads are additive impl-only methods; contract methods delegate with `null` credential; `OpenSecurityPolicyModule` keeps consumer stores permissive (regression-tested). Root-registry READ now requires a token — the intended F48 behavior change; no main-code path reads root entries without a token (verified by grep; `RegistryBootstrapModule` only calls `requestLock()`, which the root policy still permits null).
- **Denial shapes documented** in code comments and docs; `require`/`getEntry` keep denial distinguishable via `LogStatus.SECURITY`.

## 3. Findings

### B1 (BLOCKING) — `applySeedBatch` and `clearForTests` are ungated public mutation paths on the sensitive stores

`RegistryModule.applySeedBatch(RegistryMutationBatch)` (`RegistryModule.java:1168-1190`) and `clearForTests()` (`:1197-1208`) are `public`, take **no credential**, and **never call `checkPermission`**. `applySeedBatch` applies arbitrary typed/keyed register/replace/remove batches through `applyUnlockedBatch` — internally toggling LOCKED→UNLOCKED→restore on non-root — so it bypasses both the lock state and the `OwnerCredentialSecurityPolicyModule` entirely. `clearForTests` wipes `ENTRIES`, `TYPED_INDEX`, `KEYED_INDEX` unconditionally.

Both `SECRET_STORE` and `TOKEN_STORE` are reachable as concrete `RegistryModule` references through the **public** `SecretManagerModule.getRegistryStore()` and `TokenManagerModule.getRegistryStore()` (and by cast from `manager.getRegistry(id)`). Any foreign code holding either reference can therefore:

- apply a `RegistryMutationBatch` that removes/replaces every secret `char[]` entry or every `TokenRecordModule` — integrity/availability destruction of both sensitive stores with zero authorization;
- wipe either store completely via `clearForTests()`.

This directly contradicts:

- the step acceptance ("SECRET_STORE and TOKEN_STORE get restrictive policies so **direct-store access is gated**"),
- the implementer's claim ("every operation kind requires identity match" — `applySeedBatch` performs WRITE-kind mutations with no policy consultation at all),
- the landed docs, which now assert the gate covers "**EVERY** entry point on those two references — reads, writes, lock transitions, listings" (`docs/core/universal-registry.md:238-241`, `docs/core/module-security.md:335-337`) — false as written.

Note the F30 confidentiality objective (reading live `char[]` secrets / `TokenRecordModule` secret material) **is** achieved — reads are gated. The residual is write/destroy. For a security-critical step whose mandate was "policy gates ALL access paths", this must be closed or explicitly adjudicated by the user as accepted residual risk (F26/F41 contract was deferred, but that deferral covered the *null-token `mutateUnlocked` contract*, not an undocumented permanent hole in the new owner-credential gate — and unlike `mutateUnlocked`, `applySeedBatch`/`clearForTests` do not even consult the policy, so no restrictive policy can ever gate them).

Requested change (implementer decides mechanism): give both paths a credential-carrying overload and/or route them through `checkPermission` — e.g. `applySeedBatch(batch, authorization)` / `clearForTests(authorization)` impl overloads, with the existing no-credential entry points delegating with `null` (denied on owner-policy stores, permitted on open-policy stores such as `MODULE_STORE` used by `ModuleManagerModule.seedDefaults`/`resetForTests`). Caveat to respect: `applySeedBatch` is invoked during registry construction where `ProcessingResult` construction recurses through `ModuleManager` — the fix must preserve the quiet/no-log discipline on the sanctioned seed path (the open-policy permit may need a `successWithoutOutput`-style quiet authorize, or an explicit owner-only internal variant). Also correct the two doc claims to match whatever gate actually lands.

### N1 (non-blocking) — `SecurityContractView.requestProtect` drops the caller credential

`RegistryModule.java:1953-1964`: the view authorizes `PROTECT` with the caller's `authorization`, then delegates to the **no-arg** `requestLock()`, which re-checks `LOCK` with a `null` credential. On an owner-credential store an authorized `requestProtect(STORE_CREDENTIAL)` therefore fails at the inner gate — inconsistent with the `requestUnlock` fix at `:1945` which now forwards the same credential. No current owner flow calls PROTECT on the sensitive stores, so this is latent; suggest delegating to `requestLock(authorization)` (or documenting the asymmetry).

### N2 (non-blocking) — denial/missing ambiguity is a documented choice

`get`→null, `exists`→false, listings→empty are indistinguishable from absent entries on denial; `require`/`getEntry` preserve the distinction via `LogStatus.SECURITY`. Code comments and docs state this explicitly; the plan permits it. No action.

## 4. Another review pass

Required after B1 is fixed (and N1 addressed or explicitly deferred). The read-gating, credential, and threading work itself is solid — the re-review should focus on the escape-hatch closure and the doc-claim correction.
