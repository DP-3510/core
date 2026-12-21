# Critic verdict — ecosystem/code correctness

- Lens: ECOSYSTEM/CODE CORRECTNESS
- Reviewed: `plan/terminal-session-logging/` PLAN.md + all `sections/` + `research/` (2026-12-12 plan tree, STATUS `INTAKE`/`IN_REVIEW`)
- Repo verified: `/home/main/Projects/Repositories/own/sdks/core` (`core/src/main/java/io/github/dp3510/core/...`)

## Verdict: CHANGES

The architecture is fundamentally sound — the stream-wrapper + line-hook design matches the
real code, the `LogOutput.print(...,false,null,false)` file-only path is verified, and the
config/lifecycle wiring is consistent. However, one planned hook site provably double-captures
all application output in the normal bootstrap ordering, and the full-width padding interacts
with interactive footer erase math in a way the plan does not analyze.

## Findings (severity ordered)

### 1. HIGH — `writeRawBytes` bypass hook double-captures every application write during bootstrap progress

Plan: `sections/terminal-session-capture.md` §6 (lines 308-313) adds `captureDirectWrite` inside
`TransientProgressFooterController.writeRaw` AND `writeRawBytes`.

Evidence:

- `TransientProgressFooterController.writeAppChunk` routes ALL application bytes through
  `writeRawBytes(targetStream, outputBytes, offset, length)`
  (`tools/progress/TransientProgressFooterController.java:314`); `writeRawBytes` writes to
  `ORIGINAL_STREAM` (`:377-387`), which is the stream saved at construction.
- The pre-terminal footer is installed BEFORE file logging starts: `CoreStarter` starts
  `CoreBootstrapProgressController` at `main/CoreStarter.java:64` and file logging at `:84`;
  `TerminalProgressRendererResolver` constructs `PreTerminalProgressRenderer(System.out, ...)`
  at `tools/progress/TerminalProgressRendererResolver.java:56`; the first `render` calls
  `ensureInstalled`, which sees `ORIGINAL_STREAM == System.out` (real stream) and calls
  `System.setOut(wrappedStream)` (`TransientProgressFooterController.java:234-253`).
- After capture installs on top, an app write flows: `System.out` → capture (appended once) →
  `FooterAwareOutputStream` → `writeAppChunk` → `writeRawBytes(ORIGINAL_STREAM = realOut)`.
  The planned `captureDirectWrite` guard — "append when capture is active AND
  `!isActiveCaptureStream(targetStream)`" — does NOT skip this: `targetStream` is the
  pre-capture original `PrintStream`, not a `SessionCapturePrintStream`, so the hook appends a
  second copy. Every `ProcessingResult`/log line emitted during the whole post-file-logging
  bootstrap window is duplicated in `terminal-session.log`.
- `writeRawBytes` is never the sole delivery path for app bytes (they always arrive through the
  wrapper, which sits downstream of the capture wrapper in this ordering), so the hook provides
  zero coverage benefit — only duplication. It would also decode per-call `new String(bytes)`
  on byte chunks that can be single bytes (`FooterAwareOutputStream.write(int)` →
  `writeAppChunk(...,1)` at `:414-418`), producing mojibake for split UTF-8 even where it does
  fire.

Required change: drop the `writeRawBytes` hook entirely (or restrict `captureDirectWrite` calls
to the footer-frame/erase/newline sites that genuinely bypass capture — i.e. `writeRaw`, which
carries `"\r"+body+"\r"`, `FOOTER_ERASE_SEQUENCE`, and commit `"\n"` at `:148,184,193,310,350`).
State explicitly in the section that app bytes reaching `writeRawBytes`/`writeAppChunk` have
already passed through the `System.out` wrapper chain and must not be re-captured. The existing
test "`captureDirectWrite` with an active capture stream target does not duplicate" does not
cover this case because the duplicate arrives with a *non-capture* target; add a test that
simulates footer-first ordering (footer `ORIGINAL_STREAM` = plain `PrintStream`, capture
installed on top) and asserts app bytes are captured exactly once.

### 2. MEDIUM — full-width padding + `validateWidth` `>=`→`>` change is not analyzed against the interactive footer redraw path

Plan: `sections/core-progress-line.md` §1 pads `coloredText`/`plainText` to `lineWidth ==
terminalWidth` and changes `TerminalFooterLineValidator.validateWidth` to reject only
`allocatedVisibleWidth > terminalWidth` (`TerminalFooterLineValidator.java:88`).

Evidence:

