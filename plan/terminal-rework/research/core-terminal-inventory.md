# Research — core terminal inventory for terminal-rework

## 1. Mandate and scope

Inventory of core's terminal subsystem for a planned BREAKING rework into a bash-like command line with a new `LxCommandInt` contract, plus evidence for a small non-breaking fix (sync blink phase across nested bars + triple default bar length). Read-only research in `/home/main/Projects/Repositories/own/sdks/core`. Researcher: subagent_explore (artifact persisted by orchestrator).

## 2. Confirmed facts

### 2.1 Command contracts (`core/src/main/java/io/github/dp3510/core/interfaces/`)

- **`commands/LxCommandInt.java:22-50`** — `extends LxExecutableInt`; implementers must provide `void processing()` (void, try/catch-by-convention, failures reported via `ProcessingResult`-producing log calls). `default ProcessingResult<Boolean> execute()` adapts `processing()` to the generic one-shot contract (success on normal return, `LogStatus.EXCEPTION` error on throw).
- **`commands/LxNonInteractiveCommandInt.java:17`** — empty marker sub-interface; commands implementing it bypass the single-active-interactive-command rule.
- **`commands/LxInterruptibleCommandInt.java:19-29`** — adds `ProcessingResult<Boolean> interrupt()`, invoked by the controller after the command thread interrupt.
- **`commands/LxCommandControllerInt.java:22-99`** — `InputStream fetchCommandInputStream()`; `ProcessingResult<Boolean> startCommand(String commandName, LxCommandInt command)`; `interruptActiveCommand()`; `writeCommandInput(String input)`; `boolean hasActiveInputCommand()`; `String fetchActiveInputCommandName()`; `boolean waitForActiveCommand(long timeoutMs)`.
- **`terminal/LxTerminalInt.java:22-108`** — `fetchCommand`, `placeCommand`, `replaceCommand`, `removeCommand`, `invokeCommand`, `interruptActiveCommand`, `hasActiveInputCommand`, `fetchTerminalEnabled`. Documented semantics: `placeCommand` keeps existing entries silently; `replaceCommand` and `removeCommand` report success even for absent names.
- **`lifecycle/LxExecutableInt.java:14-22`** — `ProcessingResult<Boolean> execute()`.
- **`terminal/LxTerminalLeaseOwnerInt.java`** — `boolean isLeaseOwnerAlive()` (footer/metrics lease liveness).
- **`terminal/LxTerminalProgressRendererInt.java:18-56`** — `render(TerminalFooterLine)`, `commitFinal(TerminalFooterLine)`, `isLive()`, `fetchTerminalWidth()`, `fetchRendererName()`. **`LxTerminalProgressBlockRendererInt.java:16-38`** extends it with `renderFooterBlock(TerminalFooterBlock)` + `clearFooterBlock()`. **`LxTerminalProgressRendererResolverInt`** has `processing()` and `processing(displayController)` overloads.
- **`progress/LxProgressControllerInt.java`** — 6 `startProgress`/`startStepProgress` overloads (implicit parent = innermost live session), `hasActiveProgress()`, `fetchActiveState()`, `fetchActiveStates()`. **`LxProgressSessionInt.java`** — `updatePercent`, `updateSteps`, `advanceStep(s)`, `advanceSkippedSteps`, `markInterrupted`, `complete`, `completeInterrupted`, `completeFailed`, `fetchState`. **`LxProgressTaskInt.java`** — `processing(LxProgressSessionInt)`.
- Note: no `TerminalProgressSupport` class exists by that name; the consumer-facing surface is `ModuleManager.getTerminalProgressController()` + `TerminalProgressRunnerModule` + `TerminalProgressCommandAdapter`.

### 2.2 TerminalModule input loop (`terminal/TerminalModule.java`, 493 lines)

