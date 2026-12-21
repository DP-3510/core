# PLAN CRITIC — security/correctness — token-security-remediation

**Verdict: SOUND with minor gaps** — design holds under adversarial review;
5 hardening fixes recommended.

## Verified

- Scope snapshot closes ALL live-read sites; original scope escapes nowhere
  (validateScope gets original but retains nothing — verdict only).
- TokenScopeModule ctor copies set + unmodifiableSet; throwing foreign impl
  → emptySet → fail-closed reject. Correct.
- All getScope() consumers get snapshot; forged-handle scope never consulted.
- SEC-003 TOCTOU holds: count+insert inside one lock hold (jcstress
  IssueAtLimit preserved); getMaxActiveTokens per-call pre-lock correct;
  identity recheck sufficient (registerTokenType add-only, no unregister).
- token.getTokenId() hoist to context correct.
- SPI contract clause honest residual — authorizeUse can't hoist without
  revoke/consume TOCTOU.

## Gaps

1. TSM-02: SPI scalar reads on duplicate-reject path — duplicate type would
   hit SPI getters before "duplicate-type" WARNING (breaks
   TokenManagerModuleTest:43-55). Fix: brief synchronized dup-check
   pre-lock → SPI reads (each try/catch w/ defaults) → lock + recheck + put.
2. Contract clause wording: TOKEN_LOCK is reentrant — same-thread callback
   can't deadlock; real hazards = blocking serialization + foreign monitor
   acquisition. Javadoc must say this precisely.
3. token.getTokenId() called 4× pre-lock on foreign impls — capture once.
4. CHANGELOG/interfaces note: null/empty scope now REJECTED at issuance —
   previously minted silent dead credential; state explicitly.
5. Add regression test: foreign LxTokenInt → foreign LxTokenSecretInt whose
   useSecret throws → EXCEPTION result, lock released (residual surface).