- `TransientProgressFooterController.render` writes `"\r" + footerBody + "\r"` (`:148`) — exact
  fit is safe there because the trailing `\r` returns the cursor.
- The interactive path is different: `TerminalInputStream.redrawFooterUnsafe` writes
  `footerLineColoredText` BARE via `writeRawString` (`terminal/tools/TerminalInputStream.java:546`),
  then conditionally `"\n"` + prompt+buffer (`:551-563`). There is no trailing `\r`.
- `eraseFooterUnsafe` (`:518-541`) assumes the footer occupies exactly ONE row
  (`rowsAboveCursor++` when `footerLineDrawn`). A footer row of exactly `terminalWidth` visible
  chars sits in the terminal's wrap-pending/deferred-wrap state; on terminals that wrap
  immediately (or when the following `"\n"` resolves the pending wrap differently), the footer
  can occupy two rows and the erase math erases the wrong rows — persistent display corruption.
  The original `>=` rejection plus `WRAP_SAFETY_MARGIN = 1`
  (`TerminalProgressLineBuilder.java:16,166`) existed precisely to keep a one-char margin; the
  plan's padding reintroduces exact-fit on the interactive path without noting this.
- `validateWidth` callers are `ConsoleController.validateInputArgs`
  (`terminal/tools/ConsoleController.java:100`, used by both `renderFooterLine` and
  `commitFooterLine` at `:305`) and `PreTerminalProgressRenderer.validateInputArgs`
  (`tools/progress/PreTerminalProgressRenderer.java:54`) — the plan's claim that equality is
  "a legal exact-fit frame" is asserted, not verified, for the interactive redraw case.

Required change: the section must either (a) document the wrap-edge assumption and require a
real-terminal verification note for the interactive footer at exact width, or (b) keep the
interactive footer row at `<= terminalWidth - 1` while only the final println uses the full
width. At minimum, `redrawFooterUnsafe`'s single-row assumption and the missing trailing `\r`
must be addressed or explicitly accepted as a known risk in the plan.

### 3. MEDIUM — session file name can collide with `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`, producing two independent writers on one file