- Registry: `RegistryModule COMMAND_REGISTRY` on store `"core-terminal-command-registry"` (`:32,73`); `getRegistryStore()` is a documented dangerous-use seam (`:101`). Command names are registered **with the `$ ` prefix included** (`CommandSetterModule` calls `placeCommand("$ help", ...)`); `normalizeCommandName` (`:481-492`) only trims + lowercases — it does NOT strip `$`.
- `start()` (`:249-311`): input = `System.in`, or `consoleController.fetchTerminalInputStream()` when a `ConsoleControllerModule` is installed (`processing()` installs it when `System.console() != null`); a `TerminalInputStreamModule` gets `reopen()`, any other stream is wrapped in `InterruptibleInputStreamModule` (`:272-277`). `terminalScanner = new Scanner(inputStream)` (`:280`); **`ModuleManager.setScanner(new Scanner(COMMAND_CONTROLLER.fetchCommandInputStream()))`** (`:281`) — the app-wide scanner reads from the command input bridge, not stdin. Spawns `"terminal-thread"`, daemon per `daemonThread` flag.
- `processing()` loop (`:387-434`): sleeps 500 ms, prints `Terminal enabled.`, then `while (terminalEnabled && !interrupted)`: `consoleController.setWaitingForCommand(true)` or `System.out.print("> ")` (INPUT_PROMPT, `:27`); `scanner.hasNextLine()`/`.nextLine()` → `processTerminalInput`.
- `processTerminalInput` (`:436-479`): every line is mirrored to session capture via `FileLoggingControllerModule.recordTerminalSessionInput(input, inputKind)` with kinds `"command"` (`$`-prefixed), `"command-answer"` (interactive active), `"invalid"`. `trimmedInput.startsWith("$")` → `invokeCommand(trimmedInput)` (name passed including `$ `). Else if `hasActiveInputCommand()` → `COMMAND_CONTROLLER.writeCommandInput(input)` (raw, untrimmed). Else prints `Input must start with [$]...`.
- `stop()` (`:314-338`) closes the session stream to wake the blocked read, then interrupts the thread; `stopAndWait(timeoutMs)` joins. `ensureNonDaemon()` (`:367-384`) flips daemon mode pre-start; `start()` sets `ModuleManager.setNormalTerminalSessionEstablished(true)` only for real non-daemon sessions (`:303-304`).
- Lifecycle consumers: `CoreBootstrapModule` (`ModuleManager.initTerminal()` at `:40`), `TerminalKeepAliveModule.ensureNonDaemonTerminalAlive()` (`lifecycle/TerminalKeepAliveModule.java`, engaged by `CoreStarterModule:178` and `ShutdownControllerModule:241`), `ShutdownControllerModule:220` reads `isKeepAliveTerminalEngaged()/isNormalTerminalSessionEstablished()`.

### 2.3 TerminalCommandControllerModule (282 lines)

- `COMMAND_LOCK` guards `activeInputCommandThread/Name/Command` (`:18-24`); no `ProcessingResult` construction inside the monitor (T-0002 rule, comments `:103-105,:163-165`).
- `startCommand` (`:87-153`): interactive commands rejected while one is active (`:107-110`); each command runs on thread `"terminal-command-" + normalizeThreadName(name)`, daemon per ctor flag. For interactive commands: `COMMAND_INPUT_STREAM.clear()` + `ModuleManager.setScanner(new Scanner(COMMAND_INPUT_STREAM))` before start (`:122-123`) — every interactive command gets a fresh shared scanner on the queue stream.
- `interruptActiveCommand` (`:156-193`): thread `.interrupt()` then `LxInterruptibleCommandInt.interrupt()` hook.
- `writeCommandInput` → `COMMAND_INPUT_STREAM.writeLine` (`:196-211`).
- `executeCommand` (`:241-268`) calls `command.processing()`; `finally` clears active fields and the input queue for interactive commands.

### 2.4 Built-in commands — **28** registered (mandate said 27; actual `CommandSetterModule` registers 28)

Registered in `setters/CommandSetterModule.java:82-140`. All command classes implement only `processing()`; none takes arguments (no arg parsing anywhere — command name IS the whole line).

