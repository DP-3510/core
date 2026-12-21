# Review — TOK-01 (implementation, round 1)

- Step: TOK-01 — Token value objects and secret holder (`security/`)
- Stage: implementation
- Review round: 1
- Date: 2026-12-17
- Verdict: **APPROVED**

## Evidence inspected

- Plan source: `plan/core-2-0-stage-1/sections/02-security-token-infra.md` §1 D-SEC-4 (secret semantics), §2 (frozen contracts), §4 TOK-01 spec (~lines 276-287); frozen signatures per `plan/core-2-0-stage-1/reviews/review-sec-01.md`.
- Actual artifacts: `git status` on `dev` — TOK-01 files are all NEW untracked: `core/src/main/java/io/github/dp3510/core/security/{TokenSecretModule,TokenScopeModule,TokenModule,TokenRecordModule}.java` and `core/src/test/java/io/github/dp3510/core/security/{TokenSecretModuleTest,TokenScopeModuleTest}.java`. No existing file modified by this step. Other untracked `security/` files (`TokenOperationEvent*`, `OpenSecurityPolicyModule`) belong to TOK-02/SEC-02 — out of scope.
- Read in full: all 4 impl classes, both test classes, and the frozen contracts `LxTokenSecretInt.java`, `LxTokenScopeInt.java`, `LxTokenInt.java`.
- Style references: `/home/main/.codex/skills/dp3510-java-style/SKILL.md`, `/home/main/.codex/skills/dp3510-coding-concepts/SKILL.md`; import-header/section-comment precedent checked against `secrets/SecretManagerModule.java`, `security/TokenOperationEvent.java`, `security/OpenSecurityPolicyModule.java`.
- Commands run by reviewer (fresh evidence):
  - `mvn -B -ntp -f core/pom.xml -q compile` → exit 0 (BUILD SUCCESS).
  - `mvn -B -ntp -f core/pom.xml test -Dtest='TokenSecretModuleTest,TokenScopeModuleTest'` → Tests run: 12, Failures: 0, Errors: 0, Skipped: 0; BUILD SUCCESS. Matches implementer claim (9 + 3 = 12).

## Contract conformance vs frozen SEC-01 signatures (verified)

| Contract | Implementation | Result |
|---|---|---|
| `LxTokenSecretInt.useSecret(TokenSecretAction)`, `clear()`, `isCleared()` | `TokenSecretModule.java:62-114`, all `@Override` | exact |
| `LxTokenScopeInt.getTargetSecurityId`, `getPermittedOperations`, `permits(SecurityOperationKind, String)` | `TokenScopeModule.java:51-78`, all `@Override` | exact |
| `LxTokenInt` 8 getters incl. `getSecret() → LxTokenSecretInt` (no `String` secret accessor) | `TokenModule.java:63-102`, all `@Override` | exact |

## Secret-path audit (security-critical, verified line-by-line)

