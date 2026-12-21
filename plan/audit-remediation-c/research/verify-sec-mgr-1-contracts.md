# sec-mgr-1 pre-commit verification — isRoot() contract & exact-type dispatch

Researcher: subagent_explore (read-only), 2026-12-18. Working tree = uncommitted sec-mgr-1.

## Target A — isRoot() contract

### A1. Contract exists but javadoc is misplaced — DOCUMENT
`LxRegistryInt.java:34-46`: the immutability text ("isRoot is declared by the registry itself at construction and is the single source of truth for root-registry protection; it never changes during the registry lifetime") sits above `getRegistryId()` whose `@return` ("stable identifier") is the only line matching that method. `isRoot()`'s own javadoc (:43-45) carries no immutability promise; `getRegistryId()`'s own stability is never explicitly stated either — yet the manager samples both pre-lock once (`RegistryManagerModule.java:89,97`) and uses them as map key / root flag.

### A2. Dynamic root status — CLEAN
`RegistryModule.java:84` `private final boolean ROOT` set in ctor (:134), no setter. Only production impl is RegistryModule; test impls `ForeignRegistry` (RegistryManagerForeignSpiTest.java:331, final ROOT :335) and `BlockingRegistryModuleSubclass` (:608, inherits final ROOT). Anonymous RegistryModule subclasses in RegistryBootstrapModuleTest.java:354 / RegistryBootstrapProtectionModeTest.java:156 override `requestLock()` only. No dynamic path.

### A3. Root identity: sampled at registration, cached — CLEAN
Mutators of REGISTRIES + root cache are exactly three bodies, all under REGISTRIES_LOCK: `applyRegisterRegistry` (:395-440; `registryIsRoot` sampled pre-lock :97, cache set :434-437 same critical section as `REGISTRIES.put` :432), `applyUnregisterRegistryModule` (:449) and `applyUnregisterRegistryForeign` (:482) both call `clearRegisteredRoot` (:523-530, keyed on map-key id compare — clears iff removed entry was cached root). `getRootRegistry()` (:229-242) reads cache under lock; consumer `RegistryBootstrapModule.java:212`. No `clear`/reset/`applySeed` mutator exists on RegistryManagerModule — entry-level `clearForTests`/`applySeedBatch` live on RegistryModule and never touch the manager map. **No stale-cache path.**

### A4. Contract violation by foreign impl — CONTRACT-GAP (acknowledged, undetectable)
Manager cannot detect a lying `isRoot()`: registered non-root then flips → second root could register; registered root then flips false → foreign unregister path re-samples `isRoot()` (:157) and would skip the root-unregister gate — the only real protective weakening, only for already-untrustworthy foreign impls. Consistent with declared-truth trust model; fix = state the precondition.

### A5. Identity vs operational state — CLEAN
Immutable: `REGISTRY_ID` (:83 final), `ROOT` (:84 final). Mutable: `LOCK_STATE` (:88), `IN_PRIVILEGED_BATCH` (:89), entries — all under MUTATION_LOCK. `getLockState()` is dynamic → foreign unregister correctly samples it fresh (:160).

## Target B — exact-type dispatch `getClass() == RegistryModule.class`

### B1. Dispatch sites — CLEAN
Only one: `RegistryManagerModule.java:139`. No remaining `instanceof RegistryModule` in production (other instanceof hits unrelated: token credential :323, manager concreteness RegistryBootstrapModule:225, test asserts).

### B2. Subclasses — DOCUMENT (deliberate, tested, acknowledged residual)
- `BlockingRegistryModuleSubclass` (ForeignSpiTest:608) — both root/non-root unregister tested (:235,:269).
- Anonymous requestLock-override subclasses (Bootstrap tests) — never unregistered.
- Subclass root post-COMPLETED unregister: root gate preserved via sampled isRoot+getLockState; **lost guarantee**: atomic `lockIfUnlocked()` UNLOCKED-consume — subclass/foreign root sampled UNLOCKED can be re-LOCKED before removal → removed while actually LOCKED, not force-locked after. Acknowledged in-code (:151-156,:503-506). Optional hardening: after identity re-verify, `instanceof RegistryModule` subclass could still call `lockIfUnlocked()` outside manager lock (MUTATION_LOCK is leaf) — NOT implemented, current code accepts residual.

### B3. Subclassing as public contract — CONTRACT-GAP
`RegistryModule` public non-final, non-final methods, public ctors; class comment (:25-79) silent on extension; `LxRegistryInt:27` "Thread safety is an implementation concern"; zero docs mention subclassing. Dispatch change correct+defensive; extension posture should be pinned in docs.

### B4. Root protection for subclassed root — CLEAN
`isRoot()` sampled pre-lock at registration regardless of type; reserved-id (:406) + single-root (:426) uniform. Lying isRoot() possible for any impl — contract fixes flag as declared-at-construction.

### B5. BC — CLEAN
Zero signature changes; all new members private; behavior contract of `LxRegistryManagerInt.unregisterRegistry` unchanged. One behavioral note: pre-fix subclass unregister used atomic consume; now two-phase (documented residual TOCTOU).

## Recommendations (minimal)
1. Fix misplaced javadoc — move isRoot immutability text onto `isRoot()`; give `getRegistryId()` its own stability line (LxRegistryInt.java:34-46).
2. Add contract sentence in LxRegistryInt class javadoc (~:27): manager reads getRegistryId()/isRoot() once at registration; violating stability voids root-protection bookkeeping.
3. Document subclass posture: one line in RegistryModule class comment + LxRegistryManagerInt javadoc — subclasses treated as foreign (two-phase unregister; atomic UNLOCKED-consume only for exact base type).
4. Optional: subclass-root atomic consume hardening — declined, residual accepted.
5. No action on map/cache coherence, dispatch correctness, BC.
