# Review — TOK-04 (implementation, round 1)

- Step: TOK-04 — `TokenManagerModule`: validation, revocation, single-use, concurrency hardening
- Stage: implementation
- Review round: 1
- Date: 2026-12-17
- Verdict: **APPROVED**

## Evidence inspected

- Plan source: `plan/core-2-0-stage-1/sections/02-security-token-infra.md` §1 D-SEC-4/D-SEC-6/D-SEC-7, §2 contract sketches + impl map, §4 TOK-04 spec (lines 315-326); `reviews/review-tok-03.md` (forwarded checks: `secretForValidation()` confinement, validate/revoke linearization, single-use dual wipe), `reviews/review-tok-01.md`, `reviews/review-sec-01.md` (frozen `LxTokenManagerInt` — 10 methods, unchanged).
- Actual artifacts (all inside untracked `core/src/main|test/java/io/github/dp3510/core/security/`): `TokenManagerModule.java` (1204 lines, mtime 18:19 — TOK-04 delta on the TOK-03 file), `TokenManagerModuleValidationTest.java` (new, 10 `@Test`, 555 lines), `TokenManagerModuleTest.java` (mtime 18:19 — one test updated). No other file carries a TOK-04 mtime; `interfaces/security/LxTokenManagerInt.java` confirmed unmodified (10-method frozen surface, no `registerPrivilegedRevoker`).
- Read in full: `TokenManagerModule.java`, `TokenManagerModuleValidationTest.java`, `TokenManagerModuleTest.java`, plus the secret-path collaborators `TokenRecordModule.java`, `TokenSecretModule.java`, `TokenModule.java`, `TokenOperationKind.java`.
- Commands run by reviewer (fresh evidence):
  - `cd core && mvn -q -DskipTests compile` → exit 0 (BUILD SUCCESS).
  - `cd core && mvn test -Dtest='TokenManagerModuleValidationTest,TokenManagerModuleTest'` → **Tests run: 20, Failures: 0, Errors: 0** — BUILD SUCCESS. Matches the implementer's 20/20 claim (10 new validation tests + 10 migrated manager tests).

## Conformance vs TOK-04 spec

| Requirement | Implementation | Result |
|---|---|---|
| `validateToken` full pipeline: exists → ACTIVE+lazy-expiry → scope.permits → type lookup → authorizeUse → constant-time char[] match → single-use consume, all under `TOKEN_LOCK` | `validateToken` `:298-343` (arg gates + `synchronized(TOKEN_LOCK)` `:325`); `validateTokenLocked` `:737-835` in exact spec order: record get `:747` → lazy-expiry+state gate `:761-772` → RECORD scope `scope.permits` `:776-780` → `TOKEN_TYPES.get` `:782` → `type.authorizeUse` `:789` (null ⇒ fail-closed `:790`) → `useSecret`→`constantTimeEquals(record.secretForValidation(), copy)` `:802-813` → single-use `ACTIVE→REVOKED`+`wipeSecret`+handle `clearSecret` `:826-832` | exact |
| Secret confinement (TOK-03 forwarded check) | Live master array reachable only via package-private `TokenRecordModule.secretForValidation()` (`TokenRecordModule.java:88-90`), invoked solely inside the `useSecret` action within the `TOKEN_LOCK` hold; the presented handle's proof material enters compare only as `useSecret`'s private copy (`TokenSecretModule.java:69-86`, zeroed in finally); no `String` created, nothing retained/logged — denial messages carry ids/types/ops only | verified |
| Fail-closed type policy | `authorizeUse` null result or `!getSuccess()` ⇒ `type-policy-denied` rejection (`:790-794`); unknown/missing type ⇒ `unknown-type` reject (`:783-786`); null/cleared handle secret ⇒ `secretMatched` stays false ⇒ `secret-mismatch` SECURITY deny (`:802-817`) | verified |
| Single-use consume = revocation with detail, wipes both copies | Record `setState(REVOKED)`+`wipeSecret()` inside same lock hold as authorization (`:827-828`); handle-side `((TokenModule) token).clearSecret()` `:830-831`; `TOKEN_CONSUMED` event emitted post-lock via `emitConsumedTokenEvents` `:974-1004` with `stateOnSuccess→REVOKED` | verified (see obs 1) |
| `revokeToken` owner-or-privileged, SECURITY denial for stranger | `revokeTokenLocked` `:649-687`: lazy sweep first, unknown/not-active rejects, `isRevokerPermitted` `:1046-1063` (owner equality OR `PRIVILEGED_REVOKERS.contains`), denial is `LogStatus.SECURITY`/`"Access denied."`/`"revoker-not-permitted"` `:679`; success = `ACTIVE→REVOKED`+`wipeSecret` `:683-684` — the D-SEC-6 linearization point | verified |
| `revokeTokensForTarget` bulk semantics | `revokeTokensForTargetLocked` `:694-730`: per-record owner/privileged filtering inside `TOKEN_LOCK`; `bulk.matched` counts all ACTIVE target-bound records so stranger-with-nothing-to-revoke ⇒ `bulk.denied` ⇒ SECURITY `"Access denied."` event `:258-276`; success path returns count message; one `TOKEN_REVOKED` event per revoked record post-lock `emitRevokedTokenEvents` `:938-969` | verified (see obs 4) |
| Events post-lock, T-0002, no secrets | All emissions after `synchronized` release or on monitor-free reject paths: `emitExpiredTokenEvents`/`emitConsumedTokenEvents`/`toOperationResult`/`failTokenOperation` at `:211,255-256,332-336,378,458,479`; `AuditContext` carries only public identifiers filled from the authoritative record (`:668-671,755-756`); DETAIL values are static codes | verified |
| `registerPrivilegedRevoker` impl-only, abuse-resistant | `:1013-1040` — public on the concrete class only (confirmed absent from frozen `LxTokenManagerInt` and zero other callers); registration linearized under `TOKEN_LOCK`, idempotent, rejects null/empty; consistent with the D-SEC-3 cast-to-impl privilege boundary | verified (see obs 2) |
| Acceptance test coverage | `TokenManagerModuleValidationTest` 10 tests cover: success+repeatable, wrong-target, wrong-op, revoked/expired/unknown denial, forged-handle secret mismatch (SECURITY status + `secret-mismatch` detail), type-policy denial, single-use consume+replay denial+handle wipe, owner-vs-stranger-vs-privileged revoke, revoke-releases-slot, bulk rules, bad args | complete |
| Style | `ProcessingResult<T>` everywhere, try/catch+`LogStatus.EXCEPTION`, UPPER_SNAKE, section comments, anonymous `TokenSecretAction` class (no lambda), indexed loops, no `var`/streams/`Optional` | conforms |

