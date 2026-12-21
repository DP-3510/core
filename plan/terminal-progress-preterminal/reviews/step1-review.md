# Review — step 1: pre-terminal footer protocol + format change

- Step: 1 (`fix/preterminal-footer-protocol` implementation)
- Stage: independent review, round 1
- Date: 2026-12-12
- Reviewer: independent reviewer subagent

## Verdict: APPROVED

## Evidence inspected

- `git status` / `git diff` of the full working tree on `dev` (10 modified files,
  2 new files; no commits made).
- New production code:
  `core/src/main/java/io/github/dp3510/core/tools/progress/TransientProgressFooterController.java`
  (377 lines), `PreTerminalProgressRenderer.java` (delegates render/commitFinal),
  `TerminalProgressLineBuilder.java` (`[bar] NN%` format, segmented final-state
  coloring, `FIXED_VISIBLE_OVERHEAD` 9 -> 7), `TerminalProgress.java`
  (`buildEmergencyFinalLine` format updated).
- Callers/context: `TerminalProgressRendererResolver` (always passes
  `System.out`), `TerminalProgressController`/`TerminalProgress` render loop
  (`commitFinal` before final `ProcessingResult` emission),
  `ConsoleController.processing()` (`System.setOut` ordering),
  `ConsoleLogSink` (dynamic `System.out.println`, `System.err` for errors),
  `LogOutput`/`FileLogSink` (file sink strips ANSI at `FileLogSink.java:155`).
- Tests: new `TransientProgressFooterControllerTest` (10 tests),
  `ConsoleFooterCompositionTest.testProgressFooterStaysOneRowAboveInputPrompt`,
  updated builder/renderer/controller/`CoreStarterProgressTest`/`TestSupport`.
- Verification I produced myself:
  `mvn -B -ntp -f core/pom.xml clean verify` -> **BUILD SUCCESS**,
  `Tests run: 267, Failures: 0, Errors: 0, Skipped: 0`
  (matches the implementer's claim of 256 baseline + 11 new).

## Acceptance criteria check

1. **Pre-terminal glued bottom row, no corruption** — SATISFIED for `System.out`.
   The `FooterAwareOutputStream` wrapper intercepts every app write under one
   `WRITE_LOCK`: erases the footer row (`\r\u001B[K`) before a write while
   `footerVisible`, redraws the stored footer body after every write ending in
   `\n`, tracks `cursorAtLineStart` on the last byte (`\n`/`\r` = column 0),
   and emits `\n` before a frame requested mid-line. Byte-level tracking is
   safe for UTF-8 (continuation bytes can never be `0x0A`/`0x0D`), partial
   writes are handled per `write()` call, and all state mutations plus frame
   writes are serialized on `WRITE_LOCK`. Frames bypass the wrapper via
   `ORIGINAL_STREAM` (`writeRaw`/`writeRawBytes`).
2. **Interactive footer one row above `>`** — SATISFIED. The interactive path
   (`InteractiveTerminalProgressRenderer` + `ConsoleController`) is untouched;
   the new composition test proves `footerLine + "\n> "` adjacency.
3. **Format `[bar] NN%`, no `<>`** — SATISFIED in plain text, colored text, and
   `buildEmergencyFinalLine`; tests assert absence of `<`/`>`.
4. **Completion line via normal `ProcessingResult` path with segmented color** —
   SATISFIED. `completeWithMode` commits the live frame first, then emits one
   `ProcessingResult` MESSAGE/WARNING/ERROR whose message embeds
   `finalMessageLine.getColoredText()`. `buildColoredText` colors only filled
   `#` cells + percent digits (green on COMPLETED, red on INTERRUPTED/FAILED,
   yellow percent while RUNNING); `.`, brackets, and `%` are uncolored.
   `FileLogSink` strips ANSI, so the file gets plain text.
5. **File sink never receives frames** — SATISFIED. Frames write directly to
   `ORIGINAL_STREAM`, bypassing `LogOutput` entirely (same guarantee as before,
   when frames went through `printCommandOutput` console-only).
6. **DP-3510 style** — SATISFIED. `ProcessingResult<T>` throughout,
   `// VARIABLES/CONSTRUCTORS/GETTERS/VALIDATORS/IMPL/TOOLS` sections,
   log-and-return-false validators, no lambdas/streams/`var`/enhanced-for in
   production code, 4-space LF formatting.
7. **`mvn clean verify` green** — SATISFIED (evidence above, produced by me).

## Scrutiny notes (requested areas)

- **`\r` / multi-byte / partial writes / concurrent writers**: sound. Last-byte
  check cannot false-positive on UTF-8 continuation bytes; `PrintStream` never
  throws `IOException` (trouble flag), so the `caughtException` paths are
  effectively dead but harmless; lock ordering is consistent
  (`OUTPUT_LOCK` -> `WRITE_LOCK` for app writes, `WRITE_LOCK` -> stream lock for
  frames — no cycle).
- **Erase/redraw sequences**: `\r\u001B[K]` erase-to-EOL plus padded footer body
  guarantees full row coverage; `commit()` erases only when `footerVisible`
  (invariant: `footerVisible` implies cursor at column 0 because every frame and
  redraw ends with `\r`), then terminates a partial app line with `\n`.
- **`System.out` restore / double-wrap**: `restoreInstalledStream()` restores
  only when `System.out == wrappedStream` and clears the static
  `INSTALLED_WRAPPER` guard, so `ConsoleController`'s later `System.setOut`
  wraps the real stream. Second-controller install is rejected while a session
  is live (tested).
- **Lease/ownership edge cases**: commit-without-render returns inactive
  success; `commitFinal(null)` still commits the controller (mirrors the
  interactive lease release); double commit is idempotent; a commit landing
  while a frame is queued wins via the in-lock `sessionCommitted` re-check;
  exception mid-frame leaves `footerVisible=false` so no phantom erases.

## Non-blocking observations

1. **`System.err` is not wrapped** (implementer-documented deviation; plan scopes
   the protocol to `System.out`). `ConsoleLogSink` sends `errorStream=true`
   logs to `System.err`, which bypasses cursor tracking. An error log during a
   live session can transiently overwrite the footer row; it self-heals on the
   next `\n`-terminated `System.out` write or commit. Recommend noting this in
   `docs/1.5.0/components/TerminalProgress.md` during step 3.
2. **`writeRawBytes` declares `throws IOException`**
   (`TransientProgressFooterController.java:331-340`) which can never be thrown
   (`PrintStream.write` does not declare it). Dead checked-throws clause —
   trivial style nit, zero behavioral impact.
3. **Console-install overlap edge**: if `Terminal.start()`/`ConsoleController`
   installed while a pre-terminal session were still live, frames would write to
   the captured `ORIGINAL_STREAM` and bypass `ConsoleOutputStream`'s footer
   management. `restoreInstalledStream` correctly refuses to clobber a foreign
   `System.out`. The designed lifecycle (progress commits before terminal
   enable) makes this unreachable in practice; plan did not require covering it.
4. `liveOutputClosed` in `PreTerminalProgressRenderer` is a plain boolean
   (pre-existing pattern); commit is idempotent so the race is benign.
5. The wrapper `PrintStream` uses the platform default charset; matches
   `System.out`'s default in practice (JDK 18+ UTF-8 default).

## Follow-up

No further review pass required for step 1. Step 3 (docs/CHANGELOG) should
mention the `System.err` limitation per observation 1.
