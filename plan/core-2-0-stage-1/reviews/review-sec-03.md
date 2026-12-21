# Review — SEC-03 (round 1)

- Step: SEC-03 — Token-authorized registry paths; `RegistryUnlockToken` subsumed
- Stage: implementation (section 02-security-token-infra.md §3/§4)
- Review round: 1
- Date: 2026-12-17
- Verdict: **APPROVED** (with required follow-ups recorded for SEC-05 / RGP-4b — see observations)

## Evidence inspected

- Plan spec: `plan/core-2-0-stage-1/sections/02-security-token-infra.md` §1 D-SEC-3/D-SEC-8, §2 contract sketches, §3 interface points, §4 step SEC-03; section 03 RGP-4b ownership of in-lock/root token validation.
- Prior approvals honored: SEC-02 (`getSecurityContract()` view pattern), TOK-03/04/05 (token manager API), SEC-04 (`ModuleManager.getTokenManager()` seeded typed module, `ModuleManager.java:451`), SEC-07, CORE-3 emitter triple.
- Production diffs read line-level: `registry/RegistryModule.java`, `registry/RegistryManagerModule.java`, `registry/RegistryOperationKind.java`, `core/RegistryBootstrapModule.java`, `core/ModuleManagerModule.java`, new `security/{RegistryUnlockTokenTypeModule,TokenAuthorizationPolicyModule,OpenSecurityPolicyModule}.java`; deleted `registry/RegistryUnlockToken.java` (git status `D`).
- Test diffs inspected for weakened assertions across `src/test/.../registry/*` (migration is faithful; `UNLOCK_TOKEN_ISSUED` event assertions removed only where the producer was deleted — consistent with the retired constant).
- Grep (independent): `RegistryUnlockToken|issueUnlockToken` over `src/main`+`src/test` → zero hits outside the mandated `RegistryUnlockTokenTypeModule` name and `issueRootUnlockToken`; `UNLOCK_TOKEN_ISSUED` has zero producers (enum + one test comment only).
- Commands run by reviewer:
  - `mvn -B -ntp -DskipTests compile test-compile` → exit 0.
  - `mvn -B -ntp test -Dtest='RegistryModuleTest,RegistryManagerModuleTest,RegistryProtectionTest,RegistryOperationEventTest,RegistryModuleSecurityTest,RegistryTokenAuthorizationTest,RegistryBootstrapModuleTest'` → 51 tests, 0 failures (RegistryBootstrapModuleTest is `@Tag("integration")`, excluded by default profile).
  - `mvn -B -ntp test -Pconcurrency-tests -Dtest='RegistryConcurrencyTest'` → 7/7 green.
  - `mvn -B -ntp test -Pintegration-tests -Dtest='RegistryBootstrapModuleTest,RegistryBootstrapProtectionModeTest'` → 18/18 green.

## Acceptance criteria check

- `requestUnlock(LxTokenInt)` / `mutateUnlocked(LxTokenInt, batch)` implemented; authorization flows through `checkPermission` → injected `LxSecurityPolicyInt`; `TokenAuthorizationPolicyModule` delegates to `LxTokenManagerInt.validateToken(token, op, target.getSecurityId())` (`TokenAuthorizationPolicyModule.java:91`) — matches §3 interface point 1 and the SEC-02-approved contract-view shape.
- `RegistryUnlockToken` deleted; `RegistryManagerModule.issueUnlockToken` removed; `RegistryOperationKind.UNLOCK_TOKEN_ISSUED` kept as retired constant (zero producers — ordinal stability preserved for the appended `PROTECTION_MODE_SELECTED`/`ROOT_MUTATION_DENIED`).
- `RegistryUnlockTokenTypeModule`: `TYPE_ID="registry-unlock"`, scope ops restricted to `{UNLOCK, WRITE}` in `validateScope` (`:112`), target-agnostic non-empty target, non-single-use (matches the reusable capability it replaces), lazy `maxActiveTokens` from `RootProtectionModule` with fail-safe default 8.
- Non-token credential paths unchanged: non-root `requestUnlock()`/`mutateUnlocked(null, batch)` still succeed under `OpenSecurityPolicyModule`; root no-arg/tokenless paths still rejected (`root-unlock-requires-token` / `permission-denied` detail).
- Audit: token outcomes emit `TOKEN_VALIDATED`/`TOKEN_VALIDATION_DENIED` inside the manager post-lock; registry ops emit `RegistryOperationEvent` with propagated `permission.getLogStatus()` (SECURITY denials surface as `LogStatus.SECURITY`); exactly one outcome per layer, no double emission.
- No secret strings: the new type/policy classes carry no credential material; secret handling stays inside the already-approved TOK-01..05 machinery.

## Deviation adjudications (as assigned)

