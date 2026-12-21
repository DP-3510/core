# Section — terminal session capture (file-log mirror of console + input)

Scope: capture ALL bytes written to `System.out`/`System.err` plus ALL user-submitted
input lines into a dedicated session file inside the file-logging run directory, when
file logging is enabled.

Evidence base: `plan/terminal-session-logging/research/terminal-io-logging.md`.
Key files: `tools/debugging/LogOutput.java`, `tools/debugging/FileLogSink.java`,
`tools/debugging/FileLoggingController.java`, `configs/FileLoggingConfigurations.java`,
`builders/env/configurations/FileLoggingConfigurationsBuilder.java`,
`terminal/Terminal.java`, `terminal/TerminalCommandController.java`,
`terminal/tools/CommandInputStream.java`, `terminal/tools/ConsoleController.java`,
`terminal/tools/TerminalInputStream.java`,
`tools/progress/TransientProgressFooterController.java`.

## 1. Design decision summary

Chosen architecture: **a dedicated session-capture stream wrapper + a per-submitted-line
input hook**, owned by `FileLoggingController`.

- Output side: `TerminalSessionCaptureController` (new class in
  `io.github.dp3510.core.tools.debugging`) installs `PrintStream` wrappers over
  `System.out`/`System.err`. Every byte that flows through `System.out`/`System.err` —
  `LogOutput`/`ConsoleLogSink` output, `printCommandOutput`, raw `System.out.println`
  in commands, interactive prompts, the final progress println — is forwarded to the
  previous stream AND appended (sanitized) to a session log file.
- Input side: single hook in `Terminal.processTerminalInput` records each submitted
  line (command, interactive-command answer, or invalid input). This covers BOTH
  simple and enhanced modes because every submitted line — `$ command` or interactive
  answer — passes through `processTerminalInput` exactly once
  (`Terminal.java:254-255,263-291`; enhanced mode queues the line into `pendingLine`
  which the `Scanner` reads back, `TerminalInputStream.java:495-496`).
- File side: a dedicated `terminal-session.log` file inside the `<run>` directory,
  written by the capture controller itself (NOT via `FileLogSink`, which is
  status-oriented and appends one newline per entry — unsuitable for raw byte streams).
- Env surface: two new vars on `FileLoggingConfigurations`, parsed by
  `FileLoggingConfigurationsBuilder` (the docker/env/docs publication of these vars
  belongs to the other planner; this plan only defines the core surface).

### Why not the alternatives

- Extending `LogOutput`/`FileLogSink` alone cannot capture `printCommandOutput`,
  `ConsoleController.writeRawString`/`writeRaw`, footer frames, or interactive
  `System.out.println` prompts — all bypass `SINK`/`FILE_SINK` by design
  (research §1, §4).
- Per-keystroke capture (`TerminalInputStream.processKey`) is rejected: it only exists
  in enhanced mode and would log cursor-editing noise; the requirement is a session
  mirror, and the submitted line is the faithful unit (research §4 "Input capture").

## 2. New class: `TerminalSessionCaptureController`

Package `io.github.dp3510.core.tools.debugging` (sits next to `FileLogSink`).
DP-3510 style: `ProcessingResult<T>` returns, `// VARIABLES`/`// CONSTRUCTORS`/
`// GETTERS & SETTERS`/`// VALIDATORS`/`// IMPL`/`// TOOLS` sections, try/catch per
method, import-section header, no lambdas/streams/`var`.

### Fields (`// VARIABLES`)

- `private final Object CAPTURE_LOCK` — serializes append + install/stop.
- `private final Path runDirectory`, `private final String sessionFileName`.
- `private PrintStream originalOutStream`, `originalErrStream` — streams saved at install.
- `private SessionCapturePrintStream captureOutStream`, `captureErrStream`.
- `private BufferedWriter sessionWriter` — UTF-8, `CREATE`+`APPEND`, flush per write
  (same options as `FileLogSink.fetchWriter`, `FileLogSink.java:138-150`).
- `private boolean captureActive`, `private boolean writerFailed`.

### Public API

- `ProcessingResult<Boolean> start(Path runDirectory, String sessionFileName)` —
  creates the writer, wraps `System.out`/`System.err`, sets `captureActive`.
  Implementation:
  ```java
  this.originalOutStream = System.out;
  this.originalErrStream = System.err;
  this.captureOutStream = new SessionCapturePrintStream(this.originalOutStream, false);
  this.captureErrStream = new SessionCapturePrintStream(this.originalErrStream, true);
  System.setOut(this.captureOutStream);
  System.setErr(this.captureErrStream);
  ```
  (`System.setOut`/`setErr` accept any `PrintStream`; `SessionCapturePrintStream`
  extends `PrintStream` over a `SessionCaptureOutputStream`.)
