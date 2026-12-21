# Review — TOK-05 (tests, round 1)

- Step: TOK-05 — `TokenSecureStorageTest` + `TokenManagerConcurrencyTest` (@Tag("concurrency")) + `jcstress/TokenManagerStressTest`
- Stage: tests
- Review round: 1
- Date: 2026-12-17
- Verdict: **APPROVED**

## Evidence inspected

- Plan source: `plan/core-2-0-stage-1/sections/02-security-token-infra.md` §4 TOK-05 (lines 328-349) — the 8 mandated §4.3.11 secure-storage items are the contract; §1 D-SEC-4/D-SEC-6 semantics; §4 verification commands (lines 260, 337-348).
- Actual artifacts (all new, untracked): `core/src/test/java/io/github/dp3510/core/security/TokenSecureStorageTest.java` (657 lines, 10 `@Test`), `core/src/test/java/io/github/dp3510/core/security/TokenManagerConcurrencyTest.java` (373 lines, 3 `@Test`, `@Tag("concurrency")` at `:34`), `core/src/test/java/io/github/dp3510/core/jcstress/TokenManagerStressTest.java` (211 lines, 2 `@JCStressTest` states).
- Read in full: all three test files. Read for adjudication: `security/TokenSecretModule.java` (full), `security/TokenRecordModule.java` (ctor + `copySecret`/`secretForValidation`/`wipeSecret` `:82-96`), `security/TokenModule.java` (ctor `:37-55`, `clearSecret` `:117-119`), `security/TokenManagerModule.java` `:520-649` (issuance incl. compensating wipes `:601-605,633-639`), `core/pom.xml` `:440-470,610-660` (test-tier profiles + jcstress exec profile).
- Commands run by reviewer (fresh evidence):
  - `cd core && mvn -B -ntp -f core/pom.xml test -Dtest='TokenSecureStorageTest'` → **Tests run: 10, Failures: 0, Errors: 0** — BUILD SUCCESS.
  - `cd core && mvn -B -ntp -f core/pom.xml test -Pconcurrency-tests -Dtest='TokenManagerConcurrencyTest'` → **Tests run: 3, Failures: 0, Errors: 0** — BUILD SUCCESS (tag re-included under the profile; `@Tag` exclusion verified at `pom.xml:451-456`).
  - jcstress spot-check (direct `java org.openjdk.jcstress.Main -t io.github.dp3510.core.jcstress.TokenManagerStressTest -iters 1 -time 100 -f 1`, same mechanism as `pom.xml:617-640` exec profile): console reported **"Results: 136 planned; 136 passed, 0 failed, 0 soft errs, 0 hard errs"** for the two new stress states. The result-dump phase then OOM'd inside jcstress's own 256M-trimmed heap (`DiskReadCollector.dump`) — environmental, after all verdicts were recorded; the implementer's earlier full run left `core/target/jcstress-results/index.html` showing **"Overall pass rate: 2/2"** and per-test HTML reports for both `IssueAtLimit` and `RevokeVersusValidate`.

## Conformance vs TOK-05 spec — the 8 mandated items

