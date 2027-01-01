# Terminal CLI

`io.github.dp3510.core.terminal`

An interactive command loop on its own daemon thread (`terminal-thread`). Since 1.3.0 it
runs in a **separate console stream**: application output never breaks the line you are
typing. Since 1.5.0 commands execute on separate command threads, so the `> ` prompt remains
available while a command is processing.

The library **never starts it** — a consuming application opts in:

```java
CoreBootstrapModule.builder()
    .appVersion("1.0.0")
    .startTerminal(true)
    .build()
    .start();
```

---

## Startup and lifecycle

`ModuleManager.initTerminal()` is idempotent: repeated calls return the existing terminal instead of
registering duplicate commands. `ModuleManager.initTerminal(false)` creates the terminal with a
non-daemon thread when the host wants the terminal itself to keep the JVM alive. `start()` installs the
`ConsoleControllerModule` when an interactive TTY is available (raw mode + output gate, see below), creates
the terminal input scanner, connects `ModuleManager`'s scanner to the interruption-aware command input
bridge, and launches the thread. The thread sleeps **500 ms** first (so `Terminal enabled.` appears
after the application's own startup logs), prints the prompt, and loops. The terminal loop itself never
executes normal command logic anymore; it only routes input, so it can keep accepting input while a
command is active.

The thread is a daemon by default: it never keeps the JVM alive on its own. Ways to stop:

- `$ terminate` — delegates to `ShutdownControllerModule` (default `System.exit(0)`; embedded hosts can replace it);
- `terminal.stop()` / `terminal.stopAndWait(timeoutMs)` — public API: `stop()` closes the session input stream (`terminal/tools/InterruptibleInputStreamModule`, also the stream `TerminalInputStreamModule` delegates to), which wakes the blocked read so the loop exits, then interrupts the thread; `stopAndWait(timeoutMs)` additionally joins the `terminal-thread` within the timeout;
- `$ terminate`, thread interrupt, or `stop()` — the loop exits cleanly on any of these.

**Gate-only mode after input EOF (live-defects-r2 C1):** an ENDED session
input stream (stdin EOF — the normal state of packaged/headless launches)
no longer kills the input loop. Both drain sites — the main
`awaitTerminalInput` cycle and the approval-answer wait
(`fetchApprovalAnswerLine`) — keep polling the P2 terminal input gate, so
`submitLine`-injected lines (and gate-injected approval/secret answers)
are still dispatched; the transition logs a one-time INFO. While the
source is ended the masked secret-input lane's blocking `read()` is
skipped with a one-time WARNING (its instant-fail would spam at poll
cadence) — gate-submitted secret answers remain the live masked path.
`terminalEnabled` stays true; `$ terminate`/interrupt/`stop()` exit
paths are unchanged.

**Non-daemon upgrade and keep-alive (since 2.0.0-beta-01):** `terminal.ensureNonDaemon()`
flips the daemon flag **in place** before the next `start()` — it is rejected while the
terminal thread is alive, is idempotent, and preserves the command registry (unlike
replacing the module). `TerminalKeepAliveModule.ensureNonDaemonTerminalAlive()` is the
single-flight helper that uses it: on a bootstrap failure with `MAIN_MODULE_FAILSAFE_MODE`,
or before a suppressed `ShutdownControllerModule.shutdown(status != 0)` under
`MAIN_MODULE_NEVER_TERMINATE_MODE`, it initializes or upgrades the terminal to non-daemon
and starts it so the JVM stays alive for operator access. Only the terminal input thread
is upgraded — per-command worker threads spawned by `TerminalCommandControllerModule`
keep their construction-time daemon setting.

---

## The console stream (1.3.0)

With an interactive TTY the console is switched into raw mode (`stty -icanon -echo`) and
`System.out` / `System.err` are redirected through the gate. Every application output chunk:

1. **erases** the input line currently on screen,
2. prints itself,
3. **redraws** the prompt (`> `) with everything typed so far below.

You can therefore type a command while the application floods the console with logs — the
typed line survives every log line. `Ctrl+C` still kills the process (signals stay active), and
the exact TTY settings are restored when the JVM exits (`stty -g` snapshot).

Line editing: `Backspace`, `Delete`, arrows (cursor + history), `Home` / `End`, `Ctrl+A/E/U/C`,
`Tab` completion, UTF-8. History is capped by `TERMINAL_HISTORY_MAX_SIZE` (default 100) and stores
each submitted logical line as typed — bare names, `$`-prefixed aliases and `&&`/`&&*` chains —
skipping consecutive duplicates, interactive-command answers and approval answers. A trailing `\`
continues the line across Enters; `&&`/`&&*` chain operators, `-y`/`--help`/`--opt`/`--change-args`
meta flags, declared-argument binding and the approval prompt are covered in
[terminal usage](../../operations/terminal.md).

Without a TTY (detached containers, CI, tests) the console stream controller is not installed and
the terminal works in simple mode — cooked input, plain output, and a simple `> ` prompt printed before
each read. Simple mode cannot erase and redraw input around concurrent application output; use an
attached TTY for the protected console stream. The terminal is best suited to an attached container
(`docker run -it`, `stdin_open: true` and `tty: true` in Compose).

### Input modes: enhanced console vs simple mode

The character-level input path depends on whether the console stream controller could be installed:

- **Enhanced mode (interactive TTY):** `TerminalInputStreamModule` runs a char-at-a-time line
  editor — the keys listed above plus `Tab` completion over the registered command names,
  argument flags and meta flags. A line whose last character is a `\` is continued inside the
  editor: each committed fragment is echoed for scrollback under a `> ` continuation prompt and
  the scanner still receives one logical line.
- **Simple mode (no TTY):** the plain input stream is wrapped in `InterruptibleInputStreamModule`
  and read by the scanner in cooked mode — no char editor exists, so there is no `Tab` completion,
  no `↑`/`↓` history recall, no cursor editing keys, and no per-fragment `\` continuation echo.

`\` line continuation still works in simple mode: the terminal input loop detects a submitted
line whose last non-whitespace character is `\` and accumulates the fragments before dispatch,
so both modes converge on the same contract — one submitted line is one logical command. In
enhanced mode the editor defers the submit itself (the physical fragments never reach the
scanner); in simple mode the loop joins the physical lines instead. Interactive commands are
unaffected: they read the shared `ModuleManager.getScanner()` in both modes.

The Unix shell/TTY requirements, simple-mode fallback, Linux CI verification status, and Docker TTY
expectations are documented in [platform support](../../operations/platform-support.md); Windows and macOS parity is
not claimed.

---

## Built-in commands

Command names are bare lowercase kebab-case (`[a-z0-9][a-z0-9-]*`); a single leading `$` (with or
without a space) is a cosmetic alias stripped before lookup, so `$ help`, `$help` and `help` resolve
identically, and matching is case-insensitive. Registered by `CommandSetterModule` in three groups —
`$ help` prints the same structure split into logical type sections (registry-driven: every `*-stats`
command is consolidated into ONE Statistics table whose `Layer` column names the layer the command
comes from — `core`, `gpu-sdk`, `ui-sdk` or the owning app; all other commands group under their
declared docs group):

### Main

| Command | Description |
|---------|-------------|
| `$ help` | outputs all available commands |
| `$ clear` | clears terminal |
| `$ gc` | invokes the garbage collector and reports freed heap |
| `$ start` | sets business activity of application to true |
| `$ stop` | sets business activity of application to false |
| `$ interrupt` | interrupts active terminal command processing |
| `$ terminate` | stops application |

### Statistics — every `*-stats` command from every layer, one table, `Layer` = source layer

| Command | Description | Layer |
|---------|-------------|-------|
| `$ all-stats` | outputs stats for all modules | core |
| `$ cli-stats` | outputs clients module stats | core |
| `$ dbg-stats` | outputs debugging module stats | core |
| `$ exe-stats` | point-in-time snapshot of execution engine metrics | core |
| `$ filelog-stats` | prints every effective `FILE_LOGGING_*` configuration value | core |
| `$ main-stats` | outputs main module stats | core |
| `$ mod-stats` | shows all keys in the additional modules map | core |
| `$ ntw-stats` | outputs network module stats | core |
| `$ prf-stats` | toggles the live performance metrics row | core |
| `$ res-stats` | prints every effective `RUNTIME_RESILIENCE_*` value plus the live degraded state | core |
| `$ root-stats` | prints every effective `ROOT_PROTECTION_*` configuration value | core |
| `$ rtm-stats` | outputs live core runtime status, modules, clients, tools, and secret metadata | core |
| `$ sec-stats` | outputs secrets status | core |
| `$ term-stats` | prints every effective `TERMINAL_*` configuration value | core |
| `$ tok-stats` | prints every effective `SECURITY_*` configuration value | core |
| `$ vlt-stats` | outputs vault module stats | core |

### Status

| Command | Description |
|---------|-------------|
| `$ log-sessions` | lists auditable root log-session directories |
| `$ log-audit` | interactively picks a log session and audits its log files |
| `$ log-retention` | runs a bounded log-retention pass over the file-logging session tree (`dry-run` computes the plan without deleting) |
| `$ exe-status` | live execution workload run states |

### Modules & secrets management

| Command | Description |
|---------|-------------|
| `$ var` | lists variables visible to core |
| `$ var-get` | inspects one variable in detail |
| `$ var-set` | sets a variable value, creating it when missing |
| `$ rb-tools` | rebuilds tools used by core and the application |
| `$ rb-modules` | rebuilds core modules and every registered module reloader from the runtime variables |
| `$ ld-ntw-sec` | loads network secrets from variables or Vault, depending on modules |
| `$ rm-sec` | removes secrets from the secret manager in the module manager |

Terminal input routing: every submitted line is parsed by the command-line engine
(`terminal/engine/`) — whitespace tokenization, declared-argument binding, `&&`/`&&*` chain
operators and the `-y`/`--help`/`--opt`/`--change-args` meta flags — then dispatched through the chain
executor onto dedicated command threads (the full contract is in
[terminal usage](../../operations/terminal.md)).

- a line whose FIRST segment resolves to a registered command is dispatched; anything else prints
  `Input must start with a registered command name.` (empty trimmed input prints `Input is empty.`);
- while an interactive input-consuming command is active, input without the `$` prefix is routed to
  that command verbatim BEFORE parsing — prompt answers can never be eaten as invalid input or
  hijack dispatch;
- `$`-prefixed lines bypass the interactive guard, which is what allows `$ interrupt`, `$ help`,
  and status commands to remain available during command processing.

Programmatic dispatch goes through `TerminalModule.invokeCommand(TerminalCommandInvocation)` — a
trusted bypass that never parses a command line and never runs the approval flow; an unknown name
there reports `The terminal command [<name>] does not exist.`

### Structured command output

Built-in informational commands render their rows through `io.github.dp3510.core.tools.Output` instead of manually
concatenated `String.format` templates. `$ rtm-stats` uses `CoreRuntimeStatus.capture()` and includes
lifecycle, application identity, runtime tools, HTTP client availability, string-keyed modules, typed modules,
and secret key metadata without exposing secret values. Output is grouped, indented and aligned automatically:

```text
=== Main modules ===

Core       : [Map size=2]
  CORE_VERSION   : 2.1.0
  MAIN_MODULE_CORE_AUTO_START: true

Application: [Map size=3]
  MAIN_MODULE_IS_APP_ACTIVE: false
  MAIN_MODULE_APP_NAME     : not-set
  APP_VERSION  : not-set
```

Arrays, collections and maps are printed with type and size headers (`[List size=10]`,
`[Map size=3]`). Deep structures are bounded by safety limits and circular references are shown as
`<circular reference [Type]>`. Secret status commands print secret keys only, never secret values.
See [output-and-progress-conventions.md](../output-and-progress-conventions.md) for the formatting contract.

---

## Registering your own commands

One class per command implementing `LxCommandInt`, then place it on the terminal — the natural
place is a `*CommandSetterModule.processing()` of the layer above core:

```java
public class FetchReportCommand implements LxCommandInt {
    @Override
    public ProcessingResult<Boolean> processing(TerminalCommandInvocation invocation) {
        try {
            // command logic; parsed args via invocation.fetchArguments(),
            // interactive input via ModuleManager.getScanner()
            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "Report fetched.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while processing [FetchReportCommand].", e);
        }
    }

    @Override
    public boolean fetchInteractiveInput() {
        return false;   // this command never reads stdin
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        // declared name/group/description/arg specs — feeds $ help,
        // --help rendering and Tab completion
        return TerminalCommandDocs.of("Application",
            "Fetches the report.", "Fetches the report for the given asset.",
            null, null, null);
    }
}

