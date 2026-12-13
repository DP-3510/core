# Terminal CLI

`io.github.dp3510.core.terminal`

An interactive command loop on its own non-daemon thread (`terminal-thread`). Since 1.3.0 it
runs in a **separate console stream**: application output never breaks the line you are
typing. Since 1.5.0 commands execute on separate command threads, so the `> ` prompt remains
available while a command is processing.

The library **never starts it** — a consuming application opts in:

```java
CoreBootstrap.builder()
    .appVersion("1.0.0")
    .startTerminal(true)
    .build()
    .start();
```

---

## Startup and lifecycle

`ModuleManager.initTerminal()` is idempotent: repeated calls return the existing terminal instead of
registering duplicate commands. `ModuleManager.initTerminal(true)` creates the terminal with a daemon
thread when the host does not want the terminal itself to keep the JVM alive. `start()` installs the
`ConsoleController` when an interactive TTY is available (raw mode + output gate, see below), creates
the terminal input scanner, connects `ModuleManager`'s scanner to the interruption-aware command input
bridge, and launches the thread. The thread sleeps **500 ms** first (so `Terminal enabled.` appears
after the application's own startup logs), prints the prompt, and loops. The terminal loop itself never
executes normal command logic anymore; it only routes input, so it can keep accepting input while a
command is active.

The thread is non-daemon: the JVM stays alive while the terminal runs. Ways to stop:

- `$ terminate` — delegates to `ShutdownController` (default `System.exit(0)`; embedded hosts can replace it);
- `terminal.stop()` / `terminal.stopAndWait(timeoutMs)` — public API: `stop()` closes the session input stream (`terminal/tools/InterruptibleInputStream`, also the stream `TerminalInputStream` delegates to), which wakes the blocked read so the loop exits, then interrupts the thread; `stopAndWait(timeoutMs)` additionally joins the `terminal-thread` within the timeout;
- closing the input stream (piped input) — the loop logs an error and stops cleanly.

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
UTF-8. History holds the last 100 `$ ...` commands; interactive command input values are not stored.

Without a TTY (detached containers, CI, tests) the console stream controller is not installed and
the terminal works in simple mode — cooked input, plain output, and a simple `> ` prompt printed before
each read. Simple mode cannot erase and redraw input around concurrent application output; use an
attached TTY for the protected console stream. The terminal is best suited to an attached container
(`docker run -it`, `stdin_open: true` and `tty: true` in Compose).

The Unix shell/TTY requirements, simple-mode fallback, Linux CI verification status, and Docker TTY
expectations are documented in [platform support](../platform-support.md); Windows and macOS parity is
not claimed.

---

## Built-in commands

Commands are matched case-insensitively. Registered by `CommandSetter` in three groups —
`$ help` prints the same structure:

**Main**

| Command | Description |
|---------|-------------|
| `$ help` | outputs all available commands |
| `$ clear` | clears terminal |
| `$ gc` | invokes the garbage collector and reports freed heap |
| `$ start` | sets business activity of application to true |
| `$ stop` | sets business activity of application to false |
| `$ interrupt` | interrupts active terminal command processing |
| `$ terminate` | stops application |

**Status**

| Command | Description |
|---------|-------------|
| `$ all-stats` | outputs all configurations |
| `$ main-stats` | outputs main configurations |
| `$ runtime-stats` | outputs live core runtime status, modules, clients, tools, and secret metadata |
| `$ debugging-stats` | outputs debugging configurations |
| `$ network-stats` | outputs network configurations |
| `$ vault-stats` | outputs vault configurations |
| `$ clients-stats` | outputs clients configurations |
| `$ secrets-stats` | outputs secrets status |
| `$ perf-stats` | toggles the live performance metrics row |

**Configurations & secrets management**

| Command | Description |
|---------|-------------|
| `$ edit-env-var` | edits an existing runtime environment variable value |
| `$ rebuild-tools` | rebuilds tools used by core and the application |
| `$ rebuild-config` | rebuilds core configuration modules from the runtime environment |
| `$ modules-stats` | shows all keys in the additional modules map |
| `$ load-network-secrets` | loads network secrets from environment or Vault, depending on configurations |
| `$ remove-secrets` | removes secrets from the secret manager in the module manager |

Terminal input routing is exact:

- trimmed input beginning with `$` is reserved for terminal commands and is passed to
  `Terminal.invokeCommand(...)`;
- unknown command names return a warning with the message `The terminal command [<normalized-name>] does not exist.`;
- when no input-consuming command is active, input empty after trimming prints exactly `Input is empty.`;
- when no input-consuming command is active, non-empty trimmed input without the `$` prefix prints exactly
  `Input must start with [$] to invoke a terminal command.`;
- while an interactive input-consuming command is active, input without the `$` prefix is routed to
  that command instead.

The `$` prefix takes precedence even while another command is active. This is what allows
`$ interrupt`, `$ help`, and status commands to remain available during command processing.

### Structured command output

Built-in informational commands render their rows through `io.github.dp3510.core.tools.Output` instead of manually
concatenated `String.format` templates. `$ runtime-stats` uses `CoreRuntimeStatus.capture()` and includes
lifecycle, application identity, runtime tools, HTTP client availability, string-keyed modules, typed modules,
and secret key metadata without exposing secret values. Output is grouped, indented and aligned automatically:

```text
=== Main configurations ===

Core       : [Map size=2]
  CORE_VERSION   : 1.5.1-beta-01-SNAPSHOT
  CORE_AUTO_START: false

Application: [Map size=3]
  IS_APP_ACTIVE: false
  APP_NAME     : not-set
  APP_VERSION  : not-set
```

Arrays, collections and maps are printed with type and size headers (`[List size=10]`,
`[Map size=3]`). Deep structures are bounded by safety limits and circular references are shown as
`<circular reference [Type]>`. Secret status commands print secret keys only, never secret values.
See [../components/Output.md](../components/Output.md) for the formatting contract.

---

## Registering your own commands

One class per command implementing `LxCommandInt`, then place it on the terminal — the natural
place is a `*CommandSetter.processing()` of the layer above core:

```java
public class FetchReportCommand implements LxCommandInt {
    @Override
    public void processing() {
        try {
            // command logic; interactive input via ModuleManager.getScanner()
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [FetchReportCommand]", e);
        }
    }
}

Terminal terminal = ModuleManager.getTerminal();
if (terminal == null) {
    ProcessingResult.error(LogStatus.ERROR, "Terminal module is null.");
    return;
}
terminal.placeCommand("$ fetch-report", new FetchReportCommand());   // ignored if name exists
terminal.replaceCommand("$ help", new MyHelpCommand());               // layers override help
```

Interactive commands read their parameters through the shared scanner. The terminal prompt is **not**
hidden anymore; terminal input lines are routed into the active interactive command:

```java
System.out.println("Input asset:");
String asset = ModuleManager.getScanner().nextLine();
```

Only one input-consuming command can be active at a time. Short-lived commands that never consume
terminal input and do not need exclusive interruption should implement `LxNonInteractiveCommandInt`;
the built-in help, status, and fast management commands already do this, so they remain available while
an interactive command is active. Long-running processing commands should stay regular `LxCommandInt`
implementations, or implement `LxInterruptibleCommandInt`, even when they do not read input; otherwise
they cannot be interrupted through `$ interrupt`.

`$ interrupt` requests interruption of the active input-consuming command thread. It does not stop the
application and it never uses the unsafe `Thread.stop()` operation. Command implementations must
cooperate: interruptible blocking operations usually throw `InterruptedException`, and long loops
should check `Thread.currentThread().isInterrupted()`. Commands can additionally implement
`LxInterruptibleCommandInt` when they need to close custom resources or flip a domain-specific stop
flag. Commands waiting inside `ModuleManager.getScanner().nextLine()` are unblocked by the interruption
bridge.

### Progress output

Long-running commands and bootstrap steps can render a reusable progress line through the core progress
module (`io.github.dp3510.core.tools.progress`, see
[../components/TerminalProgress.md](../components/TerminalProgress.md)). The line looks like
`[####........................................................] 38.46 %` with the bar capped at one
third of the detected terminal width: step-driven sessions display the percent with up to two
decimals resolved from the step counters. While running the `#` cells and the numeric percent are
yellow; a successful completion renders all green; interrupted and failed states render red. While
running, an optional session description renders as a caption row above the bar and a conservative
ETA suffix (` · ~00:04:30 left`, strict `HH:MM:SS` fixed width) can follow the percent — the suffix
never shrinks the bar and is shown only when the whole line still fits the terminal width; both are
hidden when they do not fit or are not applicable. Final messages report the outcome with the
elapsed duration (`completed in 00:08:12`, `interrupted after ...`, `failed after ...`).

In enhanced terminal mode the live progress row is composed into the same synchronized footer block as
the `> ` input row — it is erased and redrawn atomically above the input line, so progress never breaks
typed input. The same block can carry an optional performance metrics row above the progress row —
`$ perf-stats` toggles it (see
[../components/PerformanceMonitor.md](../components/PerformanceMonitor.md)). It is a continuously
recomposed footer adjacent to input, not a permanently fixed
scroll-region row. Without an interactive TTY (simple mode, detached containers, CI) there are no live
frames; on completion the final bar is printed directly to standard output as a single colored line — the
accompanying `ProcessingResult` message carries only the stats (`Final state: completed [x], skipped [y],
total [z].`), not the bar. File logs always contain the plain-text version because ANSI color sequences
are stripped on file output. When file logging is enabled the session mirror also records console output
and submitted input; see [../components/FileLogging.md](../components/FileLogging.md) and
[../components/TerminalProgress.md](../components/TerminalProgress.md) for the authoritative capture
contract.

For `$` commands, prefer `TerminalProgressCommandAdapter`
(`io.github.dp3510.core.terminal.tools`): register the adapter as the command and it supplies correct
`$ interrupt` behavior — the task runs on a worker thread, interruption marks the progress red through
the sticky interrupted state, and exactly one final progress result is emitted before command cleanup.
Legacy commands do not gain progress automatically; a command that wants a progress bar must either
compose its work through the adapter or drive an `LxTerminalProgressInt` session directly and finalize
it exactly once (`complete()`, `completeInterrupted()`, or `completeFailed()`). Only one live progress
session may be active per progress controller at a time.

For programmatic invocation and a future REST/control plane, use the same boundary as the terminal.
`invokeCommand(...)` is asynchronous: the result reports whether the command thread was accepted and
started, not whether command processing finished. The terminal input loop does not need to be started
for this API; initializing the terminal module is enough to construct the command registry and controller:

```java
Terminal terminal = ModuleManager.getTerminal();
ProcessingResult<Boolean> startResult = terminal.invokeCommand("$ fetch-report");
ProcessingResult<Boolean> interruptResult = terminal.interruptActiveCommand();
```

`Terminal.fetchCommandController()` exposes the lower-level `LxCommandControllerInt` contract for
controlled input forwarding through `writeCommandInput(...)`. A custom controller module can be wired
through `new Terminal(daemonThread, commandController)` when the default controller behavior needs to
be replaced.