| Command | Class | Interface | Interactive input? | Does |
|---|---|---|---|---|
| `$ help` | main/HelpCommand | NonInteractive | no | prints hardcoded command tables via `LogOutputModule.printCommandOutput` (`:73-75`) — table is a compile-time constant, must be updated with any rename |
| `$ clear` | main/ClearCommand | NonInteractive | no | `consoleController.clearConsole()` or ANSI `\033[H\033[2J\033[3J` fallback (`:19-26`) |
| `$ gc` | main/GcCommand | NonInteractive | no | `System.gc()` + heap report |
| `$ start` | main/StartCommand | NonInteractive | no | app-activity activation (`:34-58`) |
| `$ stop` | main/StopCommand | NonInteractive | no | deactivation |
| `$ interrupt` | main/InterruptCommand | NonInteractive | no | `terminal.interruptActiveCommand()` (`:30`) — holds `LxTerminalInt` ref |
| `$ terminate` | main/TerminateCommand | NonInteractive | no | `ShutdownControllerModule.terminate()` (`:14`) |
| `$ all-stats` | status/AllStatusCommand | NonInteractive | no | all module status sections |
| `$ main-stats` | status/MainStatusCommand | NonInteractive | no | "Main modules" section |
| `$ rtm-stats` | status/RuntimeStatusCommand | NonInteractive | no | `CoreRuntimeStatus` snapshot |
| `$ dbg-stats` | status/DebuggingStatusCommand | NonInteractive | no | debugging modules |
| `$ ntw-stats` | status/NetworkStatusCommand | NonInteractive | no | network modules |
| `$ vlt-stats` | status/VaultStatusCommand | NonInteractive | no | vault modules |
| `$ cli-stats` | status/ClientsStatusCommand | NonInteractive | no | clients modules |
| `$ sec-stats` | status/AllSecretsStatusCommand | NonInteractive | no | "Loaded secrets" (redacted) |
| `$ prf-stats` | status/PerfStatsCommand | NonInteractive | no | toggles `PerformanceMonitorModule` live metrics row when interactive console installed, else prints stats (`:40-71`) |
| `$ mod-stats` | status/AdditionalModulesStatsCommand | NonInteractive | no | additional-modules map dump |
| `$ log-sessions` | status/LogSessionsCommand | NonInteractive | no | table of auditable log sessions (`buildSessionHeaders/buildSessionRows` reused by log-audit) |
| `$ log-audit` | status/LogsAuditCommand | **LxCommandInt (interactive)** | **yes — `ModuleManager.getScanner()`** (`:91`) | numbered pickers (`promptSelection`, max 3 attempts, `cancel`/`quit`, `:270-306`) for session + date-session, then audits files with a step progress `log-audit`; checks `Thread.isInterrupted()` per file (`:333`) |
| `$ exe-stats` | status/ExecutionStatsCommand | NonInteractive | no | execution metrics + series table |
| `$ exe-status` | status/ExecutionStatusCommand | NonInteractive | no | live workload-state table |
| `$ env` | mgmt/EnvListCommand | NonInteractive | no | env-var table (sensitive redacted) |
| `$ env-var` | mgmt/EnvVarInspectCommand | **LxCommandInt (interactive)** | **yes — `getScanner()`** (`:21`) | prompts "Enter the environment variable name:" loop until `quit` (`:56-77`) |
| `$ env-edit` | mgmt/EditEnvironmentVariableCommand | **LxCommandInt (interactive)** | **yes — `getScanner()`** (`:23`) | prompts name, prints current value, prompts new value, `quit` aborts (`:58-98`) |
| `$ rb-tools` | mgmt/RebuildToolsCommand | NonInteractive | no | rebuilds basic tools + HTTP clients |
| `$ rb-modules` | mgmt/BuildModulesCommand | NonInteractive | no | rebuilds basic + additional modules; restarts file logging if settings changed (`:46-83`) |
| `$ ld-ntw-sec` | mgmt/LoadNetworkSecretsCommand | **LxCommandInt (interactive)** | **no input** — occupies the interactive slot anyway (blocks other interactive commands while running) | `loadEnvSecrets()` + `loadRemoteSecrets()` (`:15-16`) |
| `$ rm-sec` | mgmt/RemoveSecretsCommand | NonInteractive | no | removes all secrets, prints removed key names |

No built-in command implements `LxInterruptibleCommandInt`; only `TerminalProgressCommandAdapter` does. Interactive commands read via `ModuleManager.getScanner().nextLine()` — a `Scanner` over `CommandInputStreamModule`.