| # | Mandated item | Test coverage | Result |
|---|---|---|---|
| 1 | No `String` secret in record/handle fields (reflection scan) | `testNoStringFieldHoldsSecretMaterial` (`:41-59`) scans every declared field of `TokenSecretModule`/`TokenModule`/`TokenRecordModule` whose name contains `SECRET` and asserts non-`String` type; pins `char[]` on both `SECRET` fields | covered (see obs 1) |
| 2 | `toString()` of token/record/event/`ProcessingResult` never contains secret | `testToStringNeverContainsSecretMaterial` (`:62-95`) asserts on handle, stored record (fetched via `getRegistryStore()`), issue+validate `ProcessingResult`s, and every `TokenOperationEvent` captured through a real `LxLogInterceptorInt` registered on `LogOutputModule` | covered |
| 3 | `ProcessingResult` data/messages/exceptions never carry secret | `testProcessingResultNeverCarriesSecret` (`:98-129`) sweeps `getMessage`/`getLog`/`getStackTrace`/`getData` across success, denial, unknown-type, revoke, sweep AND an EXCEPTION path via `ExplodingToken` (`:516-542`) | covered |
| 4 | Wipe (`Arrays.fill '\0'` verified by reflection) on all 6 triggers | `testSecretWipedOnRevokeAndExpiryTransitions` (`:132-176`): revoke → record master zeroed; lazy expiry via `getTokenState` → zeroed; explicit `sweepExpiredTokens` → zeroed. `testSecretWipedOnSecretClearLifecycleEndAndConsume` (`:179-219`): `clearSecret()` lifecycle end + `LxTokenSecretInt.clear()` + single-use consume (record wipe AND handle `clearSecret`, both verified). `testFailedIssuanceLeavesNoSecretResidue` (`:222-266`): see deviation 2 | covered — all reads are reflection on the REAL stored arrays (`readCharArrayField` on `TokenRecordModule.SECRET` `:595-602`; `readHandleSecretArray` unwraps `TokenModule.SECRET`→`TokenSecretModule.SECRET` `:606-613`) |
| 5 | `useSecret` copy private, zeroed after action even on exception | `testUseSecretCopyIsPrivateAndZeroed` (`:269-317`): mutating the retained copy doesn't corrupt the stored secret (re-read equality), copy is all-`'\0'` after return AND after a throwing action | covered |
| 6 | `clear()`/`destroy` idempotent; `isCleared` transitions; post-clear `useSecret` no-ops | `testClearIsIdempotentAndPostClearUseSecretNoOps` (`:320-365`): double-clear, flag transitions, post-clear action never runs, null-secret constructs cleared, handle-side `clearSecret` identical | covered |
| 7 | No `String` for comparison/transfer | `testSecretComparisonAndTransferAreCharArrayOnly` (`:368-389`) pins `char[]` signatures of `constantTimeEquals`/`generate`/`copySecret`/`secretForValidation`/`wipeSecret` and the `TokenSecretAction.execute(char[])` contract. Reviewer independently confirmed `TokenSecretModule.java` contains zero `new String` occurrences and `grep -rn 'new String'` over `security/` + `interfaces/security/` is clean | covered (mandate allows code-inspection pin) |
| 8 | Token id ≠ secret; copied-id forgery fails `validateToken` | `testTokenIdIsNotTheSecret` (`:392-450`): field-type pins + TWO forgeries — copied id with unrelated `char[]` secret, and the id itself used as secret — both denied; the real handle still validates afterward (denials consumed nothing) | covered |

## Concurrency tests — do they actually race?

- `testConcurrentIssuanceAtLimitNeverOverIssues` (`:38-94`): 8 threads, `CountDownLatch` start gate, limit 3 → asserts EXACTLY 3 issued / 5 WARNING-rejected / 0 unexpected, plus store agreement (`getActiveTokenCount`/`getTokenIds`). Exact-count assertion, not a smoke check.
- `testConcurrentRevokeVersusValidateLinearizes` (`:97-192`): 6 validators × 25 attempts vs one revoker, same start gate; flags flip strictly AFTER `revokeToken` returns so any post-linearization validate success is counted as a violation (`postRevokeSuccesses`); asserts 0 violations, deterministic REVOKED end state, all 150 attempts accounted for.
- `testConcurrentSweepVersusValidate` (`:195-310`): due-expired vs live token, 4 validators × 20 attempts + 30 sweep passes; asserts due token denied on EVERY attempt, live token validated on EVERY attempt, ≤1 EXPIRED transition, and post-state record master fully `'\0'` via `secretForValidation()`.
- No sleeps anywhere — latches + bounded 60s joins with `isAlive` assertions. Matches `RegistryConcurrencyTest` precedent discipline.

