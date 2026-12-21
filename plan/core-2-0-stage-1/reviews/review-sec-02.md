# Review — SEC-02 (round 1)

- Step: SEC-02 — `RegistryModule` adopts `LxModuleSecInt` (non-root behavior preserved)
- Stage: implementation
- Review round: 1
- Date: 2026-12-17
- Reviewer: independent (did not implement)

## Verdict: APPROVED

## Evidence inspected

- Plan spec: `plan/core-2-0-stage-1/sections/02-security-token-infra.md` §1 D-SEC-3 (lines 26–30), §2 contracts (lines 110–129), §3 interface point 2 (line 251), §4 SEC-02 entry (lines 351–363).
- Prior review: `reviews/review-sec-01.md` (contracts frozen).
- Accepted deviation: STATUS.md deviation log entry 2026-12-17 (SEC-02 `getSecurityContract()` view).
- Diff: `git diff core/src/main/java/io/github/dp3510/core/registry/RegistryModule.java` (+286 lines); new `core/src/main/java/io/github/dp3510/core/security/OpenSecurityPolicyModule.java`; new `core/src/test/java/io/github/dp3510/core/registry/RegistryModuleSecurityTest.java` (7 tests).
- Interfaces: `interfaces/registry/LxRegistryInt.java:67,74`; `interfaces/security/LxModuleSecInt.java:51–128`; `interfaces/security/LxSecurityPolicyInt.java`; `tools/debugging/ProcessingResult.java:186,243–261` (`successWithoutOutput`/`errorWithoutOutput` exist).
- Commands run by reviewer (all in `/home/main/Projects/Repositories/own/sdks/core`):
  - `mvn -B -ntp -f core/pom.xml -q compile` → BUILD SUCCESS (exit 0).
  - `mvn -B -ntp -f core/pom.xml test -Dtest='RegistryModuleTest,RegistryModuleSecurityTest,RegistryProtectionTest'` → Tests run: 28, Failures: 0, Errors: 0.
  - `mvn -B -ntp -f core/pom.xml test -Pconcurrency-tests -Dtest='RegistryConcurrencyTest'` → Tests run: 7, Failures: 0, Errors: 0.

## Deviation verification (strict)

The generics clash is REAL and confirmed by direct source inspection: `LxRegistryInt.java:74` declares `ProcessingResult<RegistryLockState> requestLock()` while `LxModuleSecInt.java:73` declares `ProcessingResult<ModuleProtectionState> requestLock()`. Same erasure (`requestLock()`), incompatible generic return types — a class cannot implement both interfaces (name clash; the raw-type escape would also violate `-Xlint:all -Werror`). The view pattern is the minimal correct resolution: it is the only Java-legal shape that exposes the full `LxModuleSecInt` surface without touching the frozen `LxRegistryInt` contract.

View semantics verified identical to a direct implementation:

- `getSecurityId()` → `REGISTRY_ID` (RegistryModule.java ~line 1455).
- `getProtectionState()` → `toModuleProtectionState(getLockState())`: `LOCKED→LOCKED`, else `UNLOCKED` — `UNPROTECTED` is unreachable, matching D-SEC-3 ("RegistryModule never reports UNPROTECTED because its lock domain always exists"). Pinned by `testProtectionStateMappingNeverUnprotected`.
- `getSecurityPolicy()` → the injected `SECURITY_POLICY` (defaults to `OpenSecurityPolicyModule`).
- `requestLock`/`requestUnlock(Object)`/`requestProtect`/`requestUnprotect` all funnel through `checkPermission(<kind>, authorization)` first, then delegate to the existing `requestLock()`/`requestUnlock()`/`requestUnlock(RegistryUnlockToken)` machinery — same `MUTATION_LOCK` linearization domain, same idempotence, same event emission. Results are re-wrapped via `successWithoutOutput`/`errorWithoutOutput` so no double log/event is emitted (delegated call already emitted).
- `requestUnprotect` is denied with `LogStatus.WARNING` even when the policy authorizes — correct: a registry cannot become `UNPROTECTED`.
- `requestUnlock(Object)` preserves the privileged path: `authorization instanceof RegistryUnlockToken` → `requestUnlock((RegistryUnlockToken) authorization)`; anything else → `requestUnlock()` no-arg. Pinned by `testRootRegistrySecurityViewPreservesTokenPath` (root rejects null-auth unlock, accepts bound token).

