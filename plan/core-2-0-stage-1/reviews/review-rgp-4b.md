# Review — RGP-4b (root protection policy wiring + token validation tests)

- Step: RGP-4b — Universal token validation inside mutateUnlocked / production root policy
- Stage: implementation (section 03, audit §4.3.7/§4.4)
- Review round: 1
- Date: 2026-12-17
- Reviewer: independent subagent review

## Verdict: APPROVED

## Evidence inspected

### Production code

- `core/src/main/java/io/github/dp3510/core/security/RootRegistrySecurityPolicyModule.java` (new, 118 lines) — read in full.
- `core/src/main/java/io/github/dp3510/core/registry/RegistryManagerModule.java:299-318` — `createWithRootRegistry` now builds `new RegistryModule(rootRegistryId, true, new RootRegistrySecurityPolicyModule())`.
- `core/src/main/java/io/github/dp3510/core/core/RegistryBootstrapModule.java:70-165,193-289,312-409` — sole production consumer: `processing()` → `createWithRootRegistry(ROOT_REGISTRY_ID)`; `completeBootstrap()` → `selectProtectionMode` → `rootRegistry.requestLock()` (null credential, LOCK) → `completeBootstrap()`; `issueRootUnlockToken()` gated by `isRootTokenIssuancePermitted()`.
- `core/src/main/java/io/github/dp3510/core/registry/RegistryModule.java` — `checkPermission:228-243`, `requestUnlock():254-274`, `requestUnlock(LxTokenInt):285-307`, `requestLock():310-327`, `mutateUnlocked:340-363`, `applyUnlockedBatch:885-963`, `isUnlockTokenApplicable:1051-1064`, `isTokenApplicableToRegistry:1070-1082`, `IN_PRIVILEGED_BATCH` guards at `:1093,1140,1181,1233,1278,1316`, `applySeedBatch:814-830`, `clearForTests:837-848`, `SecurityContractView:1484-1626`.
- `core/src/main/java/io/github/dp3510/core/security/TokenAuthorizationPolicyModule.java` — delegated validate path (`validateToken` unwrapped, exactly one token audit outcome).
- `core/src/main/java/io/github/dp3510/core/security/OpenSecurityPolicyModule.java`, `interfaces/security/SecurityOperationKind.java`.
- Construction-path audit: `grep "new RegistryModule(" core/src/main` — the ONLY root-flagged construction in production is `RegistryManagerModule.java:307`; every other `new RegistryModule(..., false)` is non-root. `RegistryBootstrapModule.processing():76` is the only caller of `createWithRootRegistry`. No other production path can install a root registry (post-COMPLETED root registration is rejected by `applyRegisterRegistry:332-343`; a second root is always rejected `:338-342`).

### Tests

- `core/src/test/java/io/github/dp3510/core/registry/RootProtectionTokenTest.java` (new, 6 tests) — read in full.
- `RegistryTokenAuthorizationTest.issueSeededRegistryToken:68-87` — widened to arbitrary `targetSecurityId`, UNLOCK+WRITE scope on `registry-unlock` type.
- `RegistryManagerModuleTest:125-135` — untokened `requestUnlock()` now asserts `LogStatus.SECURITY` denial at the policy layer.

### Verification commands run by this reviewer (all from `core/`, serial, no `mvn clean`)

| command | result |
|---|---|
| `mvn -B -ntp test -Dtest='RegistryProtectionTest,RegistryOperationEventTest,RegistryTokenAuthorizationTest,RootProtectionTokenTest,RegistryManagerModuleTest,RegistryModuleSecurityTest'` | BUILD SUCCESS — 45 tests, 0 failures |
| `mvn -B -ntp test -Pconcurrency-tests -Dtest='RegistryConcurrencyTest,RootProtectionTokenTest'` | BUILD SUCCESS — 13 tests, 0 failures (RootProtectionTokenTest 6/6 incl. `@Tag("concurrency")` linearization test; profile correctly re-includes the concurrency tag — pom.xml:451-456) |
| `mvn -B -ntp test -Pintegration-tests -Dtest='RegistryBootstrapModuleTest,RegistryBootstrapProtectionModeTest,RootProtectionModeLatchTest'` | BUILD SUCCESS — 28 tests, 0 failures |
| `mvn -B -ntp -DskipTests compile test-compile` | BUILD SUCCESS |
| `mvn -B -ntp test -Dtest='RegistryModuleTest,RegistryBootstrapModuleTest'` (extra, modified files) | BUILD SUCCESS — 11 tests, 0 failures |

