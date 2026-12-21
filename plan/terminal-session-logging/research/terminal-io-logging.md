# Research — terminal-io-logging

## Mandate and scope

Map how the core SDK writes terminal output, reads terminal input, and persists file logs
today, and identify integration points for a "capture everything" session log (all console
output + all user input). Production code inspected read-only under
`/home/main/Projects/Repositories/own/sdks/core/core/src/main/java/io/github/dp3510/core`.

## Confirmed facts

### 1. Terminal output paths

- `LogOutput` is the synchronized fan-out boundary (`LogOutput.OUTPUT_LOCK`,
  `core/src/main/java/io/github/dp3510/core/tools/debugging/LogOutput.java:23,87-94`).
  `print(output, errorStream, logStatus, consoleOutput)` writes to `SINK`
  (`ConsoleLogSink` by default) when `consoleOutput` is true, and always to `FILE_SINK`
  when one is installed (`LogOutput.java:25-26,88-93`).
- `ConsoleLogSink` routes to `System.out.println` / `System.err.println`
  (`ConsoleLogSink.java:13-16`).
- `LogOutput.printCommandOutput(output)` writes `System.out.print` directly under
  `OUTPUT_LOCK` — console only, never reaches `FILE_SINK` (`LogOutput.java:58-64`).
  Confirmed by docs: "Terminal command output ... (`printCommandOutput`) is console-only
  and never reaches log files" (`docs/1.5.0/components/FileLogging.md:50-53`;
  `docs/1.5.0/components/LogOutput.md:30`). Callers: `Output.java:81,93`,
  `terminal/available_commands/main/HelpCommand.java:68`.
- `ProcessingResult.printOutput()` calls
  `LogOutput.print(text, isErrorStream, logStatus, isOutPutEnabled())`
  (`ProcessingResult.java:241-255`) — this is the only path that currently produces
  file-log entries.
- Raw `System.out`/`System.err` call sites (22 total in main): terminal loop
  (`Terminal.java:232,246,284,286`), `ClearCommand.java:24-25`,
  `EditEnvironmentVariableCommand.java:19-102` (interactive prompts),
  `LoadNetworkSecretsCommand.java:18`, `FileLogSink.java:165` (failure self-report),
  `FileLoggingController.java:331` (shutdown failure), `ConsoleLogSink.java:14,16`,
  `LogOutput.java:62`.
- `ConsoleController` (enhanced mode) replaces `System.out`/`System.err` with
  `PrintStream`s over a private `ConsoleOutputStream` inner class that forwards bytes to
  `writeChunk(...)`, which erases the input/footer block, writes to the saved original
  stream, and redraws (`ConsoleController.java:128-129,194-226,479-507`). Install gated
  on `System.console() != null` plus `stty` raw mode (`-icanon -echo`)
  (`ConsoleController.java:114-129,438-450`); restore via `restoreConsole()` and a
  `console-restore-hook` shutdown hook (`ConsoleController.java:131-138,149-185`).
- `TransientProgressFooterController` is the other System.out/err wrapper: inner
  `FooterAwareOutputStream` wraps `ORIGINAL_STREAM`/`originalErrStream`;
  `System.setOut`/`System.setErr` happen only when the session actually owns the real
  console streams, guarded by static `INSTALL_LOCK`/`INSTALLED_WRAPPER` so only one
  footer session may wrap at a time (`TransientProgressFooterController.java:19-20,
  218-264`). Streams are restored on `commit()` (`TransientProgressFooterController.java:
  266-287`). Footer frames themselves write to the saved *original* stream via
  `writeRaw`, bypassing the wrapper (`TransientProgressFooterController.java:148,367-375`).
- Renderers:
  - `SimpleTerminalProgressRenderer` — state-only, writes nothing
    (`SimpleTerminalProgressRenderer.java:24-25,58`).
  - `PreTerminalProgressRenderer` — holds `PrintStream TARGET_STREAM` (constructed with
    `System.out`, `TerminalProgressRendererResolver.java:56`) and delegates to a
    `TransientProgressFooterController` (`PreTerminalProgressRenderer.java:15-33,83,113`).
  - `InteractiveTerminalProgressRenderer` — delegates to
    `ConsoleController.renderFooterLine`/`commitFooterLine` with itself as `FOOTER_OWNER`
    (`InteractiveTerminalProgressRenderer.java:15-23,70,91`).

### 2. User input path

- `Terminal.start()` chooses `System.in` or `consoleController.fetchTerminalInputStream()`
  (a `TerminalInputStream`), wraps it in a `Scanner` for the terminal thread, and installs
  `ModuleManager.setScanner(new Scanner(COMMAND_CONTROLLER.fetchCommandInputStream()))`
  (`Terminal.java:162-178`).
- Terminal thread loop: prompt via `consoleController.setWaitingForCommand(true)` or
  `System.out.print(INPUT_PROMPT)`, then `scanner.nextLine()` → `processTerminalInput`
  (`Terminal.java:241-260`). **Per-command-line capture point:**
  `processTerminalInput` sees the full submitted line and dispatches: `$`-prefixed →
  `invokeCommand`; active interactive command → `COMMAND_CONTROLLER.writeCommandInput`;
  otherwise prints an error hint (`Terminal.java:263-291`).
