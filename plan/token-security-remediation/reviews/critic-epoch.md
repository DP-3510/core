# Critic — epoch redesign review (agent 28922929)

Verdict: GAPS-FOUND — epoch design fundamentally sound; 1 required fix + 3 hardening items, all discharged into section 01.

## Verified sound
- VERSION invariant airtight: setState is sole writer of STATE; all 6 transition sites under TOKEN_LOCK; wipeSecret-only sites unreachable by validateToken.
- No ABA (72-bit ids, no resurrection); secret handling sound (copySecret snapshot + wipe, constantTimeEquals semantics unchanged, TokenSecureStorageTest pins preserved).
- Deny-reason contract preserved bit-for-bit for sequential cases; "state-changed" additive only.
- Blocking SPI stalls only own call; zero locks in phase A; reentrancy linearizes correctly.
- TSM-04 genuinely parallel-safe; TSM-05 owns all validateTokenLocked changes; jcstress invariants preserved.

## GAP-1 (required) — DISCHARGED
Phase B lacked state==ACTIVE recheck: transition between phase-A state check and version capture is invisible to version recheck (captured version already reflects it) → REVOKED record could validate. FIXED: phase B now does version+record-identity+ACTIVE triple recheck.

## Recommendations — DISCHARGED
- R2: record == preview.record identity check added (closes getRegistryStore replace-same-key ABA shape).
- R3: tokenId/presentedSecret pinned to single locals in phase A (hostile getter returning different values per call).
- R4: secretForValidation() dead-code decision delegated to TSM-05 implementer (keep method+test pin or remove both).