## Deviation adjudication

1. **`registerPrivilegedRevoker` impl-only addition — ACCEPTED.** The frozen `LxTokenManagerInt` contract (§2, SEC-01) has no privileged-revoker registration method, yet D-SEC-6 requires "a registered privileged revoker string (composition root)". An impl-only method is the only way to satisfy the contract without reopening the frozen interface; it mirrors the `RegistryUnlockToken`/impl-cast privilege-boundary precedent. Cannot be abused through the public contract — callers must hold the concrete `TokenManagerModule` (same trust domain as `getRegistryStore()`).
2. **Bulk-revoke semantics choice — ACCEPTED.** Plan specifies only "revocation with owner-or-privileged rules"; per-record filtering with deny-only-when-nothing-revoked is a coherent reading, distinguishes "nothing to revoke" (success no-op) from "stranger denied" (SECURITY), and is pinned by `testRevokeTokensForTargetBulkRules` + the stranger case in `testRevokeTokenOwnerVersusStrangerAndPrivileged`.
3. **`TokenManagerModuleTest` touched — ACCEPTED, minimal.** Exactly one test changed: `testValidateAndRevokeRejectInvalidInput` (`:340-350`) previously asserted the TOK-03 unconditional-error stubs; it now asserts the real contract — null-token validation denied, unknown-id revoke denied, empty-target bulk revoke succeeds as no-op. Necessary consequence of replacing stubs; no other TOK-03 test weakened (all 10 still assert their original behavior).

## Findings

None blocking.

## Non-blocking observations

1. **`TOKEN_VALIDATED` event state for single-use success reports `ACTIVE`** — `toOperationResult` derives state via `TokenOperationKind.stateOnSuccess` (`TokenOperationKind.java:44-45`), which maps `TOKEN_VALIDATED→ACTIVE` even though the record was just consumed to `REVOKED`. The companion `TOKEN_CONSUMED` event correctly carries `REVOKED`, so audit consumers see both facts; cosmetic ordering/state nit only.
2. **`registerPrivilegedRevoker` has no audit event and no unregister path** — registration is a silent `ProcessingResult` success. Acceptable for stage 1 (composition-root-only caller), but SEC-04/05 wiring should decide who may call it and whether an audit kind is wanted later.
3. **`type.authorizeUse` receives the unverified presented handle** (`:789`) — signature is contract-fixed (SEC-01), and record state/scope are already gated before this point, but a type policy that trusts handle-supplied fields (e.g. `getOwner()`) sees attacker-controlled values on a forged handle. Type implementers should treat the handle as untrusted until the secret compare passes; worth a doc note in DOC-01.
4. **Bulk revoke partial-permission semantics**: a revoker owning ≥1 ACTIVE token on the target succeeds and silently skips other owners' tokens (`bulk.matched>0 && revokedRecords non-empty` ⇒ no denial). Reasonable and tested; recorded so SEC-03+ consumers know bulk revoke is per-owner, not target-admin.
5. **`emitConsumedTokenEvents` runs before the `TOKEN_VALIDATED` outcome event** (`:332-336`) — event order is CONSUMED-then-VALIDATED for single-use success. Harmless; noted for audit-consumer expectations.
6. Carried forward from TOK-03 review (still open, not TOK-04 scope): D-SEC-6 manager-wide cap deferred per STATUS.md deviation log.

## Verification caveat

Full-module `mvn test`/`clean verify` was NOT run (step-scoped verification only, per assignment). TOK-04's own evidence is solid: compile green + 20/20 green produced fresh by this reviewer. The earlier sibling breakage (`RegistryBootstrapModule.emitManagementResult`) was repaired by CORE-3 per STATUS.md; SEC-06 owns the final full-suite sweep.

## Review-pass requirement

No further review pass required for TOK-04. TOK-05 reviewer should re-check under true concurrency: the `useSecret` action executing inside `TOKEN_LOCK` (lock order TOKEN_LOCK → secret-monitor is consistent — no reverse path exists), consume-vs-validate linearization, and that `secretForValidation()` stays confined to the compare.
