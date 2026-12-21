# Research artifact — `core-terminal-integration`

## 1. Mandate and scope

### Mandate

Research the core terminal/output architecture for the `terminal-progress-output` initiative and answer, with precise evidence:

1. How terminal output/input synchronization currently works, including locks, streams, and ANSI erase/redraw behavior.
2. Where a bottom progress renderer can integrate without corrupting input editing, output logs, or simple non-interactive mode.
3. Exactly how `$ interrupt` flows today, which commands are interruptible, and what hook points exist for progress interruption state.
4. What public API shape best fits repository conventions and polymorphic modular design, without implementing code.
5. What fallback behavior is appropriate when `System.console()` is absent or console-controller installation fails.
6. What tests already exist and what targeted tests are feasible.
7. Risks and contradictions in the requirement, especially bottom-line rendering, final `ProcessingResult` recursion/output interleaving, color output in files, thread safety, and interruption timing.

### Scope actually inspected

Authorized read-only root for this mandate:

- `/home/main/Projects/Repositories/own/sdks/core`

Inspected:

- `plan/terminal-progress-output/PLAN.md`
- `plan/terminal-progress-output/STATUS.md`
- core README, style guide, changelog, architecture/component/terminal/platform documentation
- terminal, console, command-controller, command-input, interruption, logging, bootstrap, and module-manager production sources
- terminal, bootstrap, command-input, core-version, and file-logging tests
- consumer examples under `expl/`
- local git refs and reflogs, read-only, especially `feature/terminal-console-stream` and `feature/core-1.5.0-runtime-logging-output`

### Explicitly not inspected

- `/home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk` was named in the initiative plan, but this research mandate authorized **only** the core repository root. Cross-repository integration details are covered by the separate SDK research mandate.
- No secrets, `.env` files, private keys, foreign mailboxes, or controller state were inspected.
- No files were modified, no builds were run, and no git refs were mutated.

---

## 2. Confirmed facts with evidence

### 2.1 Current initiative and version facts

1. The initiative requires a reusable core-layer terminal progress output tool with a line shaped like `<[############...............................................................] 38%>`, green progress cells while loading, yellow numeric percent while loading, all green at 100%, red progress cells and numeric percent after interruption, bottom/input-compatible output, unchanged interrupt mechanics, final state emitted through `ProcessingResult`, and core bootstrap/SDK usage. Evidence: `plan/terminal-progress-output/PLAN.md:7-21`.

2. Core is currently `1.5.0-beta-01-SNAPSHOT`; the initiative requires exactly `1.5.1-beta-01-SNAPSHOT`. Evidence: current version in `core/pom.xml:8-11`, required target in `plan/terminal-progress-output/PLAN.md:21`.

3. Runtime core version is Maven-filtered from `core-version.properties`; there is no separate hardcoded version constant in `MainConfigurations`. Evidence:
   - `core/src/main/resources/core-version.properties:1`
   - `core/src/main/java/io/github/dp3510/core/tools/CoreVersion.java:21-34`
   - `core/src/main/java/io/github/dp3510/core/configs/MainConfigurations.java:7-10`

4. The plan already recognizes that `CoreBootstrap.start()` starts core first and starts the terminal only after successful core startup. Evidence: `plan/terminal-progress-output/PLAN.md:36`; confirmed in source at `core/src/main/java/io/github/dp3510/core/main/CoreBootstrap.java:29-42`.

### 2.2 Terminal startup and threading

5. `Terminal.start()` is synchronized and idempotent only while the existing terminal thread is alive. It starts with plain `System.in`, attempts to install a `ConsoleController` only when one is not already present on that `Terminal` instance, creates a terminal scanner over either the enhanced input stream or plain input, replaces the shared module scanner with a scanner over the command-input bridge, and starts `terminal-thread`. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/Terminal.java:152-184`.

6. The terminal thread sleeps 500 ms, prints `Terminal enabled.`, then loops. In enhanced mode it only marks the console as waiting for a command; in simple mode it prints the `> ` prompt directly before each blocking read. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/Terminal.java:214-249`.

7. The terminal input loop routes `$`-prefixed input to command invocation and non-`$` input to the active input-consuming command. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/Terminal.java:267-280`.

8. Commands are asynchronous. `invokeCommand(...)` means the command thread was accepted and started, not that command processing finished. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/Terminal.java:119-137`, `core/src/main/java/io/github/dp3510/core/terminal/TerminalCommandController.java:87-141`, `docs/1.5.0/terminal/README.md:201-210`.

### 2.3 Enhanced console installation and fallback

