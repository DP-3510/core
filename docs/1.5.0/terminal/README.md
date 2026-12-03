# Terminal CLI

`io.github.dp3510.core.terminal`

An interactive command loop on its own non-daemon thread (`terminal-thread`). Since 1.3.0 it
runs in a **separate console stream**: application output never breaks the line you are
typing.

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
thread when the host does not want the terminal itself to keep the JVM alive. `start()` ensures a `Scanner` exists, installs the
`ConsoleController` (raw mode + output gate, see below), replaces `ModuleManager`'s scanner with the
bridge scanner, and launches the thread. The thread sleeps **500 ms** first (so `Terminal enabled.`
appears after the application's own startup logs), prints the prompt, and loops.

The thread is non-daemon: the JVM stays alive while the terminal runs. Ways to stop:

- `$ terminate` — delegates to `ShutdownController` (default `System.exit(0)`; embedded hosts can replace it);
- `terminal.stop()` / `terminal.stopAndWait(timeoutMs)` — public API, requests shutdown; interactive input can remain blocked inside a console read;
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
UTF-8. History holds the last 100 commands.

Without a TTY (detached containers, CI, tests) nothing is installed and the terminal works in
simple mode — cooked input, plain output — exactly like before 1.3.0. The terminal is best
suited to an attached container (`docker run -it`, `stdin_open: true` and `tty: true` in
Compose).

---

## Built-in commands

Commands are matched case-insensitively. Registered by `CommandSetter` in three groups —
`$ help` prints the same structure:

**Main**

| Command | Description |
|---------|-------------|
| `$ help` | outputs all available commands |
| `$ clear` | clears terminal |
| `$ start` | sets business activity of application to true |
| `$ stop` | sets business activity of application to false |
| `$ terminate` | stops application |

**Status**

| Command | Description |
|---------|-------------|
| `$ all-stats` | outputs all configurations |
| `$ main-stats`, `$ stats` | outputs main configurations |
| `$ runtime-stats`, `$ run-stats` | outputs live core runtime status, modules, clients, tools, and secret metadata |
| `$ debugging-stats`, `$ dbg-stats` | outputs debugging configurations |
| `$ network-stats`, `$ ntw-stats` | outputs network configurations |
| `$ vault-stats`, `$ vlt-stats` | outputs vault configurations |
| `$ clients-stats`, `$ clnts-stats`, `$ clnt-stats` | outputs clients configurations |
| `$ all-secrets-stats`, `$ secrets-stats`, `$ src-stats` | outputs secrets status |

**Configurations & secrets management**

| Command | Description |
|---------|-------------|
| `$ rebuild-tools` | rebuilds tools used by core and the application |
| `$ rebuild-conf` | builds all required configurations from the container env |
| `$ add-modules-stats` | shows all keys in the additional modules map |
| `$ load-ntw-secrets` | loads network secrets from env or Vault, depending on configurations |
| `$ remove-secrets` | removes secrets from the secret manager in the module manager |

Unknown input prints: `Input is empty or does not contain any existing command.`

### Structured command output

Built-in informational commands render their rows through `io.github.dp3510.core.tools.Output` instead of manually
concatenated `String.format` templates. `$ runtime-stats` uses `CoreRuntimeStatus.capture()` and includes
lifecycle, application identity, runtime tools, HTTP client availability, string-keyed modules, typed modules,
and secret key metadata without exposing secret values. Output is grouped, indented and aligned automatically:

```text
=== Main configurations ===

Core       : [Map size=2]
  CORE_VERSION   : 1.5.0-SNAPSHOT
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

Interactive commands read their parameters through the shared scanner — the prompt is hidden
while a command runs, so only the command's own questions are shown:

```java
System.out.println("Input asset:");
String asset = ModuleManager.getScanner().nextLine();
```
