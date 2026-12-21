# Review — ur-02 (registry core implementation)

**Verdict: APPROVED** (r2; r1 CHANGES-NEEDED 2 contract-fidelity + 1 vacuous test -> fix -> r2 APPROVED)

## r1 -> resolution verified
1. HIGH replace() upsert: impl now matches contract (ACTIVE->in-place update, absent/REMOVED->fresh ACTIVE at end). Typed+keyed both.
2. MEDIUM absent remove/unregister -> ProcessingResult.error(ERROR) per contract.
3. MEDIUM race tests: latch-window + 8-thread shared-key contention (non-vacuous — missing MUTATION_LOCK would corrupt maps/surface EXCEPTION).
4. LOW TOCTOU window named for ur-04; contract Javadoc amended (entry-mutations gated while LOCKED, transitions exempt, idempotent same-state) — consistent.
5. Tombstone re-register ordering fixed; RAM comments added.

## Verified clean
D-UR-2 closed (all mutations gated, root unregister requires root UNLOCK live-consult), T-0002 DeferredResult pattern everywhere, lock ordering manager->registry only, LinkedHashSet ordering preserved, entryId disjoint, snapshots copied.