TerminalModule terminal = ModuleManager.getTerminal();
if (terminal == null) {
    ProcessingResult.error(LogStatus.ERROR, "Terminal module is null.");
    return;
}
terminal.placeCommand("$ fetch-report", new FetchReportCommand());   // keeps existing if name exists
terminal.replaceCommand("$ help", new MyHelpCommand());               // layers override help
```

`processing(TerminalCommandInvocation)` receives the immutable, approved invocation snapshot
(command name, ordered raw argument map, approval flag, raw/masked source segment) and its
`ProcessingResult<Boolean>` data is the truthful success signal that gates `&&` chain successors.
Declare argument specs in `fetchCommandDocs()` so the engine can bind `--name value`,
`--name=value`, `-a value` and positional arguments, reject unknown/missing arguments at parse
time, and render approval prompts and `--help` output.

Interactive commands read their parameters through the shared scanner. The terminal prompt is **not**
hidden anymore; terminal input lines are routed into the active interactive command:

```java
System.out.println("Input asset:");
String asset = ModuleManager.getScanner().nextLine();
```

Only one input-consuming command can be active at a time — eligibility is declared by
`LxCommandInt.fetchInteractiveInput()` (default `false` since the 2.0.0 BC break: only commands
that explicitly opt in with `true` occupy the single interactive-input slot). Commands that never
read input inherit the safe default; interactive commands MUST override it to `true`. The removed
`LxNonInteractiveCommandInt` marker maps to `fetchInteractiveInput()==false`, and
`LxInterruptibleCommandInt` folded into the standard cooperative `interrupt()` hook on
`LxCommandInt`.

`$ interrupt` requests interruption of the active input-consuming command thread and then invokes
the command's `interrupt()` hook unconditionally (the default is a no-op success; commands that need
custom cleanup override it). It does not stop the application and it never uses the unsafe
`Thread.stop()` operation. Interruptible blocking operations usually throw `InterruptedException`,
and long loops should check `Thread.currentThread().isInterrupted()`; commands can override
`interrupt()` to close custom resources or flip a domain-specific stop flag. Commands waiting inside
`ModuleManager.getScanner().nextLine()` are unblocked by the interruption bridge.

Command dispatch is hardened against `Throwable`: an `Error` thrown by a command's
`processing(TerminalCommandInvocation)`
(for example `OutOfMemoryError` inside `$ gc`) is caught on the `terminal-command-<name>` thread,
logged via `ProcessingResult.error(LogStatus.EXCEPTION, ...)`, and the thread's cleanup
(active-command state, scanner bridge) still runs — the error never escapes unlogged and kills the
thread silently. The terminal input loop applies the same catch, so an `Error` raised while routing
input cannot kill `terminal-thread` either; commands remain accepted afterwards.

### Progress output

Long-running commands and bootstrap steps can render a reusable progress line through the core progress
module (`io.github.dp3510.core.tools.progress`, see
[output-and-progress-conventions.md](../output-and-progress-conventions.md)). Since 1.5.1 every live and
final line follows one strict fixed-width grammar — `NAME(24) [BAR] PCT(13)% ETA(9) DESC(D)` — so
columns never shift between frames or between nested bars: the name column is capped at 24
characters, the description column at 48, the percent always renders with exactly 9 decimals, and a
fixed ETA column shows `~HH:MM:SS` or `~--:--:--`. Overlong names and descriptions are truncated with
a trailing `~` marker. While running the `#` cells and the numeric percent are yellow; a successful
completion renders all green; interrupted and failed states render red. Final messages report the
outcome with the elapsed duration (`completed in 00:08:12`, `interrupted after ...`, `failed after ...`).

