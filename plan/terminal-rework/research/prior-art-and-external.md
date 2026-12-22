# Research — prior art (repo) and external facts for terminal-rework

- slug: terminal-rework
- created: 2026-12-22
- researcher: subagent_explore (artifact persisted by orchestrator)

## 1. Mandate and scope

Two-part mandate: (A) mine the repo's prior terminal/progress plan trees, CHANGELOG, and docs for constraints that bind the bash-like terminal rework; (B) gather external facts on real-shell line-editing semantics, Java line-editing libraries on JDK 21, and the input-model choice for history/tab-completion. Authorized roots: this repo + web.

## 2. Confirmed facts

### Part A — repo prior art

1. **A raw-mode char-at-a-time line editor already exists and already implements history.** `TerminalInputStreamModule` (`core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStreamModule.java`) is an `InputStream` that does per-byte editing under `CONSOLE_CONTROLLER` lock: cursor move (`processKey` :293-349), escape-sequence parsing for ↑/↓/←/→/Home/End/Delete (`processEscapeSequence` :351-383), UTF-8 multi-byte decoding (`readMultiByteChar` :393-411), and an in-memory `HISTORY` list capped at `HISTORY_MAX_SIZE = 100` (:17) loaded by ↑/↓ (`loadHistoryEntry` :487-513). History only stores lines starting with `$`, dedup only against the last entry (:531-536). **Tab (byte 9) is currently unhandled — it falls through `processKey` and is silently dropped** (:309-338). Submitted lines are fed byte-by-byte to a `Scanner` via `pendingLine` (:540-541). Doc contract: `docs/2.0.0/components/TerminalInputStreamModule.md`.
   Implication: ↑/↓ history recall and most of the line editor ALREADY EXISTS in enhanced mode; the rework mainly needs (a) tab completion added to `processKey`, (b) a smarter parser after `submitLine`, (c) simple-mode parity or documented gap.

2. **Raw mode is already installed via stty.** `ConsoleControllerModule` enables raw mode with `STTY_COMMAND_EXECUTOR.processing("-icanon -echo")`, saves the prior mode, restores it on disable with `stty sane` fallback (`ConsoleControllerModule.java:861-889`). stty invocation is shell-free `ProcessBuilder` against `/dev/tty` with arg validation rejecting control chars and a 5s timeout (`SttyCommandExecutorModule.java:50-93`). If raw mode cannot be enabled, the terminal falls back to simple mode (`:175-177`). Non-goals precedent: plans repeatedly reject "scroll-region/ncurses-style permanently fixed row" redesigns (terminal-progress-output PLAN §2).

3. **Interruptible input is solved.** `InterruptibleInputStreamModule` uses a shared daemon pump thread + bounded 8192-byte ring buffer per underlying stream so `close()` wakes blocked reads and `reopen()` re-arms sessions (`InterruptibleInputStreamModule.java:12-24, 171-207`). Any rework must keep this shutdown contract — `TerminalModule.stop()` depends on it (CHANGELOG line ~639).

4. **The dispatch loop is Scanner/`nextLine()`-based and `$`-prefix only.** `TerminalModule.processing` (`core/src/main/java/io/github/dp3510/core/terminal/TerminalModule.java:402-433`) wraps the input stream in `new Scanner(inputStream)` (:280), loops `hasNextLine()/nextLine()`, and routes through `processTerminalInput` (:436-479): `$`-lines go to `invokeCommand`, non-`$` lines go to the active input-consuming command or print `Input must start with [$] to invoke a terminal command.` Every submitted line is mirrored into the terminal-session capture file with kind `command`/`command-answer`/`invalid` (:448-458) — **the rework must keep this capture contract** (terminal-session-logging PLAN; `FILE_LOGGING_TERMINAL_CAPTURE`, default true, captures ALL output and ALL input verbatim; an open question there already flags verbatim secret capture).