9. `ConsoleController.processing()` installs the enhanced console only when `System.console()` is non-null. Without a console it returns an unsuccessful `WARNING` result and installs nothing. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java:65-69`.

10. Installation saves `stty -g`, enables raw input through `stty -icanon -echo`, reads width through `stty size`, redirects `System.out` and `System.err` through `ConsoleOutputStream`, and registers a shutdown hook to restore the original streams/mode. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java:73-90`, `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java:165-245`.

11. Terminal startup does not fail when enhanced installation fails. Because `Terminal.start()` keeps the original `System.in` when installation is unsuccessful, the terminal enters simple mode. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/Terminal.java:156-172`; platform documentation at `docs/1.5.0/platform-support.md:43-54`.

12. Simple mode is explicitly degraded: cooked input, plain output, no erase/redraw protection, and possible visual interleaving. Evidence: `docs/1.5.0/terminal/README.md:58-62`, `docs/1.5.0/platform-support.md:49-54`.

13. The enhanced terminal is Unix-specific; Windows parity is not claimed, and detached containers normally fall back to simple/no-terminal behavior. Evidence: `docs/1.5.0/platform-support.md:30-63` and `docs/1.5.0/platform-support.md:96-110`.

14. `ConsoleController` idempotence is instance-local only. A second `ConsoleController` instance would not know that the first one had already redirected streams. Evidence: fields at `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java:20-30` and check at `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java:70-71`.

### 2.4 Output/input synchronization and locking

15. In enhanced mode, every `System.out`/`System.err` write passes through `ConsoleController.writeChunk(...)` under `synchronized (this)`. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java:127-154` and stream overrides at `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java:248-276`.

16. The exact output sequence is: erase the currently drawn input line; write the output chunk to the original target stream and flush; record whether the cursor is at line start; redraw input only when the output chunk ended with `\n`. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java:138-149`.

17. `writeRawString(...)` writes directly to the original stdout and is documented in code as requiring the console-controller lock to be held already. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java:156-162`.

18. `TerminalInputStream.read()` does not hold the console lock while blocking for keyboard input. It synchronizes only to consume already-submitted pending bytes, then calls `readNewLine()` outside that synchronized block. This lets output erase/redraw the line while a read is blocked. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStream.java:62-76` and `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStream.java:158-180`.

19. Key processing itself is synchronized on the same console-controller object. Printable input, control keys, history, cursor movement, and UTF-8 decoding all mutate the input buffer/echo under that lock. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStream.java:207-257`.

20. Input erasure uses ANSI carriage return `\r`, optional cursor-up `\u001B[<n>A` for wrapped rows, and erase-from-cursor-down `\u001B[J`. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStream.java:475-487`.

21. Cursor repositioning uses carriage return, cursor-up, and cursor-forward ANSI sequences. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStream.java:489-508`.

