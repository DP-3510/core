# Review — mm-1 (round 2, focused re-review of B1)

- Step: `mm-1` — ModuleManager hardening (F44, F45, F43-stage-1, F16)
- Stage: implementation review — re-review of the single round-1 blocker only
- Date: 2026-12-18
- Verdict: **APPROVED**

## Scope

Round 1 (`reviews/review-mm-1.md`) returned CHANGES_REQUESTED with one blocker: B1 — no concurrency test for the new `CORE_LIFECYCLE_LOCK`. All functional acceptance criteria had already passed; production code needed no changes. This pass reviews only the added test `testConcurrentLifecycleWritesSerializeUnderLifecycleLock` plus its counting harness, and re-runs the test class.

## Evidence inspected

- `core/src/test/java/io/github/dp3510/core/ModuleManagerRuntimeTest.java:421-607` — the new test, `runLifecycleWriters` helper (latch-gated thread fan-out), and `LifecycleWriteCapture` interceptor.
- `core/src/main/java/io/github/dp3510/core/core/ModuleManager.java:355-455` — `CORE_LIFECYCLE_LOCK`, `setCoreLifecycleStatus` (read-check-write under the monitor, :370-382), reject branch (:376-379), FAILED milestone emission outside the lock (:386-394), `isCoreLifecycleTransitionPermitted` (:418-438).
- `core/src/main/java/io/github/dp3510/core/core/ModuleManagerModule.java:691-726` — `storeModule` → `MODULE_STORE.replace` with the F16 failure-surface lines.
- `core/src/main/java/io/github/dp3510/core/registry/RegistryModule.java:424-444, 1192-1233, 1438-1464` — `replace`/`applyTypedReplace`/`toOperationResult`: a successful store emits exactly one INFO line `"The typed entry [<type.getName()>] was stored in registry [<id>]."` containing `io.github.dp3510.core.lifecycle.CoreLifecycleStatus`; LOCKED-registry and arg-validation rejections also carry the type name but are unreachable here (MODULE_STORE is constructed non-root and defaults to `RegistryLockState.UNLOCKED`, :105/:124/:137; nothing in the test locks it).
- Reviewer-run verification: `mvn -B -ntp -f core/pom.xml test -Dtest='ModuleManagerRuntimeTest' -DfailIfNoTests=false` → **BUILD SUCCESS**, 16 tests, 0 failures/errors (was 15 before; the new test is the 16th).

## B1 resolution check

**Genuine concurrency.** `runLifecycleWriters` (test :490-529) starts 12 real `Thread`s, each counting down `ready`, blocking on a shared `start` latch released only after all are parked, then calling `ModuleManager.setCoreLifecycleStatus` once; all threads are `join`ed before assertions (join gives happens-before for the captured counts and the final-state read). This is a real race on the read-check-write pair, not a simulated interleaving.

**Deterministic assertions under the correct lock.**

- Phase A (:435-452): baseline `SHUTTING_DOWN` via the test seam, `capture.reset()`, then 12 writers with targets cycling TERMINATED/STARTED/FAILED/BASIC_STARTED (3 writers per target). From `SHUTTING_DOWN` the transition table (`ModuleManager.java:428-429`) permits only `TERMINATED`; once the first TERMINATED stores, `from == TERMINATED` rejects everything including further TERMINATED writes (:422-423). Serialized under the lock this yields **exactly 1 store + 11 rejects** deterministically — the assertions at :450-451 are exact, not probabilistic.
- Phase B (:454-479): baseline `NOT_STARTED`, 12 writers over 5 targets; asserts `storeCount >= 1`, `storeCount + rejectCount == 12` (every call accounted for exactly once), and the stored state is one of the five legal non-NOT_STARTED outcomes. Under the correct lock the sum is deterministic; the final-state set covers every reachable terminal of the table.

**Would it catch a missing/broken lock?** Yes — via Phase A. Replacing `synchronized (CORE_LIFECYCLE_LOCK)` with `synchronized (new Object())` (or hoisting validation out of the monitor) removes mutual exclusion: the three TERMINATED-target writers can all read `SHUTTING_DOWN` before any store lands, pass validation, and each store — `STORE_COUNT` becomes 2 or 3 and `assertEquals(1, ...)` fails. The race window is the `getCoreLifecycleStatus()` read (which itself takes the MODULE_STORE `MUTATION_LOCK`) plus the `storeModule` write — non-trivial, and 12 threads released simultaneously on one latch maximize collision. The implementer's mutation-check claim is credible by this reasoning; I did not re-run the mutation myself (production code untouched this round). Phase B alone would *not* detect the missing lock (its assertions hold either way), but it is supplementary accounting coverage, not the detector — acceptable.

**Counting soundness.** Each `setCoreLifecycleStatus` call produces exactly one counted line:

- Permitted write → `storeModule` → `MODULE_STORE.replace` → one INFO `"The typed entry [io.github.dp3510.core.lifecycle.CoreLifecycleStatus] was stored ..."` → `STORE_COUNT++` (:599-600). The FAILED milestone line (`"Core lifecycle entered the terminal [FAILED] state: ..."`, emitted outside the lock at `ModuleManager.java:386-394`) matches neither pattern, so a FAILED store is still counted exactly once.
- Rejected write → one ERROR `"Cannot transition the core lifecycle from [...]"` → `REJECT_COUNT++` (:601-602); the method returns immediately, no second line.
- No path produces both or neither *in this test*: the only uncounted outcomes would be registry-level failures (LOCKED store, invalid args), unreachable because MODULE_STORE stays UNLOCKED and args are valid; `setCoreLifecycleStatusForTests` baseline writes do emit store lines but `capture.reset()` runs after each baseline (:441, :459). Counters are `AtomicInteger` — safe under concurrent interceptor invocation; `join()` orders all events before the asserts.

**Style/conventions.** Anonymous `Runnable` (no lambdas), `CountDownLatch`/`AtomicInteger`, params one-per-line, section comments, no Javadoc — consistent with repo and DP-3510 style. Test-only seam usage is correct (baselines via `setCoreLifecycleStatusForTests`; production setter under test).

## Findings

None blocking.

## Non-blocking observations

1. Phase B's assertions (`sum == 12`, final-state whitelist) are invariant under a missing lock — they verify accounting completeness, not serialization. Phase A carries the detection load alone. If a future refactor weakens Phase A, Phase B will not compensate. Not worth a re-spin.
2. The store-count pattern (`message.contains(CoreLifecycleStatus.class.getName())`) would also match the F16 failure line `"Cannot store the typed module [io...CoreLifecycleStatus]."` (`ModuleManagerModule.java:720`) — a failed store would double-count as a store. Unreachable here (replace cannot fail on an UNLOCKED non-root store with valid args), but the coupling is worth knowing if the harness is reused.
3. Concurrency tests are inherently probabilistic; Phase A's detection depends on the three TERMINATED writers overlapping their read-check-write windows. The latch-gated simultaneous release plus the non-trivial read path make this highly likely, and the implementer reports the `new Object()` mutation did fail — acceptable evidence for a unit-level concurrency test (no jcstress infra required by the plan for this step).

## Re-review required?

No. B1 is resolved; the step is approved. Production code unchanged since round 1's functional verification.