- `ProcessingResult<Boolean> stop()` — flush+close writer; restore streams ONLY when
  `System.out == captureOutStream` / `System.err == captureErrStream`. If an outer
  wrapper (console/footer) was installed on top, the capture stream stays in the chain
  as an inert pass-through (`captureActive=false`, bytes still forwarded, nothing
  written). This mirrors the restore discipline of
  `TransientProgressFooterController.restoreInstalledStreams`
  (`TransientProgressFooterController.java:266-287`) and is safe because every wrapper
  forwards bytes downstream.
- `ProcessingResult<Boolean> recordUserInput(String input, String inputKind)` —
  appends one sanitized line `[user-input:<inputKind>] <input>` + newline to the
  session writer. No-op (success, `false` payload) when inactive or writer failed.
- `public static boolean isActiveCaptureStream(PrintStream stream)` — returns true
  iff `stream instanceof SessionCapturePrintStream` AND that instance's
  `isActive()` is true. Used by bypass hooks (see §5).
- `public static ProcessingResult<Boolean> captureDirectWrite(PrintStream targetStream,
  String text, boolean errorStream)` — static entry for bypass write sites: resolves
  the ACTIVE controller (volatile static `ACTIVE_CONTROLLER`, same pattern as
  `FileLoggingController.ACTIVE_CONTROLLER`) and, when capture is active AND
  `!isActiveCaptureStream(targetStream)`, appends `text` sanitized to the session
  writer. Self-logging per DP-3510 style; callers may ignore the returned result
  (constructing/logging inside is the normal way to log).

### Inner classes

- `SessionCapturePrintStream extends PrintStream` — public static nested class so the
  `instanceof` guard works across packages. Holds `volatile boolean active`; ctor takes
  the downstream `PrintStream`/`OutputStream` + `errorStream` flag + controller ref.
  `isActive()` getter; `deactivate()` called on stop. Construct with autoFlush
  (`super(stream, true)`), matching the existing wrapper convention
  (`new PrintStream(..., true)` at `ConsoleController.java:128-129` and
  `TransientProgressFooterController.java:243-244`), so `println`/`print`+newline
  flush promptly; `SessionCaptureOutputStream.flush()` additionally flushes pending
  decoded text and the session writer.
- `SessionCaptureOutputStream extends OutputStream` — forwards `write(int)` and
  `write(byte[],int,int)` to the downstream stream, then feeds bytes to the controller's
  `appendCapturedBytes(byte[] bytes, int offset, int length, boolean errorStream)`.
  `flush()` forwards flush AND flushes pending decoded text + writer.

### Byte → text pipeline (`// IMPL` / `// TOOLS`)

`appendCapturedBytes` must handle multibyte UTF-8 split across `write` calls
(`ConsoleOutputStream.write(int)` forwards single bytes). Implementation:

- Per-stream pending buffer: `ByteArrayOutputStream pendingBytes` +
  `CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()`
  (default `CodingErrorAction.REPLACE`).
- On each write: append bytes to `pendingBytes`; decode with
  `decoder.decode(ByteBuffer.wrap(pendingBytes.toByteArray()), charBuffer, false)`
  style drain — simplest DP-style approach: keep `byte[] pending` + `int pendingLength`,
  decode via `new String(pending, 0, pendingLength, UTF_8)` ONLY when the chunk ends
  with `\n` or buffer exceeds 8 KB; otherwise accumulate. (Exact drain strategy is an
  implementation detail for the implementer; acceptance = no mojibake on split
  multibyte chars, verified by test.)
- Every decoded chunk goes through `sanitizeCapturedText` then `sessionWriter.write`
  + `flush()` under `CAPTURE_LOCK`.

### Sanitizer (`// TOOLS`): `sanitizeCapturedText(String)`

Order of operations:

1. Strip OSC sequences: `\u001B\][^\u0007\u001B]*(\u0007|\u001B\\)`.
2. Strip CSI sequences: `\u001B\[[0-?]*[ -/]*[@-~]` (covers SGR colors, cursor moves
   `A/B/C/D`, erase `J/K`, etc. — `FileLogSink.stripConsoleColors` only removes SGR
   `...m`, which is insufficient here; this is a separate stricter sanitizer, do NOT
   change `FileLogSink`).