- Enhanced mode per-keystroke path: `TerminalInputStream.readNewLine()` → `processKey`
  handles each byte (enter, escape sequences, ctrl keys, printable insert, UTF-8
  multibyte) into `BUFFER` (`TerminalInputStream.java:191-307`). `submitLine()` echoes
  `prompt + line + "\n"` to the console via `CONSOLE_CONTROLLER.writeRawString` — i.e.
  **typed text is echoed directly to the original stream, not through System.out** —
  then queues `line + "\n"` as `pendingLine` bytes the `Scanner` consumes
  (`TerminalInputStream.java:473-507`).
- Interactive command input: `TerminalCommandController.startCommand` swaps
  `ModuleManager.setScanner(new Scanner(COMMAND_INPUT_STREAM))`
  (`TerminalCommandController.java:113-120`); `writeCommandInput` →
  `CommandInputStream.writeLine` queues `line + "\n"` bytes (`TerminalCommandController.
  java:176-191`, `CommandInputStream.java:123-146`). Commands read via
  `ModuleManager.getScanner()` (`EditEnvironmentVariableCommand.java:21`;
  `ModuleManager.java:350,380`).
- Command execution: `Terminal.invokeCommand` →
  `COMMAND_CONTROLLER.startCommand` → thread `terminal-command-<name>` →
  `command.processing()` (`Terminal.java:125-143`,
  `TerminalCommandController.java:87-141,221-248`). Built-in commands registered by
  `CommandSetter.setBuildInCommands(this)` (`Terminal.java:59-60`) under
  `terminal/available_commands/{main,status,configurations_secrets_managment}/`.

### 3. File logging today

- Only `LogOutput.print` entries reach files. `FileLoggingController.startWithResult()`
  creates `<base>/<run>` (collision `<run>-N`), recovers stale `<run>` folders to
  `!<date>-NN`, installs `LogOutput.setFileSink(new FileLogSink(runDirectory, config))`,
  and registers a JVM shutdown hook (`FileLoggingController.java:58-91,308-322`).
  Started from `CoreStarter` right after basic modules
  (`CoreStarter.java:83-91`); `stopWithResult()`/`stopInternal()` clears the file sink
  and renames `<run>` → `<yyyy.MM.dd>-NN` (`FileLoggingController.java:93-107,336-368`).
- `FileLogSink.print` → `write(output, logStatus)`: skips when closed/null config/
  disabled; per-status gate via `isEnabled` (`FileLogSink.java:63-107`). **Status-less
  writes (`logStatus == null`) bypass per-status toggles and always go to the
  ALL_IN_ONE file** (`FileLogSink.java:109-130`; docs `FileLogging.md:38-53`).
- Files: `ALL_IN_ONE` → `FILE_LOGGING_ALL_IN_ONE_FILE_NAME` (default `core.log`);
  `PER_TYPE` → `<status>.log`; `MIXED` → both (`FileLogSink.java:109-136`,
  `FileLoggingConfigurations.java:8-15`). Writers are lazy `BufferedWriter`s, UTF-8,
  `CREATE`+`APPEND`, flushed per entry (`FileLogSink.java:79-87,138-150`).
- Env vars (all parsed in `FileLoggingConfigurationsBuilder.java:60-70`):
  `FILE_LOGGING_ENABLED`, `FILE_LOGGING_BASE_DIRECTORY`, `FILE_LOGGING_MODE`,
  `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`, `FILE_LOGGING_{INFO,MESSAGE,SECURITY,WARNING,
  ERROR,EXCEPTION}_OUT_PUT`.
- Arbitrary non-ProcessingResult text **can** be appended today:
  `LogOutput.print(text, errorStream, null, consoleOutput)` reaches `FILE_SINK.print`
  with `logStatus == null` → written to the all-in-one file regardless of toggles; pass
  `consoleOutput=false` for file-only writes (`LogOutput.java:81-94`,
  `FileLogSink.java:63-73`). There is no dedicated "raw line" API and no timestamps —
  entries are single writes + newline.

### 4. "Capture everything" integration points

- Existing stream-level tee points: `ConsoleController.ConsoleOutputStream` and
  `TransientProgressFooterController.FooterAwareOutputStream` — both wrap System.out/err
  but are lifecycle-bound (enhanced-mode install / footer session) and the transient one
  asserts single-wrapping via `INSTALLED_WRAPPER`. A session-capture wrapper must
  compose carefully: install order matters, and double-wrapping is an explicit concern
  (`TransientProgressFooterController.java:273-275`).
- `LogOutput` is the natural sink-side tee: everything through `ProcessingResult`
  already fans out to `FILE_SINK` under `OUTPUT_LOCK`. Gaps: `printCommandOutput`,
  raw `System.out`/`System.err` call sites, `ConsoleController.writeRawString` /
  `writeRaw` bypass paths (footer frames, input echo, prompt, clear-screen), all of
  which never touch `LogOutput`.