5. **Width caps on footer/progress lines are hard constraints.** `TerminalFooterLineValidator.validateWidth` rejects `allocatedVisibleWidth >= terminalWidth`; the progress line is capped at `terminalWidth/3` (terminal-polish PLAN §1, implemented in `TerminalProgressLineBuilder`). Env knobs exist per protocol §7: `TERMINAL_PROGRESS_MAX_LINE_WIDTH`, `MIN_LINE_WIDTH`, `MAX_VISIBLE_ROWS`, `DEFAULT_WIDTH`, `BLINK_PERIOD_MS` (docs/2.0.0/arguments/progress/*). Tab-completion candidate lists drawn above the input row must respect the same erase/redraw footer protocol (`eraseFooterUnsafe`/`appendRedrawSequenceUnsafe`, :575-637) or they will corrupt the footer geometry.

6. **Nested bars are a single composite footer owner.** `TerminalProgressDisplayController` holds the single footer lease; multi-row `TerminalFooterBlock` renders root→leaf rows; visible-row cap proposed 8 (nested-progress-bars PLAN). Completion candidates shown while bars run must compose through the same block, not a second writer.

7. **Blink is Java-driven, not ANSI** — a daemon thread toggles a volatile phase ~500 ms; `TERMINAL_PROGRESS_BLINK_PERIOD_MS` is already an env knob (progress-frontier-blink PLAN). The rework's "synced blink across nested bars" rides on this, not new escape codes.

8. **`$ help` already exists but is hand-maintained.** `HelpCommand` builds static tables (`available_commands/main/HelpCommand.java:22-64`). unified-command-surface established that every L1/L2 layer `replaceCommand`s `$ help`/`$ all-stats` — **names frozen** — and canonical `<verb>-<noun>` kebab naming with `-stats` snapshot / `-status` live-state suffix rules (unified-command-surface PLAN §9; CHANGELOG :606). A generated `$ help` must keep emitting grouped strict tables via `Output.formatTable` and must remain replaceable by upper layers.

9. **Command contract today:** `LxCommandInt` = `void processing()` + default `execute()` bridge; `LxNonInteractiveCommandInt` (no input; may run while another command active — e.g. `$ gc`, `$ prf-stats`), `LxInterruptibleCommandInt` (cooperative interruption hook), `LxCommandControllerInt` dispatches onto dedicated command threads and routes interactive input (`interfaces/commands/*`; docs/2.0.0/usage/terminal.md:9-12). Dispatch catches `Throwable` on the command thread; no `ProcessingResult` inside `COMMAND_LOCK` (CHANGELOG :400-403). 28 built-in commands under `terminal/available_commands/`.

10. **Strict output conventions:** fixed-width columns, `~` truncation marker, `Output.formatTable`/`printTable`, `AnsiText` helpers (`padLeft`, `truncate`, `repeatChars`, visible-length) — `--help` output must reuse these (strict-output-commands PLAN; CHANGELOG :574-576).

11. **Build/style constraints:** Maven, JDK 21 enforced (`maven-enforcer` `[21,)`, pom.xml:181); deps are minimal — jackson-databind, spring-boot-starter-webmvc (managed), okhttp-jvm, JUnit, JMH, jcstress; japicmp BC check exists (pom.xml:309) but is advisory (`breakBuildOn*=false`) so the breaking `LxCommandInt` rework will NOT fail the build — the BC gate is the protocol's explicit-approval rule (granted by user). DP-3510 style: no lambdas/streams/var in production, `ProcessingResult` at boundaries, anonymous classes for callbacks.

12. **Keep-alive interplay:** failsafe non-daemon terminal keep-alive preserves the command registry across sessions (`TerminalKeepAliveModule`, CHANGELOG :207-252); new interactive features must not break stop/start/reopen cycles.

### Part B — external facts

1. **Shell/readline semantics (sanity check for planned UX).** Bash/readline: `\` at end of line continues the logical line (secondary prompt `PS2`, `>`); history expansion recalls full *logical* lines; `&&` short-circuits on non-zero exit; `;` runs regardless (the planned `&&*` maps to `;`). Readline tab completion: typing a partial word completes the common prefix; TAB with empty/ambiguous input lists candidates below the prompt — matching the planned Kali-style behavior. Bash approval/edit UX precedent: `read -e` lets users edit a pre-filled line (used by `apt`/`confirm`-style flows); sudo-style `[y/N]` prompts accept a default on empty Enter. All planned features have direct real-shell precedent; nothing exotic.

2. **JLine.** Latest 3.x line: 3.30.17 (Sep 2025, security-patch release for AFINE/CERT.PL findings); BSD-3-Clause; 3.x supports Java 8+ — fully compatible with JDK 21 and core's Apache-2.0 license. JLine 4.x (latest 4.7.1) requires Java 11+ but its `jline` bundle ships an FFM provider compiled for Java 22 — on JDK 21 you must use the `jdk11` classifier (jline.org/docs/troubleshooting). `LineReader` gives history, completers, `LIST_MAX`/`TOO_MANY_CANDIDATES` candidate-list policies, multi-line continuation. However: JLine wants to own the terminal device itself (its own raw-mode/`/dev/tty` handling via JNI/JNA/FFM/exec providers), maintains its own display/redraw engine, and pulling `org.jline:jline` adds a multi-module dependency tree (jline-terminal, jline-reader, optional jansi/jna) into a repo whose pom deliberately keeps ~4 runtime deps.

3. **Hand-rolled is strongly favored by existing assets.** Core already owns every hard part JLine would supply: raw mode (`SttyCommandExecutorModule`), an interruptible byte pump (`InterruptibleInputStreamModule`), a working line editor with history/cursor/UTF-8/escape parsing (`TerminalInputStreamModule`), terminal width probing (`TerminalWidthProbeModule`), ANSI helpers (`AnsiText`), and a single-writer footer composition (`ConsoleControllerModule`). What the rework needs — a TAB branch in `processKey`, a candidate renderer through the existing footer block, and a token parser after submit — is incremental, not a rewrite. Adopting JLine would mean ripping out or bridging all of the above, fighting for `/dev/tty` ownership with `ConsoleControllerModule`, and adding the first "heavy" runtime dependency — against the pom's minimalist profile and DP-3510's no-reinvention-but-also-no-DI ethos. **Recommendation: hand-rolled, extending `TerminalInputStreamModule`.** JLine 3.30.17 remains the fallback if cross-platform (Windows) line editing is ever required — note stty raw mode is POSIX-only today and simple mode is the Windows fallback anyway.

4. **Scanner vs char-at-a-time.** Known pitfalls of the Scanner loop: (a) `Scanner.nextLine()` consumes the whole submitted line — typed-ahead bytes during a chained/continued command are already lost into `pendingLine` semantics, fine, but any *interactive* approval prompt reading via `ModuleManager`'s shared `Scanner` competes with the terminal scanner; (b) TAB never reaches a Scanner consumer — completion is impossible at that layer; (c) escape sequences leak as literal `^[[A` bytes in cooked mode (why raw mode exists). Char-at-a-time is already implemented correctly: the byte-level editor must remain the single keystroke consumer, and new features (tab, `\`-continuation *within* the editor, approval-prompt arg editing) should be handled as key events inside `TerminalInputStreamModule`, emitting complete logical lines to the Scanner layer. **Recommendation: keep the Scanner interface boundary (`read()` → one submitted line) unchanged; implement continuation by *not* submitting on trailing `\`, and implement approval/`--change-args` as editor sub-modes or as normal command-input routed through `writeCommandInput`.**

## 3. Implementation implications for planners

- History cap 100 is a magic constant → protocol §7 requires an env knob (e.g. `TERMINAL_HISTORY_MAX_SIZE`) with configurations module + `*-stats` surface.
- History today stores only `$` lines; decide whether interactive answers and chained logical lines are one history entry or per-segment.
- Tab completion rendering must reuse `TerminalFooterBlock`/erase-redraw paths; a naive "print candidates" will corrupt metrics/progress rows.
- `\` continuation is best handled inside the editor (accumulate BUFFER across submits or defer submit) so multi-line input echoes correctly and history stores the logical line.
- Approval prompts/`--change-args` editing reuse `COMMAND_CONTROLLER.writeCommandInput` — check interaction with `hasActiveInputCommand` routing and session-capture `inputKind` (new kind may be needed so approval answers aren't logged as `invalid`/`command-answer` ambiguously).
- japicmp is advisory only — no build failure, but the BC break is real for consumers; migration docs required.
- Simple (non-raw) mode: no line editor — history/tab can't work there; document the gap (platform-support precedent: "simple mode does not provide the same input redraw isolation").

## 4. Contradictions, risks, open questions

- RISK: escape-sequence parsing uses `available()` (:352-360) — with the pump-thread model this is buffered+source available; a lone ESC or a slow paste can split a sequence and swallow/lost keys. Tab completion adds a second multi-byte interaction surface on the same code path.
- RISK: candidate-list display while nested progress bars + metrics row are live — footer geometry (rowsAboveCursor math :595-604) assumes a fixed row set; transient completion rows need explicit bookkeeping.
- RISK: approval gate per command inside `&&`/`&&*` chains means the approval prompt and the command-input routing must not deadlock with `COMMAND_LOCK`/console lock ordering (prior ABBA deadlock precedent, CHANGELOG :654).
- OQ: does `\`-continuation allow a `&&` chain to span lines (i.e., is continuation purely lexical)? Open — recommend YES (purely lexical, bash-like).
- OQ: history persistence in-memory-only vs session-file — session capture file already logs all submitted input; a separate persistent history file would partially duplicate it. Recommend in-memory bounded + env knob (session capture already persists).
- OQ: `&&*` naming overlaps bash `;`; grammar must treat `&&*` atomically (not `&&` + `*`).

## 5. Sources inspected

- plan/terminal-rework/PLAN.md; plan/terminal-polish/PLAN.md; plan/nested-progress-bars/PLAN.md; plan/terminal-session-logging/PLAN.md; plan/terminal-progress-output/PLAN.md; plan/progress-frontier-blink/PLAN.md; plan/unified-command-surface/PLAN.md; plan/strict-output-commands/PLAN.md
- core/src/main/java/io/github/dp3510/core/terminal/{TerminalModule.java, tools/TerminalInputStreamModule.java, tools/InterruptibleInputStreamModule.java, tools/SttyCommandExecutorModule.java, tools/ConsoleControllerModule.java, available_commands/main/HelpCommand.java}
- CHANGELOG.md; core/pom.xml; docs/2.0.0/{usage/terminal.md, components/TerminalInputStreamModule.md, arguments/progress/*}
- Web: central.sonatype.com org.jline:jline 3.30.16; github.com/jline/jline3 releases (3.30.17, 4.7.1); jline.org/docs/{intro,troubleshooting}; LineReader.java source.
