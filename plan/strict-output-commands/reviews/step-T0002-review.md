# Review — T-0002 (CAPTURE_LOCK/OUTPUT_LOCK ABBA deadlock, universal fix)

- Step: T-0002 (mailbox task, orch/inbox/T-0002.md)
- Stage: fix review, round 1
- Date: 2026-12-15
- Verdict: **CHANGES_REQUESTED**

## Evidence inspected

- `git diff` of all six changed production/test files plus the new
  `TerminalSessionCaptureDeadlockTest.java`; full read of
  `TerminalSessionCaptureController.java`, `FileLogSink.java`, `LogOutput.java`,
  `FileLoggingController.java`, `ConsoleLogSink.java`, and the lock regions of
  `TransientProgressFooterController.java` / `ConsoleController.java`.
- `ProcessingResult` constructor → `tryOutPut()` → `LogOutput.print` →
  `synchronized(OUTPUT_LOCK)` → `SINK.print` → `ConsoleLogSink` →
  `System.out.println` → (when the footer wrapper is installed)
  `FooterAwareOutputStream.write` → `writeAppChunk` → `synchronized(WRITE_LOCK)`;
  and → `SessionCaptureOutputStream.write` → `appendCapturedBytes` →
  `synchronized(CAPTURE_LOCK)`. Both directions of the ABBA cycle are confirmed
  in code.
- Reviewer-run verification:
  `mvn -B -ntp -f core/pom.xml test -Dtest='TerminalSessionCapture*,FileLog*,Console*,TransientProgress*'`
  → exit 0; surefire reports: `TerminalSessionCaptureDeadlockTest` 1/1,
  `TerminalSessionCaptureControllerTest` 9/9, `FileLoggingIntegrationTest` 18/18,
  `FileLoggingRebuildIntegrationTest` 5/5, `FileLogSinkTest` 5/5,
  `TransientProgressFooterControllerTest` and `ConsoleControllerTest` green.
  (First run showed transient `NoClassDefFoundError`s caused by a concurrent
  agent rebuilding `target/`; clean rerun passed.)

## What is correct

- `TerminalSessionCaptureController`: every public entry point (`start`,
  `stop`, `recordUserInput`, `recordSessionEntry`, `appendDirectSessionText`)
  now computes the outcome under `CAPTURE_LOCK` and constructs
  `ProcessingResult` only after release. `reportFailure` defers the console
  warning via `deferredFailureException` + `emitDeferredFailure()`;
  `CaptureByteDecoder` stores `decodeException` and reports it post-lock via
  `LogOutput.printStreamFailure`. Stream write/flush paths report decode and
  downstream failures without `ProcessingResult`. Return semantics
  (success/error data, messages) are preserved.
- `LogOutput.printStreamFailure` (LogOutput.java:67-87): ThreadLocal guard is
  set before `System.err.println` and cleared in `finally` — recursion-safe,
  exception-swallowing. Correct.
- `captureDirectWriteQuietly` (TerminalSessionCaptureController.java:452-476)
  mirrors `captureDirectWrite`'s checks and returns a boolean tri-state via
  `appendDirectSessionTextInternal` (null = inactive, TRUE = written,
  FALSE = failed); the public `captureDirectWrite` path is unchanged.
- `FileLogSink`: `print`/`close` now hold the sink monitor only around `write`;
  `reportFailure` defers to `emitDeferredFailure()` which prints after the
  monitor is released. Flush/close semantics preserved.
- `ConsoleController.writeChunk` and `TransientProgressFooterController`.
  `writeAppChunk`/`flushAppStream`/`writeRaw` now use `printStreamFailure` /
  `captureDirectWriteQuietly` on the stream-write path.
- Deadlock tests genuinely exercise the hazard: the producer thread loops
  `LogOutput.print` (holds `OUTPUT_LOCK`, blocks on `CAPTURE_LOCK` /
  `WRITE_LOCK`) while `stop()`/`stopWithResult()` runs on a bounded daemon
  thread with join timeouts; on the old code the stopper held `CAPTURE_LOCK`
  while constructing `ProcessingResult` → `OUTPUT_LOCK`, so the ABBA cycle
  would trigger with high probability within the 10/5 cycles.

## Blocking findings

1. **Residual `ProcessingResult` constructions inside `WRITE_LOCK` —
   `TransientProgressFooterController.java:185` and `:194`.**
   `renderFooterBlock` returns `ProcessingResult.success(...)` from inside
   `synchronized (WRITE_LOCK)` (block opens at line 180). `WRITE_LOCK` is on
   the logging path: `LogOutput.print` holds `OUTPUT_LOCK` →
   `ConsoleLogSink` → `System.out.println` → `FooterAwareOutputStream.write`
   → `writeAppChunk` → `synchronized(WRITE_LOCK)` (verified:
   TransientProgressFooterController.java:420, 573-586). Thread A holds
   `WRITE_LOCK` and blocks acquiring `OUTPUT_LOCK` in the result constructor;
   thread B holds `OUTPUT_LOCK` and blocks acquiring `WRITE_LOCK` in
   `writeAppChunk` — the identical ABBA shape this task was chartered to
   eliminate universally. This file was modified by this change precisely for
   this hazard class, so the audit is incomplete. Fix the same way: compute
   the outcome under `WRITE_LOCK`, release, then construct the result.

## Non-blocking observations

- `TransientProgressFooterController.java:363`: `ProcessingResult.error`
  inside `synchronized (INSTALL_LOCK)` (`ensureInstalled`). `INSTALL_LOCK` is
  not currently reachable from the `LogOutput.print` path, so this is latent
  rather than the verified cycle — but it is the same pattern and cheap to
  align.
- `FileLoggingController.startWithResult`/`stopWithResult`
  (FileLoggingController.java:93-151) construct `ProcessingResult` inside
  `synchronized (LIFECYCLE_LOCK)`. `LIFECYCLE_LOCK` is not on the
  `OUTPUT_LOCK` path today; latent only.
- `isActiveCaptureStream`
  (TerminalSessionCaptureController.java:405-418) can construct
  `ProcessingResult.error` on its catch path and is now invoked by
  `captureDirectWriteQuietly` under caller-held `WRITE_LOCK`/console locks;
  the `instanceof` check makes this effectively unreachable, but it is a
  theoretical residual.
- Other `synchronized` blocks in `TerminalProgress*`, `PerformanceMonitor`,
  `CommandInputStream`, `TerminalCommandController`, `ModuleManager` contain
  `ProcessingResult` constructions; none were proven reachable from the
  `OUTPUT_LOCK` stream-write path in this review, but the "universal audit"
  claim is not fully evidenced — the implementer report should state which
  sites were audited and why they are safe.

## Required after fixes

Another review pass is required: re-check the two `WRITE_LOCK` sites (and
ideally `INSTALL_LOCK`) use compute-under-lock / construct-after-release, and
re-run the targeted test command.