JCStress 748/748 and japicmp additions-only are implementer-reported evidence; not re-run (expensive / baseline-gated). Compile cleanliness confirmed independently.

## Adversarial analysis

### Credential bypass surface — none found

`RootRegistrySecurityPolicyModule.authorize` decision tree:

- `operation == null` or target without security id → ERROR denial (fail closed).
- `authorization instanceof LxTokenInt` → delegated unwrapped to `TokenAuthorizationPolicyModule` → `LxTokenManagerInt.validateToken` (record exists, ACTIVE/not-expired, scope permits (op, target id), type `authorizeUse`, constant-time secret). Exactly one `TOKEN_VALIDATED`/`TOKEN_VALIDATION_DENIED` per decision; the gated op emits its own outcome on top.
- `authorization == null` → permitted ONLY for `SecurityOperationKind.LOCK` (quiet `successWithoutOutput`), denied SECURITY for UNLOCK/WRITE/PROTECT/UNPROTECT/READ. Matches D-SEC-3: `requestLock()` always passes null (`RegistryModule.java:312`) and locking only restricts; `RegistryBootstrapModule.completeBootstrap():259` keeps working.
- non-null non-token credential → SECURITY denial outright.

No credential type reaches the mutation path without passing `validateToken`. `isUnlockTokenApplicable`/`isTokenApplicableToRegistry` (`RegistryModule.java:1051-1082`) is only a secondary structural scope check under `MUTATION_LOCK` — it cannot authorize anything the policy denied, and it cannot resurrect a revoked/expired/foreign token because the authoritative check already ran.

### Exactly-once audit — confirmed

Token path returns the manager's `ProcessingResult` unwrapped (no double-wrap). The null-LOCK permit is `successWithoutOutput` so `requestLock` emits exactly one `REQUEST_LOCK` event. Denial paths emit the policy's own `ProcessingResult.error` plus the gated op's single denial event — same shape as the SEC-03 `TokenAuthorizationPolicyModule` precedent; `RootProtectionTokenTest.testFailedValidationEmitsExactlyOneDenialEventAndNoPartialStructure` asserts exactly 1 `MUTATION_BATCH` + exactly 1 `TOKEN_VALIDATION_DENIED` for a revoked-token batch.

### Batch semantics — sound

`mutateUnlocked` validates once via `checkPermission(WRITE, token)` before `MUTATION_LOCK`, then `applyUnlockedBatch` re-checks scope structurally under the lock. One token authorizes one batch (all-or-nothing), never re-validated per op — correct: the batch IS the single privileged operation. A token cannot be "consumed twice" because `registry-unlock` type is `isSingleUse()=false` (reusable credential, matching retired `RegistryUnlockToken` semantics) and each `mutateUnlocked`/`requestUnlock` call runs its own `validateToken`.

Revocation linearization (D3-4): `validateToken` commits under `TOKEN_LOCK`; a validation that completes before `revokeToken` commits is legal authorized-before-revocation; anything after denies. The window between `checkPermission` (pre-`MUTATION_LOCK`) and `applyUnlockedBatch` does NOT re-validate, so a revoke landing in that gap still lets the batch run — this is exactly the spec's legal case ("token check ran before the revoke commits"), not a hole.

### IN_PRIVILEGED_BATCH — correct

Set at `RegistryModule.java:913` only after both token gates pass, cleared in `finally` at `:961` on every exit (success, op rejection, rollback, throwable). All six `apply*` mutation bodies reject `ROOT && !IN_PRIVILEGED_BATCH` before the `LOCK_STATE` check (`:1093,1140,1181,1233,1278,1316`). `applySeedBatch` passes null token → rejected on root at `:890`. `clearForTests` remains the documented test-only escape (accepted limitation, spec §5 item 5 / open question 3). `lockIfUnlocked` only transitions UNLOCKED→LOCKED (restrictive).

### Wiring — O-1/O-2 closure verified

