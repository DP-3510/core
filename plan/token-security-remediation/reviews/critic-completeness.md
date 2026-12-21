# PLAN CRITIC — completeness/verification — token-security-remediation

**Verdict: GAPS-FOUND** — substantively sound; additive gaps only.

## Verified sound

SEC-001 all criteria · SEC-003 hoist decisions justified (getMaxActiveTokens
lazy-latch reasoning correct) · verification commands exact · step sizing
OK · docs surface covered · TSM-05 parallel-safe.

## Gaps (all verified against source)

1. `LxTokenManagerInt.java:57-63` issueToken Javadoc describes OLD locked
   pipeline — becomes FALSE after TSM-03. Add to TSM-04 touches; amend to
   two-phase wording + class-doc :14-21 lock-stage clarification.
2. SEC-002 needs EXPLICIT per-path table incl. `registerPrivilegedRevoker`
   (:1018) — most important path (any caller asserts unauthenticated revoker
   gaining future revocation power). Add to TSM-05 outputs.
3. Missing lock-domain interaction test: concurrent token ops vs registry
   mutateUnlocked/checkPermission (TOKEN_LOCK vs MUTATION_LOCK), bounded-time
   no-deadlock. Add to TSM-04 or TSM-07.
4. "Blocking-SPI sanity via existing test" tests nothing — add explicit test:
   blocking validateScope/getMaxActiveTokens impl does NOT stall concurrent
   validateToken (proves hoist); keep TSM-03 reentrancy probe (getTokenState
   reacquires TOKEN_LOCK).
5. TSM-04 touches: name `holder.TYPE.authorizeUse` call-site change at
   validateTokenLocked:789 after map retype.
6. STATUS TSM-06 deps says TSM-01..04; correct = [TSM-04, TSM-05]. Fix.
7. Record gate Q-1..Q-5 answers into deviation log at approval.
8. CHANGELOG must call out `token.getScope()` identity change (API-observable).
9. TSM-04 bundles Javadoc+code+tests — acceptable, non-blocking.
10. Q-3 (authorizeUse residual = contract clause + documented limitation) is
    THE posture decision — gate must answer before TSM-04 proceeds.
