# Review — terminal-io-capture-hooks (round 1)

- Step: `terminal-io-capture-hooks` (stage: implementation)
- Review round: 1
- Date: 2026-12-12
- Verdict: **APPROVED**

## Evidence inspected

- `git diff HEAD` for the three touched files only:
  - `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java`
  - `core/src/main/java/io/github/dp3510/core/tools/progress/TransientProgressFooterController.java`
  - `core/src/main/java/io/github/dp3510/core/terminal/Terminal.java`
- Contract: `plan/terminal-session-logging/sections/terminal-session-capture.md` §2, §3,
  §5, §6, §8; `sections/steps-core.md` step `terminal-io-capture-hooks` acceptance.
- Reviewer-run verification: `cd core && mvn -q compile` → exit 0;
  `cd core && mvn -q test-compile` → exit 0.

## Findings

### Acceptance criteria — all satisfied

1. `ConsoleController.writeRawString` (`ConsoleController.java:428`) calls
   `TerminalSessionCaptureController.captureDirectWrite(ORIGINAL_OUT, rawString, false)`
   after `ORIGINAL_OUT.print` + `flush`, exactly per §6. All `TerminalInputStream`
   echo/prompt/erase writes funnel through this single method (9 call sites in
   `TerminalInputStream.java`), so the whole interactive-input echo surface is covered.
2. `TransientProgressFooterController.writeRaw` (`:377`) calls
   `captureDirectWrite(targetStream, rawString, false)`. Verified all five `writeRaw`
   call sites (`:149` footer frame `"\r"+body+"\r"`, `:185`/`:311` `FOOTER_ERASE_SEQUENCE`,
   `:194` commit newline, `:351` `redrawFooterUnderLock` frame) carry bypass-only bytes.
   `writeRawBytes` (`:383`) and `writeAppChunk` are untouched — confirmed by diff and by
   grep: no `captureDirectWrite` anywhere else in the file.
3. `Terminal.processTerminalInput` (`Terminal.java:271-286`) computes `activeInputCommand`
   before the hook, assigns kind `command` / `command-answer` / `invalid` per the §5
   decision order (`$`-prefix first, then active input command, else invalid), null-checks
   `ModuleManager.getFileLoggingController()`, and calls
   `recordTerminalSessionInput(input, inputKind)` for every non-null submitted line before
   dispatch — so command, command-answer, invalid, empty, and quit-typed lines each record
   exactly once. Signature `(String, String)` matches `FileLoggingController.java:46` and
   `TerminalSessionCaptureController.recordUserInput` (`:250`).

### Double-capture analysis (scrutinized per assignment)

- Byte-emitting paths enumerated: `System.out`/`err` writes (captured once by the wrapper
  chain), `ConsoleController.writeRawString` → `ORIGINAL_OUT` (hooked), footer `writeRaw`
  → bypass target (hooked), `writeRawBytes`/`writeAppChunk` → app bytes that already
  passed the capture wrapper upstream (correctly NOT hooked — hooking would double-log in
  the footer-first ordering per §6).
- Self-capture guard verified in code: `captureDirectWrite`
  (`TerminalSessionCaptureController.java:286-310`) resolves volatile `ACTIVE_CONTROLLER`,
  no-ops when null, skips empty text, and skips when
  `isActiveCaptureStream(targetStream)` — i.e., normal ordering where
  `ORIGINAL_OUT`/`ORIGINAL_STREAM` IS the live `SessionCapturePrintStream` produces zero
  duplicate appends; restart/bootstrap orderings where the target is a plain or inactive
  pre-capture stream produce exactly one explicit append while the bytes provably never
  traversed the active wrapper (targets are downstream-saved streams, never upstream of
  `System.out`). No recursion: the hook appends to `sessionWriter` directly, never writes
  to any console stream.
- Input coverage across modes: simple mode (`Scanner` over `System.in`,
  `Terminal.java:255-256`) and enhanced mode (`TerminalInputStream.submitLine` →
  `pendingLine` → same `Scanner`, `TerminalInputStream.java:473-496`) both funnel into
  `processTerminalInput` exactly once. Interactive-command answers are confirmed to pass
  through it: commands run on separate threads reading `ModuleManager.getScanner()` =
  `Scanner(CommandInputStream)` (`Terminal.java:179`,
  `TerminalCommandController.java:115`), fed only by
  `COMMAND_CONTROLLER.writeCommandInput(input)` at `Terminal.java:294` — i.e., after the
  record hook. Verified against `EditEnvironmentVariableCommand.readInputLine`
  (`:116`), which uses that same `ModuleManager.getScanner()` path.
- Null-safety: `getFileLoggingController()` may return null → guarded;
  `recordTerminalSessionInput` returns success/false when `!running` or controller null
  (`FileLoggingController.java:50-52`); `recordUserInput` no-ops when capture inactive or
  writer failed (`TerminalSessionCaptureController.java:259-260`). Capture disabled →
  `terminalSessionCaptureController == null` → clean no-op.

### Style conformance

- Imports added in correct `// own` sections, alphabetical within group.
- Hook code uses brace-less single-statement `if`s, try/catch inherited from enclosing
  method, self-logging `ProcessingResult` returns ignored by callers — matches DP-3510
  conventions. No lambdas/streams/`var`/Javadoc introduced.
- Touch domain respected: exactly the 3 declared files changed by this step (other
  modified files in the worktree belong to previously REVIEWED-ACCEPTED steps).

## Non-blocking observations

- `ConsoleController.restoreConsole` (`:164`) emits `ORIGINAL_OUT.println()` directly,
  bypassing both the wrapper chain and the new hook — a single blank line at console
  restore. This falls inside the §3/§8 documented accepted shutdown edge (post-restore
  writes may bypass the newer capture wrapper); the plan scoped hooks to `writeRawString`
  and `writeRaw` only. No action required.
- Footer-first bootstrap ordering captures live footer frames via the `writeRaw` hook;
  `writeRawBytes` app-byte chunks remain uncaptured as hook entries but their bytes passed
  the capture wrapper upstream — consistent with §6 intent (session mirror of visible
  output, not a byte-exact duplicate of transient frames).

## Re-review required?

No. Step may proceed to `tests-session-capture` / docs steps.