## jcstress tests — real invariants?

- `IssueAtLimit` (`:53-93`): limit-1 type, two actors issue; `@Arbiter` computes `r.r1 = (r.r2 + r.r3 == 1 && r.r4 == 1) ? 0 : 1` — over-issue AND phantom-slot both flagged; `@Outcome` maps verdict 1 to `ACCEPTABLE_INTERESTING`.
- `RevokeVersusValidate` (`:99-148`): single-use token, validate-vs-revoke actors; arbiter requires XOR (`r.r2 != r.r3`) — both-succeed (double-consume) and both-fail (lost slot) are violations.
- House precedent followed: `JcstressQuietSink` static block, `IIII_Result`, `@State` inner classes, `StressTokenType` double. Invariants are semantic (linearization), not tautologies.

## Deviation adjudication

1. **"Lifecycle end" → `TokenModule.clearSecret()` — ACCEPTED.** No destroy API exists on `LxTokenInt`/`TokenModule`; `clearSecret()` (`TokenModule.java:117-119`) is the package-private terminal wipe the manager itself invokes on consume (`TokenManagerModule.java:830-831`). The test pins wipe + idempotence + post-clear no-op on the real handle path. Correct reading of the mandate.
2. **Failed-issuance wipe pinned via `wipeSecret` primitive + no-residue — ACCEPTED.** A store-rejected record is never inserted, so its array is externally unreachable — no test can observe it directly. The test instead (a) drives the REAL failure path (locks `TOKEN_STORE` via `getRegistryStore().requestLock()`, asserts `issueToken` fails and leaves zero ids/count/keys), and (b) pins `TokenRecordModule.wipeSecret()` on a same-package orphan instance, verifying `\0` fill by reflection. Reviewer confirmed the production compensating path does call `record.wipeSecret()` (`TokenManagerModule.java:603`, also `:637` for handle-build failure). This is the strongest feasible pin for an unreachable object.
3. **jcstress via direct `java` invocation — ACCEPTED.** The `pom.xml:617-640` profile itself is an `exec:exec` running `org.openjdk.jcstress.Main` on the test classpath; `-Dtest` cannot filter it (`-t` selects the package). Implementer's run produced reports for exactly the two new states; reviewer's independent spot-check reproduced 136/136 passed verdicts.

## Findings

None blocking.

## Non-blocking observations

1. Item-1 field scan keys on field names containing `SECRET` — a String field with a different name holding secret material would evade it. Mitigated by item 7's signature pins, the zero-`new String` grep over `security/`, and this reviewer's read of `TokenSecretModule`/`TokenRecordModule`/`TokenModule` (no String secret path exists). Adequate for the mandate.
2. The failed-issuance test depends on impl-only `getRegistryStore()` + `RegistryModule.requestLock()` to force the rejection — same trust-domain precedent as prior token tests; acceptable.
3. Implementer's jcstress HTML reports total ~1.7 GB under `core/target/jcstress-results/` (build output, not source). The reviewer's reduced-iteration rerun OOM'd in jcstress's result-dump phase (256M trimmed heap vs. the giant blob) AFTER recording 136/136 pass verdicts — environmental only; a full `mvn verify -Pjcstress` on a constrained box may hit the same dump OOM. Worth noting for SEC-06/CI, not a test defect.
4. `JcstressQuietSink` reduced but did not eliminate WARNING log lines inside the stress reports (visible in the HTML output) — cosmetic.

## Verification caveat

Step-scoped verification only, per assignment: `TokenSecureStorageTest` 10/10 and `TokenManagerConcurrencyTest` 3/3 reproduced fresh by this reviewer; jcstress reproduced at reduced iters/time (136/136 pass verdicts) plus implementer's full-intensity artifacts (`index.html` 2/2 pass). Full-module `clean verify` remains SEC-06's job.

## Review-pass requirement

No further review pass required for TOK-05.
