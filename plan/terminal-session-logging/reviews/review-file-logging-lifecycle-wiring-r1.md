# Review — file-logging-lifecycle-wiring (round 1)

- Step id: `file-logging-lifecycle-wiring`
- Stage: implementation
- Review round: 1
- Date: 2026-12-12
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/tools/debugging/FileLoggingController.java`
  — full file read (438 lines) plus `git diff` of the file (only file changed by this
  step; other worktree modifications belong to previously accepted steps).
- `core/src/main/java/io/github/dp3510/core/tools/debugging/TerminalSessionCaptureController.java`
  — API surface verified: `start(Path, String)` (lines 142-195), `start(FileLoggingConfigurations, Path)`
  overload (122-140), `stop()` (197-248), `recordUserInput(String, String)` (250-269),
  `captureDirectWrite`/`isActiveCaptureStream` (271-307).
- Contract: `plan/terminal-session-logging/sections/terminal-session-capture.md` §3
  (lines 163-221), §5 (260-304); `sections/steps-core.md` step
  `file-logging-lifecycle-wiring` (105-122) and `terminal-io-capture-hooks` (124-147).
- Reviewer-run verification: `cd core && mvn -q compile && mvn -q test-compile` → exit 0.

## Acceptance criteria check

1. **`startWithResult` installs capture after `LogOutput.setFileSink` when
   `FILE_LOGGING_TERMINAL_CAPTURE` is true; failure logs error and does not fail
   startup.** SATISFIED. `FileLoggingController.java:102-108` — capture block sits
   after `LogOutput.setFileSink` (94), `running = true` (96), `ACTIVE_CONTROLLER`
   (97), `ensureShutdownHook()` (98), i.e. strictly after every §3 prerequisite.
   Uses the normative `start(runDirectory, FILE_LOGGING_TERMINAL_SESSION_FILE_NAME)`
   signature. On `!getSuccess()` an ERROR `ProcessingResult` is logged and the method
   continues to the success return — best-effort per §3. If `start` itself threw, the
   outer catch routes to `closePartiallyStartedResources`, which stops capture first —
   no leak.

2. **`stopInternal` and `closePartiallyStartedResources` stop capture before sink
   close and directory rename.** SATISFIED. `stopInternal` (370-385): capture
   `stop()` + null at 370-376 runs BEFORE `LogOutput.clearFileSink`/`fileLogSink.close()`
   (378-382) and before `renameRunDirectoryForFinish()` (384) — the session writer is
   flushed/closed while `<run>` still exists, exactly the §3 ordering. Stop failure is
   logged and shutdown continues. `closePartiallyStartedResources` (406-415) mirrors
   stop-first ordering for the partial-start failure path and ignores the result,
   consistent with the existing ignored sink errors in that method.

3. **`recordTerminalSessionInput(String, String)` delegates to the capture
   controller.** SATISFIED. Lines 46-59: returns success/`false` when `!running` or
   controller null, otherwise delegates to
   `terminalSessionCaptureController.recordUserInput(input, inputKind)`; exceptions
   become `ProcessingResult.error(EXCEPTION, ...)`. Signature `(String input,
   String inputKind)` returning `ProcessingResult<Boolean>` matches §5 exactly —
   `Terminal.processTerminalInput` will call
   `fileLoggingController.recordTerminalSessionInput(input, inputKind)`; no mismatch
   to flag for `terminal-io-capture-hooks`.

4. **`cd core && mvn -q compile` passes.** SATISFIED — reviewer ran
   `mvn -q compile && mvn -q test-compile`, both exit 0.

## Ordering scrutiny (per assignment)

- **Rebuild-conf restart path** (`$ build-configurations-modules` →
  `restartFileLoggingIfNeeded` → `stopWithResult` → `stopInternal` → `startWithResult`):
  covered — `stopInternal` stops the old capture (conditional stream restore handled
  inside `TerminalSessionCaptureController.stop`, inert pass-through otherwise per §3
  accepted edge), `startWithResult` installs a fresh controller wrapping the then-current
  `System.out`. `updateConfigurations` correctly untouched — capture fields are
  lifecycle settings (§3/§4), changes always take the full stop/start path.
- **Partial-start failure path**: `closePartiallyStartedResources` stops capture
  before sink cleanup; also reached from the `startWithResult` catch. Covered.
- **Capture start failure cannot abort file logging**: failure branch only logs;
  verified `TerminalSessionCaptureController.start` failure modes (writer-create
  error, stream-install error) leave `captureActive=false`, so the retained field is
  inert — `stop()` returns success/`false`, `recordUserInput` no-ops.
- **Shutdown-hook path**: `finishFromShutdownHook` → `stopInternal` — capture stopped
  before rename, same ordering.

## Style conformance

Params one-per-line with `) {` on its own line; try/catch with `LogStatus.EXCEPTION`;
`ProcessingResult` returns with meaningful payloads; lowercase `//` comments matching
the file's existing convention; no lambdas/streams/`var`; English messages end with
periods. `recordTerminalSessionInput` placement after getters is consistent with this
file, which carries no section comments.

## Findings

No blocking findings.

## Non-blocking observations

- On capture start failure the `terminalSessionCaptureController` field stays
  non-null until stop; harmless because every downstream call no-ops on inactive
  capture. No change required.
- In `closePartiallyStartedResources` the capture `stop()` result is discarded —
  consistent with the method's existing fire-and-forget cleanup of `fileLogSink`.
- Edge already documented in §3 (accepted): a `start()` stream-install failure can
  leave an inert capture `PrintStream` as `System.out`; it forwards downstream and
  appends nothing. Owned by the already-accepted controller step, not this one.

## Re-review requirement

None — step approved as implemented.
