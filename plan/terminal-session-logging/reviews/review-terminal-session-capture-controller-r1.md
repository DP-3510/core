# Review — terminal-session-capture-controller (round 1)

- Step id: `terminal-session-capture-controller`
- Stage: implementation
- Review round: r1
- Date: 2026-12-12
- Verdict: **APPROVED** (REVIEWED-ACCEPTED)

## Evidence inspected

- Implementation: `core/src/main/java/io/github/dp3510/core/tools/debugging/TerminalSessionCaptureController.java` (new, 598 lines — the only file in this step's diff scope; `git status` shows no other capture-controller files).
- Contract: `plan/terminal-session-logging/sections/terminal-session-capture.md` §2 (architecture/API/inner classes/byte pipeline/sanitizer/failure policy), §5 lifecycle, §6 capture semantics, §8 edge cases.
- Reference style: `FileLogSink.java`, `FileLoggingController.java` headers and `reportFailure` pattern.
- Reviewer-run verification:
  - `cd core && mvn -q compile` → exit 0 (no output).
  - Independent probe `/tmp/tsc-review/Probe.java` against `core/target/classes`: session file contained ANSI-stripped text only (no ESC byte), `€` written byte-wise via `System.out.write(int)` decoded intact, `\r`-separated footer-style frames each landed on their own line, `[user-input:command] $ help` and `[user-input:command-answer] s3cr3t` recorded, `captureDirectWrite` on a plain `PrintStream` appended `bypass-line` exactly once, and on the active capture stream produced zero duplicates.
  - Probe2: disabled overload (`FILE_LOGGING_TERMINAL_CAPTURE=false` via full ctor) returned `success=true, data=false`, left `System.out` untouched, created no files.

## Scrutiny results (assignment focus areas)

- **Self-capture guard — CORRECT.** `captureDirectWrite` resolves volatile `ACTIVE_CONTROLLER`, returns early when `isActiveCaptureStream(targetStream)` is true (instanceof `SessionCapturePrintStream` + per-instance `isActive()` flag). Verified empirically: write targeted at the live capture stream is captured once by the stream itself and skipped by the hook (doubleCount=0); write targeted at a plain pre-capture `PrintStream` is appended once by the hook (bypassCount=1). Traced all §3 orderings (normal innermost, restart with stale `ConsoleController.ORIGINAL_OUT`, footer-first bootstrap): an inactive leftover capture stream forwards bytes but its `appendCapturedBytes` early-returns on `captureActive=false`, so no path double-captures; a target upstream of the active wrapper cannot exist because the active wrapper's downstream is fixed at install time.
- **stop() restore-only-if-current — CORRECT.** Deactivation of both capture streams happens first (lines 205-208), then `System.setOut/setErr` only under `System.out == captureOutStream` / `System.err == captureErrStream` identity checks (215-219), then end-of-input decode flush (221-222) while `captureActive` is still true, then writer close, then `captureActive=false` and `ACTIVE_CONTROLLER` cleared only if still self (239-240). Matches `TransientProgressFooterController.restoreInstalledStreams` discipline; deactivated stream remains an inert pass-through per §8.
- **Byte-decoder split-multibyte — CORRECT.** `CaptureByteDecoder` uses `CharsetDecoder` (UTF-8, default REPLACE) over a carried pending-byte buffer; `ByteBuffer.wrap(array, offset, length)` respects the caller's slice; unconsumed bytes (underflow OR overflow — decode result is ignored but `byteBuffer.remaining()` is carried either way) are re-fed on the next call, so split multibyte chars and even decoder-buffer overflow cannot mojibake or lose bytes. `endOfInput=true` only from `stop()`; `flush()` uses `false`. Verified: byte-wise `€` intact.
- **ANSI sanitizer — COMPLETE vs spec.** Precompiled patterns in spec order: OSC `\u001B\][^\u0007\u001B]*(?:\u0007|\u001B\\)`, CSI `\u001B\[[0-?]*[ -/]*[@-~]`, C0/ESC/DEL `[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]` (correctly keeps `\n` 0x0A and `\t` 0x09), then `\r\n`→`\n`, `\r`→`\n`. `FileLogSink` untouched, as required.
- **Disabled-path no-op — CORRECT.** `start(FileLoggingConfigurations, Path)` returns `ProcessingResult.success(INFO, "...disabled.", false)` before touching streams/files when the flag is false; verified empirically.
- **Failure policy — CORRECT.** First writer exception sets `writerFailed`, prints once to `System.err` (`"Terminal session capture failure: ..."`), all append paths early-return afterwards; downstream `TARGET_STREAM` write failures are caught, reported once via `reportDownstreamFailure`, and bytes are still forwarded+captured — capture can never break console output. No recursion: the `System.err` warning passes through the capture stream but `appendCapturedBytes` early-returns on `writerFailed`.
- **DP-3510 style — CONFORMS.** `ProcessingResult<T>` returns on all operational methods, `// VARIABLES`/`// CONSTRUCTORS`/`// GETTERS & SETTERS`/`// VALIDATORS`/`// IMPL`/`// TOOLS`/`// INNER CLASSES` sections, try/catch per method, import-section header identical to `FileLogSink`/`FileLoggingController`, no lambdas/streams/`var`/Javadoc, `instanceof`+cast instead of pattern matching, UPPER_SNAKE constants.

## Findings

None blocking.

## Non-blocking observations

1. `runDirectory`/`sessionFileName` are non-final although §2 lists them `private final`; they are assigned in `start()`, so `final` would require constructor parameters. Cosmetic deviation, no behavioral impact — accepted.
2. `captureDirectWrite`'s `errorStream` parameter is unused; the normative signature keeps it and direct text is already decoded, so stream selection is meaningless. Harmless — accepted.
3. The `start(FileLoggingConfigurations, Path)` overload is additive beyond the §2 API list; it exists solely for the disabled no-op path and does not alter the normative `start(Path, String)`. Verified safe — accepted.
4. `private volatile static ACTIVE_CONTROLLER` modifier order (`volatile static` vs idiomatic `static volatile`) — trivial.
5. Bytes written in the narrow window between `System.setOut` and `captureActive=true` inside `start()` are forwarded but not captured; unavoidable ordering, negligible.

## Deviation adjudication

All four implementer-noted deviations reviewed and **accepted** (see observations 1-3 plus the verified additive overload). No deviation affects acceptance criteria.

## Re-review required?

No. Step is accepted as implemented.
