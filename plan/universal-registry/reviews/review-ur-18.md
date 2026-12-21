# Review — ur-18 (deterministic concurrency test wave)

- Reviewer: independent subagent
- Date: 2026-12-16
- Verdict: **APPROVED** (with 3 non-blocking observations below)
- Implementer report verified against: `core/src/test/java/io/github/dp3510/core/registry/RegistryConcurrencyTest.java` (7 tests), `core/src/test/java/io/github/dp3510/core/tools/debugging/LogEventPipelineConcurrencyTest.java` (3), `core/src/test/java/io/github/dp3510/core/execution/ExecutionWorkloadRegistryStoreTest.java` (2), `core/src/main/java/io/github/dp3510/core/tools/debugging/LogEventPipelineModule.java` (the one prod file), `plan/universal-registry/research/ur-test-evidence.md` §4 addendum + §5 gap updates, `plan/universal-registry/STATUS.md` ur-18 row.

## 1. Production fix — `LogEventPipelineModule.emit()` interceptor snapshot

**The bug is real.** `interceptors` is a `CopyOnWriteArrayList`; `size()` and `get(i)` are two separate volatile reads of the backing `elements` array. A concurrent `unregisterInterceptor` between the bounds check and `get(i)` shrinks the array → `ArrayIndexOutOfBoundsException`, caught by emit()'s catch-all and surfaced as an `EXCEPTION` emit failure — directly contradicting the class contract "registration is safe from any thread" (comment at LogEventPipelineModule.java:19-22). This holds even if the loop re-reads `size()` each iteration, because the check and the fetch are not one atomic read.

**The fix is correct and minimal.** `interceptors.toArray(new LxLogInterceptorInt[0])` (line 109) takes the COW lock and copies once — an atomic snapshot that preserves registration order. Iterating the snapshot (lines 111-123) removes the race entirely. Residual semantics are the accepted COW edges: an interceptor registered mid-emit is missed for that round, and one unregistered mid-emit may still run once — both standard snapshot semantics, consistent with concurrency-model.md §11's accepted-edge philosophy. Style matches: index loop (no enhanced-for), explanatory comment, param-per-line signature untouched.

**Diff-verification caveat:** the file is untracked (whole ur-* wave is uncommitted), so the pre-fix source cannot be `git diff`ed. Corroboration: review-ur-11.md:78-81 describes emit() iterating the COW list lock-free at the same line range the snapshot now occupies, and the in-code comment at :105-108 documents exactly the old pattern. The bug class is objectively real regardless; the fix is verifiably correct.

**In-scope justification:** a test-only step that deterministically reproduces a real contract violation and applies the minimal fix is correct pipeline behavior. One prod file, ~5 lines changed (snapshot + comment). Approved.

## 2. Test quality

**Determinism:** all scenarios use `CountDownLatch` start gates + bounded `join(60s)` + `isAlive()` assertions; zero sleeps anywhere (verified by reading all three classes). Per-thread exceptions are swallowed into counters, and every counter path is asserted — no silent thread death can produce a false pass (a dead thread yields missing outcomes → count mismatch → failure).

**Non-vacuous:**
- The interceptor-swap test (LogEventPipelineConcurrencyTest:147-231) is the one that caught the AIOOBE: 2 swapper threads × 60 register/unregister pairs racing 6×30 emits; pre-fix, any shrink between `size()` and `get(i)` fails an emit → `emitFailures > 0` or lost `router.EVENTS` entry. Post-fix it asserts `emitFailures == 0` AND exactly 180 routed events.
- `testConcurrentMutateUnlockedBatchesAreAllOrNothing` asserts the exact contract: 4/4 batches applied, every one of 100 batch entries present with exact values, 300/300 contender mutations WARNING-rejected, 0 UNLOCKED observations. This is structurally guaranteed — `getLockState()`, `register()`, and `mutateUnlocked()` all serialize on the same `MUTATION_LOCK` (RegistryModule.java:101, 247, 293), so the UNLOCK→ops→restore window is genuinely unobservable, not just unlikely.
- `testRootUnregisterConsumesUnlockAtomically` correctly asserts BOTH legal branches of the `lockIfUnlocked` TOCTOU (removed+LOCKED stale ref XOR WARNING-rejected+kept) plus the invariant "root never stays UNLOCKED" — it does not assert an impossibility.
- §11 respected throughout: route-sink assertions are subset-bounds (`<= expectedEmits`), never exact counts; the sink-swap test asserts per-line conservation (exactly one sink) not which-sink — the documented accepted edge.