### 2.5 Supporting modules (`terminal/tools/`)

- **`ConsoleControllerModule.java`** (943 lines): installs `stty -icanon -echo` raw mode (`enableRawMode`, `:856-869`; saved mode restored or `stty sane` on restore), probes width once via `TerminalWidthProbeModule` (`:179-181`), swaps `System.out/err` into `ConsoleOutputStream` gate (`:183-184`) that erases/redraws footer+input around app writes (`writeChunk`, `:257-293`), registers a `console-restore-hook` shutdown hook (`:186-194`). Static process-wide footer lease (`FOOTER_LEASE_LOCK`, `ACTIVE_FOOTER_OWNER`, `ACTIVE_METRICS_OWNER`, `:25-32`) with stale-owner reclamation via `LxTerminalLeaseOwnerInt`. `writeRawString` writes to `ORIGINAL_OUT` under the controller lock and mirrors to session capture (`TerminalSessionCaptureControllerModule.captureDirectWriteQuietly`, `:718-729`). `INPUT_PROMPT = "> "` (`:20`).
- **`TerminalInputStreamModule.java`** (762 lines): the char-at-a-time line editor already needed for bash-like input. `readNewLine()`/`processKey` (`:226-349`) handle Enter (`\r` with `\n` dedup via `skipNextLineFeed`), ESC `[` sequences (`:351-383`: up/down history, left/right/Home/End/Delete), Ctrl-A(1) home, Ctrl-C(3) clear-line, Ctrl-E(5) end, Ctrl-U(21) clear-before-cursor, backspace 8/127, printable 32-126, UTF-8 multibyte `readMultiByteChar` (`:393-411`). `HISTORY` cap 100, only `$`-prefixed lines recorded (`:17,531-536`). `submitLine` (`:515-553`) composes erase + prompt-echo + footer repaint in one write and queues `pendingLine` bytes for the `InputStream` API. Footer region = metrics line + N progress rows + input row; erase = `\r` + `\u001B[<rows>A` + `\u001B[J` (`:586-610`); cursor math uses `fetchTerminalWidth` (`:719-738`).
- **`CommandInputStreamModule.java`**: bounded queue `MAX_PENDING_LINES=1000` (`:16`), `writeLine` fail-fast on full/closed (`:123-146`), blocking `read()` via `INPUT_LOCK.wait()` → `InterruptedIOException` on interrupt (`:163-174`).
- **`InterruptibleInputStreamModule.java`**: shared pump-thread design — `SHARED_STATES` `IdentityHashMap` per underlying stream (`:29`), one `"interruptible-input-reader"` daemon pumps `read()` into an 8192-byte ring (`:27,177-186`); session `close()`/`reopen()` only toggle a per-wrapper flag. Consequence: **exactly one consumer of `System.in` can ever exist**; a second bash-like reader of stdin must reuse this pump or the same stream.
- **`SttyCommandExecutorModule.java`**: runs `stty <args>` via `ProcessBuilder` with stdin redirected to `/dev/tty` (`:16,71-73`), 5 s timeout, control-char validation.
- **`TerminalWidthProbeModule.java`**: `stty size` → parses columns (`:28-43`).
- **`AnsiText.java`**: `RESET/GREEN/YELLOW/RED` constants; `padLeft/padRight/fetchVisibleLength/repeatChars/truncate` treating `\u001B...m` as zero-width.
- **`TerminalFooterLine`** (immutable colored+plain+widths), **`TerminalFooterBlock`** (immutable line list), **`TerminalFooterLineValidator`** (structure + width checks used by every render path).
- **`EnvironmentInspectorTool.java`**: `printVariableDetail(name)` prints NAME/STATE/SET/LENGTH/SENSITIVE/VALUE section, redacting sensitive names (`:32-70`).
- **`TerminalProgressCommandAdapter.java`** (309 lines): `LxInterruptibleCommandInt` adapter that starts a progress session, runs a `LxProgressTaskInt` on a daemon `"terminal-progress-task-<name>"` thread, joins it converting join-interrupts into `markInterrupted` + worker interrupt (`:180-191`), finalizes complete/interrupted/failed (`:272-295`), resets per-run state for reuse.
- **`TerminalSessionCaptureControllerModule`** (`tools/debugging/`): `recordUserInput(input, kind)` (`:325`), `recordSessionEntry` (`:366`), `captureDirectWriteQuietly` (`:453`) — session capture is wired through `FileLoggingControllerModule.recordTerminalSessionInput` (`FileLoggingControllerModule.java:54-67`).
- `ModuleManager` seams: `getScanner()/setScanner(Scanner)` store `Scanner.class` as a module (`ModuleManager.java:668-704`); `ModuleBuilderControllerModule.java:255-258` lazily sets `new Scanner(System.in)` when absent — a stdin scanner that would conflict with the raw-mode pump path. `getTerminal()/fetchTerminal()/setTerminal()/initTerminal(boolean)` (`:1115-1151`), `get/set/initTerminalProgressController` (`:735-764`).

