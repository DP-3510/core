# Review — fix-02 (round 1)

- Step: fix-02 — Make `ExecutionCancellationToken.checkpointVersion` increments atomic
- Stage: implementation | Review round: r1 | Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- Diff (uncommitted, working tree on `dev`):
  - `core/src/main/java/io/github/dp3510/core/execution/ExecutionCancellationToken.java`
  - `core/src/test/java/io/github/dp3510/core/execution/ExecutionCancellationTokenModuleTest.java`
- Full post-change source of `ExecutionCancellationToken.java` (all 316 lines read).
- Test file (all 399 lines read); `grep checkpointVersion` over `core/src` — only the 5 production sites (`:36,:56,:124,:224,:231`) and 2 test sites (`:374,:376`); no other readers/writers exist.
- Plan inputs: `sections/01-defect-fixes.md` fix-02 schema (lines 30-44), `research/execution-notify-cancel.md` claim E, `research/concurrency-contracts-time.md` R1, `STATUS.md`.
- Command run by reviewer: `mvn -B -ntp -f core/pom.xml test -Dtest=ExecutionCancellationTokenModuleTest` → **Tests run: 12, Failures: 0, Errors: 0, BUILD SUCCESS** (5.2 s). `git diff --check` clean on both files.
- Scope check: `git status --porcelain` confirms the only other modified files are `ExecutionManagerModule.java` / `ExecutionManagerModuleTest.java` (fix-01, already APPROVED) plus untracked `AGENTS.md`/`orch/` — no scope creep in fix-02's files.

## Acceptance-criteria verification

1. **Atomic version** — `checkpointVersion` is now `private final AtomicLong` (`ExecutionCancellationToken.java:36`), constructed `new AtomicLong(0L)` (`:56`), incremented via `incrementAndGet()` (`:124`). Matches spec option (a) exactly. `awaitCheckpoint`'s captured-version comparison reads atomically via `.get()` at `:224` (capture, inside `synchronized (awaitLock)` BEFORE `awaitCheckpointCount++`) and `:231` (loop re-check each iteration).
2. **awaitCheckpoint semantics preserved** — verified by trace, not just diff:
   - Capture-before-registration (`:221-225`) is unchanged; a checkpoint racing entry still differs from `observedVersion` and is caught by the first loop check.
   - Missed-notify window is closed by design: `checkpoint()` increments the version *before* the `awaitCheckpointCount > 0` gate (`:124-130`), and the waiter re-reads `.get()` on every loop iteration — a checkpoint that slips between `get()` and `count++` is detected as a version change without needing `notifyAll`.
   - Interrupt handling unchanged: `catch (InterruptedException)` restores the flag and returns WARNING/false (`:241-244`); `finally` decrements `awaitCheckpointCount` (`:245-247`); cancellation check precedes version check (`:228-232`) preserving pinned result semantics.
   - `awaitCheckpointCount` remains `volatile int` — pre-existing discipline untouched.
3. **No public API change** — field was and remains `private`; `AtomicLong` is never exposed; `LxCancellationTokenInt` contract untouched; `checkpoint()`/`awaitCheckpoint()` signatures unchanged. Backward-compat impact "none" holds.
4. **Hot-path constraint** — `checkpoint()` still does only reference stores + one atomic increment; no allocation added per call, no logging added. The only new allocation is the one-time `AtomicLong` in the constructor (`:56`). The "MUST NOT allocate or log per call" comment (`:121-122`) remains accurate.
5. **Regression tests** —
   - `testConcurrentCheckpointsProduceDistinctVersions` (`Test:253-296`): 8 threads × 250 `checkpoint()` calls gated by `startLatch`, exact final-version assertion `initial + 2000` via reflection probe (`readCheckpointVersion`, `:370-382`). Pre-fix this fails reliably (lost `volatile long ++` updates); post-fix deterministic. No sleep-as-sync; bounded `doneLatch.await(30s)`.
   - `testAwaitCheckpointObservesConcurrentCheckpointBurst` (`Test:299-361`): waiter parked in `awaitCheckpoint(15000)`; 4×100 checkpoint burst; asserts success+data=true. Covers the "waiter parked before a burst observes a change" criterion.
   - Reflection probe mirrors the fix-04-permitted test style; additive, no production seam added.
6. **Style** — 4-space indent, `// java`/`// mvn`/`// own` import sections, parameters one-per-line with `) {` on its own line (`readCheckpointVersion`, `:370-372`), anonymous `Runnable` (no lambdas, per repo test style), UPPER/lower comments consistent, no `var`/streams/Optional. Test file has no `// mvn`/`// own` imports needed — matches existing header.
7. **Tests green** — reviewer independently re-ran: 12 tests, 0 failures.

## Findings

None blocking.

## Non-blocking observations

- `testAwaitCheckpointObservesConcurrentCheckpointBurst` uses `Thread.sleep(200)` (`Test:313`) to let the waiter reach `awaitCheckpoint` before the burst — same pattern as the pre-existing `testAwaitCheckpointWakesOnCheckpoint`/`testAwaitCheckpointReturnsOnCancellation` (`:159,:216`). It is a settle delay, not correctness-critical synchronization (a too-early burst would only cause a rare false *failure*, never a false pass; the 15 s timeout bounds worst case). Acceptable; a `CountDownLatch`-based "waiter entered" seam would be marginally cleaner but is not required.
- `workers` list in test 1 (`Test:261,282`) is populated but never read — harmless reference retention consistent with keeping threads inspectable; cosmetic only.
- `java.util.concurrent.TimeUnit` is used fully-qualified inline (`Test:287`) rather than imported — cosmetic; existing file already imports `CountDownLatch`/`AtomicLong`.

## Re-review required?

No. Step is approved as implemented; no changes requested.
