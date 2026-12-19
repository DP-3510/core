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
- closing the input stream (piped input) — the loop logs an error and stops cleanly.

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
UTF-8. History holds the last 100 `$ ...` commands; interactive command input values are not stored.

Without a TTY (detached containers, CI, tests) the console stream controller is not installed and
the terminal works in simple mode — cooked input, plain output, and a simple `> ` prompt printed before
each read. Simple mode cannot erase and redraw input around concurrent application output; use an
attached TTY for the protected console stream. The terminal is best suited to an attached container
(`docker run -it`, `stdin_open: true` and `tty: true` in Compose).

The Unix shell/TTY requirements, simple-mode fallback, Linux CI verification status, and Docker TTY
expectations are documented in [platform support](../../operations/platform-support.md); Windows and macOS parity is
not claimed.

---

## Built-in commands

Commands are matched case-insensitively. Registered by `CommandSetterModule` in three groups —
`$ help` prints the same structure:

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

### Status

| Command | Description |
|---------|-------------|
| `$ all-stats` | outputs stats for all modules |
| `$ main-stats` | outputs main module stats |
| `$ rtm-stats` | outputs live core runtime status, modules, clients, tools, and secret metadata |
| `$ dbg-stats` | outputs debugging module stats |
| `$ ntw-stats` | outputs network module stats |
| `$ vlt-stats` | outputs vault module stats |
| `$ cli-stats` | outputs clients module stats |
| `$ sec-stats` | outputs secrets status |
| `$ prf-stats` | toggles the live performance metrics row |
| `$ mod-stats` | shows all keys in the additional modules map |
| `$ log-sessions` | lists auditable root log-session directories |
| `$ log-audit` | interactively picks a log session and audits its log files |
| `$ exe-stats` | point-in-time snapshot of execution engine metrics |
| `$ exe-status` | live execution workload run states |

### Modules & secrets management

| Command | Description |
|---------|-------------|
| `$ env` | lists environment variables visible to core |
| `$ env-var` | inspects one environment variable in detail |
| `$ env-edit` | edits an existing runtime environment variable value |
| `$ rb-tools` | rebuilds tools used by core and the application |
| `$ rb-modules` | rebuilds core modules from the runtime environment |
| `$ ld-ntw-sec` | loads network secrets from environment or Vault, depending on modules |
| `$ rm-sec` | removes secrets from the secret manager in the module manager |

Terminal input routing is exact:

- trimmed input beginning with `$` is reserved for terminal commands and is passed to
  `TerminalModule.invokeCommand(...)`;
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
concatenated `String.format` templates. `$ rtm-stats` uses `CoreRuntimeStatus.capture()` and includes
lifecycle, application identity, runtime tools, HTTP client availability, string-keyed modules, typed modules,
and secret key metadata without exposing secret values. Output is grouped, indented and aligned automatically:

```text
=== Main modules ===

Core       : [Map size=2]
  CORE_VERSION   : 2.0.0-beta-01-SNAPSHOT
  MAIN_MODULE_CORE_AUTO_START: false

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
    public void processing() {
        try {
            // command logic; interactive input via ModuleManager.getScanner()
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [FetchReportCommand]", e);
        }
    }
}

TerminalModule terminal = ModuleManager.getTerminal();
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

Command dispatch is hardened against `Throwable`: an `Error` thrown by a command's `processing()`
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

In enhanced terminal mode the live progress row is composed into the same synchronized footer block as
the `> ` input row — it is erased and redrawn atomically above the input line, so progress never breaks
typed input. The same block can carry an optional performance metrics row above the progress row —
`$ prf-stats` toggles it (see
[performance/PerformanceMonitorModule.md](../performance/PerformanceMonitorModule.md)). It is a continuously
recomposed footer adjacent to input, not a permanently fixed
scroll-region row. Without an interactive TTY (simple mode, detached containers, CI) there are no live
frames; on completion the final bar is printed directly to standard output as a single colored line — the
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

For programmatic invocation and a future REST/control plane, use the same boundary as the terminal.
`invokeCommand(...)` is asynchronous: the result reports whether the command thread was accepted and
started, not whether command processing finished. The terminal input loop does not need to be started
for this API; initializing the terminal module is enough to construct the command registry and controller:

```java
TerminalModule terminal = ModuleManager.getTerminal();
ProcessingResult<Boolean> startResult = terminal.invokeCommand("$ fetch-report");
ProcessingResult<Boolean> interruptResult = terminal.interruptActiveCommand();
```

`TerminalModule.fetchCommandController()` exposes the lower-level `LxCommandControllerInt` contract for
controlled input forwarding through `writeCommandInput(...)`. A custom controller module can be wired
through `new TerminalModule(daemonThread, commandController)` when the default controller behavior needs to
be replaced.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-19
