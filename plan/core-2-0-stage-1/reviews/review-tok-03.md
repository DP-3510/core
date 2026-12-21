# Review — TOK-03 (implementation, round 1)

- Step: TOK-03 — `TokenManagerModule`: types, issuance, tracking, limits, expiration
- Stage: implementation
- Review round: 1 (fresh reviewer; prior reviewer died mid-review per STATUS.md agent-loss note)
- Date: 2026-12-17
- Verdict: **APPROVED**

## Evidence inspected

- Plan source: `plan/core-2-0-stage-1/sections/02-security-token-infra.md` §1 D-SEC-4/D-SEC-5/D-SEC-6/D-SEC-7, §2 frozen contracts, §4 TOK-03 spec (~lines 302-313); `reviews/review-sec-01.md` (frozen `LxTokenManagerInt` signatures), `reviews/review-tok-01.md` (observations 1-3 forwarded here), `reviews/review-tok-02.md` (post-lock events, no secret in DETAIL).
- Actual artifacts: `git status` on `dev` — TOK-03 files are NEW untracked inside the untracked `core/src/main/java/io/github/dp3510/core/security/` package: `TokenManagerModule.java` (~741 lines) and `core/src/test/java/io/github/dp3510/core/security/TokenManagerModuleTest.java` (10 `@Test` methods, 453 lines). No existing file modified by this step; no references to `TokenManagerModule` outside `security/` yet (wiring is SEC-04 scope — correct).
- Read in full: `TokenManagerModule.java`, `TokenManagerModuleTest.java`, plus the integration surface it consumes: `TokenModule.java`, `TokenRecordModule.java`, `TokenSecretModule.java`, `TokenScopeModule.java`, `TokenOperation{Event,Kind,EventEmitter}.java`, `registry/RegistryModule.java` (keyed register/get/remove/exists/getRegisteredKeys + lock gating), `core/ModuleManager.java:124-145` (`registerConsumerRegistryStore`), `secrets/SecretManagerModule.java` precedent greps.
- Commands run by reviewer (fresh evidence):
  - `cd core && mvn -q -DskipTests compile` → exit 0 (BUILD SUCCESS) — but see sibling-breakage note below.
  - `cd core && mvn test -Dtest='TokenManagerModuleTest,TokenSecretModuleTest,TokenScopeModuleTest,TokenOperationEventTest'` → **FAILED at main-compile, NOT in TOK-03 code**: `RegistryBootstrapModule.java` references `emitManagementResult(...)` at 15 call sites but the helper is defined nowhere — sibling step CORE-3/SEC-07 died mid-edit (STATUS.md agent-loss note; file mtime stale ~10 min). Retried once after ~35s per protocol — still broken. This is outside TOK-03's touch domain.
  - **Isolated verification instead** (evidence produced by reviewer): compiled all `security/*.java` fresh with `javac -cp target/classes` → clean; compiled the 4 test classes against JUnit 5.12.2 jars → clean; ran all 4 test classes via a `junit-platform-launcher` runner against `target/classes` + fresh classes → **29 tests found, 29 successful, 0 failed** (includes TokenManagerModuleTest 10/10). Matches the implementer's 10/10 + 29/29 claim.

## Conformance vs TOK-03 spec and frozen contracts

| Requirement | Implementation | Result |
|---|---|---|
| `implements LxTokenManagerInt` — all 10 frozen methods | `TokenManagerModule.java:49,83-359`; every method `@Override`, compiled clean against SEC-01-frozen interfaces | exact |
| `TOKEN_STORE = RegistryModule("core-token-registry", false)` non-root + `TOKEN_LOCK` + `TOKEN_TYPES` | `:52-66` — dedicated non-root store, single monitor, `HashMap` types | exact (D-SEC-5) |
| Lazy `ensureRegistryStoreRegistered()` via `ModuleManager.registerConsumerRegistryStore` | `:620-622`, called before every locked section (`:151,231,273,316,346,378`) — never inside `TOKEN_LOCK` | exact SecretManagerModule precedent |
| `registerTokenType`/`requireTokenType` + `TOKEN_TYPE_REGISTERED` post-lock | `:83-133`; deferred filled inside lock, `toOperationResult` emits after release (`:103`); duplicate → WARNING reject | verified |
| `issueToken` atomic under `TOKEN_LOCK`: type → validateScope → lazy sweep → limit → id → generate → record → insert → handle | `issueTokenLocked` `:401-516` runs wholly inside `synchronized(TOKEN_LOCK)` (`:153-155`) | verified |
| Limit counts ACTIVE non-expired only, check-and-insert atomic | `countActiveTokensLocked` `:546-569` filters `state==ACTIVE && !isTimeExpired`, inside same lock hold as insert | verified |
| Compensating cleanup → zero residue on any post-insert failure | store-rejected → `record.wipeSecret()` (`:476`); handle-build-fail → `TOKEN_STORE.remove` + `wipeSecret` (`:509-510`); manager transients wiped at `:469` and `:503`; pre-insert failures generate no record | verified by code audit + `testFailedIssuanceLeavesNoPartialToken` |
| Lazy expiry transitions (state flip + master wipe under lock, audit post-lock) | `sweepExpiredLocked` `:523-542` shared by issue/getTokenState/getTokenIds/sweep; `getTokenState` single-record transition `:240-247` | verified |
| `peekState` leaf-lock only, no deadlock | `:371-394` — no `TOKEN_LOCK`; only `TOKEN_STORE.get` (MUTATION_LOCK leaf) + `registerConsumerRegistryStore` (store intrinsic monitor, `ModuleManager.java:135`); registry never calls upward → no lock cycle | verified |
| `validateToken`/`revokeToken`/`revokeTokensForTarget` stubs for TOK-04 | `:174-216` — unconditional `ProcessingResult.error`, fail-closed, cannot permit | verified |
| Events post-lock, no secret in DETAIL | all emissions after monitor release or on monitor-free paths; DETAIL values are static reason codes (`unknown-type`, `limit-reached`, `lazy`, `sweep`, …) — identifiers/outcomes only | verified |
| Style: ProcessingResult everywhere, try/catch, UPPER_SNAKE, section comments, no lambdas/streams/`var` | full read — conforms; `currentTimeMicros()=currentTimeMillis()*1000` matches `RegistryModule.java:1338` precedent; enhanced-for over `getRegisteredKeys()` matches `SecretManagerModule.java:216` | conforms |