### 2.6 Progress bar implementation (`tools/progress/`)

- **`TerminalProgressModule.java`** (per-session session): state under `STATE_LOCK`, render pipeline under `RENDER_LOCK` (`:26-47`) — render requests are coalesced: `pendingFooterLine/pendingRenderState/pendingRenderFinal`, only one thread drives `driveRenderLoop` per epoch (`:790-843,850-938`), identical `coloredText` frames skipped (`:796-799`).
- **Blink**: `private volatile boolean frontierCellFilled` (`:51`) toggled by a **per-session daemon thread** `"terminal-progress-blink-" + PROGRESS_ID` (`:556-564`) running `driveBlinkLoop` (`:591-630`): sleeps `resolveBlinkPeriodMillis()` (default `BLINK_PERIOD_MILLIS = 500`, `:24`; env `TERMINAL_PROGRESS_BLINK_PERIOD_MS` via `ProgressModule`, `:577-588`), exits on final state or dead renderer, skips ticks while render pipeline busy or bar is full (`:614-621`), then flips the flag and calls `renderAcceptedState`. Started by `renderInitial()` (`:407-421`).
- **Frontier cell render**: `TerminalProgressLineBuilderModule.processing(state, width, frontierCellFilled)` (`:253-303`) — `frontierCellActive = frontierCellFilled && filledCells < barWidth` (`:280`); frontier cell renders `#` on-blink, `.` off-blink, absent on a full bar (`:277-283`). Final frames pin `'#'` (`TerminalProgressModule:538`).
- **Bar length**: there is no bar-length constant; `barWidth = effectiveWidth - FIXED_COLUMNS_OVERHEAD(53) - descriptionWidth` (`LineBuilder:23-28,269-272`); `effectiveWidth = clamp(terminalWidth - WRAP_SAFETY_MARGIN(1), resolveMinLineWidth()=71, resolveMaxLineWidth()=120)`. Widths/names/desc resolve lazily from `ProgressModule` env vars `TERMINAL_PROGRESS_DEFAULT_WIDTH(80)`, `MIN_WIDTH(13)`, `MIN_LINE_WIDTH(71)`, `MAX_LINE_WIDTH(120)`, `NAME_MAX_LENGTH(24)`, `DESCRIPTION_MAX_LENGTH(48)`, `BLINK_PERIOD_MS(500)`, `MAX_VISIBLE_ROWS(8)` — `modules/ProgressModule.java:19-38`, `builders/env/modules/ProgressModuleBuilder.java:103-110` (+ `TERMINAL_PROGRESS_IS_CUSTOM`). Constants remain as fail-safe defaults (`LineBuilderModule:18-29`).
- **Nested bars**: `TerminalProgressControllerModule` keeps ordered `SESSIONS` (root→leaf, implicit parent = innermost, `:320-385`); each session's renderer is a `NestedTerminalProgressSessionRendererModule` facade over the shared `TerminalProgressDisplayControllerModule`, which keeps `LinkedHashMap<sessionId, SessionFrame>` and rebuilds one `TerminalFooterBlock` per frame push, capped at `MAX_VISIBLE_PROGRESS_ROWS=8` with a `"… +N more"` collapse row (`:31,289-360`). Backend renderer resolved by `TerminalProgressRendererResolverModule`: `InteractiveTerminalProgressRendererModule` (console installed, width ≥13) → console footer lease; `PreTerminalProgressRendererModule` + `TransientProgressFooterControllerModule` (no terminal loop but TTY attached) → wraps `System.out/err` in `FooterAwareOutputStream`; `SimpleTerminalProgressRendererModule` otherwise (no live frame).
- **Blink sync implication**: each session has its own blink thread/phase → nested bars blink out of phase. Sync fix options: a shared blink clock owned by `TerminalProgressDisplayControllerModule` or `TerminalProgressControllerModule` (single ticker broadcast to live sessions) instead of per-session threads. "Triple default length" is ambiguous — candidates: `DEFAULT_TERMINAL_WIDTH`/`MAX_LINE_WIDTH` constants, or `MIN_BAR_WIDTH`; needs planner/user clarification (see §4).

