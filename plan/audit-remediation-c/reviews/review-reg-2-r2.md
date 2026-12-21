# Review: reg-2 — Read authorization & sensitive-store policies (F48, F30) — round 2

- Step: reg-2 · Stage: implementation review · Round: 2 (rework of review-reg-2.md B1/N1) · Date: 2026-12-18
- Verdict: **APPROVED**

## 1. Evidence inspected

- `RegistryModule.java` current state: `applySeedBatch` overloads (1168–1218), `clearForTests` overloads (1225–1258), `checkPermission` (229–244), `mutateUnlocked` (389–423), `applyUnlockedBatch` ROOT/token gate (1301–1315), all 61 public methods enumerated for ungated mutation surface, `SecurityContractView.requestUnlock/requestProtect` (1970–2023).
- `git diff HEAD` hunks for `applySeedBatch`, `clearForTests`, `requestUnlock(Object)` forwarding, `requestProtect` forwarding — confirms the rework is exactly the B1/N1 closure, nothing else new on this surface.
- `OwnerCredentialSecurityPolicyModule.java` full read — identity (`==`) match, fail-closed on null bound credential, all `SecurityOperationKind`s gated, quiet permit.
- `OpenSecurityPolicyModule.authorize` (39–50) → `ProcessingResult.successWithoutOutput`; `ProcessingResult` constructor (88–131): `outputSuppressed` returns before `emitLogEvent()` → no `ModuleManager.getDebuggingModule()` recursion.
- Construction-safety chain traced independently: `ModuleManagerModule.seedDefaults()` → `MODULE_STORE.applySeedBatch(seedBatch)` (ModuleManagerModule.java:812); `MODULE_STORE = new RegistryModule(MODULE_STORE_ID, false)` (:152) → open policy. `resetForTests()` (:763–776) → `clearForTests()` on `MODULE_STORE`, `BUILDER_REGISTRY.getRegistryStore()`, `MODULE_FACTORY_REGISTRY.getRegistryStore()` — all three stores are `new RegistryModule(id, false)` (BuilderRegistry.java:34, ModuleFactoryRegistry.java:34) → open policy. Repo-wide grep: `applySeedBatch`/`clearForTests` have NO main-code callers outside `ModuleManagerModule`; `SecretManagerModule`/`TokenManagerModule` never call them.
- `SecretManagerModule`/`TokenManagerModule` diffs: stores constructed with `OwnerCredentialSecurityPolicyModule(STORE_CREDENTIAL)`; `storeAccessCredential()` package-private; every internal store call credential-threaded.
- Tests: `RegistryReadAuthorizationTest` (8 tests, incl. `testSeedBatchAndClearForTestsAreCredentialGated`, `testOpenPolicySeedBatchAndClearStayPermissive`), `SecretManagerModuleTest.testRegistryStoreDeniesAccessWithoutOwnerCredential` (261–317), `TokenManagerModuleTest.testRegistryStoreDeniesAccessWithoutOwnerCredential` (593–646) — all assert denied seed/clear leave stores untouched and credential-carrying forms work.
- `RegistryConcurrencyTest` diff — flake fix inspected.
- Docs: `docs/core/universal-registry.md:231-251`, `docs/core/module-security.md:329-344`, `docs/operations/known-issues.md:273-281`, `docs/testing/guarantees-registry.md:135`.
- Reviewer-run verification: `mvn -B -ntp -f core/pom.xml test -Dtest='*Registry*Test,*Token*Test,*Secret*Test,*Security*Test,*RootProtection*Test' -DfailIfNoTests=false` → **BUILD SUCCESS, 284 tests, 0 failures** (round-1 was 282; +2 consistent with the new tests).

## 2. B1 closure — verified

- `applySeedBatch(RegistryMutationBatch)` now delegates to `applySeedBatch(mutations, null)` (1171); the credential overload resolves `checkPermission(SecurityOperationKind.WRITE, authorization)` at 1197–1201 **before** `synchronized (MUTATION_LOCK)` at 1211 — T-0002 preserved. Denial returns silently after the policy's SECURITY outcome; no state touched.
- `clearForTests()` delegates to `clearForTests(null)` (1226); credential overload does the identical pre-lock WRITE check (1243–1247) before the wipe (1249–1253).
- `!this.ROOT` guard mirrors `register`/`replace`/`remove` exactly: on ROOT the policy consult is skipped because `applyUnlockedBatch`'s structural token gate (1307–1310) remains authoritative — and `applySeedBatch` always passes a null token, so it is **inert on ROOT** (batch always rejected). `clearForTests` on ROOT still wipes unconditionally — a pre-existing, explicitly documented test escape (`known-issues.md:279` "still purges entries including on root by design"; `guarantees-registry.md:135` documented-limitation). Both sensitive stores are non-root, so B1's attack path is closed.
- **No remaining ungated variant.** All public entry points re-enumerated: contract reads/writes/lock transitions all delegate to credential overloads; `mutateUnlocked(LxTokenInt, batch)` runs `checkPermission(WRITE, token)` unconditionally — on owner-policy stores an `LxTokenInt` can never identity-match the `Object` credential → fail-closed. `lockIfUnlocked()` is ungated but absent from this diff (pre-existing) and only performs the restrictive UNLOCKED→LOCKED transition for manager coordination.
- **Construction safety confirmed independently** (not just claimed): the only production callers are `ModuleManagerModule.seedDefaults`/`resetForTests` on open-policy stores; `OpenSecurityPolicyModule.authorize` returns `successWithoutOutput` whose constructor path provably skips `emitLogEvent` → no recursion through `ModuleManager.getDebuggingModule`.

## 3. N1 closure — verified

`SecurityContractView.requestProtect` now authorizes `PROTECT` with the caller credential, then delegates to `RegistryModule.this.requestLock(authorization)` (2018) — the same credential is re-checked at the inner `LOCK` gate, matching the `requestUnlock(authorization)` forwarding at 1995. Latent asymmetry resolved.

## 4. Flake fix — sound

`RegistryConcurrencyTest` (~line 244): the old `assertNotNull(registry.get("shared-key"))` depended on whether any concurrent replace landed during LOCKED windows — scheduler-dependent. The fix keeps all contention accounting assertions, then performs a deterministic post-`requestUnlock` probe `replace` + `assertEquals("probe", ...)`. This strengthens determinism without weakening the coherence check; the shared-entry coherence is still proven, now unconditionally.

## 5. Docs claims — now accurate

Both doc sites scope the "EVERY entry point" claim to the SECRET_STORE/TOKEN_STORE references specifically, name `applySeedBatch`/`clearForTests` with their credential overloads and the no-arg denial, and `known-issues.md`/`guarantees-registry.md` honestly record the residual `clearForTests()`-on-root escape. No overclaim remains.

## 6. Findings

None blocking. Non-blocking observations:

- `lockIfUnlocked()` remains a public, policy-free method, but it only transitions toward LOCKED (the restrictive state), requires a pre-existing UNLOCKED state a foreign caller cannot create on owner stores, and is unchanged pre-existing manager-coordination API.
- `applySeedBatch`/`clearForTests` skip the policy consult on ROOT by the same `!ROOT` design as the direct mutations; on ROOT the batch path is inert (null token always rejected) and the clear path is a documented test escape.

## 7. Another review pass

Not required. B1 and N1 are closed with tests and doc corrections; reviewer-run suite is green (284/0).