3. Strip remaining ESC and C0 controls except `\n` and `\t`; strip DEL (127).
4. Replace `\r\n` → `\n`, then remaining lone `\r` → `\n`. Rationale: footer frames and
   erase sequences are written as `\r<body>\r` / `\r\u001B[K`; after ANSI stripping the
   `\r`s become line breaks, so each progress frame lands as its own readable
   `[###...] NN %` line — a faithful, readable mirror.

DP style note: `String.replaceAll` with precompiled `Pattern` constants is fine;
no streams/lambdas.

### Writer failure policy

Mirror `FileLogSink.reportFailure` (`FileLogSink.java:158-166`): on first write
exception, set `writerFailed`, print once to `System.err`
(`"Terminal session capture failure: ..."`), and stop appending (forwarding to the
console continues unaffected — capture must never break terminal output).

## 3. Lifecycle wiring in `FileLoggingController`

`core/src/main/java/io/github/dp3510/core/tools/debugging/FileLoggingController.java`:

- New field `private TerminalSessionCaptureController terminalSessionCaptureController`.
- `startWithResult()` (lines 58-91): after `LogOutput.setFileSink(fileLogSink)` and
  `running = true`, when `configurations.FILE_LOGGING_TERMINAL_CAPTURE` is true:
  create controller, call `start(runDirectory, configurations.FILE_LOGGING_TERMINAL_SESSION_FILE_NAME)`.
  On failure: log `ProcessingResult.error(...)` and continue — capture is best-effort,
  file logging itself must not fail because of it.
- `stopInternal()` (lines 336-349): BEFORE `LogOutput.clearFileSink`/`fileLogSink.close()`,
  call `terminalSessionCaptureController.stop()` (flush + close writer + conditional
  stream restore). Ordering matters: the writer must close before
  `renameRunDirectoryForFinish()` moves `<run>` → `<yyyy.MM.dd>-NN`.
- `closePartiallyStartedResources()` (lines 370-386): same stop call for symmetry.
- `updateConfigurations()`: capture fields are part of lifecycle settings (see §4), so
  a capture-related change always goes through full stop/start — no update path needed.

### Ordering vs existing wrappers (identity-check analysis)

Normal flow (`CoreStarter`): `FileLoggingController.startWithResult` runs BEFORE
`Terminal.start()`/`ConsoleController.processing()` and before any live progress
footer session that outlives bootstrap. Capture wrapper is therefore the INNERMOST
`System.out`/`err` wrapper; `ConsoleController` (constructed later) captures
`ORIGINAL_OUT = capture PrintStream`, and `TransientProgressFooterController` sees
`ORIGINAL_STREAM == System.out` → all its bypass writes (`writeRaw`, footer frames,
`writeRawString` echoes) land ON the capture stream → auto-captured, no explicit hook
fires (§5 guard returns false for active capture streams).

Restart flow (`$ build-configurations-modules` while terminal is live):
`BuildConfigurationsModulesCommand.restartFileLoggingIfNeeded`
(`BuildConfigurationsModulesCommand.java:46-83`) stops then starts file logging while
`ConsoleController`/`ConsoleOutputStream` wrappers are active. New capture wrapper
wraps `System.out = ConsoleOutputStream` → app writes still pass through it exactly
once. But `ConsoleController.ORIGINAL_OUT` still points at the PRE-capture stream →
`writeRawString` bypasses the new wrapper → covered by the explicit bypass hook (§5).
The previous (now inactive) capture stream may remain inside the chain as a pass-through;
accepted and documented.

Pre-terminal bootstrap progress: its `PreTerminalProgressFooterController` may hold
`ORIGINAL_STREAM = real System.out` (installed before file logging starts). Its footer
frames bypass capture → covered by the same explicit bypass hook when the guard sees a
non-capture target. Live footer frames are ephemeral UI; capturing them is best-effort
and acceptable either way — the FINAL bar println always goes through `System.out`
and is always captured once file logging is active.

Wording precision: in the bootstrap ordering the capture wrapper is mid-chain, not
strictly innermost — app writes traverse `System.out` → (possibly
`ConsoleOutputStream`/`FooterAwareOutputStream`) → capture → footer wrapper → real
stream; either way every `System.out`/`err` byte passes the capture wrapper exactly
once.

Accepted shutdown edge: `ConsoleController.restoreConsole`
(`ConsoleController.java:160-161`) restores `System.setOut(ORIGINAL_OUT)`
unconditionally. If file logging was restarted while the console controller was live,
`ORIGINAL_OUT` can be an INACTIVE capture `PrintStream` from the previous run, so
post-restore output bypasses the newer capture wrapper until the next wrapper change.
Output keeps working (the inactive stream still forwards); only late-session capture
of those writes is lost. Documented limitation, no code change planned.

