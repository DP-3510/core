# Review — T-0002 (CAPTURE_LOCK/OUTPUT_LOCK ABBA deadlock, universal fix)

- Step: T-0002 (mailbox task, orch/inbox/T-0002.md)
- Stage: fix review, round 2
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- Full read of the current `TransientProgressFooterController.java` (all 618
  lines), `LogOutput.java`, `FileLogSink.java`, `FileLoggingController.java`,
  `TerminalSessionCaptureController.java`, the lock/failure regions of
  `ConsoleController.java`, the new `TerminalSessionCaptureDeadlockTest.java`,
  the `TerminalSessionCaptureControllerTest.java` diff, `git diff` of
  `ConsoleController.java` / `FileLogSink.java` / `FileLoggingController.java` /
  `LogOutput.java`, and `orch/outbox/R-0002.md`.
- Reviewer-run verification:
  `mvn -B -ntp -f core/pom.xml test -Dtest='TerminalSessionCapture*,TransientProgress*,Console*,FileLog*'`
  → BUILD SUCCESS, 100 tests, 0 failures. Surefire: `TerminalSessionCaptureDeadlockTest`
  1/1, `TerminalSessionCaptureControllerTest` 9/9 (incl. the new
  `testStopDoesNotDeadlockAgainstConcurrentLoggingProducer`),
  `TransientProgressFooterControllerTest` 22/22, `FileLoggingIntegrationTest`
  18/18, `FileLoggingRebuildIntegrationTest` 5/5, `FileLogSinkTest` 5/5,
  `ConsoleFooterCompositionTest` 32/32 and the rest of the Console*/FileLog*
  glob green. No flakes this run; no retry needed.

## Round-1 blocking finding — resolved

1. **`TransientProgressFooterController.renderFooterBlock` WRITE_LOCK sites —
   FIXED.** The `synchronized (WRITE_LOCK)` block (lines 182-243) now only
   computes flags (`sessionCommittedInsideLock`, `frameSkippedMidLine`,
   `frameWasRendered`, `caughtException`) and performs raw stream writes via
   `writeRaw`/`buildFooterBodyUnsafe`/`fetchFooterEraseSequence`. Every
   `ProcessingResult` is constructed after the lock is released (lines
   245-257). Verified there is no `ProcessingResult`/logging call inside the
   block: `writeRaw` (557-570) writes to `ORIGINAL_STREAM` and calls
   `captureDirectWriteQuietly` (boolean, no result); `writeRawBytes`,
   `updateCursorAtLineStart`, `redrawFooterUnderLock` contain no result
   construction. `hideFooter` (280-296) and `commit` (316-340) follow the same
   compute-under-lock / construct-after-release pattern.
2. **`ensureInstalled` INSTALL_LOCK site — FIXED (was non-blocking, now also
   clean).** The `synchronized (INSTALL_LOCK)` block (382-398) contains only
   `new PrintStream(new FooterAwareOutputStream(...))`, `System.setOut/setErr`
   and the `INSTALLED_WRAPPER` assignment; the peer-rejection
   `ProcessingResult.error` is constructed at line 401 after release.
   `restoreInstalledStreams` (413-434) holds `INSTALL_LOCK` only for the
   `INSTALLED_WRAPPER` clear; its catch-path result is outside the lock and
   `commit()` calls it after `WRITE_LOCK` is released.

## Other verification points

- **`LogOutput.printStreamFailure` redesign — sound.** Enqueue is
  `ConcurrentLinkedQueue.add` (lock-free, cannot block); the guard
  `ThreadLocal` is set only on the reporter thread (`drainStreamFailureQueue`,
  line 114) so a failing wrapped `System.err` inside the reporter drops
  recursive reports instead of looping; `finally` removes the ThreadLocal.
  The reporter is `setDaemon(true)` (line 106) so it cannot prevent JVM exit.
  `startFailureReporter` holds `FAILURE_REPORTER_LOCK` only for the
  check-and-set of `failureReporterRunning` and starts the thread outside the
  lock; the reporter never holds that lock during `System.err.println`, so no
  lock-ordering cycle is possible through it. `printStreamFailure` is itself
  exception-swallowing and null/empty-safe.