- ANSI handling: `FileLogSink.stripConsoleColors` removes only SGR color sequences
  (`\u001B\[[;\d]*m`, `FileLogSink.java:152-156`). Cursor-move/erase sequences
  (`\r\u001B[K`, `\u001B[J`, `\u001B[nA/nC`, `\u001B[H\u001B[2J`) are NOT stripped —
  capturing enhanced-mode output would leak these into files unless filtering widens.
- Input capture points ranked by fidelity:
  - `TerminalInputStream.processKey` — per keystroke (enhanced mode only);
  - `TerminalInputStream.submitLine` / `Terminal.processTerminalInput` /
    `CommandInputStream.writeLine` — per submitted line (works in simple + enhanced
    mode, covers both `$` commands and interactive-command input).

### 5. Existing tests

- `core/src/test/java/io/github/dp3510/core/tools/debugging/FileLoggingIntegrationTest.java`
- `core/src/test/java/io/github/dp3510/core/tools/debugging/FileLoggingRebuildIntegrationTest.java`
- `core/src/test/java/io/github/dp3510/core/terminal/TerminalTest.java`,
  `terminal/TerminalCommandControllerTest.java`,
  `terminal/tools/CommandInputStreamTest.java`,
  `terminal/tools/ConsoleFooterCompositionTest.java`,
  `tools/progress/TransientProgressFooterControllerTest.java`,
  `CoreStarterProgressTest.java` (saves/restores `FileLoggingController`).

## Implementation implications

- Cheapest full-session capture: a dedicated session-log sink/stream wrapper installed
  at `ConsoleController`-level (or a `LogOutput` extension) plus a line hook at
  `Terminal.processTerminalInput` and `CommandInputStream.writeLine`. Per-line capture
  covers both simple and enhanced modes; per-keystroke echo replay would be needed only
  if logs must mirror cursor editing.
- Echo asymmetry: in enhanced mode typed characters reach the screen via
  `writeRawString` on the *original* stream, so a System.out wrapper alone can never
  capture user input — input must be hooked on the read side.
- If capture wraps System.out/err permanently, it must coexist with both existing
  wrappers (they check `== System.out` identity — `TransientProgressFooterController.
  java:234`; an outer session wrapper would change that identity check result).
- File side can reuse `FileLogSink`'s status-less path (all-in-one) or grow a dedicated
  session file; ANSI filter must extend beyond SGR if enhanced-mode bytes are captured.
- DP-3510 style: new public ops return `ProcessingResult<T>`; anonymous `Runnable` not
  lambdas for the shutdown hook; section comments (`// READ`, `// IMPL`, `// TOOLS`);
  import-section headers; new env vars go through `FileLoggingConfigurationsBuilder`
  `environment.parseX` + validator pattern.

## Contradictions, risks, and open questions

- Wrapper identity check: `TransientProgressFooterController` only calls `System.setOut`
  when `ORIGINAL_STREAM == System.out` — if a permanent capture wrapper is installed
  first, pre-terminal progress will wrap the wrapper, not the console (probably fine,
  but ordering must be defined).
- Status-less `LogOutput.print` bypasses per-status toggles — capturing raw session
  text through it ignores the configured `*_OUT_PUT` gates; decide whether session
  capture needs its own file/toggle.
- `printCommandOutput` and `writeRawString` intentionally bypass `SINK`/`FILE_SINK`;
  capturing them requires touching `System.out` itself or adding calls at each site.
- Non-interactive runs (no `System.console()`): Terminal still runs in simple mode via
  `System.in` `Scanner`; input capture then exists only at `processTerminalInput`.
- Open: should secrets typed in interactive commands (env editor, secret loaders) be
  captured verbatim in session logs? Security flag for the planner.
- Open: whether capture should include stderr identically to stdout in one session file.

## Sources inspected

- `tools/debugging/`: `LogOutput.java`, `ConsoleLogSink.java`, `FileLogSink.java`,
  `FileLoggingController.java`, `ProcessingResult.java` (printOutput)
- `configs/FileLoggingConfigurations.java`,
  `builders/env/configurations/FileLoggingConfigurationsBuilder.java`
- `terminal/Terminal.java`, `terminal/TerminalCommandController.java`,
  `terminal/tools/ConsoleController.java`, `terminal/tools/TerminalInputStream.java`,
  `terminal/tools/CommandInputStream.java`
- `tools/progress/`: `TransientProgressFooterController.java`,
  `PreTerminalProgressRenderer.java`, `SimpleTerminalProgressRenderer.java`,
  `InteractiveTerminalProgressRenderer.java`, `TerminalProgressRendererResolver.java`
- `main/CoreStarter.java` (file-logging startup), `main/ModuleManager.java` (scanner,
  controller getters/setters), `terminal/available_commands/**` (System.out prompts)
- `docs/1.5.0/components/FileLogging.md`, `LogOutput.md`, `Output.md`,
  `architecture/README.md`
- `core/src/test/java/io/github/dp3510/core/**` (test inventory)
- `plan/terminal-session-logging/PLAN.md`, `STATUS.md`
