# Review — SEC-07 (round 1, fresh review after prior reviewer loss)

- Step: SEC-07 — `ModuleManagerModule` adopts `LxModuleSecInt` via `getSecurityContract()` view; `ModuleManager` facade exposes the security view
- Stage: implementation
- Review round: 1
- Date: 2026-12-17
- Reviewer: independent (did not implement)

## Verdict: APPROVED

## Evidence inspected

- Spec: `plan/core-2-0-stage-1/sections/02-security-token-infra.md` §9 addendum (lines ~500–517) + appended SEC-07 note (getSecurityContract() view pattern MANDATORY, lines ~519–521).
- Precedent: `reviews/review-sec-02.md` (APPROVED); `registry/RegistryModule.java` `SecurityContractView` (lines 1440–1586), `checkPermission` (222–237), ctor policy injection (136).
- Frozen contracts: `interfaces/security/*` (SEC-01 APPROVED, `reviews/review-sec-01.md`).
- Implementation diff: `git diff` on `core/ModuleManagerModule.java` (+~290 lines net for SEC-07; additional `CoreOperationEventEmitter` hunks belong to CORE-3, a separate REVIEWING step) and `core/ModuleManager.java` (`getModuleRegistrySecurity()` at lines 94–101; remaining `emitModuleEvent` hunks belong to CORE-3).
- New test: `core/src/test/java/io/github/dp3510/core/core/ModuleManagerSecurityTest.java` (8 tests).
- Commands run by reviewer (in `/home/main/Projects/Repositories/own/sdks/core/core`):
  - `mvn -q -DskipTests compile` → exit 0 (BUILD SUCCESS).
  - `mvn -q test -Dtest='ModuleManagerSecurityTest,ModuleManagerRuntimeTest,ModuleManagerModuleTest'` → exit 0; surefire reports confirm `ModuleManagerSecurityTest` 8/8, `ModuleManagerModuleTest` 15/15, `ModuleManagerRuntimeTest` 11/11 — 34 tests, 0 failures/errors. Matches implementer's "34 tests green" claim.

## Acceptance criteria check

- `getSecurityId()` → `MODULE_STORE.getRegistryId()` = `"core-module-registry"` (MODULE_STORE_ID, ModuleManagerModule.java:759; store created at :115 `new RegistryModule(MODULE_STORE_ID, false)` — non-root). Pinned by test :30–31.
- `getProtectionState()` maps `RegistryLockState` LOCKED→LOCKED else UNLOCKED; `UNPROTECTED` unreachable (:861–865). `requestUnprotect` is denied with `LogStatus.WARNING` even when the policy authorizes (:832–849) — the store's lock domain always exists (D-SEC-3). Pinned by `testProtectionStateMappingNeverUnprotected` and `testUnprotectIsAlwaysDenied`.
- `getSecurityPolicy()` → injected `SECURITY_POLICY`, default `OpenSecurityPolicyModule` when ctor arg is null (:119); no-arg ctor delegates `this(null)` (:104–106) — composition path unchanged, no signature breaks (compile green under `-Werror`).
- Transitions funnel through `checkPermission` first, then delegate to `MODULE_STORE` lock/token machinery: `requestLock` (:777–788), `requestUnlock(Object)` (:790–811, `RegistryUnlockToken` keeps privileged path, other credentials → no-arg transition), `requestProtect` → `MODULE_STORE.requestLock()` (:813–830, PROTECT maps to LOCKED), `requestUnprotect` denied (:832–849). Identical semantics to the SEC-02 precedent, line-for-line.
- `checkPermission` is the single gate delegating to `SECURITY_POLICY.authorize(operation, SECURITY_CONTRACT, authorization)` (:239–254); null operation rejected with the same double-log validator idiom as `RegistryModule.checkPermission` (:227–229).
- Functional ops NEVER consult the policy: `addModule`/`replaceModule`/`removeModule` (typed :257–362, keyed :398–513+) contain no `checkPermission`/`SECURITY_POLICY` reference — verified by full read. Dynamic replaceability preserved; `testFunctionalModuleOpsNeedNoToken` and `testNonOpenPolicyDeniesTransitionsButNotFunctionalOps` prove it, including under a deny-all policy.
- Quiet re-wrap: `toSecurityResult`/`toSecurityResultError` use `ProcessingResult.successWithoutOutput`/`errorWithoutOutput` (:871–887) — identical to precedent; delegated `RegistryModule` transitions already emit their own pipeline event + log line, so no double-log. The UNPROTECT denial emits once via `ProcessingResult.error` (no delegated call happened) — correct.
- View pattern mandatory per addendum note: `ModuleManagerModule implements LxModuleRegistryInt` only; `SecurityContractView` is a `private final` inner class implementing `LxModuleSecInt` (:755), exposed via `getSecurityContract()` (:138) and `ModuleManager.getModuleRegistrySecurity()` (ModuleManager.java:99–101). Consistent with the accepted SEC-02 deviation.
- Style conformance: `ProcessingResult<T>` throughout, try/catch `LogStatus.EXCEPTION` wrappers, section comments (`// SECURITY GATE`, `// SECURITY CONTRACT VIEW`, `// GETTERS & SETTERS`, `// TRANSITIONS`, `// PRE-EXECUTION GATE`, `// TOOLS`), one-param-per-line signatures, 4-space indent, no lambdas/streams/`var`/`Optional`. Conforms.

## Findings

Blocking: none.

Non-blocking observations:

1. Same double-gate noted in review-sec-02 applies here: view transitions call `checkPermission`, then the delegated `MODULE_STORE.requestLock()/requestUnlock()` internally re-checks permission — but against the STORE's own `OpenSecurityPolicyModule` (the store was constructed without policy injection at :115), not the module registry's injected policy. Net effect is correct (injected policy is the outer gate; store policy always permits), but under a future restrictive policy `authorize` fires once per transition at the contract level plus once inside the store. Harmless; SEC-03/04 should be aware.
2. `getRegistryStore()` (:132) publicly exposes the `RegistryModule`, whose own `requestLock`/`requestUnlock`/`getSecurityContract` surface remains governed by the store's open policy — a caller can transition the store's lock state bypassing the module registry's injected policy. This mirrors the existing ur-05 exposure and the spec only mandates the contract surface gate; flagged for awareness, not a defect.
3. Acceptance line "protect/unprotect transitions deny without authorization" is satisfied only under a non-open policy: with the shipped `OpenSecurityPolicyModule` default, `requestProtect(null)`/`requestUnlock(null)` succeed (test `testProtectLocksStoreAndBlocksFunctionalOps` relies on this). This is identical to the SEC-02-approved semantics — `TokenAuthorizationPolicyModule` does not exist yet (`core/security/` contains only `OpenSecurityPolicyModule` + token-manager modules; SEC-04 pending), and the spec says not to hard-depend on it. The gate is in place and proven via the deny-all test. Consistent with precedent; no change requested.
4. Working tree contains interleaved CORE-3 changes (`CoreOperationEventEmitter` hunks in `ModuleManagerModule.java`, `emitModuleEvent` refactor in `ModuleManager.java`) owned by a different REVIEWING step — reviewed here only for compile/test non-interference; CORE-3's own reviewer owns correctness of those hunks.

## Review pass required after fixes

No — approved as-is; observations are informational for downstream steps (SEC-03/SEC-04 policy wiring).

Note: per orchestrator assignment, STATUS.md was not edited by this reviewer; the orchestrator owns the status transition.
