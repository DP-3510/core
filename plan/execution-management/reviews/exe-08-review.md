# Review — EXE-08 (round 1)

- Step: EXE-08 — `LxCancellationTokenInt` impl: parent/child tokens, `checkpoint(location)` hot path, interrupt escalation, thread tracking
- Stage: implementation review
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/execution/ExecutionCancellationToken.java` — full read (315 lines).
- `core/src/main/java/io/github/dp3510/core/execution/ExecutionCancellationTokenModule.java` — full read (56 lines).
- `core/src/main/java/io/github/dp3510/core/interfaces/LxCancellationTokenInt.java` — full read (comment-only pinning verified against exe-01-review obs #2).
- `core/src/test/java/io/github/dp3510/core/execution/ExecutionCancellationTokenModuleTest.java` — full read (271 lines, 10 tests).
- `core/src/main/java/io/github/dp3510/core/tools/debugging/ProcessingResult.java` lines 140–215 — confirmed `successWithoutOutput`/`errorWithoutOutput` 3-arg overloads exist and suppress log emission as used.
- Plan: `sections/05-execution-engine.md` §5.4 (lines 81–110) + EXE-08 step block (lines 248–262); `reviews/exe-01-review.md` obs #2 (awaitCheckpoint semantics pinning).
- `STATUS.md` EXE-08 row + implementer notes (line ~286).
- `git status`/`git log`: HEAD `295d4cd`, no commits by this step; new files untracked under `execution/` + `execution/` test tree (sibling steps EXE-03/06/09/12 share the untracked tree — expected turbulence).

## Independent verification

1. **Scope** — clean. Step-owned files: `execution/ExecutionCancellationToken.java`, `execution/ExecutionCancellationTokenModule.java`, `execution/ExecutionCancellationTokenModuleTest.java`, comment-only additions to `interfaces/LxCancellationTokenInt.java` (file itself is untracked from EXE-01; signatures unchanged — verified against §5.4 sketch: 6 methods, identical). No commits; no foreign files touched.

2. **Token semantics vs §5.4** —
   - *Volatile state*: `volatile cancellationRequested`/`cancellationReason`; reason stored before flag inside `stateLock` → volatile release/acquire ordering guarantees no flag-without-reason observation. First-reason-wins: second `requestCancellation` skips the write, returns success/data=true (idempotent).
   - *Parent/child cascade*: `isCancellationRequested`/`getCancellationReason` walk the parent chain **iteratively** (`while (cursor != null)`) — no recursion, no stack risk; child cancel stays local (own flag only), parent/global cancel observed by all descendants at check time. Zero eager propagation — matches §5.4 line 108 exactly.
   - *checkpoint hot path*: `lastCheckpointLocation = location` (reference store, no copy) + `volatile checkpointVersion++` + `awaitCheckpointCount > 0`-gated `synchronized(awaitLock).notifyAll()` + `CopyOnWriteArrayList` indexed iteration with per-hook try/catch. **Zero allocation/logging on the happy path** — the only `ProcessingResult` constructions are inside catch blocks (failure-only). Returns `!isCancellationRequested()` → false once cancelled, still records location (diagnostics preserved post-cancel, documented judgment).
   - *awaitCheckpoint pinned semantics* (obs #2 resolved): version captured inside `awaitLock` BEFORE `awaitCheckpointCount++` → a checkpoint racing entry is still caught by the version compare on first loop iteration (no missed wakeup — notify is only the early-wake optimization, version check authoritative). Returns `successWithoutOutput(INFO, data=true)` checkpoint-fired / `successWithoutOutput(INFO, data=false)` timeout / `errorWithoutOutput(WARNING, data=false)` cancelled-or-interrupted with `Thread.currentThread().interrupt()` restore; `timeoutMillis <= 0` → deadline already past → single non-parking check. All `*WithoutOutput` — wait loops cannot spam logs. Matches the interface comment verbatim.
   - *Interrupt escalation*: `requestCancellation(reason, interruptThreads)` sets flag+reason once, `notifyAll`s awaiters **outside** `stateLock`, then interrupts a `toArray` snapshot of `trackedThreads` with per-thread try/catch. Single-arg delegates with `interruptThreads=true` per §5.4 notation.
   - *Thread tracking*: `trackCurrentThread`/`untrackCurrentThread` register the calling thread on the token **and every ancestor** (iterative walk) — so a parent cancel's `interruptTrackedThreads` reaches threads registered via descendant tokens; a child cancel interrupts only its own subtree. `Collections.newSetFromMap(new ConcurrentHashMap<>())` per §5.4. Bounded set, `finally`-untrack documented.
   - *Module-as-root*: `ExecutionCancellationTokenModule extends ExecutionCancellationToken` with `super("global-root", null)` — the module instance IS the root token; `createToken(ownerId)` → `createChildToken` (child of root = workload scope); `createChildToken(parent, id)` validates `instanceof` then delegates (task scope). Parent-chain wiring makes module-level cancel cascade to every descendant via check-time walk — verified by test asserting `module` is `workload.getParentToken()` and root cancel isolation for foreign trees.

3. **Off-interface methods** — `trackCurrentThread`/`untrackCurrentThread`/`createChildToken` live on the concrete class, not `LxCancellationTokenInt`. Sanctioned: §5.4 line 108 calls `createChild()` "internal method on module" and line 110 describes track/untrack as engine wrapper internals; comments mark them INTERNAL. Acceptable.

4. **Tests** — 10 tests genuinely cover the acceptance list: checkpoint true→false + location recording; idempotent first-reason-wins; child-local vs parent-cascade vs root isolation (incl. foreign-tree isolation); interrupt escalation gated by flag (cooperative cancel leaves worker parked 400 ms, escalated cancel interrupts tracked descendant thread, all three tracked sets drain to 0); awaitCheckpoint wake-on-checkpoint / timeout / non-positive-non-parking / cancel-returns-`success=false`; hook fan-out order; createChild validation. Concurrency tests use real threads + `join` timeouts, daemon threads, no sleeps-as-assertions except bounded waits.

5. **Style** — `ProcessingResult<T>` discipline throughout (validators log + return false, callers return "Wrong input args."); every method try/catch-wrapped with `LogStatus.EXCEPTION` + `e`; member ordering VARIABLES→CONSTRUCTORS→GETTERS & SETTERS→VALIDATORS→interface impl→INTERNAL→TOOLS; one-param-per-line signatures incl. empty-arg constructor quirk; import sections `// java`/`// mvn`/`// own`; no Javadoc/`var`/streams/lambdas/enhanced-for in main code; test file uses anonymous `Runnable`/hook classes consistent with repo test precedent. `track/untrack` return `void` — simple non-failing state helpers, within the exempt category.