## 4. Configuration surface

`configs/FileLoggingConfigurations.java` — add two `public final` fields:

- `public final boolean FILE_LOGGING_TERMINAL_CAPTURE;` — default `true` in the
  no-arg constructor (requirement: when file logging is enabled, the session is
  mirrored by default; operators can opt out).
- `public final String FILE_LOGGING_TERMINAL_SESSION_FILE_NAME;` — default
  `"terminal-session.log"`.

Both constructors extended (no-arg defaults + `ARE_SET=false`; full constructor sets
values + `ARE_SET=true`). Add BOTH fields to `hasSameLifecycleSettings`
(`FileLoggingConfigurations.java:69-79`) so changing either forces the existing
stop/start restart path in `BuildConfigurationsModulesCommand` — the wrapper install
is lifecycle-bound, exactly like `FILE_LOGGING_MODE`.

`builders/env/configurations/FileLoggingConfigurationsBuilder.java`:

- Parse `FILE_LOGGING_TERMINAL_CAPTURE` via `environment.parseBoolean(..., true)` and
  `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` via `environment.parseString(..., "terminal-session.log")`.
- Extend `validateInputArgs` with BOTH new parameters (`terminalCapture` is not needed
  for validation; pass `sessionFileName` and `allInOneFileName`). Reuse the SAME
  file-name rules as `FILE_LOGGING_ALL_IN_ONE_FILE_NAME` (non-empty, no `/` `\`, not
  `.`/`..`) via a small private helper to avoid duplicating the condition block
  (DP style: small pure helpers allowed).
- ADDITIONALLY reject `sessionFileName.equals(allInOneFileName)` — the session
  writer and `FileLogSink`'s writer are independent `APPEND` streams
  (`FileLogSink.java:138-150`); equal names would interleave/corrupt one file.
  Validation error message, DP style:
  `"Variable [FILE_LOGGING_TERMINAL_SESSION_FILE_NAME] must differ from [FILE_LOGGING_ALL_IN_ONE_FILE_NAME]."`
- Add both `getSuccess()` checks to the big `if` and pass values into the
  `FileLoggingConfigurations` constructor.

NOTE: the corresponding `docker/java-21/core-env/debugging.env.example` additions and
docker-images sync are owned by the other planner — this plan defines only the parsed
names/semantics above.

## 5. Input capture hook

`terminal/Terminal.java`, `processTerminalInput` (lines 263-291): after the `input == null`
check, compute the kind and record:

```java
String inputKind = null;
if (trimmedInput.startsWith("$"))
    inputKind = "command";
else if (activeInputCommand)
    inputKind = "command-answer";
else
    inputKind = "invalid";

FileLoggingController fileLoggingController = ModuleManager.getFileLoggingController();
if (fileLoggingController != null)
    fileLoggingController.recordTerminalSessionInput(input, inputKind);
```

(`activeInputCommand` is already computed at line 271; reorder so it is computed before
the hook.)

`FileLoggingController` gets:

```java
public ProcessingResult<Boolean> recordTerminalSessionInput(String input, String inputKind)
```

delegating to `terminalSessionCaptureController.recordUserInput(input, inputKind)` when
running; returns success/false otherwise. Callers ignore the result (self-logging).

### Why this single hook

- Covers simple mode (`Scanner` over `System.in`) and enhanced mode
  (`TerminalInputStream.pendingLine` → same `Scanner`) identically.
- Distinguishes `$`-commands from interactive answers (`command-answer`) and junk
  input (`invalid`) — the log mirrors what the user submitted, not what the command
  consumed.
- `CommandInputStream.writeLine`/`TerminalCommandController.writeCommandInput` are NOT
  hooked: every user line already passed `processTerminalInput`; hooking both would
  double-log. Programmatic (non-keystroke) `writeCommandInput` callers are intentionally
  not "user input" and stay uncaptured — documented limitation.
- Per-keystroke editing (backspace, history recall) is not mirrored; the submitted
  line is the recorded unit. Acceptable per requirement ("user types a `$ command` →
  logs contain the command").

### Secrets decision: capture VERBATIM

Interactive commands (`EditEnvironmentVariableCommand`, `LoadNetworkSecretsCommand`,
secret loaders) read values via `ModuleManager.getScanner()`; those lines WILL be
recorded verbatim as `command-answer`. Decision: **capture verbatim**, rationale:

1. The requirement is an explicit session mirror ("everything the user types");
   selective masking cannot know which answer is a secret without command-specific
   knowledge that does not exist in core.
2. The session file lives inside the same `<run>` directory and trust domain as all
   other file logs; it is not a new exposure class.
3. `FILE_LOGGING_TERMINAL_CAPTURE=false` is the operator opt-out.

Residual risk is documented in the docs step; masking heuristics are an explicit
non-goal / possible follow-up (open question for user review).

## 6. Output bypass hooks (explicit capture for pre-capture originals)

Some write paths bypass `System.out`/`err` by writing to streams saved BEFORE the
capture wrapper existed (§3 restart/bootstrap cases). Add `captureDirectWrite` ONLY at
sites whose bytes never passed through the `System.out`/`err` wrapper chain:

- `terminal/tools/ConsoleController.java` `writeRawString` (line 420-426): after
  `ORIGINAL_OUT.print(rawString)`, call
  `TerminalSessionCaptureController.captureDirectWrite(ORIGINAL_OUT, rawString, false)`.
  Covers `TerminalInputStream.submitLine` echo, prompt draws, `clearConsole`,
  `commitFooterLine` newline — everything routed through `writeRawString`.
- `tools/progress/TransientProgressFooterController.java` `writeRaw`
  (lines 367-375) ONLY: call
  `TerminalSessionCaptureController.captureDirectWrite(targetStream, rawString, false)`.
  `writeRaw` carries exactly the bytes that bypass the wrapper chain: footer frames
  (`"\r"+body+"\r"` at `:148`, `:350`), `FOOTER_ERASE_SEQUENCE` (`:184,310`), and the
  commit newline (`:193`).

### `writeRawBytes` must NOT be hooked (double-capture)

`writeRawBytes` (`:377-387`) is called ONLY from `writeAppChunk` (`:314`) and carries
APPLICATION bytes that arrive via `FooterAwareOutputStream.write` — i.e. bytes that
already passed through `System.out`/`System.err` and therefore already passed the
capture wrapper exactly once upstream. Hooking it would append a SECOND copy whenever
`ORIGINAL_STREAM` is a non-capture pre-capture stream (the footer-first bootstrap
ordering: footer installed before file logging, `ORIGINAL_STREAM` = real stream,
capture wraps on top — `writeAppChunk` then targets the real stream and the
`!isActiveCaptureStream` guard does NOT skip it). It would also decode arbitrary byte
chunks (down to single bytes via `FooterAwareOutputStream.write(int)`, `:414-418`),
producing split-UTF-8 mojibake. Explicitly DO NOT add a hook to `writeRawBytes` or
`writeAppChunk`.

`captureDirectWrite` no-ops unless the ACTIVE capture controller exists AND
`isActiveCaptureStream(targetStream)` is false — so when the target IS the live capture
stream (normal ordering), nothing is double-written; when it is an inactive leftover
capture stream or a plain pre-capture `PrintStream`, the text is appended explicitly.

Do NOT add hooks to `ConsoleController.writeChunk`, `TerminalInputStream` read paths,
`LogOutput`, `FileLogSink`, or command `System.out.println` sites — all already flow
through the `System.out`/`err` wrapper chain exactly once.

## 7. Files changed / added (core code)

Add:
- `core/src/main/java/io/github/dp3510/core/tools/debugging/TerminalSessionCaptureController.java`

Change:
- `tools/debugging/FileLoggingController.java` — field, start/stop wiring,
  `recordTerminalSessionInput`.
- `configs/FileLoggingConfigurations.java` — 2 fields, constructors,
  `hasSameLifecycleSettings`.
- `builders/env/configurations/FileLoggingConfigurationsBuilder.java` — parse + validate.
- `terminal/Terminal.java` — input hook in `processTerminalInput`.
- `terminal/tools/ConsoleController.java` — `writeRawString` bypass capture.
- `tools/progress/TransientProgressFooterController.java` — `writeRaw` bypass capture
  ONLY (`writeRawBytes`/`writeAppChunk` explicitly excluded, see §6).

## 8. Security notes

- Verbatim input capture includes secrets typed into interactive commands — see §5;
  opt-out via `FILE_LOGGING_TERMINAL_CAPTURE=false`.
- Session file contains ANSI-stripped text only; no cursor-control bytes are persisted.
- Capture write failures degrade to console warning, never break app output or file
  logging proper.
- Wrapper install/restore must never leave `System.out` pointing at a closed writer:
  `stop()` deactivates BEFORE closing the writer, and the pass-through wrapper keeps
  forwarding after deactivation.