- **O-1 CLOSED:** the production root is built exclusively by `createWithRootRegistry` (sole caller `RegistryBootstrapModule.processing():76`), which now injects `RootRegistrySecurityPolicyModule`. `TokenAuthorizationPolicyModule` is no longer test-only in production — it is the delegated engine of the root policy. A forged `LxTokenInt` can no longer satisfy root authorization because `validateToken` requires a real issued record + secret match.
- **O-2 CLOSED:** null credential is permitted only for LOCK inside the new policy; `completeBootstrap`'s `rootRegistry.requestLock()` (`RegistryBootstrapModule.java:259`) and all `requestLock()` callers pass null and succeed (proven by green `RegistryBootstrapModuleTest`/`RootProtectionModeLatchTest` — 28 integration tests). Every other null/non-token credential is denied at the policy layer with `LogStatus.SECURITY`.

### Test quality — real, not trivially passing

- `testValidTokenAuthorizesProductionRootMutation` — end-to-end legitimate path on the factory-built root.
- `testRevokedTokenRejectedOnProductionRoot` — revoke then BOTH `requestUnlock(token)` and `mutateUnlocked` denied; zero entries; LOCKED preserved.
- `testExpiredTokenRejectedOnProductionRoot` — deterministic negative-TTL record, asserts lazy-expiry transition to `EXPIRED`.
- `testForeignScopeTokenRejectedOnProductionRoot` — foreign-target credential AND right-target/wrong-operation (UNLOCK-only scope vs WRITE batch) both denied.
- `testFailedValidationEmitsExactlyOneDenialEventAndNoPartialStructure` — interceptor capture asserts exactly-once event counts and untouched structure.
- `testConcurrentRevokeVersusMutateLinearizes` (`@Tag("concurrency")`) — 50 rounds, `CountDownLatch` start gate (no sleeps), 60s-bounded joins with `isAlive` assertions, both legal outcomes asserted atomically (all-3-entries XOR zero-entries), final state `REVOKED`+`LOCKED`. Deterministic in structure; distribution intentionally unasserted per D-SEC-6.

## Deviations adjudicated (all acceptable)

1. **Null-UNLOCK denied at policy layer** (SECURITY) instead of reaching the structural WARNING gate (`RegistryModule.java:261` "root-unlock-requires-token" is now unreachable for the production policy). Fail-closed, earlier denial, correct severity for a missing credential — accepted. The structural WARNING remains as second layer for open-policy roots.
2. **Wiring inside `createWithRootRegistry`** rather than `RegistryBootstrapModule`/`CoreStarterModule` — the factory is the single production construction point, so this is equivalent coverage with a smaller blast radius; documented in the factory javadoc-style comment (`RegistryManagerModule.java:289-298`). Accepted.
3. **Open-policy default for direct `new RegistryModule(id, true)`** — the 2/3-arg constructors still default to `OpenSecurityPolicyModule`; root entry mutations still require an `LxTokenInt`-shaped scope via `isUnlockTokenApplicable`, but `validateToken` is bypassed. This is the acknowledged impl-cast trust boundary (same model as `storeFixedRootModule`/`selectProtectionMode`). During IN_PROGRESS a composition-root caller could register a self-built open-policy root — but that would make `createWithRootRegistry` fail ("root already registered") and bootstrap fails closed; post-COMPLETED root registration is impossible. Non-blocking observation O-b below.

## Findings

### Blocking

None.

### Non-blocking observations

- **O-b (residual, accepted):** direct construction `new RegistryModule(id, true)` keeps the open policy; a caller inside the impl-cast trust boundary during the IN_PROGRESS bootstrap window could install a non-token-validated root. Mitigated by fail-closed bootstrap ordering and the post-COMPLETED registration gate; consistent with the documented trust model. No action required for this step.
- **O-c:** `SecurityContractView.requestUnlock(nonTokenCredential)` on the production root is denied at `checkPermission` before the fallback path — correct; the fallback `requestUnlock()` re-check (`RegistryModule.java:1543`) can never authorize on the root policy because the inner null-credential UNLOCK check is denied. Verified by inspection.
- Implementer's "31+13+28+67" test-count claim does not map literally to my runs (45/13/28/11 across the same classes) — counts differ by grouping, all green; immaterial.

## SEC-03 mandated findings — closure status

- **O-1 (must-close): CLOSED** — production root carries `RootRegistrySecurityPolicyModule`; `validateToken` pipeline is live on the only production root.
- **O-2 (design risk): CLOSED** — null credential permitted only for LOCK; `completeBootstrap` lock path verified green; all other null/non-token credentials denied SECURITY.

## Re-review required?

No. Step is approved as implemented.