- **No `String` secret anywhere**: `TokenSecretModule.SECRET` is `private final char[]` (`:29`); `generate` returns `char[]` only (`:123-138`); `SECRET_ALPHABET` is a static `char[]` constant built once from a literal — alphabet, not secret material. `TokenRecordModule.SECRET` is `char[]` (`:30`); `TokenModule` holds secret only inside `TokenSecretModule`. Test `testNoStringFieldHoldsSecretMaterial` + `testTokenModuleAndRecordHoldNoStringSecret` reflection-scan all three classes.
- **Defensive copy-in**: `TokenSecretModule` ctor `Arrays.copyOf` (`:44`); `TokenRecordModule` ctor `Arrays.copyOf` (`:53`); `TokenScopeModule` copies op set into `LinkedHashSet` + `unmodifiableSet` (`:39`).
- **`useSecret` copy + finally-zero on ALL exits**: copy taken under `synchronized(this.SECRET)` with `CLEARED` re-check inside the same monitor (`:70-79`); `action.execute` outside the monitor; `finally { Arrays.fill(secretCopy, '\0'); }` (`:84-86`) covers normal return AND action throw (verified by `testUseSecretZeroesCopyEvenWhenActionThrows`). Post-clear `useSecret` is a no-op (`:75-76`, verified).
- **`clear()` idempotent + thread-safe**: fill-then-flag both inside `synchronized(this.SECRET)` (`:96-104`); `CLEARED` is `volatile` (`:30`); early-return on already-cleared makes it idempotent. Copy-vs-wipe race is closed because both critical sections share the `SECRET` array monitor.
- **`constantTimeEquals`**: `left == right` fast-path only for identical reference; null checks before scan; loop always runs `max(left.length, right.length)` with `\0` padding past the shorter array; length difference folded via `left.length ^ right.length` into `difference` (`:154-160`). No content- or length-based early exit; timing depends only on array lengths (public/known). Returns `false` on exception — safe direction.
- **`generate`**: `SecureRandom` over char alphabet, index-based fill, `char[]` returned directly — no `String` is ever constructed for the secret (`:127-132`).
- **`TokenModule.getState()` seam**: `TokenStateSource.peekState(String) → SecurityTokenState` returns the enum directly — no `ProcessingResult` construction, no log emission per read; only the exception path logs (`:86-89`). Cached `volatile STATE` fallback confirmed. Seam is a package-private nested interface (`:126-131`); TOK-03 must implement it — documented design note, acceptable.
- **Encapsulation**: `TokenModule` and `TokenRecordModule` constructors are package-private (`TokenModule.java:39`, `TokenRecordModule.java:36`); all secret accessors (`copySecret`, `secretForValidation`, `wipeSecret`, `setState`, `clearSecret`, `generate`, `constantTimeEquals`) are package-private — the raw `char[]` cannot escape `io.github.dp3510.core.security` through the public surface. `getSecret()` exposes only `LxTokenSecretInt`.
- **Style**: 4-space indent, `catch`/`else` on new line, one-param-per-line signatures, UPPER_SNAKE constants/fields, `// VARIABLES → CONSTRUCTORS → GETTERS & SETTERS → VALIDATORS → IMPL/OTHER/TOOLS` section order, import headers `// java // mvn // own` matching impl-file precedent (`SecretManagerModule.java`, `TokenOperationEvent.java` — impl files omit empty `// core // sdk` sections), no lambdas/streams/`var`/`Optional`/enhanced-for/Javadoc in production code, anonymous classes in tests. Every method body try/catch-wrapped with `ProcessingResult.error` logging per house rules.

## Acceptance criteria (plan §4 TOK-01)

- `test -Dtest='TokenSecretModuleTest,TokenScopeModuleTest'` green — **verified by reviewer: 12/12 pass**.
- Coverage confirmed: copy isolation (tests 1-2), finally-fill incl. exception path (test 3), clear idempotence + post-clear no-op (test 4), `constantTimeEquals` true/false/both length-mismatch directions/null cases (test 6), `generate` length + alphabet + default fallback (test 7), reflection no-`String`-secret scan (tests 8-9). All mandated cases present and non-trivial.

## Findings

None blocking.

## Non-blocking observations

1. `TokenRecordModule.secretForValidation()` (`:88-90`) returns the LIVE master `char[]`, not a copy — required for the constant-time compare, and package-private so it cannot escape the package, but TOK-04 must confine its use to the compare inside `TOKEN_LOCK` and must not retain it. Flagged for the TOK-04 reviewer.
2. `TokenRecordModule.copySecret()` hands the manager a fresh copy which `TokenModule`'s ctor passes into `TokenSecretModule`, which defensively copies AGAIN — leaving one transient unwiped intermediate `char[]` per issuance. By design the manager owns wiping its array after handle construction; TOK-03 should `Arrays.fill` the `copySecret()` result after building the `TokenModule` to keep "minimized+cleared copies" tight. Flagged for TOK-03.
3. `TokenSecretModule.generate` failure path returns `new char[0]` (`:136`) — TOK-03 should treat a zero-length result as issuance failure rather than minting an empty-secret token.
4. `useSecret` silently returns on null `action` (`:66-67`) without logging — cosmetic; contract does not specify.
5. Section-comment inconsistency: `TokenSecretModule` places interface impls under `// IMPL` while `TokenScopeModule`/`TokenModule` use `// OTHER` — both are permitted sections; cosmetic only.
6. `TokenScopeModule`/`TokenSecretModule` constructors log errors for null args but still construct a safe degenerate object (empty op set / cleared holder) — consistent with ctor-can't-return-`ProcessingResult` house rules; tests pin the safe-degenerate behavior.

## Review-pass requirement

No further review pass required for TOK-01. TOK-03/TOK-04 reviewers should re-check observations 1-3 at their integration points.