In enhanced terminal mode the live footer is a fixed-order region anchored at the bottom of the
screen — top to bottom: the optional performance metrics row (`$ prf-stats`, see
[performance/PerformanceMonitorModule.md](../performance/PerformanceMonitorModule.md)), the progress
rows (nested sessions stack one row each, root→leaf), the transient TAB-completion rows, and the
`> ` input row last. Scrollback — log lines, committed final bars, submitted commands — always stays
above the region. The order **metrics → progress → completion → input** is a codified invariant of
the line editor's single composition point (`TerminalInputStreamModule`), verified by byte-level
ordering tests; the erase geometry counts every drawn row, including input rows wrapped by the
terminal width. It is a continuously recomposed footer adjacent to input, not a pinned scroll-region
row. Without an interactive TTY (simple mode, detached containers, CI) there are no live
frames and no live hierarchy; pre-terminal bootstrap frames are best-effort transient output. On
completion the final bar is printed directly to standard output as a single colored line — the
accompanying `ProcessingResult` message carries only the stats (`Final state: completed [x], skipped [y],
total [z].`), not the bar. File logs always contain the plain-text version because ANSI color sequences
are stripped on file output. When file logging is enabled the session mirror also records console output
and submitted input; see [FileLogging](../logging/FileLogging.md) and
[progress conventions](../output-and-progress-conventions.md) for the authoritative capture
contract.

