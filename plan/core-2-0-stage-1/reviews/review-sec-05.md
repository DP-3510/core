# Review — SEC-05 (round 1, rescoped)

- Step: SEC-05 — Bootstrap issuance path migration (rescoped per review-sec-03 O-3: retarget already landed by SEC-03; this step = `isRootTokenIssuancePermitted()` gating + call-site check + tests)
- Stage: implementation (section 02-security-token-infra.md §3 Step SEC-05; section 03 §6 RGP-2 latch semantics, D2 gating)
- Review round: 1
- Date: 2026-12-17
- Verdict: **APPROVED**

## Evidence inspected

- Spec: `sections/02-security-token-infra.md` §3 Step SEC-05 (~:392-404) and its acceptance bullets; `sections/03-root-protection-core-output.md` D2/B3/B5 (~:289-300) and RGP-2 acceptance (~:322-333); `reviews/review-sec-03.md` finding O-3.
- Production code read line-level:
  - `core/src/main/java/io/github/dp3510/core/core/RegistryBootstrapModule.java:291-409` — `issueRootUnlockToken()` gate.
  - `core/src/main/java/io/github/dp3510/core/registry/RegistryManagerModule.java:255-276` — `isRootTokenIssuancePermitted()`; `:214-253` `selectProtectionMode`/`getProtectionMode` for trust-model comparison; `:278-285` retired-mint comment.
  - `core/src/main/java/io/github/dp3510/core/interfaces/registry/LxRegistryManagerInt.java` — confirmed `isRootTokenIssuancePermitted` is NOT on the interface (impl-only, as spec'd); only `getProtectionMode()` (:120) is public.
  - `core/src/main/java/io/github/dp3510/core/core/ModuleManagerModule.java:85-105,560-650` — fixed-root keys/pairs; `storeFixedRootModule` overloads; `:606` `MODULE_STORE.mutateUnlocked(null, batch)` call site.
  - `core/src/main/java/io/github/dp3510/core/registry/RegistryModule.java:285-363` — `requestUnlock(LxTokenInt)` / `mutateUnlocked(LxTokenInt, batch)` signatures; non-root null-token acceptance.
  - `core/src/main/java/io/github/dp3510/core/security/RegistryUnlockTokenTypeModule.java` — TYPE_ID `registry-unlock`, scope ops restricted to `{UNLOCK, WRITE}` (:112), target-agnostic non-empty target, lazy `maxActiveTokens`.
  - `core/src/main/java/io/github/dp3510/core/modules/RootProtectionModule.java` — config shape used by tests.
  - `core/src/main/java/io/github/dp3510/core/core/ModuleManager.java:108-114` — `getRegistryManager()` instanceof-guards to `LxRegistryManagerInt`.
- Tests read line-level: `core/src/test/java/io/github/dp3510/core/core/RegistryBootstrapModuleTest.java` (all 15 tests), `core/src/test/java/io/github/dp3510/core/core/RegistryBootstrapProtectionModeTest.java`, `core/src/test/java/io/github/dp3510/core/registry/RootProtectionModeLatchTest.java`.
- Independent greps: `issueRootUnlockToken|issueToken|isRootTokenIssuancePermitted|ROOT_PROTECTION_DENIED` across `src/` — `issueRootUnlockToken` is the only production issuance path; all other `issueToken` hits are tests or `TokenManagerModule` internals. `CoreOperationKind.ROOT_PROTECTION_DENIED` exists (`CoreOperationKind.java:48`).

## Commands run by this reviewer (own evidence)

- `cd core && mvn -B -ntp -DskipTests compile test-compile` → BUILD SUCCESS.
- `cd core && mvn -B -ntp test -Pintegration-tests -Dtest='RegistryBootstrapModuleTest,RegistryBootstrapProtectionModeTest,RootProtectionModeLatchTest'` → **Tests run: 28, Failures: 0, Errors: 0** (matches implementer's 18 integration + 13 latch claim across the three classes; RegistryBootstrapModuleTest is `@Tag("integration")`).

## Acceptance criteria check (rescoped)

- **Mode/phase matrix is exactly D2.** `isRootTokenIssuancePermitted()` (`RegistryManagerModule.java:259-276`): reads `BOOTSTRAP_PHASE` under `REGISTRIES_LOCK`, returns `true` for the whole `IN_PROGRESS` window in both modes, and post-`COMPLETED` returns true only for `DYNAMIC_ACCESS`. `PROTECTION_MODE == null` post-COMPLETED (direct `manager.completeBootstrap()` bypass of the bootstrap module) fails closed → `false`. `RootProtectionModeLatchTest.testIsRootTokenIssuancePermittedMatrix` (:100-123) covers all four cells including the unlatched-COMPLETED case. Correct.
- **Gate placement and failure taxonomy.** `issueRootUnlockToken` (`RegistryBootstrapModule.java:312-409`) order: null manager → `LogStatus.ERROR`; non-`RegistryManagerModule` manager → `LogStatus.ERROR`; `!isRootTokenIssuancePermitted()` → `LogStatus.SECURITY` + `CoreOperationKind.ROOT_PROTECTION_DENIED`; missing token manager / type-registration failure → ERROR; success returns `tokenManager.issueToken("registry-unlock", "registry-bootstrap", scope)` unwrapped (single TOKEN_ISSUED audit event). Denial kind `ROOT_PROTECTION_DENIED` exists and is used on every failure path of this method. Consistent.
- **Impl-cast trust model consistent with `selectProtectionMode` precedent.** `completeBootstrap` casts `LxRegistryManagerInt` → `RegistryManagerModule` at :221-231/:246 and calls the impl-only `selectProtectionMode`; `issueRootUnlockToken` uses the identical `instanceof` → ERROR pattern for the impl-only `isRootTokenIssuancePermitted`. Same trust boundary, same fail-closed direction. A foreign `LxRegistryManagerInt` stored under the keyed-only `REGISTRY_MANAGER_KEY` fixed root (reachable via the 2-arg `storeFixedRootModule(key, Object)`, `ModuleManagerModule.java:616-650`) is rejected with ERROR — cannot bypass the gate.
- **No second supported issuance path.** Grep confirms `issueRootUnlockToken` is the only production caller minting `registry-unlock` tokens; the retired `RegistryManagerModule.issueUnlockToken` stays removed (:278-285 comment only). Residual: `LxTokenManagerInt.issueToken` + `registerTokenType` are public, so in-process code inside the impl-cast trust boundary can still mint a `core-root`-scoped `registry-unlock` token post-COMPLETED under STRICT — this is the documented JVM trust-model limitation (SEC-03 O-4, D-SEC-10), unchanged by this step and owned by RGP-4b/DOC-01. Non-blocking.
- **`ModuleManagerModule.mutateUnlocked` call site verified correct, untouched.** `ModuleManagerModule.java:606` calls `MODULE_STORE.mutateUnlocked(null, batch)` on the non-root `core-module-registry` store; `RegistryModule.mutateUnlocked(LxTokenInt, batch)` (:340) accepts a null token on non-root registries under the open policy — matches the SEC-05 spec note. No edit needed; none made.
- **Tests genuinely assert the acceptance matrix.** `testRootUnlockTokenScopeValidatesForRootAndDeniesForeignTargets` (:375-402): ACTIVE state, `UNLOCK`+`WRITE` validate on `core-root`, denied on `foreign-target` (both ops) and `READ` on `core-root`. `testRootUnlockTokenIssuanceDeniedAfterCompletionUnderStrictProtection` (:405-420): IN_PROGRESS issuance succeeds, post-COMPLETED STRICT denial asserted `LogStatus.SECURITY`. `testRootUnlockTokenIssuancePermittedAfterCompletionUnderDynamicAccess` (:423-437): DYNAMIC config latched, post-COMPLETED issuance succeeds with ACTIVE token scoped to `core-root`. `testBootstrapCompletionLocksRootRegistry` (:272-321) was restructured to mint during IN_PROGRESS — the only window STRICT allows — and still asserts consume via `requestUnlock(token)`/`mutateUnlocked(token, batch)`. Both gating directions covered end-to-end.

## Findings

No blocking findings.

## Non-blocking observations

- **O-1 (coverage note):** the foreign-manager → `LogStatus.ERROR` branch (`RegistryBootstrapModule.java:330-340`) has no dedicated test. It is fail-closed and mirrors the already-tested null-manager branch, so this does not hold the step; a cheap test storing a stub `LxRegistryManagerInt` under `REGISTRY_MANAGER_KEY` could be added in SEC-06's sweep if desired.
- **O-2 (carried forward, unchanged):** direct `tokenManager.issueToken("registry-unlock", ..., TokenScopeModule("core-root", {UNLOCK,WRITE}))` bypasses the issuance gate entirely — the gate protects only the sanctioned composition-root path. Already recorded as SEC-03 O-4 / D-SEC-10 JVM trust-model limitation; RGP-4b and DOC-01 own the residual.
- **O-3 (informational):** `isRootTokenIssuancePermitted` reads `PROTECTION_MODE` as a plain volatile read while `BOOTSTRAP_PHASE` is read under `REGISTRIES_LOCK` — sufficient because mode selection always precedes the phase flip and `PROTECTION_MODE` is written before `BOOTSTRAP_PHASE = COMPLETED` under the same lock discipline; no torn-read hazard for the boolean outcome.

## Follow-up review required?

No. SEC-05 is complete per its rescoped assignment; SEC-06 (test-suite migration sweep + full `clean verify`) is unblocked.