## Acceptance criteria check

- `requestUnlock()`/`requestLock()`/`mutateUnlocked` delegate through `checkPermission` — confirmed at RegistryModule.java:250–253 (UNLOCK, null auth), :280–283 (UNLOCK, token), :303–306 (LOCK, null auth), :338–340 (WRITE, token) for `mutateUnlocked`. Denials route through `rejectOperation(..., "permission-denied")` → `RegistryOperationEventEmitter.emit`, consistent with every other rejection path.
- Open policy = quiet permit (`OpenSecurityPolicyModule.authorize` → `successWithoutOutput(..., Boolean.TRUE)`), so every existing public method's observable behavior is unchanged: the permission gate always succeeds before the pre-existing ROOT/LOCKED/token checks run. Compile + all 28 registry tests + 7 concurrency tests green independently re-run by reviewer.
- `LxRegistryInt` untouched; `mutateUnlocked` signature still `RegistryUnlockToken` (SEC-03 owns the `LxTokenInt` migration — correct scope boundary).
- New ctor overloads `(String, boolean, LxSecurityPolicyInt)` and `(String, boolean, RegistryLockState, LxSecurityPolicyInt)`; existing 2-arg/3-arg ctors delegate with `null` policy → `OpenSecurityPolicyModule` default. All 7 main-source call sites (`SecretManagerModule`, `RegistryManagerModule`, `ExecutionManagerModule`, `TerminalModule`, `ModuleManagerModule`, `BuilderRegistry`, `ModuleFactoryRegistry`) use the unchanged arities; no `null`-literal 3-arg call site exists, so no overload ambiguity. Compile under `-Werror` green.
- `RegistryModuleSecurityTest` covers: view identity/stability (`assertSame`), id mapping, state mapping incl. never-`UNPROTECTED`, idempotent transitions, all-ops permit + null-op denial, PROTECT→LOCKED / UNPROTECT denied, root token path preserved, legacy `RegistryLockState` contract intact. 7 tests, all green.
- Style conformance: `ProcessingResult<T>` returns throughout, try/catch `LogStatus.EXCEPTION` wrappers, `// VARIABLES`/`// GETTERS & SETTERS`/section comments, 4-space indent, no lambdas/streams/`var`/`Optional`. Conforms to DP-3510 style.

## Findings

Blocking: none.

Non-blocking observations:

1. `SecurityContractView.requestLock()`/`requestUnlock(Object)`/`requestProtect` run `checkPermission` at the view level AND the delegated public method runs it again (e.g. view `requestLock` checks `LOCK`/null, then `RegistryModule.this.requestLock()` checks `LOCK`/null a second time). Under the open policy this is invisible; under a future restrictive policy the policy's `authorize` is invoked twice per transition. Harmless for SEC-02; SEC-03 should be aware when wiring `TokenAuthorizationPolicyModule` (a denied-then-permitted asymmetry cannot occur since both checks use the same args, but double audit/logging inside a denying-then-permitting policy is possible).
2. `SecurityContractView.requestUnlock(Object)` routes non-`RegistryUnlockToken` credentials to the no-arg `requestUnlock()`, which re-checks permission with `null` authorization. For SEC-02 (open policy, `RegistryUnlockToken` still the only credential) this is correct; SEC-03's `LxTokenInt` migration must revisit this branch — a token credential would currently fall into the no-arg path and its inner `checkPermission(UNLOCK, null)` would see no credential. Flagged for SEC-03, not a SEC-02 defect (plan already schedules `requestUnlock(LxTokenInt)` there).
3. `checkPermission` is `public` on `RegistryModule` itself (in addition to the view). Harmless and arguably useful for SEC-07's `ModuleManagerModule` pattern; noted for consistency.

## Review pass required after fixes

No — approved as-is; observations are informational for downstream steps (SEC-03, SEC-07).

Note: per orchestrator assignment, STATUS.md was not edited by this reviewer; the orchestrator owns the status transition.
