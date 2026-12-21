# STATUS — token-security-remediation

- Initiative: `token-security-remediation`
- Title: Remediate token-infrastructure security audit findings (immutable scope snapshot, trusted-identity boundary disposition, SPI callback lock safety)
- State: PLANNING (plan drafted, critic loop in flight)
- Work type: `sec`
- Purpose branch: `dev`
- Target repository: `/home/main/Projects/Repositories/own/sdks/core` (read+write)
- Authorized read-only research roots: target repo only
- Mailbox: `orch/` present; T-0001/T-0002 both DONE — not relevant
- Last updated: 2026-12-17

## Scope decision (intake)

Source: user-provided "CORE — Engineering Security Audit Report — Universal Token Infrastructure" (3 findings, REMEDIATION REQUIRED).

User decisions (2026-12-17):
- **AUD-SEC-002: DO NOT IMPLEMENT** — "this is not possible" (a library cannot authenticate callers). Disposition = document the trusted-identity boundary + audit call paths; no credential machinery.
- **Scope:** token infra + callers (`security/`, `interfaces/security/`, security tests, `module-security.md`, plus call sites in registry/bootstrap that the fixes require).
- User framing: "important but not huge — must affect only the [token] code parts, not half the repo."

## Findings under review

- **AUD-SEC-001** (HIGH): `LxTokenScopeInt` retained by reference at issuance → mutable custom scope can change effective privileges post-issuance. Fix direction: immutable scope snapshot (copy security ID + permitted `SecurityOperationKind` set) used for all authorization checks.
- **AUD-SEC-002** (HIGH): owner/revoker identity strings are unauthenticated claims. DISPOSITIONED — document boundary only.
- **AUD-SEC-003** (HIGH): user-defined `LxTokenTypeInt` callbacks (`getMaxActiveTokens`, `validateScope`, `authorizeUse`) execute inside `TOKEN_LOCK` → lock-ordering/deadlock/starvation risk. Fix direction: map SPI invocation paths, move callbacks outside critical section where possible, preserve atomic transitions via revalidation.

## Step table

7 steps — detail in `sections/01-remediation.md`; PLAN.md §11 index.

| Step | Scope | Deps | State |
|---|---|---|---|
| TSM-01 | Immutable scope snapshot at issuance + foreign-scope tests | — | DONE (review ACCEPT, e32234ee) |
| TSM-02 | RegisteredTokenType holder (scalars bound at registration) | TSM-01 | DONE (review ACCEPT, ddddceb1; nit: scalar getters precede dup-check — spec-sanctioned) |
| TSM-03 | issueToken two-phase hoist (SPI pre-lock, atomic insert) | TSM-02 | DONE (review ACCEPT, 7f242746) |
| TSM-04 | TokenRecordModule.VERSION epoch field | — | DONE (review ACCEPT, cc17638c) |
| TSM-05 | Two-phase validateToken (epoch recheck; zero SPI under lock) | TSM-01, TSM-03, TSM-04 | DONE (review ACCEPT, 1657bb76 + comment fixes) |
| TSM-06 | AUD-SEC-002 trusted-identity boundary docs | — | DONE (review ACCEPT, 4e3c1f34; every claim verified vs code) |
| TSM-07 | Docs sweep validated against actual landed code + CHANGELOG | all impl | DONE (review ACCEPT, 839e4267 + precision fixes) |
| TSM-08 | Verification sweep (clean verify, concurrency, jcstress, check-docs) | all | DONE — mvn verify OK, 1386 tests 0F, concurrency profile 1430 tests 0F, jcstress TokenManagerStressTest 136/136 pass, check-docs green, japicmp no changes |

## Research (complete 2026-12-17)

- research/token-internals.md — AUD-SEC-001 CONFIRMED (scope by reference, 3 stores, live-read sites mapped); AUD-SEC-003 CONFIRMED (9 SPI sites under TOKEN_LOCK, lock ordering TOKEN_LOCK→store-leaf, no ABBA in core); fix shapes + feasibility per callback.
- research/call-paths.md — blast radius: zero production mutable-scope callers, zero signature changes, docs/test touch list, RegistryModule:1075 flag.

## Deviation log

- 2026-12-17 intake: SEC-002 implementation explicitly excluded by user; scope = token infra + affected callers.
- 2026-12-17 gate answers: Q-1 fail-closed REJECT on null/empty normalized scope (user: "reject at issuance"); Q-2 assertSame→semantic accepted (technical default); Q-3 epoch redesign APPROVED by user (contract clause rejected); Q-4 getMaxActiveTokens per-call pre-lock (technical default); Q-5 TSM-04/TSM-06 parallel OK.
- 2026-12-17 EXECUTION APPROVED by user ("implement, then update docs"). Additional protocol mandate: after code changes land, docs must be VALIDATED against actual code state and updated to match — recorded as binding for TSM-07.
- 2026-12-17 epoch critic discharged (GAP-1 phase-B ACTIVE recheck + R2 identity check + R3 getter pinning + R4 dead-code decision) → reviews/critic-epoch.md.

## Verification evidence log

(populated during execution)

## Publication record

(not started — purpose branch `dev`)
- 2026-12-17 INITIATIVE COMPLETE: all 8 steps DONE, every step independently reviewed and accepted. Verification: mvn verify -DskipTests BUILD SUCCESS; mvn test 1386/0F; -Pconcurrency-tests 1430/0F; jcstress TokenManagerStressTest 136/136 OK (report-writer OOM on ad-hoc run is tooling artifact, verdicts collected); check-docs.sh green; japicmp baseline: no binary/source changes. TSM-08 agent was killed by IDE RAM stop — verification completed by orchestrator directly.