Plan: `sections/terminal-session-capture.md` §4 adds `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME`
(default `terminal-session.log`) validated only by the generic file-name rules
(non-empty, no `/` `\`, not `.`/`..`).

Evidence: `FileLogSink.fetchWriter` (`tools/debugging/FileLogSink.java:138-150`) and the planned
capture `BufferedWriter` are independent `APPEND` writers. If an operator sets
`FILE_LOGGING_TERMINAL_SESSION_FILE_NAME=core.log` (or any name equal to the all-in-one file),
both writers append to the same path with no coordination — interleaved/corrupted content.
`FileLoggingConfigurations` defaults make this unlikely but nothing prevents it.

Required change: extend `FileLoggingConfigurationsBuilder.validateInputArgs` to also reject a
session file name equal to `FILE_LOGGING_ALL_IN_ONE_FILE_NAME` (and document it), or state
explicitly that collision is accepted behavior.

### 4. LOW — duplicated docs-step definitions across sections

`sections/steps-core.md` defines `docs-progress-capture` (touches
`docs/1.5.0/components/TerminalProgress.md`, `FileLogging.md`), while
`sections/docs-and-publication.md` defines `docs-progress-contract` and `docs-session-capture`
covering the same files plus more. PLAN.md references both decompositions ("8 core steps and
docs-and-publication.md steps") without reconciling ids; the docs-and-publication section says
"reconcile ids at merge time" but `steps-core.md` has no such note. Required change: merge or
cross-reference the two docs steps so one owner per file is unambiguous before approval.

### 5. LOW — unverified minor points (accepted with notes, no plan change strictly required)

- `SessionCapturePrintStream` should be constructed with `autoFlush`/explicit flush
  semantics matching the downstream wrappers (`new PrintStream(..., true)` pattern at
  `ConsoleController.java:128-129`, `TransientProgressFooterController.java:243-244`);
  plan specifies writer flush-per-write but not PrintStream auto-flush — implementation detail,
  worth an acceptance bullet.
- `ConsoleController.restoreConsole` (`ConsoleController.java:160-161`) restores
  `System.setOut(ORIGINAL_OUT)` unconditionally. In a file-logging restart scenario
  `ORIGINAL_OUT` can be an inactive capture stream, so post-restore output bypasses the newer
  capture wrapper. Shutdown-edge only; the plan's pass-through design keeps output working —
  acceptable, but worth a documented limitation.
- Plan §3 calls the capture wrapper "INNERMOST"; in the bootstrap ordering it is actually
  mid-chain (ConsoleOutputStream → capture → footer wrapper → real `System.out`). The
  analysis itself is correct for both cases; wording only.
- `Terminal.processTerminalInput` hook: verified implementable — method is private at
  `Terminal.java:263-291`, `activeInputCommand` at `:271`, `ModuleManager.getFileLoggingController()`
  exists (`main/ModuleManager.java:96`), null-guard keeps `TerminalTest` safe. Kind
  classification (`$`→command, active→command-answer, else invalid incl. empty input) is correct.
  No double-log: `COMMAND_CONTROLLER.writeCommandInput` → `CommandInputStream.writeLine` only
  queues bytes (`TerminalCommandController.java:176-191`), not hooked — single record per line.
- `LogOutput.print(finalColoredLine, false, null, false)` verified: `consoleOutput=false` skips
  `SINK`, `FILE_SINK.print(...,null)` → `FileLogSink.write(output,null)` bypasses `isEnabled`
  and `fetchFileNames` returns only `FILE_LOGGING_ALL_IN_ONE_FILE_NAME` for null status
  (`LogOutput.java:81-94`, `FileLogSink.java:63-73,109-130`). `stripConsoleColors` removes the
  SGR sequences in `coloredText` (validator guarantees only SGR via
  `containsOnlyColorSequences`, `TerminalFooterLineValidator.java:125-161`). No recursion:
  println → wrapper chain → capture file; `LogOutput.print` → `FILE_SINK` → `core.log` only.
- `completeWithMode` ordering verified: footer commit (`renderState(final)`/`deactivateLiveFrameSafely`,
  `TerminalProgress.java:460-463`) precedes `finalColoredLine` (`:466`); commit paths guarantee
  line start (`TransientProgressFooterController.commit` `:190-195`,
  `ConsoleController.commitFooterLine` `:329-332`). Inserting println+`LogOutput.print` between
  `:466` and the `ProcessingResult` emissions (`:471-485`) is correct; nothing else prints during
  completion that would double-log within one file.
- `hasSameLifecycleSettings` exists (`FileLoggingConfigurations.java:69-79`) and the plan's use
  is semantically correct: differing capture fields → `hasSameSettings`/`hasSameLifecycleSettings`
  false → full stop/start path in `BuildConfigurationsModulesCommand.java:53-78` (wrapper
  reinstall); equal → `updateConfigurations` no-restart path, correct since capture is
  lifecycle-bound. Including the file-name field is conservative and fine.
- Builder patterns verified: `Environment.parseBoolean(key, default)` /
  `parseString(key, default)` exist (`tools/Environment.java:55,113`); file-name rules at
  `FileLoggingConfigurationsBuilder.java:45-54` match the plan's reuse claim.
- Sanitizer regexes cover all sequences the codebase emits: SGR/cursor/erase (`\u001B[...m`,
  `[nA`, `[J`, `[H`, `[2J`, `[?25l`), OSC, plus `\r`-frame conversion — consistent with
  `writeRawString` payloads (`TerminalInputStream.java:537,546,553,561,563,592`) and footer
  frames. `FileLogSink.stripConsoleColors` correctly left untouched.
- Padding `coloredText` with trailing spaces after the final `RESET`/`" %"` does not break
  `containsOnlyColorSequences` (spaces are ≥32, `:155`) — plan claim verified. Only one
  `TerminalFooterLine` producer exists (`TerminalProgressLineBuilder.java:178`), so the
  validator change has bounded blast radius.

## Required changes summary

1. Remove the `writeRawBytes` capture hook (or scope `captureDirectWrite` to `writeRaw` frame
   sites only) and add a footer-first-ordering no-double-capture test. (§6, finding 1)
2. Address or explicitly accept the interactive-footer exact-width wrap/erase-row risk;
   document the single-row assumption in `TerminalInputStream.eraseFooterUnsafe`. (§1, finding 2)
3. Reject or document `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME == FILE_LOGGING_ALL_IN_ONE_FILE_NAME`.
   (§4, finding 3)
4. Reconcile `docs-progress-capture` vs `docs-progress-contract`/`docs-session-capture` step
   ownership. (finding 4)

## Open questions / unverified assumptions

- Whether any terminal emulator in the target fleet wraps immediately at column == width
  (determines finding 2 severity in practice).
- `TerminalTest`/`FileLoggingIntegrationTest` internals were not fully read; the null-guard on
  `ModuleManager.getFileLoggingController()` makes the input hook test-safe by inspection.