### 2.7 Test infrastructure

- JUnit 5 (`org.junit.jupiter:junit-jupiter`, test scope, version from `spring-boot-dependencies` BOM 4.2.0), surefire 3.7.0, Java 21, `-Xlint:all -Werror` (main), surefire excludes groups `slow,concurrency,integration` by default (`core/pom.xml:46-53,126-129,203-241`); profiles `slow-tests`, `concurrency-tests`, `all-tests`, `jcstress`, `benchmarks`, `security-scan`, `release`.
- Commands: `mvn -B -ntp -f core/pom.xml clean verify` (CI, `.github/workflows/ci.yml:56`); `mvn -f core/pom.xml test`; focused: `mvn -f core/pom.xml test -Dtest=TerminalModuleTest`. Docs gate: `bash tools/docs/check-docs.sh` (markdownlint + links + mermaid + freshness, blocking, `ci.yml:86-90`). japicmp baseline is advisory (`breakBuildOn*=false`, `pom.xml:307-342`) — the API-compat gate for the breaking rework is social/review, not enforced.
- Terminal tests: `src/test/.../terminal/TerminalModuleTest.java`, `TerminalCommandControllerModuleTest.java`, `TerminalProgressRendererResolverLifecycleTest.java`, per-command tests for all 28 commands under `terminal/available_commands/**`, tools tests (`TerminalInputStreamModuleTest`, `CommandInputStreamModuleTest`, `InterruptibleInputStreamModuleTest`, `ConsoleFooterBlockTest`, `ConsoleFooterCompositionTest`, `SttyCommandExecutorModuleTest`, `TerminalWidthProbeModuleTest`, `TerminalFooterLineValidatorTest`, `AnsiTextTest`, `EnvironmentInspectorToolTest`, `TerminalProgressCommandAdapterTest`), progress tests under `tools/progress/` (11 files incl. `TerminalProgressNestingTest`, `NestedTerminalProgressSessionRendererModuleTest`, `TerminalProgressModuleTest`, `TerminalProgressLineBuilderModuleTest`), plus `setters/CommandSetterModuleTest.java`, `lifecycle/TerminalKeepAliveModuleTest.java`, `CoreStarterModuleProgressTest`, `TerminalProgressModuleWiringTest`, `ProgressModuleBuilderTest`.

### 2.8 Docs needing update

`docs/2.0.0/terminal/README.md` (full terminal doc, mirrors `docs/core/terminal/README.md` — both kept in sync), `docs/2.0.0/usage/terminal.md`, `docs/operations/terminal.md`, `docs/operations/examples/terminal-session.md`, `docs/api/interfaces/terminal.md`, `docs/core/terminal/{README,CommandSetterModule,ConsoleControllerModule,TerminalInputStreamModule,TerminalProgress}.md` + `docs/2.0.0/components/*` mirrors, `docs/{2.0.0,reference}/arguments/progress/TERMINAL_PROGRESS_*.md`, file-logging `FILE_LOGGING_TERMINAL_CAPTURE/SESSION_FILE_NAME.md`, `docs/2.0.0/migration.md` + `docs/guides/migration.md` (commands documented), `docs/architecture/README.md`, `docs/core/output-and-progress-conventions.md`, `docs/core/module-dependency-graphs.md`. Docs gate `tools/docs/check-docs.sh` must stay green with "Last verified" footers.

