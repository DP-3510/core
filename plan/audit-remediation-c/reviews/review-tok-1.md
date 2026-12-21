# Review — tok-1 (Token handle secret wipe on lifecycle transitions, F29 + F16-token)

- Step: `tok-1` — stage: implementation review, round 1
- Date: 2026-12-18
- Reviewer: independent reviewer agent (did not implement)
- Verdict: **APPROVED**

## Evidence inspected

- `git diff` of `core/src/main/java/io/github/dp3510/core/security/TokenManagerModule.java` and `TokenModule.java` (uncommitted, branch `dev`).
- Full read of `TokenManagerModule.java` transition sites, `TokenModule.java`, `TokenSecretModule.java`, `TokenRecordModule.java`.
- Test diffs: `TokenSecureStorageTest.java`, `TokenManagerConcurrencyTest.java`.
- Plan: `plan/audit-remediation-c/PLAN.md` step tok-1 (line 70-72); evidence `research/verify-secrets-oom-diagnostics.md` F29/F16 sections.
- Reviewer-run verification (own evidence, not implementer claims):
  - `mvn -B -ntp -f core/pom.xml test -Dtest='*Token*Test' -DfailIfNoTests=false` → BUILD SUCCESS, 113 tests, 0 failures. NOTE: `TokenManagerConcurrencyTest` is `@Tag("concurrency")` and excluded by default `test.excluded.groups`; its surefire report at that point was stale.
  - `mvn -B -ntp -f core/pom.xml test -Dtest='TokenManagerConcurrencyTest' -Dtest.excluded.groups='' -DfailIfNoTests=false` → BUILD SUCCESS, 4 tests, 0 failures (fresh run 13:57).
  - `TokenSecureStorageTest`: 12 tests, 0 failures (includes the 2 new F29 tests).

## Findings

### Terminal-transition enumeration (acceptance: wipe on EVERY terminal transition)

Every `record.setState(...)` site in `TokenManagerModule.java` was enumerated; all are paired with `wipeIssuedHandleSecretLocked` inside the same `TOKEN_LOCK` hold:

| Site | Transition | Handle wipe |
|---|---|---|
| :517-519 `getTokenState` | lazy EXPIRED | :519 ✔ |
| :934-936 `revokeTokenLocked` | REVOKED | :936 ✔ |
| :973-975 `revokeTokensForTargetLocked` | REVOKED (mass) | :975 ✔ |
| :1126-1128 `commitValidation` | lazy EXPIRED | :1128 ✔ |
| :1187-1192 `commitValidation` | consume → REVOKED | :1190 + instanceof `clearSecret()` :1192 ✔ |
| :1226-1228 `sweepExpiredLocked` | sweep EXPIRED | :1228 ✔ |

`sweepExpiredLocked` is invoked under `TOKEN_LOCK` from every lazy-expiry pass (:597 getTokenIds, :624 sweepExpiredTokens, :789 issueTokenLocked, :909 revokeTokenLocked, :953 revokeTokensForTargetLocked), so sweep-driven expiry is covered transitively. Failed-issuance compensating paths (:840 store-reject, :878-882 handle-build-fail) run BEFORE `trackIssuedHandleLocked` (:891), so no tracked handle exists — correctly no wipe needed; the transient `handleSecret` array is zeroed in `finally` at :868. No other `TOKEN_STORE.remove`/record-removal or state-transition path exists (`getRegistryStore()` escape is a documented DANGEROUS-USE contract, pre-existing, and equally bypasses the master-secret wipe — consistent, not a new gap). **No missed path.**

### Concurrency

- `ISSUED_HANDLES` (HashMap) is mutated only inside `TOKEN_LOCK`: `trackIssuedHandleLocked` (:891, inside `issueTokenLocked` under `synchronized` at :286), all `wipeIssuedHandleSecretLocked` call sites (verified inside locked sections), `purgeIssuedHandleRefsLocked` (top of `sweepExpiredLocked`, only called under `TOKEN_LOCK`). The test's reflection read is test-only.
- `WeakReference.get()` is thread-safe; deref happens under the lock anyway.
- `TokenModule.clearSecret()` → `TokenSecretModule.clear()` synchronizes on the `SECRET` array monitor — linearized against concurrent `useSecret` (copy under same monitor, :70-79). Lock order is TOKEN_LOCK → SECRET-monitor; `useSecret` never acquires TOKEN_LOCK while holding the SECRET monitor (copy released before `action.execute`), so no deadlock cycle. `CLEARED` volatile flag makes post-wipe `useSecret` a no-op.
- Validate-then-use race is safe by construction: any interleaved transition bumps `TokenRecordModule.VERSION` via `setState` (:85-90), so `commitValidation`'s epoch recheck (:1108) denies `state-changed`; a wipe landing before the phase-A preview makes `useSecret` no-op → `SECRET_MATCHED` false → `secret-mismatch` deny. A wiped handle can never authorize.
- Boundedness: entries are removed on wipe (:1485 `ISSUED_HANDLES.remove`), phantom/cleared refs purged each `sweepExpiredLocked` pass (:1213, :1503-1517). Token ids are unique per issuance (`generateUniqueTokenIdLocked` collision-checks the store), so `put` cannot displace a live entry. Map stays bounded by live issued handles; weak refs prevent handle retention.

### Secrets discipline

- Wipe is `Arrays.fill(SECRET, '\0')` (`TokenSecretModule.clear` :102) plus `CLEARED` flag; no `String` conversion anywhere on the secret path; logs emit tokenId/state only, never secret material; `wipeIssuedHandleSecretLocked`/`purgeIssuedHandleRefsLocked` catch `Exception` → `ProcessingResult.error(LogStatus.EXCEPTION, ...)` per repo discipline.
- `TokenModule.setState` is confirmed dead code (no callers — grep verified); the corrected comments at `TokenModule.java:79-97` and `:121-129` are now accurate.

### F16 fix

`TokenManagerModule.java:878-880`: `TOKEN_STORE.remove(tokenId)` result is null-checked and `getSuccess()` verified; failure logs `ProcessingResult.error(LogStatus.ERROR, ...)`. Best-effort semantics documented in the comment; issuance rejection still stands. Correct minimal fix.

### Legit-flow impact

- `getState()` on a wiped handle still works via `peekState` (:636-668) — diagnostics unaffected.
- Post-terminal `validateToken` denies on state before secret compare; wiped secret adds a second deny layer. No legitimate flow broken.
- Plan acceptance mentions "shutdown" wipe: no token-shutdown/mass-transition path exists in `TokenManagerModule` (verified — no shutdown/terminate methods); process exit ends the residue window and weak refs prevent retention. Satisfied in substance.

## Non-blocking observations

1. `purgeIssuedHandleRefsLocked` runs only inside `sweepExpiredLocked`; the `getTokenState` lazy-expiry path (:519) wipes but does not purge. Entries for records removed via the documented `getRegistryStore()` escape linger until the next sweep pass — bounded by weak refs and purged eventually. Acceptable.
2. `trackIssuedHandleLocked` is a bare `Map.put` with no try/catch — consistent with the "small pure internal helpers that cannot fail" exemption; `HashMap.put` under a held lock cannot realistically throw here.
3. Test `testIssuedHandleTrackingIsBoundedAndPurged` reads `ISSUED_HANDLES` via reflection without `TOKEN_LOCK` — test-only, single-threaded at that point; acceptable.

## Required changes

None.

## Re-review requirement

Not required — step may proceed to dependent steps (reg-2 touches `TokenManagerModule`).
