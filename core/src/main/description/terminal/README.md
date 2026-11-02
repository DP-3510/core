# Terminal CLI

`core.terminal`

An interactive command loop on its own non-daemon thread (`terminal-thread`). Since 1.3.0 it
runs in a **separate console stream**: application output never breaks the line you are
typing.

The library **never starts it** — a consuming application opts in:

```java
new CoreStarter("1.0.0").processing();

ModuleManager.initTerminal();
ModuleManager.getTerminal().start();
```

---

## Startup and lifecycle

`start()` ensures a `Scanner` exists, installs the `ConsoleController` (raw mode + output gate,
see below), replaces `ModuleManager`'s scanner with the bridge scanner and launches the thread.
The thread sleeps **500 ms** first (so `Terminal enabled.` appears after the application's own
startup logs), prints the prompt and loops.

The thread is non-daemon: the JVM stays alive while the terminal runs. Ways to stop:

- `$ terminate` — `System.exit(0)` (the shutdown hook restores the TTY);
- `terminal.stop()` — public API, breaks the loop;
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

Commands are matched case-insensitively. Registered by `Command_Setter` in three groups —
`$ help` prints the same structure:

**Main**

| Command | Description |
|---------|-------------|
| `$ help` | output all available commands |
| `$ clear` | clear terminal |
| `$ start` | set business activity to true |
| `$ stop` | set business activity to false |
| `$ terminate` | stop the application |

**Status**

| Command | Description |
|---------|-------------|
| `$ all-stats` | output all configurations |
| `$ main-stats`, `$ stats` | output main configurations |
| `$ debugging-stats`, `$ dbg-stats` | output debugging configurations |
| `$ network-stats`, `$ ntw-stats` | output network configurations |
| `$ vault-stats`, `$ vlt-stats` | output vault configurations |
| `$ clients-stats`, `$ clnts-stats`, `$ clnt-stats` | output clients configurations |
| `$ all-secrets-stats`, `$ secrets-stats`, `$ src-stats` | output secrets status |

**Configurations & secrets management**

| Command | Description |
|---------|-------------|
| `$ rebuild-tools` | rebuild `ObjectMapper`, `Scanner` and HTTP clients |
| `$ rebuild-conf` | rebuild all configuration modules from env |
| `$ add-modules-stats` | show all keys in the additional modules map |
| `$ load-ntw-secrets` | load network secrets from env or Vault |
| `$ remove-secrets` | remove all secrets from the secret manager |

Unknown input prints: `Input is null or empty or, doesn`t contain any exist command.`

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
