# Review — SEC-01 (implementation, round 1)

- Step: SEC-01 — Create `interfaces/security/` contract package
- Stage: implementation
- Review round: 1
- Date: 2026-12-17
- Verdict: **APPROVED**

## Evidence inspected

- Plan contract source: `plan/core-2-0-stage-1/sections/02-security-token-infra.md` §2 (contract sketches), §4 (step schema), D-SEC-1…D-SEC-10 (rationale).
- Actual diff: `git status` on `dev` — SEC-01 artifacts are all NEW untracked files under `core/src/main/java/io/github/dp3510/core/interfaces/security/` (10 files) and `core/src/test/java/io/github/dp3510/core/interfaces/security/SecurityContractsTest.java` (1 file). No existing file was modified by this step. The working tree contains many other modified/untracked files (registry security adoption, logging pipeline, `security/` impl classes) belonging to sibling steps TOK-*/SEC-02+/RGP — out of scope for this review.
- Read in full: all 10 contract files + `SecurityContractsTest.java`.
- Commands run by reviewer (fresh evidence):
  - `mvn -B -ntp -f core/pom.xml -q compile` → exit 0 (green, despite sibling in-flight work).
  - `mvn -B -ntp -f core/pom.xml test -Dtest='SecurityContractsTest'` → Tests run: 7, Failures: 0, Errors: 0, Skipped: 0; BUILD SUCCESS.

## Signature conformance vs §2 sketches (verified line-by-line)

| Contract | Sketch | File | Result |
|---|---|---|---|
| `ModuleProtectionState` | `UNPROTECTED, LOCKED, UNLOCKED` | `ModuleProtectionState.java:18-37` | exact, incl. order |
| `SecurityOperationKind` | `READ, WRITE, LOCK, UNLOCK, PROTECT, UNPROTECT` | `SecurityOperationKind.java:18-48` | exact, incl. order |
| `SecurityTokenState` | `ACTIVE, REVOKED, EXPIRED` | `SecurityTokenState.java:17-35` | exact, incl. order |
| `LxSecurityPolicyInt` | `getPolicyId()`, `authorize(SecurityOperationKind, LxModuleSecInt, Object) → ProcessingResult<Boolean>` | `LxSecurityPolicyInt.java:31,45-49` | exact |
| `LxModuleSecInt` | 8 methods: `getSecurityId`, `getProtectionState`, `getSecurityPolicy`, `requestLock`, `requestUnlock(Object)`, `requestProtect(Object)`, `requestUnprotect(Object)`, `checkPermission(SecurityOperationKind, Object)` — all `ProcessingResult<…>`/`ProcessingResult<Boolean>` as sketched | `LxModuleSecInt.java:51-131` | exact |
| `LxTokenScopeInt` | `getTargetSecurityId`, `getPermittedOperations → Set<SecurityOperationKind>`, `permits(SecurityOperationKind, String) → boolean` | `LxTokenScopeInt.java:22-39` | exact |
| `LxTokenSecretInt` | `useSecret(TokenSecretAction)`, `clear()`, `isCleared()`; nested `TokenSecretAction.execute(char[]) → void` | `LxTokenSecretInt.java:34-67` | exact — `char[]` action signature confirmed |
| `LxTokenInt` | 8 getters; `getSecret() → LxTokenSecretInt`; NO `String` secret accessor | `LxTokenInt.java:19-67` | exact; `getSecret()` returns `LxTokenSecretInt` only |
| `LxTokenTypeInt` | `getTypeId`, `getMaxActiveTokens → int`, `getSecretLengthChars → int`, `getDefaultTtlMicros → Long`, `isSingleUse`, `validateScope(LxTokenScopeInt) → ProcessingResult<Boolean>`, `authorizeUse(LxTokenInt, SecurityOperationKind, String) → ProcessingResult<Boolean>` | `LxTokenTypeInt.java:28-84` | exact |
| `LxTokenManagerInt` | `registerTokenType`, `requireTokenType`, `issueToken`, `revokeToken`, `revokeTokensForTarget`, `validateToken`, `getTokenState`, `getActiveTokenCount`, `getTokenIds`, `sweepExpiredTokens` | `LxTokenManagerInt.java:43-171` | exact — all 10 sketch methods present with matching signatures |

- No `String` secret anywhere in `LxTokenInt`/`LxTokenSecretInt`: `LxTokenInt.getSecret()` returns `LxTokenSecretInt`; the only secret material channel is `TokenSecretAction.execute(char[])`. Confirmed by full read of both files.
- Style conformance: package `io.github.dp3510.core.interfaces.security` per D-SEC-1; import-header comment sections (`// java`, `// mvn`, `// core`, `// sdk`, `// own`) present; Javadoc block comments on all public members consistent with `interfaces/registry/LxRegistryInt.java` precedent; multi-parameter signatures broken one-per-line with closing `)` on its own line; `public` modifiers on interface members match house precedent.
- Test quality: `SecurityContractsTest` (7 tests) genuinely asserts contract shape — enum `values()` order-pinned via `assertArrayEquals`, `TokenSecretAction.execute` signature checked reflectively (`char[]` param, `void` return), `LxModuleSecInt` method-name set pinned exactly, `LxTokenInt` secret-accessor check, interface-ness of all 7 `Lx*Int` types. Not trivially green.

## Findings

None blocking.

## Non-blocking observations

1. The assignment text said "all 11 methods" for `LxTokenManagerInt`; the §2 sketch and the implementation both have **10** methods. The implementer's "11 new files" counts the 10 contracts + 1 test. No defect — the plan sketch is authoritative and matches.
2. `testLxTokenIntHasNoStringSecret` is a method-name heuristic (rejects `get*Secret*` accessors except `getSecret`); it does not inspect return types. Sufficient for the step's acceptance criteria; deeper secret-safety is delegated to TOK-05's reflection-scan matrix per plan.
3. `testContractsAreInterfaces` omits the nested `LxTokenSecretInt.TokenSecretAction` interface — cosmetic only.
4. Javadoc in `LxTokenSecretInt.java:15` writes `Arrays.fill(secret,'\\0')` which renders as `'\0'` in generated docs — acceptable, matches the plan's literal sketch text.

## Review-pass requirement

No further review pass required for SEC-01. Downstream steps (TOK-01…TOK-05, SEC-02…SEC-06) should be reviewed against these frozen signatures; any signature drift in later steps must be flagged as a regression against this verdict.
