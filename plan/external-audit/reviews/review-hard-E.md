# Review: hard-E — AsyncFileLogSinkModule close/delegate-close race

**Verdict: CHANGES-NEEDED** — production fix is correct, but the new regression test fails deterministically in this worktree (writer-thread lookup races the writer's exit).

## Scope reviewed

- `core/src/main/java/io/github/dp3510/core/tools/debugging/AsyncFileLogSinkModule.java` (diff vs HEAD: `delegateClosed` → `volatile` :29, new `AtomicBoolean delegateCloseDropReported` :30/:42, `writeEntry` drop-gate :138-160)
- `core/src/test/java/io/github/dp3510/core/tools/debugging/AsyncFileLogSinkModuleTest.java` (:412-497 new test; file is `@Tag("concurrency")`)
- `FileLogSinkModule.java` confirmed untouched (`git diff --stat` shows only the test file +85; main file diff is Async-only).

## Production-code correctness — PASS

- **Flag ordering**: `delegateClosed = true` is written at :243 inside `synchronized (CLOSE_LOCK)` (:239) *before* `delegate.close()` at :246. `writeEntry` reads the `volatile` flag at :145, so the write is safely published to the writer thread (volatile write → volatile read happens-before). Claim verified.
- **Residual race is safe**: a writer that reads `delegateClosed == false` can still enter `delegate.print` concurrently with `delegate.close()`. This is benign because `FileLogSinkModule.print` (:59/:72) and `close` (:254) both synchronize on `this`, and `write()` re-checks `closed` under that monitor (:84) — the two calls serialize, and a post-close print is a no-op. The new gate only needs to stop *queued-tail* writes after the delegate is gone, which it does.
- **No silent loss**: every drop path has a report — (a) `enqueue` post-put re-check removes raced entries and reports (:87-88); (b) the new `writeEntry` gate reports once via `delegateCloseDropReported.compareAndSet` (:146-147); (c) `drainAfterInterrupt` exit on `closed && queue empty` is covered by (a); (d) interrupted join reports the tail summary (:228). The one-time CAS report preserves ki-14's report-never-lose contract without per-line flooding. `drainRemainingEntries`/`drainAfterInterrupt` correctly funnel through `writeEntry`, so no extra checks needed.
- **Normal close path unchanged**: `close()` → marker → `join()` → `finally closeDelegate()`; writer is dead before `delegateClosed` is set, so the gate never triggers on the clean path.

## Test correctness — FAIL (deterministic in this environment)

`testInterruptedCloseDropsTailInsteadOfWritingAfterDelegateClose` (:412-497) reproduces the race correctly in design — latch-coordinated (`writerEntered`, `releaseWriter`), no sleeps for synchronization (`Thread.sleep(500)` at :460 is only an "is closer still alive" guard, acceptable). However:

- **Bug**: `releaseWriter.countDown()` (:472) runs *before* `findWriterThread()` (:474). Once released, the writer finishes the blocked `super.print` (no-op — delegate already closed), drains the 10 queued entries through the drop gate, hits `CLOSE_MARKER`, and exits — all in microseconds. `findWriterThread()` only matches `thread.isAlive()` (:498), so it returns `null` → `assertNotNull` fails at :475.
- **Observed**: `mvn -B -ntp -f core/pom.xml -Pconcurrency-tests test -Dtest='AsyncFileLogSinkModuleTest'` → `Tests run: 9, Failures: 1` — `file log writer thread not found`. Re-run of the single test alone → same failure twice in a row. The implementer's claimed 9/9 green was timing luck; on this machine the writer consistently wins the race.
- **Suggested fix** (test-only): capture the writer `Thread` *before* `releaseWriter.countDown()` — while it is guaranteed alive, blocked inside `delegate.print` — then count down and `join()` the captured reference. Alternatively drop the liveness requirement and assert on the report + file content only (the meaningful assertions are at :479-488 and don't need the thread handle).

## Verification runs

- `mvn -B -ntp -f core/pom.xml -Pconcurrency-tests test -Dtest='AsyncFileLogSinkModuleTest'` → **FAIL** (1/9, the new test, as above). The other 8 tests pass, including the pre-existing interrupted-close test.
- Full `mvn -B -ntp -f core/pom.xml test` → **BUILD SUCCESS, Tests run: 1211, Failures: 0, Errors: 0** — no sibling `NoClassDefFoundError` noise this run. Caveat: default surefire excludes the `concurrency` tag, so this green run does NOT include `AsyncFileLogSinkModuleTest`; the targeted `-Pconcurrency-tests` failure above stands.
- `check-docs.sh` not required (no docs touched).

## Findings summary

1. **[blocking]** Test :472-477 ordering makes `findWriterThread()` racy — fails deterministically here. Move thread capture before `countDown()`, or remove the thread-liveness assertion.
2. Production change itself is sound: volatile flag set before delegate close under `CLOSE_LOCK`, drop-gate with one-time report, no silent-loss path, FileLogSinkModule correctly left untouched.