## 3. Implementation implications for planners

- Bash-like line editing largely exists in `TerminalInputStreamModule` (char-mode raw console, cursor moves, history, UTF-8); the rework can build on `processKey` rather than replace input reading wholesale. Missing for bash parity: tab completion, history persistence, `$` removal, arg parsing/tokenization.
- Command registry keys include the literal `"$ "` prefix; a bash-like rework must decide key normalization (`normalizeCommandName` keeps `$`).
- `ModuleManager.getScanner()` is the single interactive-input seam (Scanner over `CommandInputStreamModule`); 3 commands use it. `ModuleBuilderControllerModule:255` falls back to `new Scanner(System.in)` — conflicts with a raw-mode char reader.
- `InterruptibleInputStreamModule.SHARED_STATES` means only one stdin consumer ever; new input loop must ride the same pump.
- The `> ` prompt, session-capture kinds (`command|command-answer|invalid`), and `setWaitingForCommand` gating are scattered across `TerminalModule`, `ConsoleControllerModule`, `TerminalInputStreamModule` — replacing the loop touches all three.
- Footer/metrics lease system and progress renderers are terminal-shape-agnostic (`TerminalFooterLine/Block` payloads) — a reworked prompt can coexist if it renders through `ConsoleControllerModule`/`TerminalInputStreamModule` draw machinery.
- Blink sync fix: per-session blink threads (one per progress) are the cause of phase drift; move tick to display-controller level or a shared ticker. Bar length is derived from width constants + `TERMINAL_PROGRESS_*` env — "triple default length" must specify which knob; changing `MIN_LINE_WIDTH`/`MAX_LINE_WIDTH`/`DEFAULT_WIDTH` affects env docs and `MIN_LINE_LAYOUT_FLOOR` validation in `ProgressModuleBuilder:21-24,60-68`.
- BC gate: `LxCommandInt.processing()`/`execute()`, `LxTerminalInt`, `LxCommandControllerInt`, and `placeCommand("$ name", impl)` are public API (public repo, Apache 2.0). `BackwardCompatibilityTest.java` exists — check what it pins before the breaking rework; user approval required per protocol.

## 4. Contradictions, risks, open questions

- Mandate says "27 built-in commands"; actual count is **28** (7 main + 14 status + 7 mgmt).
- `LoadNetworkSecretsCommand` implements plain `LxCommandInt` (interactive slot) but reads no input — likely a latent misclassification; blocks interactive commands while running.
- `HelpCommand` command table is a hardcoded string — any rename/rework must update it or make it registry-driven.
- "Triple default length" ambiguous: which constant (`DEFAULT_TERMINAL_WIDTH=80`, `MAX_LINE_WIDTH=120`, `MIN_BAR_WIDTH=10`, or derived bar width)?
- `processEscapeSequence` swallows ESC alone and non-`[` prefixes; `\r` then `\n` dedup via `skipNextLineFeed` may eat a real LF.
- `Scanner` over `CommandInputStreamModule` line-splits on `\n`; multi-line/bash continuation semantics need a new contract.
- Non-TTY path (`System.console()==null`) has no char-mode input — bash rework needs a simple-mode fallback story.
- Artifact write could not be performed by researcher (read-only role); persisted by orchestrator.

## 5. Sources inspected

All files under `core/src/main/java/io/github/dp3510/core/terminal/` (TerminalModule, TerminalCommandControllerModule, all 28 available_commands, all 12 tools), `interfaces/{commands,lifecycle,terminal,progress}/`, `tools/progress/` (14 files), `tools/debugging/{FileLoggingControllerModule,TerminalSessionCaptureControllerModule}`, `setters/CommandSetterModule`, `modules/ProgressModule`, `builders/env/modules/ProgressModuleBuilder`, `core/ModuleManager` (terminal/scanner/progress sections), `core/CoreBootstrapModule`, `lifecycle/{TerminalKeepAliveModule,ShutdownControllerModule}`, `builders/ModuleBuilderControllerModule`, `core/pom.xml`, `.github/workflows/ci.yml`, `docs/2.0.0/terminal/README.md`, test tree under `core/src/test/`.