For `$` commands, prefer `TerminalProgressCommandAdapter`
(`io.github.dp3510.core.terminal.tools`): register the adapter as the command and it supplies correct
`$ interrupt` behavior — the task runs on a worker thread, interruption marks the progress red through
the sticky interrupted state, and exactly one final progress result is emitted before command cleanup.
Legacy commands do not gain progress automatically; a command that wants a progress bar must either
compose its work through the adapter or drive an `LxProgressSessionInt` session directly and finalize
it exactly once (`complete()`, `completeInterrupted()`, or `completeFailed()`). Sessions may nest:
a start while other sessions are live attaches to the innermost non-final session as a child, and
the stack renders as flat strict rows root→leaf inside the same footer block (see
[progress conventions](../output-and-progress-conventions.md#progress-sessions--mechanics)).

For programmatic invocation and a future REST/control plane, use the same boundary as the terminal:

```java
TerminalModule terminal = ModuleManager.getTerminal();
ProcessingResult<Boolean> startResult = terminal.invokeCommand(
    new TerminalCommandInvocation("fetch-report-1", "fetch-report",
        java.util.Map.of(), true, "fetch-report"));
ProcessingResult<Boolean> interruptResult = terminal.interruptActiveCommand();
```

`invokeCommand(TerminalCommandInvocation)` takes the immutable invocation snapshot (unique
invocation id, command name, argument map, approval flag, source segment;
`TerminalCommandInvocation.EMPTY` serves no-arg callers) and is a **trusted programmatic bypass**:
it dispatches exactly as given — it never parses a command line and never runs the approval flow.
Approval gates only typed input routed through the terminal input loop. `invokeCommand` is
asynchronous: the result reports whether the command thread was accepted and started, not whether
command processing finished. The terminal input loop does not need to be started for this API;
initializing the terminal module is enough to construct the command registry and controller.

`TerminalModule.fetchCommandController()` exposes the lower-level `LxCommandControllerInt` contract for
controlled input forwarding through `writeCommandInput(...)`. A custom controller module can be wired
through `new TerminalModule(daemonThread, commandController)` when the default controller behavior needs to
be replaced.

**Last verified:** 2.1.1-SNAPSHOT — 2027-01-02