- **All failure-report call sites are queued.** Grep across
  `core/src/main/java`: every former `System.err.println` failure report now
  goes through `LogOutput.printStreamFailure` — `TerminalSessionCaptureController`
  (647, 661, 745, 769, 789), `FileLogSink.emitDeferredFailure` (246),
  `FileLoggingController.finishFromShutdownHook` (385),
  `ConsoleController.writeChunk`/`fetchLeaseOwnerAlive` (311, 962),
  `TransientProgressFooterController.writeAppChunk`/`flushAppStream`
  (478, 491, both called after `WRITE_LOCK`/outside any lock), and
  `LogOutput.print`'s own file-sink catch (184, still inside `OUTPUT_LOCK` but
  now lock-free enqueue). `ConsoleLogSink`'s `System.err.println` is the
  normal error-stream sink, not a failure report — correct as-is.
- **`FileLogSink`/`FileLoggingController`/`TerminalSessionCaptureController`**
  re-verified: sink monitor and `CAPTURE_LOCK` are released before
  `emitDeferredFailure`/result construction everywhere; `LIFECYCLE_LOCK`
  result constructions in `startWithResult`/`stopWithResult` remain but are
  not on the `OUTPUT_LOCK` path (unchanged latent note from round 1).
- **Deadlock tests still meaningful.** `TerminalSessionCaptureDeadlockTest`
  runs real `FileLoggingController.startWithResult`/`stopWithResult` cycles
  against a daemon producer looping `LogOutput.print` +
  `ProcessingResult.success` + `System.out.println` (which traverse
  `OUTPUT_LOCK` → capture wrapper → `CAPTURE_LOCK` and the `FileLogSink`
  monitor); the stopper runs on a bounded daemon thread with `join(15000)`
  and `assertFalse(isAlive)`. On the pre-fix code this reproduces the ABBA
  hang (implementer demonstrated a >3.5 min fork hang on HEAD code in R-0002).
  `testStopDoesNotDeadlockAgainstConcurrentLoggingProducer` covers the
  capture-controller boundary directly. Both passed in the reviewer run.
- **Audit-statement spot checks (SAFE claims verified).**
  - `TerminalProgressDisplayController.DISPLAY_LOCK`: `ProcessingResult`
    constructions do occur inside `synchronized (DISPLAY_LOCK)` (e.g.
    lines 133-141, 159+, 209+, 238+, 290+, 322+, 352+), which acquire
    `OUTPUT_LOCK` via result construction. Safe because the `OUTPUT_LOCK`
    downstream — `ConsoleLogSink`/`FileLogSink` prints and the
    `FooterAwareOutputStream`/`SessionCaptureOutputStream`/console wrappers —
    never calls into `TerminalProgressDisplayController`, so no thread holding
    `OUTPUT_LOCK`/`WRITE_LOCK`/`CAPTURE_LOCK` ever requests `DISPLAY_LOCK`.
    Lock ordering is consistently `DISPLAY_LOCK → OUTPUT_LOCK → WRITE_LOCK`;
    the reverse edges do not exist.
  - `ModuleManager` class lock: `initTerminal` constructs
    `ProcessingResult.success` inside `synchronized (ModuleManager.class)`
    (~line 496) and the `init*` methods do the same pattern; again the
    `OUTPUT_LOCK` path (sinks + stream wrappers only) never acquires
    `ModuleManager.class`, so no cycle. Same reasoning covers
    `TerminalProgress` `STATE_LOCK`/`RENDER_LOCK` and
    `TerminalProgressController.CONTROLLER_LOCK`: they may hold locks while
    constructing results, but nothing on the output path acquires them.
  - Residual (round-1 non-blocking, unchanged): `isActiveCaptureStream`
    (TerminalSessionCaptureController.java:405-418) can still construct
    `ProcessingResult.error` on its catch path and is invoked by
    `captureDirectWriteQuietly` under caller-held `WRITE_LOCK`; the preceding
    `instanceof` check makes the catch effectively unreachable.

## Non-blocking observations

- `LogOutput.drainStreamFailureQueue`: a message enqueued in the narrow
  window between the reporter's `STREAM_FAILURE_QUEUE.isEmpty()` check and
  `failureReporterRunning = false` (the producer's `add` does not take
  `FAILURE_REPORTER_LOCK`) can be orphaned until the next failure report
  starts a fresh reporter. Also, if the reporter thread dies from an `Error`
  (the inner catch covers only `Exception`), `failureReporterRunning` stays
  `true` and the queue would grow unboundedly. Both affect only best-effort
  console failure reporting — no deadlock or correctness impact; acceptable
  for this fix.
- The working tree contains unrelated concurrent-step changes
  (`FileLoggingController` `current-run` rename, `AnsiText`, `Output`,
  `TerminalTest`, env examples). They are outside T-0002's scope; the
  publication step must split commits per repo rules.

## Required after fixes

None. Another review pass is not required; the step may proceed to
publication planning (with the commit-splitting caveat above).
