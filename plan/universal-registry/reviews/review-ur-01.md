# Review — ur-01 (registry contracts)

**Verdict: APPROVED** (r2; r1 CHANGES-NEEDED 4 required -> fix-cycle -> r2 APPROVED)

## r1 findings -> resolution verified
1. D-UR-2 manager bypass CLOSED: binding contract — IN_PROGRESS any; post-COMPLETED non-root only, one root; unregister root = root mutation requiring root's UNLOCK; manager consults LxRegistryInt.getLockState(), no parallel gate.
2. Typed-keyed accessors added: get(String,Class<T>), require(String,Class<T>) — generics correct, precedent cited.
3. Owner = explicit first param on all 4 mutating signatures; getOwner doc consistent.
4. DEPRECATED dropped; RegistryEntryState = {ACTIVE, REMOVED}; zero dangling refs.
Non-blocking applied: null-ambiguity comment, LinkedHashSet semantics, isRoot source-of-truth, ur-04 privilege deferral comment.
Deviation rulings: reads-non-ProcessingResult ACCEPT, lock-as-enum+methods ACCEPT, exists/getRegisteredAtMicros naming ACCEPT, tombstones PARTIAL->fixed, UNLOCK-privilege-deferred ACCEPT.
Style: compliant (Int suffix, ProcessingResult discipline, param-per-line, section comments).