22. The erase sequence calculates rows only from prompt/input length. It does not know about any additional footer/progress row. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStream.java:475-487` and cursor column calculations at `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStream.java:510-522`.

23. `\u001B[J` erases downward. Therefore anything below the input line is erased together with the input; anything above the input line is not erased by current input erase logic. This ANSI behavior is central to progress-footer design.

24. If output does not end with a newline, the gate erases input but does not redraw it. Documentation explicitly says output without a trailing newline, including progress bars, is left as-is and the next typed character first drops to a fresh line. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java:145-149`, `docs/1.5.0/components/ConsoleController.md:21-28`.

25. Input submission is another critical integration point. `submitLine()` echoes a newline, stores history, converts the buffer to pending bytes, clears the buffer, and marks the input line inactive. It does not coordinate with any footer/progress row. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStream.java:423-449`.

26. `restoreConsole()` erases the input line, restores original streams, writes a newline, disables raw mode, and marks streams uninstalled. It also has no progress/footer awareness. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java:97-118`.

27. Terminal width is read once during controller installation and defaults to 80. There is no resize/SIGWINCH handling. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java:45-49` and `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java:77-80`.

28. `waitingForCommand` is a plain boolean written by `setWaitingForCommand(...)` without synchronization/volatile semantics, although most consumers use it under the console lock. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java:26-30` and `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java:120-124`.

### 2.5 `ProcessingResult`, `LogOutput`, ANSI color, and file logging

29. Constructing a `ProcessingResult` immediately attempts to emit its log entry. Evidence: `core/src/main/java/io/github/dp3510/core/tools/debugging/ProcessingResult.java:61-70`.

30. `ProcessingResult` has hardcoded ANSI colors for log-status prefixes. Evidence: `core/src/main/java/io/github/dp3510/core/tools/debugging/ProcessingResult.java:13-20` and prefix selection at `core/src/main/java/io/github/dp3510/core/tools/debugging/ProcessingResult.java:177-185`.

31. `ProcessingResult` output is controlled by per-status console and file toggles. Defaults mute `INFO` but enable `MESSAGE`, `WARNING`, `ERROR`, `SECURITY`, and `EXCEPTION`. Evidence: `core/src/main/java/io/github/dp3510/core/tools/debugging/ProcessingResult.java:195-205`, `core/src/main/java/io/github/dp3510/core/configs/DebuggingConfigurations.java:21-33`, `core/src/main/java/io/github/dp3510/core/configs/FileLoggingConfigurations.java:26-38`.

32. Final formatted output is delegated to `LogOutput.print(...)`; error/security/exception statuses use the error stream by default. Evidence: `core/src/main/java/io/github/dp3510/core/tools/debugging/ProcessingResult.java:241-256`.

33. `LogOutput` synchronizes all primary/file output on one static `OUTPUT_LOCK`. The primary sink is replaceable; file sink is separate. Evidence: `core/src/main/java/io/github/dp3510/core/tools/debugging/LogOutput.java:8-26` and `core/src/main/java/io/github/dp3510/core/tools/debugging/LogOutput.java:81-95`.

34. `LogOutput.printCommandOutput(...)` uses the same output lock but writes only to `System.out`, not file logging. Evidence: `core/src/main/java/io/github/dp3510/core/tools/debugging/LogOutput.java:58-64`.

35. `ConsoleLogSink` simply calls `System.out.println(...)` or `System.err.println(...)`. In enhanced terminal mode those calls enter the console gate. Evidence: `core/src/main/java/io/github/dp3510/core/tools/debugging/ConsoleLogSink.java:6-18`.

36. `FileLogSink` strips ANSI color-control sequences ending in `m` before writing. Evidence: `core/src/main/java/io/github/dp3510/core/tools/debugging/FileLogSink.java:75-86` and regex at `core/src/main/java/io/github/dp3510/core/tools/debugging/FileLogSink.java:152-156`.

37. The file-sink regex strips color attributes but not cursor movement/erase sequences such as `\u001B[J` or `\u001B[2A`, because those do not end in `m`. Therefore live progress control sequences must never be routed through `ProcessingResult`/file logging.

38. Lock ordering is already potentially inverted: normal logging order is `LogOutput.OUTPUT_LOCK` → `System.out` → `ConsoleController` lock, while several console/input methods construct `ProcessingResult` while synchronized on the console controller. A progress implementation must not construct final `ProcessingResult` objects while holding the console lock.

### 2.6 Exact `$ interrupt` flow

39. `$ interrupt` is registered as a built-in command in `CommandSetter`. Evidence: `core/src/main/java/io/github/dp3510/core/setters/CommandSetter.java:23-30`.

40. `InterruptCommand` implements `LxNonInteractiveCommandInt`, so it can run while an exclusive/input-consuming command is active. Its `processing()` only delegates to `terminal.interruptActiveCommand()`. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/available_commands/main/InterruptCommand.java:10-35`.

41. Input beginning with `$` always takes the terminal-command path, even while another command is active. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/Terminal.java:267-270`.

42. `TerminalCommandController.startCommand(...)` determines whether a command is non-interactive with `command instanceof LxNonInteractiveCommandInt`. Non-interactive commands still execute on separate threads, but they are not registered as the active input command. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/TerminalCommandController.java:95-136`.

43. For a regular exclusive command, the controller clears the command-input bridge, replaces the module scanner, stores active thread/name/command, and starts the command thread. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/TerminalCommandController.java:113-123`.

44. `interruptActiveCommand()` snapshots the active input-command thread/name/command under `COMMAND_LOCK`. If none exists or it is not alive, it returns an unsuccessful `WARNING` result. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/TerminalCommandController.java:143-157`.

45. The exact order inside interruption is `threadToInterrupt.interrupt();` followed by the optional `LxInterruptibleCommandInt.interrupt()` hook. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/TerminalCommandController.java:159-164`.

46. Therefore Java thread interruption is requested before the optional hook. A highly responsive target can theoretically finish before the hook runs. The hook executes on the interrupting command’s thread, not on the target command thread.

47. Hook failure does not undo thread interruption; the controller returns an error saying the hook failed but interruption was still requested. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/TerminalCommandController.java:165-168`.

48. `interruptActiveCommand()` is only a request. It does not join the target thread and does not emit a target-completion result. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/TerminalCommandController.java:143-173`.

49. Command completion cleanup is centralized only in `executeCommand(...)`’s `finally`: active fields are cleared and pending command input is dropped. No completion hook or completion `ProcessingResult` is emitted there. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/TerminalCommandController.java:221-248`.

50. If command logic throws and the thread interrupted flag is still set, the controller logs a warning that the command was interrupted; otherwise it logs an exception. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/TerminalCommandController.java:226-234`.

51. Java interruption is cooperative. Documentation explicitly requires commands to handle `InterruptedException` or check `Thread.currentThread().isInterrupted()`; `LxInterruptibleCommandInt` is only for custom cleanup/resources/stop flags. Evidence: `docs/1.5.0/terminal/README.md:193-199`.

52. Commands waiting inside `ModuleManager.getScanner().nextLine()` are unblocked because `CommandInputStream.waitForInput()` catches `InterruptedException`, reinstates the interrupt flag, and throws `InterruptedIOException`. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/tools/CommandInputStream.java:163-173`.

### 2.7 Which commands are interruptible today

53. The controller’s active/interruption model is not literally “commands that read input”; it is “commands that do not implement `LxNonInteractiveCommandInt`.” Any regular `LxCommandInt` becomes the exclusive active input command even if it never reads input. Evidence: `docs/1.5.0/terminal/README.md:186-191`, implementation at `core/src/main/java/io/github/dp3510/core/terminal/TerminalCommandController.java:95-120`.

54. Among core built-ins, the only regular `LxCommandInt` implementations found are `EditEnvironmentVariableCommand` and `LoadNetworkSecretsCommand`. Repository-wide source search found no production class implementing `LxInterruptibleCommandInt` other than test fixtures.

55. Most other built-ins implement `LxNonInteractiveCommandInt`; examples include `$ interrupt` itself, `$ help`, `$ clear`, and status/fast management commands. These are not targets of `$ interrupt` because they do not become the active exclusive command.

56. Upper-layer commands can already use two hook/integration points without changing terminal mechanics: implement `LxInterruptibleCommandInt.interrupt()` for interruption-time marking/cleanup, and use their own `try/finally` inside `processing()` as the last-possible completion point.

57. A custom command controller can also be injected through `new Terminal(daemonThread, commandController)`, but the current `LxCommandControllerInt` contract has no completion listener/progress hook. Evidence: `core/src/main/java/io/github/dp3510/core/terminal/Terminal.java:46-52`, `core/src/main/java/io/github/dp3510/core/interfaces/LxCommandControllerInt.java:8-30`.

### 2.8 Bootstrap ordering and milestones

58. `CoreBootstrap.start()` first runs `CoreStarter.processingWithResult()`, returns error if startup failed, and only then initializes/starts the terminal when `startTerminal` is true. Evidence: `core/src/main/java/io/github/dp3510/core/main/CoreBootstrap.java:27-48`.

59. `CoreStarter` has discrete bootstrap phases suitable for progress milestones: environment registration/basic config/tools, file logging startup, basic-started milestone, additional configurations, environment secrets, default/trust-all clients, conditional early custom client, remote secrets, final clients and completion. Evidence: `core/src/main/java/io/github/dp3510/core/main/CoreStarter.java:61-144`.

60. Basic tools currently consist of `ObjectMapper` and, if absent, a scanner over plain `System.in`. No progress module/controller exists there. Evidence: `core/src/main/java/io/github/dp3510/core/builders/ModuleBuilderController.java:137-149`.

61. `ModuleManager` holds the process-wide terminal reference and initializes it lazily/idempotently. Evidence: `core/src/main/java/io/github/dp3510/core/main/ModuleManager.java:402-426`.

62. Consuming applications own the terminal decision; `startTerminal(true)` is intended only when the application intentionally owns the interactive process console. Evidence: `expl/downstream/integration-expectations.md:49-67`.

### 2.9 Repository conventions relevant to API shape

63. Production style requires most operational methods to return `ProcessingResult<T>`, use validators, catch exceptions into `ProcessingResult.error(LogStatus.EXCEPTION, ..., e)`, and avoid throwing across operational boundaries. Evidence: `STYLE_GUIDE.md:16-65`.

64. Narrow exceptions to the `ProcessingResult<T>` rule include constructors, simple getters/setters, validators/checkers, pure helpers, and methods whose signature is fixed by an interface/framework. Evidence: `STYLE_GUIDE.md:32-37`.

65. Interface names end with `Int`; packages use lower-case snake_case; class names use PascalCase role suffixes; operational entry methods are usually `processing()`. Evidence: `STYLE_GUIDE.md:167-180`.

66. Production code must not introduce records, `var`, streams, lambdas, `Optional` in normal code, enhanced-for where indexed loops are established, Javadoc, Lombok, or a DI framework. Evidence: `STYLE_GUIDE.md:182-202`.

67. Existing terminal architecture already has a replaceable-abstraction precedent: `LxCommandControllerInt` is the command scheduling/controlling boundary, and `Terminal` accepts a custom implementation by constructor. Evidence: `core/src/main/java/io/github/dp3510/core/interfaces/LxCommandControllerInt.java:8-30` and `core/src/main/java/io/github/dp3510/core/terminal/Terminal.java:46-52`.

### 2.10 Existing tests

68. `TerminalCommandControllerTest` already covers asynchronous exclusive command execution, non-interactive commands, thread interruption plus `LxInterruptibleCommandInt` hook invocation, input write failure, scanner unblocking, and routed input. Evidence: `core/src/test/java/io/github/dp3510/core/terminal/TerminalCommandControllerTest.java:28-176`.

69. `TerminalTest` already covers built-in registration, place/replace/name normalization, asynchronous invocation, `$ interrupt`, simple-mode input routing, and unknown command failure. Evidence: `core/src/test/java/io/github/dp3510/core/terminal/TerminalTest.java:25-191`.

70. `CommandInputStreamTest` covers queued-line scanning, interruption of blocked reads, and clearing queued input. Evidence: `core/src/test/java/io/github/dp3510/core/terminal/tools/CommandInputStreamTest.java:14-68`.

71. `CoreBootstrapTest` covers basic bootstrap result/lifecycle and replacement of the `LogOutput` sink for capture. Evidence: `core/src/test/java/io/github/dp3510/core/CoreBootstrapTest.java:24-83`.

72. There are currently no direct `ConsoleController` or `TerminalInputStream` unit tests in `core/src/test/java`; only `CommandInputStreamTest` exists under `terminal/tools`.

73. Canonical verification is `mvn -B -ntp -f core/pom.xml clean verify`. Evidence: `README.md:89-99`; Surefire/compiler configuration at `core/pom.xml:125-145`.

### 2.11 Relevant local git history

74. Local branch `impr` and `origin/impr` both point at commit `98778863c1f533afbd4aec70a6615cfbce31e9e7` in the inspected refs.

75. The historical `feature/terminal-console-stream` branch contains the commit series beginning with “Moved terminal input and application output into separate console streams.”

76. The historical runtime-output branch contains commits “Added runtime environment diagnostics and file logging”, “Added asynchronous terminal command control”, and “Improved strict operational output formatting.”

---

## 3. Implementation implications for planners

### 3.1 Best integration point for an interactive bottom renderer

The only safe interactive integration point is the existing console composition path owned by `ConsoleController` + `TerminalInputStream`. A progress renderer must not independently print repeated carriage-return updates to `System.out`.

Recommended design direction, not implementation:

- Introduce a first-class footer/progress composer inside or directly beneath `ConsoleController`.
- Treat the active progress line and the input prompt/buffer as one synchronized footer block while enhanced interactive mode is active.
- All footer mutations must happen under the console-controller lock.
- Every ordinary output chunk should erase the complete footer, write the output, then redraw the complete footer when appropriate.
- Every progress update should atomically erase/redraw the footer rather than writing an independent `\r` line.
- Input editing, input submission, console restoration, and output writing must all participate in the same footer invariant.

Exact integration points that must be planned:

1. `ConsoleController.writeChunk(...)`.
2. `TerminalInputStream.eraseInputLine()` / `redrawInputLine()`.
3. `TerminalInputStream.drawInputLine()` / `drawPromptAndBuffer()` / `writeEraseSequence()`.
4. `TerminalInputStream.submitLine()`.
5. `ConsoleController.restoreConsole()`.
6. `Terminal.start()`.

A progress line above the input is visually natural, but current erase logic will not erase rows above the input. A progress line below the input is naturally erased by `\u001B[J`, but then the renderer must draw below the cursor and restore cursor position correctly. Neither is a small “print one line” change; both require explicit footer geometry. Planning must not assume the current `writeEraseSequence()` can remain unchanged.

### 3.2 Completion sequencing and final `ProcessingResult`

Recommended semantic sequence:

1. While running, progress is a live footer row near the prompt.
2. On normal completion: freeze state at 100%; render/commit the all-green final line as static terminal output; deactivate the live footer row; only then construct/return the final `ProcessingResult`.
3. On interrupted completion: sticky-mark the state as interrupted as soon as interruption is known; continue rendering latest updates in red while the task unwinds; at the last task-controlled finally point, freeze latest percent/state; commit the red final line as static terminal output; deactivate the live footer; only then construct/return the final `ProcessingResult`.

This avoids the final `ProcessingResult` log being immediately followed by a redraw of the live progress footer. It also avoids constructing `ProcessingResult` while holding the console-controller lock.

### 3.3 Public API shape that fits the repository

Recommended polymorphic shape, expressed as a contract rather than implementation:

#### A. Immutable plain state model

A small `TerminalProgressState`-like model should hold only semantic state, not ANSI control text: percent or completed/total units, lifecycle status such as running/completed/interrupted, and enough data to derive the plain visible line. Do not use a record.

#### B. Task-facing progress session abstraction

An interface named along the lines of `LxTerminalProgressInt` / `LxProgressOutputInt` should represent one progress session. Contract methods should be operational and result-returning: update progress by percent or completed steps, mark interruption as sticky state, complete normally, complete as interrupted, and fetch current immutable state if needed.

Recommended log-status semantics: routine updates `INFO` (muted by default), normal completion successful `MESSAGE`, interrupted completion unsuccessful result with `WARNING` status.

#### C. Renderer abstraction

A separate interface named along the lines of `LxTerminalProgressRendererInt` should define the rendering boundary. Implementations should be interchangeable modules wired by composition: interactive console/footer renderer, line-oriented or completion-only simple renderer, and no-op/state-only renderer.

#### D. Shared factory/controller

Because only one bottom footer can exist on one console, introduce a shared factory/controller/composer that creates independent progress sessions, arbitrates ownership of the single interactive footer, selects or receives the appropriate renderer, and is safe for concurrent task/update/interrupt threads.

#### E. Interruption-aware command adapter

Because existing command mechanics cannot guarantee task-level final emission for arbitrary command implementations, the most robust modular design is an optional progress-aware command adapter/wrapper that implements `LxInterruptibleCommandInt`, delegates actual domain work to an injected task module, marks progress interrupted in `interrupt()`, and uses `try/finally` around the delegated task to perform final normal/interrupted completion.

### 3.4 Percent-based versus step-based API

Make percent the canonical state because it is universal and matches the required output. Optionally provide step-based convenience where the tool calculates percent from completed/total steps. Do not add indeterminate/spinner behavior in this initiative.

### 3.5 Fallback behavior

When `System.console()` is absent or `ConsoleController.processing()` fails, the correct fallback is not an ANSI bottom renderer. Recommended fallback: keep tracking progress state normally; disable live in-place/bottom rendering; emit no cursor-control or erase sequences; emit at most plain newline-oriented milestones or completion output; always emit final state through `ProcessingResult`; never fail the task merely because enhanced progress rendering is unavailable.

### 3.6 Bootstrap integration implication

The current bootstrap order is fundamentally mismatched with interactive bottom progress because terminal installation/startup happens only after successful core startup.

Possible design choices:

1. Safe fallback bootstrap progress — use the same progress session/state machine but a simple line/no-op renderer before terminal startup. Least invasive but no persistent bottom interactive bootstrap bar.
2. Early shared console installation — install one shared `ConsoleController` before `CoreStarter`, then hand the same instance to the terminal. Supports enhanced rendering during bootstrap but requires lifecycle redesign and duplicate-installation prevention.
3. Terminal-first bootstrap redesign — start terminal input before core startup. Conflicts with current startup semantics and is not recommended without explicit user approval.

Do not allow bootstrap code to create its own `ConsoleController` while `Terminal.start()` later creates another. Installation idempotence is only instance-local.

### 3.7 Feasible targeted tests

1. Pure progress-line/model tests: 0%, partial percent, 100%; correct `#`/dot counts and percent rounding/clamping; green/yellow/red ANSI placement; visible width calculated independently of ANSI bytes.
2. State-machine tests: invalid percent/total validation; completion forces 100%; interruption sticky; updates after final completion fail or are ignored; interrupt/update races produce one consistent final state.
3. Renderer-selection/fallback tests: fake/injected renderer proves task logic independent; no-op/simple renderer emits no cursor-control sequences; fallback still returns/emits final `ProcessingResult`.
4. Console composition unit tests: captured streams without `stty`; direct `writeChunk(...)` verifies erase/write/redraw ordering around a fake footer; piped bytes exercise editing without a real TTY.
5. Interruption integration tests: extend the existing `TerminalCommandControllerTest` pattern with a command implementing `LxInterruptibleCommandInt`; verify interruption marking, final red state, and one final result.
6. Asynchronous terminal regression tests: extend `TerminalTest` to ensure `$ interrupt` still works through the public terminal boundary and prompt/input routing remains available.
7. Bootstrap tests: use injected `Environment` and capture `LogOutput`; verify fallback progress does not break bootstrap and final bootstrap progress completion is emitted.
8. File-output tests: verify final progress results do not leave ANSI escapes in files and live footer control sequences never enter file logs.
9. Concurrency tests: simultaneous progress updates, log output, and input forwarding; deterministic test doubles rather than CI TTY behavior.

---

## 4. Contradictions, risks, and open questions

### 4.1 Bottom rendering contradictions/risks

1. Persistent bottom/footer rendering is not compatible with the current input-only erase geometry. Progress above input will not be erased; progress below input will be erased but requires cursor restoration.
2. Scrolling output means “bottom” cannot mean a permanently fixed physical row without a scroll-region design. A footer can be kept near the prompt only by constantly erasing/redrawing it as part of the input block.
3. Input submission is currently unhandled footer geometry. If progress remains above the input when Enter submits a line, the submitted line remains between the old progress row and the next prompt unless composition handles submission explicitly.
4. Naïve no-newline progress output breaks the prompt.
5. `$ clear` emits ANSI without a newline through the same gate and has no notification mechanism for a progress composer.

### 4.2 Interruption timing contradictions/risks

6. The existing hook is interruption-time, not completion-time. It cannot by itself emit the final state “at the last possible moment.”
7. The hook can lose a race with a fast target because interruption is requested before the hook.
8. There is no completion listener in `LxCommandControllerInt`; the controller clears active state in `finally` but exposes no completion hook and emits no completion result.
9. `invokeCommand` cannot return final task results because it is asynchronous and reports only accepted/started.
10. Java interrupt status may be cleared before final cleanup depending on how the task handles `InterruptedException`; progress state needs a sticky interrupted flag.
11. Hook and update operations happen on different threads. State transitions and rendering need one clear synchronization/ownership model.

### 4.3 `ProcessingResult` recursion and interleaving risks

12. Constructing final `ProcessingResult` inside console lock risks recursive output and lock-order inversion. The new design must construct final results outside console-lock critical sections.
13. If live progress remains active, the final result log itself causes erase/write/redraw and can redraw progress after the result. Completion should deactivate/commit the live footer before emitting the final result.
14. High-frequency updates conflict with result-logging conventions. Planners must choose documented throttling/coalescing, accepted `INFO` flood behavior, or narrow setter-like mutation exceptions.

### 4.4 Color/file/non-interactive risks

15. ANSI colors are unconditional in current console logs; file logging strips color sequences but redirected primary output may contain ANSI.
16. Cursor-control sequences are not stripped by file logging. Live progress control sequences must bypass `ProcessingResult`/file logging entirely or be represented in files as plain text.
17. Simple/non-interactive mode cannot satisfy bottom positioning and must explicitly degrade.
18. Color semantics are not fully specified: whether numeric percent includes `%`, whether brackets/dots remain default-colored, and whether completion/interruption at exactly 100% prefers completion or interruption.
19. The sample bar geometry appears illustrative rather than exact. Exact width/adaptive behavior remains open.
20. Terminal width is read once and ANSI escape bytes do not consume visible columns. Progress rendering needs visible-width calculation and a narrow-terminal policy. Resize behavior is unsupported.

### 4.5 Bootstrap and ownership risks

21. Bootstrap progress cannot use the terminal’s enhanced controller under the current order because the terminal starts only after bootstrap.
22. A separate bootstrap controller risks double stream wrapping because installation idempotence is instance-local.
23. Installing raw mode before the terminal input loop exists changes typed-input echo behavior and creates failure-cleanup responsibility.
24. Failure-state progress is unspecified: failure could be red, yellow, or simply an error `ProcessingResult` with progress left incomplete.
25. Multiple concurrent progress users are unspecified. A single bottom line needs an ownership policy: reject, queue, latest-wins, or multi-row footer.
26. Core version bump exactness is clear, but documentation versioning is not: whether `docs/1.5.0/` should be renamed/copied or updated in place remains open.

### 4.6 Evidence/access gaps

27. SDK integration is covered by the separate SDK research mandate.
28. Historical branch refs/reflogs were inspected, but historical commit diffs were not needed because current worktree source is authoritative.
29. No build/tests were run during read-only research.

---

## 5. Sources inspected

### Initiative/plan

- `plan/terminal-progress-output/PLAN.md`
- `plan/terminal-progress-output/STATUS.md`

### Repository documentation

- `README.md`
- `STYLE_GUIDE.md`
- `CHANGELOG.md`
- `docs/1.5.0/architecture/README.md`
- `docs/1.5.0/components/README.md`
- `docs/1.5.0/components/ConsoleController.md`
- `docs/1.5.0/components/TerminalInputStream.md`
- `docs/1.5.0/components/ProcessingResult.md`
- `docs/1.5.0/components/LogOutput.md`
- `docs/1.5.0/components/CoreBootstrap.md`
- `docs/1.5.0/components/CoreStarter.md`
- `docs/1.5.0/components/Output.md`
- `docs/1.5.0/integration/README.md`
- `docs/1.5.0/integration/interfaces.md`
- `docs/1.5.0/integration/lx-layers.md`
- `docs/1.5.0/platform-support.md`
- `docs/1.5.0/terminal/README.md`
- `docs/1.5.0/usage/terminal.md`
- `expl/README.md`
- `expl/downstream/integration-expectations.md`

### Production source

- `core/src/main/java/io/github/dp3510/core/terminal/Terminal.java`
- `core/src/main/java/io/github/dp3510/core/terminal/TerminalCommandController.java`
- `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java`
- `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStream.java`
- `core/src/main/java/io/github/dp3510/core/terminal/tools/CommandInputStream.java`
- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/main/InterruptCommand.java`
- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/main/ClearCommand.java`
- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/main/HelpCommand.java`
- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/configurations_secrets_managment/EditEnvironmentVariableCommand.java`
- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/configurations_secrets_managment/LoadNetworkSecretsCommand.java`
- `core/src/main/java/io/github/dp3510/core/interfaces/LxCommandInt.java`
- `core/src/main/java/io/github/dp3510/core/interfaces/LxNonInteractiveCommandInt.java`
- `core/src/main/java/io/github/dp3510/core/interfaces/LxInterruptibleCommandInt.java`
- `core/src/main/java/io/github/dp3510/core/interfaces/LxCommandControllerInt.java`
- `core/src/main/java/io/github/dp3510/core/interfaces/Processing.java`
- `core/src/main/java/io/github/dp3510/core/interfaces/LxAppStarterInt.java`
- `core/src/main/java/io/github/dp3510/core/interfaces/LxDataLoadControllerInt.java`
- `core/src/main/java/io/github/dp3510/core/interfaces/LxModuleBuilderControllerInt.java`
- `core/src/main/java/io/github/dp3510/core/setters/CommandSetter.java`
- `core/src/main/java/io/github/dp3510/core/setters/Command_Setter.java`
- `core/src/main/java/io/github/dp3510/core/main/CoreBootstrap.java`
- `core/src/main/java/io/github/dp3510/core/main/CoreStarter.java`
- `core/src/main/java/io/github/dp3510/core/main/ModuleManager.java`
- `core/src/main/java/io/github/dp3510/core/main/CoreRuntimeStatus.java`
- `core/src/main/java/io/github/dp3510/core/builders/ModuleBuilderController.java`
- `core/src/main/java/io/github/dp3510/core/processing/ProcessingController.java`
- `core/src/main/java/io/github/dp3510/core/tools/debugging/ProcessingResult.java`
- `core/src/main/java/io/github/dp3510/core/tools/debugging/LogOutput.java`
- `core/src/main/java/io/github/dp3510/core/tools/debugging/ConsoleLogSink.java`
- `core/src/main/java/io/github/dp3510/core/tools/debugging/FileLogSink.java`
- `core/src/main/java/io/github/dp3510/core/tools/debugging/FileLoggingController.java`
- `core/src/main/java/io/github/dp3510/core/tools/Output.java`
- `core/src/main/java/io/github/dp3510/core/tools/CoreVersion.java`
- `core/src/main/java/io/github/dp3510/core/configs/DebuggingConfigurations.java`
- `core/src/main/java/io/github/dp3510/core/configs/FileLoggingConfigurations.java`
- `core/src/main/java/io/github/dp3510/core/configs/MainConfigurations.java`
- `core/src/main/resources/core-version.properties`
- `core/pom.xml`

### Tests and examples

- `core/src/test/java/io/github/dp3510/core/terminal/TerminalCommandControllerTest.java`
- `core/src/test/java/io/github/dp3510/core/terminal/TerminalTest.java`
- `core/src/test/java/io/github/dp3510/core/terminal/tools/CommandInputStreamTest.java`
- `core/src/test/java/io/github/dp3510/core/CoreBootstrapTest.java`
- `core/src/test/java/io/github/dp3510/core/tools/CoreVersionTest.java`
- `core/src/test/java/io/github/dp3510/core/tools/debugging/FileLoggingIntegrationTest.java`
- `core/src/test/java/io/github/dp3510/core/PublicCoordinatesTest.java`
- `expl/consumer-maven/src/main/java/consumer_example/Main.java`
- `expl/consumer-maven/src/test/java/consumer_example/CoreBootstrapConsumerTest.java`

### Local git metadata, read-only

- `.git/HEAD`
- `.git/refs/heads/impr`
- `.git/refs/remotes/origin/impr`
- `.git/refs/heads/feature/terminal-console-stream`
- `.git/logs/refs/heads/feature/terminal-console-stream`
- `.git/refs/heads/feature/core-1.5.0-runtime-logging-output`
- `.git/logs/refs/heads/feature/core-1.5.0-runtime-logging-output`
- `.git/logs/HEAD`
- `.git/logs/refs/heads/impr`
- `.git/logs/refs/remotes/origin/main`