**Contract correctness:** root UNLOCK privilege matrix (RegistryModule.java:167-196 — no-arg always rejected on root, token must be bound to this registry id, transitions idempotent) matches test 1's exact counters. WARNING-gate semantics for LOCKED mutations match. `ExecutionWorkloadRegistryStoreTest` correctly distinguishes the store-rejection branches: `registerWorkload` propagates `registerResult.getLogStatus()` with "rejected the mutation" (ExecutionManagerModule.java:248), `unregisterWorkload` with "rejected the removal" (:289); the duplicate-registration loser deterministically maps to ERROR "already registered" because the store's atomic register only rejects after the winner committed, so the follow-up `exists()` is guaranteed true.

## 3. Test runs (reviewer-executed)

- `mvn -B -ntp -f core/pom.xml test -Dtest='RegistryConcurrencyTest,LogEventPipelineConcurrencyTest,ExecutionWorkloadRegistryStoreTest'` — **12/12 green, run twice consecutively** (3.2s / ~3s). No sibling-work breakage of testCompile.
- Adjacent regression spot-check: `LogEventPipelineModuleTest` (6), `ProcessingResultEventPipelineTest` (9), `LogEventPipelineContractsTest` (2), `RegistryOperationEventTest` (10) — 27/27 green, confirming the emit() fix preserves interceptor ordering/drop/suppress semantics.

## 4. Evidence accuracy

`ur-test-evidence.md` §4 addendum accurately describes all 12 tests, the prod fix, and the green runs ("12/12 green x2" — independently reproduced). §5 gap updates are honest: G-1 concurrency leg closed while the functional named-route leg remains open for mat-07/08; G-2 (batch remove-ops) and G-3 (no-op branches) correctly remain open. STATUS.md ur-18 row matches the deliverables.

## 5. Non-blocking observations (no changes required for ur-18)

1. **Residual check-then-act in `registerInterceptor`** (LogEventPipelineModule.java:63-66): `contains()` + `add()` are not atomic, so two threads concurrently registering the *same instance* can both pass the check and double-register it — the interceptor would then run twice per event, weakening the "duplicate instances are rejected" comment. Pre-existing, rare-path (registration is bootstrap-time), and out of ur-18's scope; worth a one-line note for a future hardening step (e.g. `addIfAbsent` or a registration lock).
2. **Minor comment inaccuracy** in `testSinkSwapDuringActiveLoggingLosesNoLine` (LogEventPipelineConcurrencyTest.java:236-239): it claims "the SINK read and the write happen inside ONE OUTPUT_LOCK hold," but `LogOutputModule.setSink` (LogOutputModule.java:73-80) is a bare volatile write with no lock. The conservation assertion is still correct — `dispatchLocked` reads `SINK` once per line inside OUTPUT_LOCK, so each line lands in exactly one sink regardless — only the mechanism description is off.
3. **Theoretical scheduling dependence** in `testParallelNonRootTransitionsAndMutations`: `assertNotNull(registry.get("shared-key"))` requires ≥1 `replace` to land inside a toggler's UNLOCKED window. With 13 threads released on one latch this is practically guaranteed on any real scheduler, but it is not latch-forced the way the batch tests are. Acceptable as written; a `CountDownLatch`-orchestrated overlap or a retry-until-applied mutator would make it airtight.

## 6. Files inspected

- `core/src/main/java/io/github/dp3510/core/tools/debugging/LogEventPipelineModule.java` (full)
- `core/src/main/java/io/github/dp3510/core/tools/debugging/LogEventRouterModule.java` (:60-219)
- `core/src/main/java/io/github/dp3510/core/tools/debugging/LogOutputModule.java` (:70-99, :230-280)
- `core/src/main/java/io/github/dp3510/core/registry/RegistryModule.java` (:99-298 + lock inventory grep)
- `core/src/main/java/io/github/dp3510/core/execution/ExecutionManagerModule.java` (:200-299)
- `core/src/main/java/io/github/dp3510/core/core/ModuleManager.java` (:111-144)
- All 3 new test classes (full reads)
- `plan/universal-registry/research/concurrency-model.md` §11-12, `ur-test-evidence.md`, `STATUS.md`, `sections/01-architecture-plan.md` ur-18 (~:524-548)