6. **Build** — in-repo `mvn` not attempted (known sibling `mvn clean` turbulence documented by implementer + EXE-09 reviewer). **Isolated verification produced by this reviewer**: `cp -r core/core /tmp/review-exe08/core && mvn -B -ntp clean verify` → **BUILD SUCCESS**, Tests run: **676, Failures: 0, Errors: 0, Skipped: 0** (~30 s), jar `core-2.0.0-beta-01-SNAPSHOT.jar` built, jacoco 191 classes. `ExecutionCancellationTokenModuleTest`: **10 tests, 10 green**. The sibling EXE-09 flaky test that failed both prior isolated runs passed this time — consistent with its known flakiness, not this step.

## Findings

None blocking.

## Non-blocking observations

- `awaitCheckpoint` parked on a **child** token is not woken by ancestor cancellation or ancestor checkpoints — `awaitLock`/`notifyAll` are per-token and `requestCancellation` only notifies its own awaiters. A descendant awaiter observes ancestor cancel only at its loop's next wake (timeout or spurious), then returns `success=true/data=false` ("timeout") rather than promptly `success=false` ("cancelled"). Bounded by the caller's timeout; consistent with the implementer's documented judgment call ("engine calls await on the token it owns"). EXE-11/manager authors should be aware: await on the token scope that owns the wait, or accept timeout-bounded cancel latency.
- `checkpoint()` fires registered hooks **before** the cancellation check and hooks fire on post-cancel calls too — documented judgment call; hooks are diagnostic notifications, ordering is defensible.
- Repeated `requestCancellation` re-interrupts currently-tracked threads (interrupt is level-triggered anyway; harmless).
- `getCancellationReason()` returns the **nearest** ancestor's non-null reason — child-local reason correctly shadows parent reason; matches "first reason wins" within each token.
- `checkpointVersion` is a volatile `long` incremented non-atomically — concurrent checkpoint calls can lose an increment, but monotonicity is preserved and awaitCheckpoint only needs `!=` detection. No issue.
- Registration wiring (ModuleManager key, EXE-17 init) deliberately deferred — module is a plain class; noted in implementer notes, consistent with step boundary.

## Verdict rationale

Every acceptance criterion is met with direct code + independently reproduced test evidence: hot-path `checkpoint()` allocates/logs nothing per call (verified line-by-line) and returns false once cancelled; child cancel stays local while parent/global cancel cascades via iterative check-time parent walk; `mvn clean verify` equivalent green on an isolated copy (676 tests, 0 failures, EXE-08 suite 10/10). Interrupt escalation reaches descendant-registered threads through ancestor registration; module-as-root cascade verified. awaitCheckpoint pinned semantics match the interface comments exactly (obs #2 closed). Style and scope clean, no commits. **APPROVED** — no further review pass required for this step.
