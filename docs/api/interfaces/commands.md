# Terminal command contracts

**Source:** `io.github.dp3510.core.interfaces.commands`
**Audience:** terminal command authors
**Built-in implementations:** 28 commands under
`terminal/available_commands/**`, dispatched by `TerminalCommandControllerModule`

## `LxCommandInt`

```java
public interface LxCommandInt extends LxExecutableInt {
    public void processing();

    @Override
    public default ProcessingResult<Boolean> execute() {
        try {
            processing();
            return ProcessingResult.success(LogStatus.INFO, "The terminal command was processed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while executing the terminal command.", e);
        }
    }
}
```

The terminal dispatch contract stays `void processing()`; the inherited
default `execute()` adapts the command to the generic one-shot work-unit role
(`LxExecutableInt`) for non-terminal callers. Implementations should catch
their own failures and report through `ProcessingResult` inside `processing()`.

Command names are normalized case-insensitively (trim + lowercase) by
`TerminalModule` before lookup.

**Usage** — a real command (`terminal/available_commands/main/GcCommand.java`
implements `LxNonInteractiveCommandInt`; commands are plain classes):

```java
public class ValidateIntegrityCommand implements LxCommandInt {

    @Override
    public void processing() {
        Scanner scanner = ModuleManager.getScanner();
        System.out.println("Input asset:");
        String asset = scanner.nextLine();

        // Continue interactive steps or abort when the user inputs [quit].
    }
}
```

Registration happens in a layer command setter (see
`setters/CommandSetterModule.java`):

```java
TerminalModule terminal = ModuleManager.getTerminal();
if (terminal == null)
    return;

terminal.replaceCommand("$ help", new L2HelpCommand());
terminal.placeCommand("$ val-integrity", new ValidateIntegrityCommand());
```

## `LxNonInteractiveCommandInt`

```java
public interface LxNonInteractiveCommandInt extends LxCommandInt {
}
```

Marker variant checked by `TerminalCommandControllerModule`: a
`LxNonInteractiveCommandInt` does not receive the command input stream, is not
tracked as the active input command, and is exempt from the
single-active-input-command guard (`$ gc` is an example).

## `LxInterruptibleCommandInt`

```java
public interface LxInterruptibleCommandInt extends LxCommandInt {
    public ProcessingResult<Boolean> interrupt();
}
```

Commands that support mid-run interruption (`$ interrupt` targets them via
`LxCommandControllerInt.interruptActiveCommand`). `interrupt()` must be safe to
call from the terminal thread while `processing()` runs on the command thread.

## `LxCommandControllerInt`

```java
public interface LxCommandControllerInt {
    public InputStream fetchCommandInputStream();
    public ProcessingResult<Boolean> startCommand(String commandName, LxCommandInt command);
    public ProcessingResult<Boolean> interruptActiveCommand();
    public ProcessingResult<Boolean> writeCommandInput(String input);
    public boolean hasActiveInputCommand();
    public String fetchActiveInputCommandName();
    public boolean waitForActiveCommand(long timeoutMs);
}
```

Engine-side dispatch contract implemented by `TerminalCommandControllerModule`:
runs one command on its own thread, serializes input commands, supports
interrupt escalation, and tracks the active command. Most consumers go through
`LxTerminalInt` instead — this contract is what the terminal module delegates
to.

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