## Secret-path audit (security-critical)

- Secret lifecycle per issuance: `TokenSecretModule.generate` → `char[]` (`:446`) → record ctor defensive-copies (`TokenRecordModule.java:53`) → manager transient wiped `:469` → keyed insert `:474` → `record.copySecret()` → `TokenSecretModule` copies again → `handleSecret` wiped in `finally` `:503`. Retained copies: record master + handle copy = exactly the D-SEC-4 two-copy design; every transient `char[]` is zeroed on every path including exceptions.
- TOK-01 forwarded observations resolved: obs 2 (wipe `copySecret()` transient) → `:503` finally-fill; obs 3 (zero-length generate = failure) → `:447` reject before record construction.
- No `String` secret anywhere on this path; event payload/message/DETAIL carry only public identifiers (`tokenId`, `typeId`, `owner`) — permitted per TOK-02 precedent.
- Failed-issuance residue: store-rejected path leaves the unstored record's master wiped and transient arrays zeroed; `testExpiredSecretIsWipedOnTransition` proves the wipe is observable on the live record array.

## Findings

None blocking.

## Non-blocking observations

1. **D-SEC-6 manager-wide cap absent.** §1 D-SEC-6 specifies "an optional manager-wide cap (ctor arg, default constant)" alongside the per-type limit; `TokenManagerModule` has only a no-arg ctor and no cap field. Adjudication: ACCEPTABLE for this step — the word "optional" is explicit, the TOK-03 goal/acceptance mention only the per-type limit, and no frozen contract or later step (TOK-04/SEC-04) currently owns the cap. Flagged for the orchestrator: decide whether to fold the cap into TOK-04 or SEC-04 wiring, or record an explicit deferral — otherwise the D-SEC-6 sentence is silently dropped.
2. **Ordering deviation accepted.** Plan text implies "record insert → secret generation"; implementer does generate → record → insert because `TokenRecordModule.SECRET` is `final` and ctor-copied — secret must exist before record construction. This is the only ordering consistent with the immutable-record design and gives strictly stronger failure coverage (secret-gen failure happens before any store mutation). No acceptance criterion violated.
3. `registerTokenType` evaluates `type.getTypeId()` at `:87` **outside** the try block — a pathological `LxTokenTypeInt` whose getter throws would escape uncaught, violating the never-throw rule in theory. Contract getters are trivial; cosmetic.
4. Residual edge: an `Error` (not `Exception`) between successful `TOKEN_STORE.register` (`:474`) and `deferred.complete` (`:515`) would leave an ACTIVE record with a failure audit and no compensating cleanup. No `Exception`-typed path exists there (`TokenSecretModule` ctor swallows its own exceptions); house style never catches `Error` anywhere. Theoretical only.
5. `peekState` calls `ensureRegistryStoreRegistered()` on every `getState()` read — after registration it still enters `synchronized(store)` + `getRegistry` per call (`ModuleManager.java:135-139`). Cheap and deadlock-free; noted for TOK-05 perf awareness only.
6. `getRegistryStore()` exposes the live store with a documented dangerous-use contract — required by the failed-issuance test; consistent with `SecretManagerModule` precedent.

## Verification caveat for the orchestrator

Full-module `mvn test` is currently **blocked by sibling step CORE-3** (`RegistryBootstrapModule.emitManagementResult` undefined — mid-edit agent loss, unrelated to TOK-03). TOK-03's own evidence is solid via the isolated javac+JUnit run (29/29 green), but SEC-06's full `clean verify` must wait for the CORE-3/SEC-07 repair. The earlier `mvn -q -DskipTests compile` exit 0 reflected a pre-edit snapshot; do not cite it as current-tree proof.

## Review-pass requirement

No further review pass required for TOK-03. TOK-04 reviewer should re-check: `secretForValidation()` confinement to the constant-time compare inside `TOKEN_LOCK` (TOK-01 obs 1), validate/revoke linearization under the same monitor, and single-use consume wiping both secret copies.