1. **SEC-05 work done early (`issueRootUnlockToken` retarget)** — ACCEPTABLE. The new implementation (`RegistryBootstrapModule.java:304-367`) matches §3 interface point 3 exactly: returns `ProcessingResult<LxTokenInt>`, lazy idempotent `registry-unlock` type registration, scope = `TokenScopeModule(ROOT_REGISTRY_ID, {UNLOCK, WRITE})`, issues via `ModuleManager.getTokenManager()`. SEC-05 is NOT exhausted: `isRootTokenIssuancePermitted()` (implemented under RGP-2, `RegistryManagerModule.java:~255`) is still not consulted by `issueRootUnlockToken`, so post-COMPLETED issuance under STRICT_PROTECTION is not yet gated, and the SEC-05 acceptance assertions (ACTIVE token validates for UNLOCK/WRITE on `core-root`, denied elsewhere) still need their dedicated pass. SEC-05 remains satisfiable — rescope it to "issuance-permission gating + acceptance tests", not "retarget".
2. **`SecurityContractView.requestUnlock(Object)` LxTokenInt branch skips pre-check** — ACCEPTABLE, no privilege-escalation hole. The delegated `RegistryModule.requestUnlock(LxTokenInt)` runs `checkPermission(UNLOCK, token)` itself (`RegistryModule.java:~287`), so validation happens exactly once inside `TokenManagerModule.validateToken` under `TOKEN_LOCK`; a second check would double-consume single-use tokens and double-emit audit events. Action scoping is enforced: `validateToken` checks `scope.permits(operation, targetSecurityId)` plus type `authorizeUse`, so a token minted for WRITE-only or a foreign target is denied (proven by `testTokenPolicyDeniesMissingForeignAndWrongScopeCredentials`). Non-token credentials still pass through `checkPermission` and are denied by the token policy with `LogStatus.SECURITY`. Note (non-blocking): under a hypothetical stricter policy injected at the `ModuleManagerModule` level, the token branch bypasses that facade-level policy because `MODULE_STORE` keeps its own open policy — today both are open and non-root UNLOCK is unprivileged by design, so no exposure.
3. **Token validation BEFORE `MUTATION_LOCK`** — ACCEPTABLE, arguably required. `checkPermission` runs before `synchronized (MUTATION_LOCK)` in both `requestUnlock(token)` and `mutateUnlocked`. This preserves the sanctioned `TOKEN_LOCK → MUTATION_LOCK` lock order (D-SEC-5): validating inside `MUTATION_LOCK` would invert to `MUTATION_LOCK → TOKEN_LOCK` and risk ABBA deadlock against the token store's leaf use of registry locks. It also matches D-SEC-6 revocation semantics — validation is the linearization point; revoke-first denies, validate-first lets the in-flight op finish.
4. **`UNLOCK_TOKEN_ISSUED` retired constant kept** — ACCEPTABLE. Zero producers confirmed by grep; keeping the ordinal stabilizes audit-enum serialization for downstream consumers. Javadoc reworded; no `RegistryUnlockToken`/`issueUnlockToken` literal remains in `src/main`.

## Findings

No blocking findings.

## Non-blocking observations / required follow-ups for later steps

- **O-1 (for RGP-4b, must-close):** the production root registry is still constructed via `RegistryManagerModule.createWithRootRegistry` → `new RegistryModule(rootRegistryId, true)` with the default `OpenSecurityPolicyModule` (`RegistryManagerModule.java:301`). `TokenAuthorizationPolicyModule` has zero production call sites today — it is exercised only by tests. Until RGP-4b (or the mode latch) plugs the token policy into the root registry, root UNLOCK/WRITE authorization rests on the structural scope check alone, which a hand-implemented `LxTokenInt`/`LxTokenScopeInt` can satisfy. Exposure is limited to callers already inside the impl-cast trust boundary (the privileged overloads are not on `LxRegistryInt`), and the plan explicitly assigns root policy selection to section 03 — but RGP-4b MUST wire the real policy or this step's goal is only half-landed in production.
- **O-2 (for RGP-4b, design risk):** `TokenAuthorizationPolicyModule.authorize` denies ANY non-`LxTokenInt` credential, including `null`. If it is plugged into the root registry as-is, `requestLock()` (which passes `null`) and `completeBootstrap()`'s `rootRegistry.requestLock()` (`RegistryBootstrapModule.java:~259`) will be denied — contradicting D-SEC-3's "requestLock stays unprivileged". RGP-4b needs a mode-scoped policy variant or a credential-carrying lock path; flagged now so it is not discovered mid-step.
- **O-3 (for SEC-05):** `issueRootUnlockToken` does not yet consult `isRootTokenIssuancePermitted()`; issuance is currently gated only on manager/token-manager presence. SEC-05 must add the phase/mode gate and its acceptance test.
- **O-4 (informational):** `RegistryUnlockTokenTypeModule.validateScope` accepts ANY non-empty `targetSecurityId`, and `registerTokenType`/`issueToken` are public — in-process code can mint a `registry-unlock` token scoped to `core-root` without composition-root involvement. This matches the documented JVM trust model (D-SEC-10, impl-cast boundary) and the pre-existing `issueUnlockToken` exposure level, but issuance authorization is really SEC-05/RGP-4b's `isRootTokenIssuancePermitted` concern, not this step's.
- **O-5 (test coverage note):** `RegistryTokenAuthorizationTest.testOpenPolicyRegistryKeepsStructuralScopeBinding` documents the interim open-policy behavior explicitly — good; ensure RGP-4b updates/retires it when the root policy becomes selective.

## Verification evidence produced by this reviewer

Compile + test-compile exit 0; 51 unit tests green; `RegistryConcurrencyTest` 7/7 under `-Pconcurrency-tests`; `RegistryBootstrapModuleTest`+`RegistryBootstrapProtectionModeTest` 18/18 under `-Pintegration-tests`; independent greps confirm zero `RegistryUnlockToken`/`issueUnlockToken` references in `src/` outside the mandated type-module name.

## Follow-up review required?

No re-review of SEC-03 required. O-1/O-2 must be verified at RGP-4b review; O-3 at SEC-05 review.
